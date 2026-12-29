package com.stationly.core.repository

import com.stationly.core.config.BoardPolicy
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.config.FeatureFlags
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailMode
import com.stationly.core.model.UserSelection
import com.stationly.core.platform.Platform
import com.stationly.core.util.RailBoard
import com.stationly.core.util.RailOperators
import com.stationly.core.util.RailQuiet
import com.stationly.core.util.RailRow

/**
 * A National Rail station as this device holds it: what the surfaces that read
 * storage for themselves (the Android widget, the screensaver) draw from.
 *
 * Raw on purpose. The trains to show depend on the time, and both surfaces
 * redraw long after they last read.
 */
data class RailStation(
    val predictions: List<PredictionDisplay>,
    /**
     * "Trains to show"; empty means every company. The station's own setting,
     * not the widget's or the screensaver's: it says which trains this person
     * takes, wherever they look.
     */
    val picked: List<String>,
    /** What the station itself says (Darwin NRCC messages). */
    val messages: List<String>,
    /** When the backend last answered for this station; null means never. */
    val syncedAtMs: Long?,
    /** Every train due before this is in [predictions]; null when the list was cut short. */
    val coversUntilMs: Long? = null,
    /**
     * National Rail is switched off ([FeatureFlags.NATIONAL_RAIL]): no trains,
     * however recently stored, and the board says times are paused. The station
     * itself is kept.
     */
    val paused: Boolean = false,
    /** "Time to get here", in minutes: trains leaving sooner are not shown; 0 shows every train. */
    val walkMin: Int = 0,
    /** The rules it is ticked by: a widget passes [BoardPolicy.forWidget], which lets a status stand longer. */
    val policy: BoardPolicy = BoardPolicyStore.current,
) {
    /** Every train at [nowMs], whatever "Trains to show" says. None while [paused]. */
    fun allRows(nowMs: Long): List<RailRow> = if (paused) emptyList() else RailBoard.rows(predictions, nowMs, syncedAtMs, policy)

    /** The trains to show at [nowMs]: the chosen companies', and only those still catchable from [walkMin] away. */
    fun rows(nowMs: Long): List<RailRow> = RailBoard.reachable(pickedRows(nowMs), nowMs, walkMin)

    /** The chosen companies' trains, however soon they leave. */
    fun pickedRows(nowMs: Long): List<RailRow> = RailOperators.picked(allRows(nowMs), picked)

    /** What to say of its silences at [nowMs], in the served [strings]. */
    fun quiet(nowMs: Long, strings: Map<String, String> = emptyMap()): RailQuiet = RailQuiet(nowMs, coversUntilMs, strings)

    /** Too old at [nowMs] for a train to claim a status. Never answered is not stale: there is nothing to be old. */
    fun isStale(nowMs: Long): Boolean = syncedAtMs != null && RailBoard.isStale(nowMs, syncedAtMs, policy)

    companion object {
        /**
         * The paused board's words, under 30 characters each for the widgets.
         * The home board takes served `board.rail.paused*` over them
         * (`RailCopy.paused`); the iOS widget, written where no served map is
         * held, uses these.
         */
        const val PAUSED_TITLE = "Live train times paused"
        const val PAUSED_DETAIL = "Your station is saved"
        /** The footer's word in place of "0:12 ago": nothing is being updated. */
        const val PAUSED_FOOTER = "Paused"

        /** From storage, or null when [boards] are not a rail station's. [UserSettings] must be loaded first. */
        fun of(boards: List<UserSelection>, policy: BoardPolicy = BoardPolicyStore.current): RailStation? {
            val first = boards.firstOrNull()?.takeIf { RailMode.isRail(it.mode, it.line) } ?: return null
            val sql = Platform.sqlStorage
            val configs = UserSettings.configs.value
            val config = configs[first.groupingId] ?: configs[first.station]
            val paused = isPaused()
            return RailStation(
                predictions = boards.flatMap { sql.getPredictions(it.station, it.line, it.direction) },
                picked = config?.railCompanies.orEmpty(),
                walkMin = RailBoard.walkMin(config),
                // Paused: the station's messages are as old as its trains.
                messages = if (paused) emptyList()
                    else boards.flatMap { sql.getStationMessages(it.station, it.line, it.direction) }.map { it.text }.distinct(),
                syncedAtMs = boards.mapNotNull { sql.getLastUpdatedTimestamp(it.station, it.line, it.direction) }.maxOrNull(),
                coversUntilMs = boards.map { sql.getRailCoverage(it.station, it.line, it.direction) }
                    .let { all -> if (all.any { it == null }) null else all.filterNotNull().minOrNull() },
                paused = paused,
                policy = policy,
            )
        }

        /** National Rail switched off for this app ([FeatureFlags.NATIONAL_RAIL]). */
        fun isPaused(): Boolean = !FeatureFlags.isOn(FeatureFlags.NATIONAL_RAIL)
    }
}
