package com.stationly.app.ui.util

import com.stationly.core.model.RailStatus
import com.stationly.core.util.LineStatusRanker.Tone
import com.stationly.core.util.RailOneLine
import com.stationly.core.util.RailRow

/**
 * How the trains at the user's National Rail stations are running: what the
 * home screen's status card and the sheet behind it say for stations with no
 * TfL line to report on. An account with only rail boards used to read
 * "Checking lines, Fetching from TfL" for as long as it was open (2026-12-16).
 *
 * Counted from the boards themselves. National Rail's own status is by train
 * company, and a company can be running well everywhere but here.
 *
 * Pure, so the rules and the words are unit tests (`RailNetworkTest`). Every
 * phrase is served (`explore.rail.*`), with these as the compiled defaults.
 */
internal data class RailNetwork(
    val stations: List<Station>,
    /** National Rail switched off (FeatureFlags.NATIONAL_RAIL): nothing is judged, the card says paused. */
    val paused: Boolean = false,
) {

    data class Station(
        val name: String,
        val trains: Int,
        /** [LATE_MIN] minutes late or more, or delayed with no time given. */
        val late: Int,
        val cancelled: Int,
        /** What National Rail says about the station, in full. */
        val messages: List<String>,
        /** False where nothing has loaded, or what has is too old to judge by. */
        val known: Boolean,
    ) {
        /**
         * One train in ten, or more. A big station always has somebody a few
         * minutes down; a card that says so all day is one nobody reads.
         */
        val disrupted: Boolean get() = known && late + cancelled > 0 && (late + cancelled) * 10 >= trains

        /** A third of its trains not running at all is a change of plan, not a wait. */
        val tone: Tone get() = when {
            !disrupted -> Tone.GREEN
            cancelled * 3 >= trains -> Tone.RED
            else -> Tone.AMBER
        }
    }

    val known: Boolean get() = stations.any { it.known }
    val disrupted: List<Station> get() = stations.filter { it.disrupted }
    val tone: Tone get() = disrupted.map { it.tone }.maxByOrNull { it.ordinal } ?: Tone.GREEN

    /** Worst first, then as the user keeps them. */
    val worstFirst: List<Station> get() = stations.sortedByDescending { it.tone.ordinal }

    fun cardTitle(strings: Map<String, String>): String = when {
        paused -> strings["explore.rail.card.paused"] ?: "Train times paused"
        !known -> strings["explore.rail.card.loading"] ?: "Checking trains"
        disrupted.isEmpty() -> strings["explore.rail.card.good"] ?: "Trains running well"
        // Whichever there is more of: "delayed" over one late train and three
        // that are not running sent people to wait for them.
        disrupted.sumOf { it.late } >= disrupted.sumOf { it.cancelled } -> strings["explore.rail.card.late"] ?: "Trains delayed"
        else -> strings["explore.rail.card.cancelled"] ?: "Cancellations"
    }

    fun cardSubtitle(strings: Map<String, String>): String {
        if (paused) return strings["explore.rail.card.paused_sub"] ?: "Your stations are saved"
        if (!known) return strings["explore.rail.card.loading_sub"] ?: "From National Rail"
        val where = disrupted.ifEmpty { stations }
        return when (where.size) {
            1 -> (strings["explore.rail.card.at_one"] ?: "At {station}").replace("{station}", shortName(where[0].name))
            // "At all 2 stations" is not how anyone says it.
            stations.size -> if (stations.size == 2) strings["explore.rail.card.at_both"] ?: "At both stations"
                else (strings["explore.rail.card.at_all"] ?: "At all {n} stations").replace("{n}", "${stations.size}")
            else -> (strings["explore.rail.card.at_some"] ?: "At {n} of {total} stations")
                .replace("{n}", "${where.size}").replace("{total}", "${stations.size}")
        }
    }

    fun headline(strings: Map<String, String>): String = when {
        paused -> strings["explore.rail.sheet.paused"] ?: "Live train times are paused for now. Your stations are saved."
        !known -> cardTitle(strings)
        disrupted.isEmpty() -> strings["explore.rail.sheet.good"] ?: "Trains are running well."
        else -> "${cardTitle(strings)} ${cardSubtitle(strings).replaceFirstChar { it.lowercase() }}"
    }

    companion object {
        /** When a train counts as late: the railway's own line for it. */
        const val LATE_MIN = 5

        fun station(name: String, rows: List<RailRow>, messages: List<String>, stale: Boolean) = Station(
            name = name,
            trains = rows.size,
            late = rows.count { it.status != RailStatus.CANCELLED && isLate(it) },
            cancelled = rows.count { it.status == RailStatus.CANCELLED },
            messages = messages,
            known = rows.isNotEmpty() && !stale,
        )

        private fun isLate(row: RailRow): Boolean = when {
            row.statusStale -> false
            row.status == RailStatus.DELAYED -> true
            else -> (minutesLate(row.scheduled, row.expected) ?: 0) >= LATE_MIN
        }

        /** "23:58" to "00:04" is 6 minutes; a train expected early is not late. Null when either is not a time. */
        fun minutesLate(scheduled: String, expected: String?): Int? {
            fun minutes(t: String?): Int? {
                val (h, m) = t?.split(":")?.takeIf { it.size == 2 } ?: return null
                return (h.toIntOrNull() ?: return null) * 60 + (m.toIntOrNull() ?: return null)
            }
            val gap = (minutes(expected) ?: return null) - (minutes(scheduled) ?: return null)
            return when {
                gap < -DAY_MIN / 2 -> gap + DAY_MIN
                gap > DAY_MIN / 2 -> 0
                else -> gap.coerceAtLeast(0)
            }
        }

        private const val DAY_MIN = 24 * 60

        /** "St Pancras International", where the card has no room for "London" too. */
        fun shortName(name: String): String = RailOneLine.placeVariants(name).let { it.getOrNull(1) ?: it[0] }

        /** "3 of 38 trains late, 1 cancelled", or what else is true of [s]. */
        /** A station's line in the sheet while National Rail is switched off. */
        fun pausedLine(strings: Map<String, String>): String = strings["explore.rail.sheet.paused_station"] ?: "Live times paused"

        fun counts(s: Station, strings: Map<String, String>): String {
            if (!s.known) return strings["explore.rail.sheet.unknown"] ?: "No live trains to go by yet"
            val late = (strings["explore.rail.sheet.late"] ?: "{n} of {total} trains late")
                .replace("{n}", "${s.late}").replace("{total}", "${s.trains}")
            val cancelled = (strings["explore.rail.sheet.cancelled"] ?: "{n} cancelled").replace("{n}", "${s.cancelled}")
            return when {
                s.late > 0 && s.cancelled > 0 -> "$late, $cancelled"
                s.late > 0 -> late
                s.cancelled > 0 -> (strings["explore.rail.sheet.cancelled_of"] ?: "{n} of {total} trains cancelled")
                    .replace("{n}", "${s.cancelled}").replace("{total}", "${s.trains}")
                else -> (strings["explore.rail.sheet.on_time"] ?: "All {total} trains on time or close to it").replace("{total}", "${s.trains}")
            }
        }
    }
}
