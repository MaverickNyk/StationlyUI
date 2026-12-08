package com.stationly.app.ui.station

import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.model.UserSelection
import com.stationly.core.model.sdui.SduiAppComponent
import com.stationly.core.model.sdui.SduiAppScreen
import com.stationly.core.model.sdui.SduiDropdownOption
import com.stationly.core.platform.Platform
import com.stationly.core.repository.SelectionRepository
import com.stationly.core.service.NetworkModule
import com.stationly.core.util.MultiLineBoardProcessor
import kotlinx.datetime.Clock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Fills in what a direction is CALLED ([UserSelection.directionName],
 * [UserSelection.directionDestinations], [UserSelection.directionTowards]) on boards
 * saved before those fields existed.
 *
 * Route data, so nothing on the device can derive it. Without it the settings say TfL's
 * raw "Inbound", and both sides of an unlettered bus stop are headed "Bus 498". It ran
 * only when a station's settings were opened; the home screen now runs it for bus boards
 * that have none (2026-11-26).
 *
 * It reads the line picker's own cache first: the URL is resolved exactly as
 * `SelectionViewModel.fetchDirectionsFor` does, so a board set up in the last 24 hours
 * costs no network. A failure is silent: the labels stay as they were. A board that
 * resolves is stamped and left alone for [BoardPolicyStore]'s `routeTextMaxAgeMs`; one
 * that does not (TfL withdrew the direction) is tried again, at the price of a storage
 * read inside the cache's window. Since 2026-12-04 a board TfL answered for
 * but no longer lists is stamped too, so it waits the same max age instead of
 * being asked about on every launch.
 */
object RouteTextBackfill {

    /** Whether nothing has ever been resolved for this board. */
    fun lacksText(board: UserSelection): Boolean =
        board.directionName.isBlank() && board.directionDestinations.isEmpty() && board.directionTowards.isBlank()

    /**
     * Resolved before the backend last renamed a direction, so its stored name
     * may be the old one: King's Cross boards saved "Eastbound" for the
     * westbound Hammersmith & City platform until 2026-12-04. Never true until
     * the backend serves `station.route_text.valid_after_ms`.
     *
     * Never true for a bus board. The cutoff moves when TfL's PLATFORM signs
     * change (tube, DLR, Overground, Elizabeth, tram); a bus direction is named
     * from its route, so re-asking for every bus board on each change would be
     * calls for nothing.
     */
    fun isOutdated(board: UserSelection, now: Long = nowMs()): Boolean {
        val validAfter = effectiveCutoff(now)
        return validAfter > 0L && !MultiLineBoardProcessor.isBus(board.mode) &&
            board.routeResolvedAt < validAfter
    }

    /**
     * The served cutoff, or 0 (no cutoff) while it is more than [STAMP_SKEW_MS]
     * ahead of [now]. Used by [isOutdated], [cacheIsCurrent] AND [stamp], so
     * all three agree.
     *
     * Ignored rather than capped. A cap of `now + 1 day` moves with the clock
     * while a written stamp does not, so a minute later every stamp was below
     * the cap again and every non-bus board was renamed on every launch
     * (second PR #111 review, 2026-12-08, catching the first fix). Ignoring it
     * keeps everything stable until the clock comes within a day of the
     * cutoff; from then the cutoff applies normally, boards stamped before it
     * are renamed ONCE and stamped at least the cutoff, and stay current.
     * A phone clock more than a day behind the server sees the rename late,
     * not on every launch.
     */
    private fun effectiveCutoff(now: Long): Long {
        val served = BoardPolicyStore.current.routeTextValidAfterMs
        return if (served > now + STAMP_SKEW_MS) 0L else served
    }

    private fun nowMs(): Long = Clock.System.now().toEpochMilliseconds()

    /**
     * Whether [board] should be asked about at [now]: it has no words (whatever
     * its stamp), its words predate the served cutoff, or they are older than
     * the max age.
     *
     * No words is due WHATEVER the stamp, as on master. A stamp does not mean
     * words: a board restored from the account on a new phone carries the time
     * it was saved but no words (the cloud keeps no text), and requiring a
     * stamp of 0 left both sides of a bus stop reading "Bus 498" for up to the
     * 14-day max age (final PR #111 review, 2026-12-08). The cost: a board
     * whose direction TfL withdrew is asked about once per launch (the home
     * pass runs once per process), as it was before this PR.
     */
    fun isDue(board: UserSelection, now: Long): Boolean =
        lacksText(board) || isOutdated(board, now) ||
            now - board.routeResolvedAt > BoardPolicyStore.current.routeTextMaxAgeMs

    /**
     * Whether a direction list cached at [cachedAt] is young enough to answer
     * from at [now]. A board takes the list's own time as its stamp, so a list
     * past half a board's max age is fetched again, or the board it answers
     * would be due again almost at once.
     */
    fun listIsYoung(cachedAt: Long, now: Long): Boolean = now - cachedAt < minOf(
        BoardPolicyStore.current.dropdownCacheTtlMs, BoardPolicyStore.current.routeTextMaxAgeMs / 2,
    )

    /**
     * The time to stamp on a board or a cached list resolved NOW: the phone's
     * clock, but never earlier than the served cutoff.
     *
     * The cutoff is the SERVER's clock and the stamps are the phone's. On a phone
     * whose clock runs behind, a board resolved a second ago would still read as
     * before the cutoff, so it would be asked about again on every launch and
     * its cached list would never be trusted. What is fetched now is by
     * definition newer than the cutoff the app already holds, so it is stamped
     * at least that.
     */
    fun stamp(now: Long): Long =
        // A cutoff served more than a day ahead (a typo, or a rename set
        // early) is ignored, as everywhere else (see [effectiveCutoff]); one
        // within a day is the slow-clock case and is stamped as the cutoff.
        maxOf(now, effectiveCutoff(now))

    /** How far behind the server a phone's clock is allowed to be when stamping. */
    private const val STAMP_SKEW_MS = 24L * 60 * 60 * 1000

    /**
     * Whether a cached direction list for [mode], saved at [cachedAt], is still
     * worded as the backend words it now. Bus lists are never invalidated by the
     * cutoff (see [isOutdated]); everything else is, if saved before it.
     */
    fun cacheIsCurrent(cachedAt: Long, mode: String?, now: Long = nowMs()): Boolean =
        MultiLineBoardProcessor.isBus(mode.orEmpty()) ||
            cachedAt >= effectiveCutoff(now)

    /**
     * Boards [run] has already tried in this process with `oncePerProcess`. One
     * whose direction TfL no longer lists never resolves, and the home screen
     * would otherwise ask again on every visit.
     */
    private val tried = mutableSetOf<String>()

    /**
     * Ask about every board again, once. For when the served cutoff moves on
     * while the app runs: a board the launch pass answered from older words
     * is outdated again, and must not be skipped as already tried.
     */
    fun forgetTried() { tried.clear() }

    suspend fun run(
        repository: SelectionRepository,
        oncePerProcess: Boolean = false,
        boards: (UserSelection) -> Boolean,
    ) {
        val now = Clock.System.now().toEpochMilliseconds()
        val stale = repository.selections.value.filter(boards).filter { isDue(it, now) }
            .filter { !oncePerProcess || it.boardKey !in tried }
        if (stale.isEmpty()) return
        val template = directionUrlTemplate() ?: return

        // One fetch per line and station: both directions come back in one list. Kept as
        // TEXT by board, never as finished rows: the fetches await the network, and the
        // rows may be edited or deleted meanwhile.
        val resolved = mutableMapOf<String, RouteText>()
        // TfL answered and this board's direction is not in it (withdrawn) or has
        // no words. Nothing to write, but stamped, so it waits the max age like a
        // resolved board instead of being asked about again on every launch.
        val answeredEmpty = mutableSetOf<String>()
        // When each board's words were worded: the list's own time, not now.
        // A list cached before a newer cutoff must leave the board outdated
        // under it, so the board is renamed again (code review, 2026-12-07).
        val wordedAt = mutableMapOf<String, Long>()
        for ((_, same) in stale.groupBy { Triple(it.line, it.mode, it.groupingId) }) {
            val sample = same.first()
            val url = template
                .replace("{line}", sample.line)
                .replace("{mode}", sample.mode)
                .replace("{station}", sample.groupingId)
            // A placeholder we do not know. Guessing could answer for the wrong station.
            if (url.contains("{")) continue
            val (options, listAt) = directionOptions(url, sample.mode) ?: continue
            same.forEach { wordedAt[it.boardKey] = listAt }
            // Tried for real: TfL answered. A failed fetch (offline) tries again.
            if (oncePerProcess) same.forEach { tried.add(it.boardKey) }
            for (board in same) {
                val option = options.find { it.id.equals(board.direction, ignoreCase = true) }
                if (option == null) { answeredEmpty += board.boardKey; continue }
                val text = RouteText(
                    option.directionName.orEmpty(),
                    option.destinations?.map { it.label }.orEmpty(),
                    option.towards.orEmpty(),
                )
                if (text.name.isBlank() && text.destinations.isEmpty() && text.towards.isBlank()) {
                    answeredEmpty += board.boardKey
                    continue
                }
                resolved[board.boardKey] = text
            }
        }
        if (resolved.isEmpty() && answeredEmpty.isEmpty()) return
        fun stampAt(key: String) = wordedAt[key] ?: stamp(now)

        // One write, of the rows as they are then.
        repository.editInPlace { row ->
            resolved[row.boardKey]?.let {
                row.copy(
                    directionName = it.name,
                    directionDestinations = it.destinations,
                    directionTowards = it.towards,
                    routeResolvedAt = stampAt(row.boardKey),
                )
            } ?: if (row.boardKey in answeredEmpty) {
                // TfL has no words for it now. Words from before the cutoff are
                // known wrong (that is why it was outdated), so they are cleared
                // rather than stamped as current for another max age (final PR
                // #111 review); the board falls back to its line's own labels.
                if (isOutdated(row, now)) {
                    row.copy(directionName = "", directionDestinations = emptyList(), directionTowards = "",
                        routeResolvedAt = stampAt(row.boardKey))
                } else row.copy(routeResolvedAt = stampAt(row.boardKey))
            } else null
        }
    }

    private data class RouteText(val name: String, val destinations: List<String>, val towards: String)

    /** The `dataSourceUrl` of the SDUI direction dropdown, from the cached layout if there is one. */
    private suspend fun directionUrlTemplate(): String? {
        fun extract(screen: SduiAppScreen): String? = screen.components
            .filterIsInstance<SduiAppComponent.Dropdown>()
            .find { it.id == "direction" }
            ?.dataSourceUrl

        Platform.storageManager.loadString(LAYOUT_CACHE_KEY)?.let { raw ->
            runCatching { extract(json.decodeFromString<SduiAppScreen>(raw)) }.getOrNull()?.let { return it }
        }
        return runCatching { extract(NetworkModule.sduiApi.getSelectionLayout()) }.getOrNull()
    }

    /**
     * The direction list for [url] and when it was worded (its cache stamp, or
     * now): the line picker's dropdown cache, read first and written on a miss.
     */
    private suspend fun directionOptions(url: String, mode: String): Pair<List<SduiDropdownOption>, Long>? {
        val cacheKey = "cached_dropdown_$url"
        val tsKey = "${cacheKey}_ts"
        val now = Clock.System.now().toEpochMilliseconds()
        val cachedAt = Platform.storageManager.loadString(tsKey)?.toLongOrNull() ?: 0L
        if (listIsYoung(cachedAt, now) && cacheIsCurrent(cachedAt, mode, now)) {
            Platform.storageManager.loadString(cacheKey)
                ?.let { raw -> runCatching { json.decodeFromString(options, raw) }.getOrNull() }
                // One that will not decode is not an answer: fetched again and overwritten.
                ?.let { return it to cachedAt }
        }
        return runCatching {
            val fetched = NetworkModule.sduiApi.getDropdownData(url)
            Platform.storageManager.saveString(cacheKey, json.encodeToString(options, fetched))
            val at = stamp(now)
            Platform.storageManager.saveString(tsKey, at.toString())
            fetched to at
        }.getOrNull()
    }

    /** Written by `SelectionViewModel.loadCachedLayout`; only read here. */
    private const val LAYOUT_CACHE_KEY = "cached_app_layout"

    /** Lenient: the payload is the backend's and gains fields. */
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val options = ListSerializer(SduiDropdownOption.serializer())
}
