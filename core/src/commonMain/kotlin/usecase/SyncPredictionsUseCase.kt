package com.stationly.core.usecase

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.stationly.core.model.*
import com.stationly.core.repository.SqlStorage
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.util.GlobalBoardProcessor
import com.stationly.core.util.RailFilter
import com.stationly.core.util.RailPush
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.util.StationlyFormatters
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.Clock

/**
 * Sync Predictions Use Case
 * 
 * Unifies the logic for processing station predictions from both REST and FCM.
 * Handles filtering, formatting, sorting, and persistence.
 */
/** One lock per rail board for the whole process; see [SyncPredictionsUseCase.execute]. */
internal object RailSyncLocks {
    private val guard = Mutex()
    private val locks = HashMap<String, Mutex>()

    suspend fun forBoard(station: String, line: String, direction: String): Mutex =
        guard.withLock { locks.getOrPut("$station|${line.lowercase()}|${direction.lowercase()}") { Mutex() } }
}

class SyncPredictionsUseCase(
    private val sqlStorage: SqlStorage
) {
    /**
     * Synthesize and save predictions for a specific selection
     * 
     * @param payload The raw FCM/REST payload
     * @param selection The user's specific board selection (Line/Direction)
     * @return Formatted predictions for display
     */
    suspend fun execute(payload: PredictionsPayload, selection: UserSelection): List<PredictionDisplay> {
        // ONE timestamp for this whole sync, stamped on a 0-row update too, so
        // that it still resets the "X ago" timer. The same value is handed to
        // savePredictions, so the sync stamp and the prediction rows agree to
        // the millisecond and all three surfaces (home, widget, dream) read one
        // consistent time via getLastUpdatedTimestamp. Stamped only once the
        // rows are saved: "0:00 ago" over rows a failure left behind is a lie.
        val syncMs = Clock.System.now().toEpochMilliseconds()
        fun stamp() = sqlStorage.saveSyncTimestamp(selection.station, selection.line, selection.direction, syncMs)

        // National Rail boards share the storage, sync and stream, and nothing
        // below: no platform grouping, no TfL destination closure, no
        // per-platform cap. See [syncRail].
        //
        // One board at a time, across the whole process: a rail sync reads the
        // held rows, merges and writes them back, and a push landing between a
        // top-up's read and write saved its few trains over the forty just
        // fetched (code review, 2026-12-22). The repositories' own mutexes are
        // per instance, and the FCM top-up and the flag-on refresh each make
        // their own. Stamped inside the lock, so a sync that waited does not
        // date the board earlier than the one it waited for.
        if (RailMode.isRail(selection.mode, selection.line)) {
            return RailSyncLocks.forBoard(selection.station, selection.line, selection.direction).withLock {
                syncRail(payload, selection, Clock.System.now().toEpochMilliseconds())
            }
        }

        // 1. Extract line data (Loose matching for casing)
        val lineIdLower = selection.line.lowercase()
        val lineData = payload.lines[lineIdLower]
            ?: payload.lines.entries.find { it.key.lowercase() == lineIdLower }?.value
            ?: run { stamp(); return emptyList() }
        
        // 2. Get predictions for the direction (Loose matching for casing)
        val dirIdLower = selection.direction.lowercase()
        val dirData = lineData.dirs[selection.direction]
            ?: lineData.dirs[dirIdLower]
            ?: lineData.dirs.entries.find { it.key.lowercase() == dirIdLower }?.value
        
        val rawPreds = dirData?.preds ?: emptyList()

        // The board's destination/via allow-list, materialised ONCE per stream
        // frame rather than per row and never at render time. This is the whole
        // performance argument for the design: predictions are written once per
        // frame but read on every recomposition and every one-second countdown
        // tick, so the filter is evaluated on the write side and the answer is
        // persisted as a boolean per row.
        val allowedDestIds = selection.destinationIds.toSet()
        // The branch half of the same check, materialised alongside it. Empty
        // for every board that does not need it, which is nearly all of them.
        val allowedViaKeys = selection.viaKeys.toSet()

        // 3. Format predictions for display. Capture the absolute arrival
        //    time (parsed from the FCM's ISO timestamp) alongside the
        //    formatted string so downstream consumers can re-derive
        //    minutes-remaining on their own clock between FCM pushes.
        val formattedPredictions = rawPreds.map { pred ->
            val etaString = StationlyFormatters.formatETA(pred.eta)
            // Platform is backend-owned (formatPlatform / getPresentablePlatform):
            // "Platform 8", "Platform not assigned", "Stop C", or "" for an
            // unassigned bus stop. Trust it verbatim — do NOT fill a blank from a
            // sibling prediction (that masked genuinely-unassigned stops). A stray
            // legacy "Unknown" is treated as unassigned ("").
            val displayPlatform = if (pred.platform.equals("Unknown", ignoreCase = true)) "" else pred.platform

            PredictionDisplay(
                destination = StationlyFormatters.formatDestination(pred.displayName),
                platform = displayPlatform,
                eta = etaString,
                isDue = etaString == "Due",
                stopLetter = pred.stopLetter,
                destId = pred.destId,
                viaKey = pred.viaKey,
                matchesFilter = SqlStorage.matchesFilter(
                    pred.destId, allowedDestIds, pred.viaKey, allowedViaKeys,
                ),
                targetEpochMs = StationlyFormatters.parseTargetEpochMs(pred.eta),
            )
        // Dedupe on absolute arrival time, NOT the formatted eta string.
        // The earlier string-based dedup ("dest_platform_eta") silently
        // dropped a legitimate second train when both rounded to the same
        // minute bucket — e.g. two Cockfosters trains 40s apart, both
        // formatted "1 min", collapsed to one. The per-platform bump rule
        // in PredictionTicker.tickPredictions now handles the visible
        // duplicate problem at render time without losing the row from
        // SQL. Dedup by exact target catches genuine TfL duplicates
        // (same train returned twice in one /arrivals payload).
        }.distinctBy { "${it.destination}_${it.platform}_${it.targetEpochMs ?: it.eta}" }
        
        // 5. Use unified processor for sorting and platform grouping.
        //    Capped at the RESERVE depth, not the display depth: the tick layer
        //    needs a buffer of upcoming trains to shift into the visible rows as
        //    the top one departs, and the board applies the user's own
        //    `rowsPerPlatform` at render. See MultiLineBoardProcessor.rowReserve,
        //    which is the served depth when the backend has set one.
        //    for the measurement behind the number — it is deliberately above
        //    what TfL actually returns per platform, so nothing is trimmed here
        //    in practice.
        val processedPredictions = if (allowedDestIds.isEmpty()) {
            GlobalBoardProcessor.processPredictions(
                predictions = formattedPredictions,
                perPlatformCap = MultiLineBoardProcessor.rowReserve,
            )
        } else {
            // Cap matching and excluded rows SEPARATELY.
            //
            // Sharing one per-platform budget would let excluded trains crowd
            // out the ones the user actually asked for: on a busy platform,
            // eight Uxbridge departures would fill the cap and a board filtered
            // to Heathrow would render thin or empty despite Heathrow trains
            // being in the payload.
            //
            // Excluded rows are still persisted rather than dropped — they are
            // what the fail-open read falls back to, and what lets a filter
            // change be re-applied on device without waiting for a refetch.
            val matching = GlobalBoardProcessor.processPredictions(
                predictions = formattedPredictions.filter { it.matchesFilter },
                perPlatformCap = MultiLineBoardProcessor.rowReserve,
            )
            val excluded = GlobalBoardProcessor.processPredictions(
                predictions = formattedPredictions.filterNot { it.matchesFilter },
                perPlatformCap = MultiLineBoardProcessor.rowReserve,
            )
            matching + excluded
        }

        // 6. Save to SQL storage — same `syncMs` so the row timestamps match
        //    the sync stamp.
        sqlStorage.savePredictions(selection.station, selection.line, selection.direction, processedPredictions, syncMs)
        stamp()

        return processedPredictions
    }

    /**
     * A National Rail payload for one board (backend CONTRACT.md §4, §5).
     *
     * Rows are kept in SCHEDULED order and capped as one list, matching rows
     * and excluded rows separately (the same reason as the TfL path below: the
     * excluded ones are the fail-open fallback and what a filter change is
     * re-applied to on device). Deduped on Darwin's service id, which is unique
     * per train per day; two trains to Reading in the same minute are two rows.
     */
    private fun syncRail(payload: PredictionsPayload, selection: UserSelection, syncMs: Long): List<PredictionDisplay> {
        // No rail line at all is "nothing known", never "no trains": a real board
        // with no trains still carries the line with an empty list (the shared
        // transform always emits it). So no stamp, and the cached rows stand.
        val preds = railPreds(payload, selection)
            ?: return sqlStorage.getPredictions(selection.station, selection.line, selection.direction)

        val allowed = RailFilter.allowedFor(selection)
        // The FCM copy carries no stop lists (Syncer RailFcmTrim drops them
        // first), and the live stream only the next ten trains' (backend
        // railStream.ts). Keep the ones this device already has for the same
        // train, so the train sheet's route does not vanish whenever one lands.
        // And where it calls, or a "calling at" board would lose the train.
        // Every held row, the hidden ones too: a train is judged by its stops.
        val held = sqlStorage.getAllPredictions(selection.station, selection.line, selection.direction)
        val known = held.mapNotNull { it.rail }.filter { it.serviceId.isNotEmpty() }.associateBy { it.serviceId }

        val rows = preds.map { pred ->
            val eta = StationlyFormatters.formatETA(pred.eta)
            val rail = RailInfo.from(pred)?.let { r ->
                val before = known[r.serviceId]
                if (before == null) r else r.copy(stops = r.stops.ifEmpty { before.stops }, callsAt = r.callsAt.ifEmpty { before.callsAt })
            }
            PredictionDisplay(
                // Not `formatDestination`: it trims at 25 characters for TfL's
                // narrow column, and "Portsmouth Harbour & Southampton Central"
                // is one train. The rail row truncates at render.
                destination = pred.displayName.trim(),
                platform = pred.platform.trim(),
                eta = eta,
                isDue = eta == "Due",
                destId = pred.destId,
                matchesFilter = RailFilter.matches(pred.destId, rail, allowed, selection.filterMode),
                targetEpochMs = StationlyFormatters.parseTargetEpochMs(pred.eta),
                rail = rail,
            )
        }.distinctBy { it.rail?.serviceId?.ifEmpty { null } ?: "${it.destination}_${it.platform}_${it.targetEpochMs ?: it.eta}" }
            .sortedWith(compareBy({ (it.rail?.stdMs ?: it.targetEpochMs) == null }, { it.rail?.stdMs ?: it.targetEpochMs }))

        // A push (RailPush.isPush) refreshes the head only: the held trains
        // after its last one stay, so a busy board does not collapse to the
        // push's few trains every 30 seconds.
        val isPush = RailPush.isPush(payload, preds)
        val lastNew = rows.mapNotNull { it.rail?.stdMs ?: it.targetEpochMs }.maxOrNull()
        val merged = if (isPush && lastNew != null) {
            val ids = rows.mapNotNull { it.rail?.serviceId?.ifEmpty { null } }.toSet()
            rows + held.filter { h ->
                RailPush.keepsHeld(h.rail?.stdMs ?: h.targetEpochMs, h.rail?.serviceId, lastNew, syncMs) &&
                    h.rail?.serviceId !in ids
            }
        } else rows

        val cap = BoardPolicyStore.current.railRowCap
        val kept = merged.filter { it.matchesFilter }.take(cap) + merged.filterNot { it.matchesFilter }.take(cap)

        sqlStorage.savePredictions(selection.station, selection.line, selection.direction, kept, syncMs)
        // A push that had to drop trains says nothing of how far ahead it goes;
        // the board it was merged into still goes as far as it did.
        val covers = payload.coversUntil?.let(StationlyFormatters::parseTargetEpochMs)
            ?: if (isPush) sqlStorage.getRailCoverage(selection.station, selection.line, selection.direction) else null
        // A push cut the notices down to its first one; keep the full ones held.
        val notices = if (isPush) {
            RailPush.noticesAfterPush(payload.messages, sqlStorage.getStationMessages(selection.station, selection.line, selection.direction))
        } else payload.messages
        sqlStorage.saveSyncTimestamp(selection.station, selection.line, selection.direction, syncMs, notices, covers)
        return kept
    }

    /** The rail trains in [payload], or null when it carries no rail line at all. */
    private fun railPreds(payload: PredictionsPayload, selection: UserSelection): List<PredictionItem>? {
        val line = payload.lines[RailMode.ID]
            ?: payload.lines.entries.firstOrNull { it.key.equals(RailMode.ID, ignoreCase = true) }?.value
            ?: return null
        return (line.dirs[RailMode.DIRECTION] ?: line.dirs[selection.direction] ?: line.dirs.values.firstOrNull())
            ?.preds.orEmpty()
    }

    /**
     * Whether [payload], just synced into [selection]'s rail board, was a push
     * that leaves the board short, so the full board should be fetched now
     * ([RailPush.topUpDue]). False for TfL boards and for full boards.
     * [lastTopUpMs] is when this station was last topped up.
     */
    fun railTopUpDue(payload: PredictionsPayload, selection: UserSelection, lastTopUpMs: Long?, nowMs: Long): Boolean {
        if (!RailMode.isRail(selection.mode, selection.line)) return false
        val preds = railPreds(payload, selection) ?: return false
        if (!RailPush.isPush(payload, preds)) return false
        val pushEnd = preds.mapNotNull { RailInfo.from(it)?.stdMs ?: StationlyFormatters.parseTargetEpochMs(it.eta) }.maxOrNull()
        val boardEnd = sqlStorage.getAllPredictions(selection.station, selection.line, selection.direction)
            .mapNotNull { it.rail?.stdMs ?: it.targetEpochMs }.maxOrNull()
        return RailPush.topUpDue(pushEnd, boardEnd, lastTopUpMs, nowMs)
    }
}
