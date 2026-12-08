package com.stationly.core.repository

import com.stationly.core.model.UserSelection
import com.stationly.core.platform.StorageManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Selection Repository
 * 
 * Manages user selections (saved stations) with local persistence.
 * This is shared across all platforms.
 * 
 * Mirrors the functionality of MindTheTimeAndroid's SummaryViewModel
 * but extracted as a reusable repository.
 */
class SelectionRepository(
    private val storageManager: StorageManager,
    private val sqlStorage: SqlStorage
) {
    
    /**
     * In-memory cache for fast access — **shared by every instance**.
     *
     * Six places construct a `SelectionRepository` (login, home, selection,
     * station settings, profile, the iOS sync bridge) and each used to get its
     * own cache over the same SQLite table. That is two records of one fact, and
     * they diverged exactly as `UserSettings` describes: one instance writes, the
     * others never hear about it.
     *
     * It showed up as the worst possible symptom. Signing in restored the boards
     * through the LOGIN repository — SQLite correct, Firestore correct — while
     * the home screen collected a different instance's flow, which still held the
     * empty list it was constructed with. The user landed on "Your board is
     * empty" with their boards sitting on disk, and it fixed itself on a trip to
     * the profile screen and back, because that rebuilt the ViewModel and its
     * repository re-read SQLite.
     *
     * Process-wide rather than injected, because the storage underneath is a
     * process-wide singleton too: these instances are already the same
     * repository, and this makes them behave like it. `initialize()` re-seeds it
     * from SQLite at a session boundary.
     */
    private val _selections get() = shared
    val selections: StateFlow<List<UserSelection>> = shared.asStateFlow()
    
    /**
     * Initialize repository by loading from storage
     */
    suspend fun initialize() = lock.withLock { load() }

    private fun load() {
        _selections.value = sqlStorage.getAllSelections()
    }

    /**
     * [initialize], for a process no screen has started (a push, a widget).
     *
     * Every write below rewrites the whole table from the cache, so saving ONE
     * board while the cache is empty deleted every other board on the device.
     * The live iOS 1.1 does this when a silent `user.sync` push adds a board.
     * Only when empty: re-reading under a screen that is mid-write could cache
     * a half-written table.
     */
    suspend fun loadIfEmpty() = lock.withLock { ensureLoaded() }

    /** [loadIfEmpty] for a caller already holding [lock], which is not reentrant. */
    private fun ensureLoaded() {
        if (_selections.value.isEmpty()) load()
    }
    
    /**
     * Save a new selection or update existing one
     * @param newSelection The selection to save
     * @param oldSelection Optional old selection to replace (for edits)
     */
    suspend fun saveSelection(newSelection: UserSelection, oldSelection: UserSelection?) = lock.withLock {
        ensureLoaded()
        val currentSelections = _selections.value.toMutableList()
        
        // Remove old selection if provided
        oldSelection?.let {
            currentSelections.removeAll { s -> 
                s.station == it.station && 
                s.line == it.line && 
                s.direction == it.direction 
            }
        }

        // And any row that already IS this board: (station, line, direction) is
        // a board's identity. Without this a save of a board already on the
        // device appended a second row. Seen on an iPhone on 2026-11-30: a
        // `profile` reconcile and the login restore both set up the same four
        // stations at sign-in, and the table held every board twice (the read
        // side folds them, `SelectionDedupeTest`, so the screen looked right
        // while the cache and the disk did not). The newer copy wins, at the top,
        // which is where a save puts a board anyway.
        //
        // The newer copy wins, but never loses the hub id: a restore payload can
        // carry a blank `parentStationId` for a bus stop whose device row has
        // it, and without it the stop's poles split into same-named cards. Same
        // rule as the read side (`SqlStorage.dedupeBoards`). Review, 2026-12-08.
        fun sameBoard(s: UserSelection) =
            s.station == newSelection.station &&
                s.line == newSelection.line &&
                s.direction == newSelection.direction
        val heldHub = currentSelections.firstOrNull { sameBoard(it) && it.parentStationId.isNotBlank() }
            ?.parentStationId
        currentSelections.removeAll { sameBoard(it) }
        val toSave = if (newSelection.parentStationId.isBlank() && heldHub != null) {
            newSelection.copy(parentStationId = heldHub)
        } else newSelection

        // Add new selection to the top (primary position)
        currentSelections.add(0, toSave)
        
        // Update state and persist
        _selections.value = currentSelections
        
        // Persist to SQL
        sqlStorage.replaceSelections(currentSelections)
    }
    
    /**
     * Replace a board's stored settings WITHOUT moving it in the list.
     *
     * [saveSelection] always inserts at index 0, which is right for a new board
     * but wrong for editing one: changing a filter on an existing board would
     * jump it to the top of its card and hand it the widget's primary slot. This
     * matches on (station, line, direction) — a board's identity — and writes
     * over it in place.
     *
     * No-op if the board is not tracked, so a stale edit cannot resurrect a
     * board that was deleted meanwhile.
     */
    suspend fun updateSelectionInPlace(selection: UserSelection) =
        updateSelectionsInPlace(listOf(selection))

    /**
     * [updateSelectionInPlace] for several boards at once, in ONE write.
     *
     * Each replacement rewrites the whole table — `clearSelections()` then a
     * re-insert of every row, because insertion order IS list order. Done one
     * board at a time that is quadratic in a way that does not show up on a
     * developer's two-board account: the settings screen's route backfill
     * touches every board of a station, and on a real account of twenty boards
     * a four-board station cost four clears and eighty inserts to change eight
     * fields.
     *
     * Boards not currently tracked are skipped rather than inserted, so a stale
     * edit cannot resurrect one that was deleted meanwhile.
     */
    suspend fun updateSelectionsInPlace(selections: List<UserSelection>) {
        if (selections.isEmpty()) return
        lock.withLock { updateLocked(selections) }
    }

    /**
     * Edit boards from what they are NOW: [edit] gets each row under the lock and returns
     * its replacement, or null to leave it. For a change worked out before waiting (a
     * network answer), which as finished rows would undo an edit made meanwhile.
     */
    suspend fun editInPlace(edit: (UserSelection) -> UserSelection?) = lock.withLock {
        ensureLoaded()
        updateLocked(_selections.value.mapNotNull(edit))
    }

    private fun updateLocked(selections: List<UserSelection>) {
        ensureLoaded()
        val current = _selections.value.toMutableList()
        var changed = false
        for (selection in selections) {
            val idx = current.indexOfFirst {
                it.station == selection.station &&
                    it.line == selection.line &&
                    it.direction == selection.direction
            }
            if (idx < 0) continue
            current[idx] = selection
            changed = true
        }
        if (!changed) return
        _selections.value = current

        sqlStorage.replaceSelections(current)
    }

    /**
     * Delete a selection
     * @param selection The selection to delete
     */
    suspend fun deleteSelection(selection: UserSelection) = lock.withLock {
        val currentSelections = _selections.value.toMutableList()
        // Direction is part of a board's identity: both directions of one line
        // can be tracked at the same station, and removing one must leave the
        // other alone.
        currentSelections.removeAll {
            it.station == selection.station &&
                it.line == selection.line &&
                it.direction == selection.direction
        }
        _selections.value = currentSelections
        // Always delete from SQLite — in-memory cache may not be initialized
        // (e.g. ProfileViewModel never calls initialize()), but SQLite is always authoritative.
        sqlStorage.deleteSelection(selection.station, selection.line, selection.direction)
    }
    
    /**
     * Get primary selection (first in list)
     * This is the one shown in the widget
     */
    fun getPrimarySelection(): UserSelection? {
        return _selections.value.firstOrNull()
    }
    
    /**
     * Clear all selections
     */
    suspend fun clearAll() {
        lock.withLock {
            _selections.value = emptyList()
            sqlStorage.clearSelections()
        }
        storageManager.clearCache()
    }

    companion object {
        /** The one cache. See the note on [_selections]. */
        private val shared = MutableStateFlow<List<UserSelection>>(emptyList())

        /**
         * One writer or loader at a time, across every instance. A screen loading
         * while a push saves used to be able to cache a half-written list, which
         * the next save made permanent.
         */
        private val lock = Mutex()

        /**
         * The board rows this process is holding, for a reader that cannot
         * suspend and must not touch the disk.
         *
         * One caller: `SduiFacts`, which resolves a server-authored condition
         * during composition and so can do neither. It is the same cache every
         * instance already shares, so this adds no second record of anything —
         * it only makes the existing one readable without constructing a
         * repository to ask.
         *
         * Empty before `initialize()` has run, which is honest: a fact computed
         * that early is describing a process that does not yet know.
         */
        val currentSelections: List<UserSelection> get() = shared.value
    }
}