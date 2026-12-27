package com.stationly.app.ui.selection

import com.stationly.core.model.sdui.SduiDropdownOption

import com.stationly.core.model.FilterMode
import com.stationly.core.model.RailMode

/**
 * The picker's National Rail rules, pure so they are unit tested
 * (`RailSelectionTest`). Backend contract: docs/national-rail/CONTRACT.md §3, §5.
 */
object RailSelection {

    /** The one line and one direction every rail board has. */
    val PICKS: Map<String, Set<String>> = mapOf(RailMode.ID to setOf(RailMode.DIRECTION))

    /**
     * What a rail board's filter is stored as.
     *
     * TfL resolves "via X" into the set of terminuses beyond X
     * ([com.stationly.core.util.BoardFilterResolver]); rail never does, because
     * each train lists the stations it calls at. So the chosen stations ARE the
     * allow-list: written as via ids (the intent, reopened by the picker) and as
     * destination ids (so `BoardFilter.isActive` holds on every surface).
     * Nothing chosen is "All departures".
     */
    data class Stored(
        val filterMode: FilterMode,
        val ids: List<String>,
        val names: List<String>,
    )

    fun store(filter: BoardFilter): Stored {
        val stops = filter.viaStops.distinctBy { it.id }.filter { it.id.isNotBlank() }
        return if (filter.mode == FilterMode.ALL || stops.isEmpty()) Stored(FilterMode.ALL, emptyList(), emptyList())
        else Stored(FilterMode.VIA, stops.map { it.id }, stops.map { it.name })
    }

    /** "Also here: Elizabeth line, Tube", or null. */
    fun alsoHere(modes: List<String>?): String? {
        val names = modes.orEmpty().mapNotNull { MODE_NAMES[it] }.distinct()
        return if (names.isEmpty()) null else "Also here: ${names.joinToString(", ")}"
    }

    /** The redirect card's words for a station only TfL trains call at. */
    fun tflOnlyNote(tflMode: String): String {
        val name = MODE_NAMES[tflMode] ?: "TfL"
        return "Only $name trains call here. You will get better times from the $name board."
    }

    /** Only ever Elizabeth line or Overground (CONTRACT §3), both of which take "an". */
    fun tflOnlyAction(tflMode: String): String = "Add as an ${MODE_NAMES[tflMode] ?: "TfL"} board"

    /** Search results for "Where are you going?": never the board's own station, never a repeat. */
    fun destinationResults(
        results: List<com.stationly.core.model.sdui.SduiDropdownOption>,
        originId: String?,
        originCrs: String?,
    ) = results.filter { it.id != originId && (originCrs == null || it.crs != originCrs) }.distinctBy { it.id }

    /**
     * Query-string encoding (RFC 3986 unreserved kept, everything else as UTF-8
     * percent bytes). "King's Cross" and "St Albans" are ordinary searches, and
     * composeApp has no URL library in commonMain.
     */
    fun urlEncode(value: String): String = buildString {
        for (b in value.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '-' || ch == '.' || ch == '_' || ch == '~') append(ch)
            else append('%').append(HEX[c shr 4]).append(HEX[c and 0xF])
        }
    }

    private const val HEX = "0123456789ABCDEF"

    private val MODE_NAMES = mapOf(
        "elizabeth-line" to "Elizabeth line",
        "overground" to "Overground",
        "tube" to "Tube",
        "dlr" to "DLR",
        "tram" to "Tram",
    )
}

/**
 * What a station's live board says about it, for the "Where are you going?"
 * step: the stations its trains call at most often in the next two hours, and
 * whether it is busy enough that a filter is worth suggesting.
 *
 * Read off the board itself (one request, answered in about a second for any
 * station) rather than a timetable: it is what the user will actually see.
 */
data class RailStationInsight(
    val popular: List<SduiDropdownOption>,
    val trains: Int,
    val operators: Int,
    /** Trains to each of [popular] next to the busiest of them, 0 to 1, for the frequency mark. */
    val weights: Map<String, Float> = emptyMap(),
) {
    /** St Pancras (60 trains in 2 hours), King's Cross (5 companies): a filter helps. */
    val busy: Boolean get() = trains >= BUSY_TRAINS || operators >= 3

    private companion object {
        const val BUSY_TRAINS = 20
    }

    /**
     * The board came back full: there may be more trains in the two hours than
     * it holds, so the count is "or more", never a total (Leeds read "40 trains
     * in the next 2 hours", 2026-12-22).
     */
    val full: Boolean get() = trains >= RailInsight.BOARD_MOST

    /**
     * "Busy station: 40 or more trains in the next 2 hours from 4 companies.
     * Pick ...", or, where it is several companies and not many trains, says
     * that: Euston on Christmas Eve evening read "Busy station: 10 trains in the
     * next 2 hours from 3 companies" (2026-12-24). Words served
     * (`rail.dest.busy`, `rail.dest.busy_companies`, `rail.dest.mixed`).
     */
    val busyNote: String get() {
        val count = if (full) "$trains or more" else "$trains"
        val n = "trains" to count
        val c = "companies" to "$operators"
        return when {
            trains >= BUSY_TRAINS && operators >= 3 -> com.stationly.core.config.SduiConfig.text(
                "rail.dest.busy_companies",
                "Busy station: {trains} trains in the next 2 hours from {companies} operators. Pick where you're going for a clearer board.",
                n, c,
            )
            trains >= BUSY_TRAINS -> com.stationly.core.config.SduiConfig.text(
                "rail.dest.busy",
                "Busy station: {trains} trains in the next 2 hours. Pick where you're going for a clearer board.",
                n,
            )
            else -> com.stationly.core.config.SduiConfig.text(
                "rail.dest.mixed",
                "Trains from {companies} operators leave here. Pick where you're going for a clearer board.",
                c,
            )
        }
    }
}

object RailInsight {
    /** The most trains one board brings: the backend asks National Rail for 40 (railBoardService). */
    const val BOARD_MOST = 40

    fun of(payload: com.stationly.core.model.PredictionsPayload, originId: String?, max: Int = 8): RailStationInsight {
        val preds = payload.lines.values.flatMap { l -> l.dirs.values.flatMap { it.preds } }
        val counts = LinkedHashMap<String, Pair<String, Int>>()
        preds.forEach { p ->
            val seen = HashSet<String>()
            p.stops.orEmpty().forEach { st ->
                val id = st.id
                if (id != null && id != originId && seen.add(id)) counts[id] = st.name to ((counts[id]?.second ?: 0) + 1)
            }
            // A row without stops (beyond the detailed ten) still names where it ends.
            if (p.destId.isNotBlank() && p.destId != originId && seen.add(p.destId)) {
                val name = p.stops.orEmpty().lastOrNull()?.name ?: p.displayName.substringBefore(" via ").trim()
                counts[p.destId] = name to ((counts[p.destId]?.second ?: 0) + 1)
            }
        }
        val ranked = counts.entries.sortedWith(compareByDescending<Map.Entry<String, Pair<String, Int>>> { it.value.second }.thenBy { it.value.first })
            .take(max)
        val popular = ranked.map { (id, v) -> SduiDropdownOption(id = id, label = v.first, secondaryLabel = trainsLabel(v.second, of = preds.size)) }
        val most = ranked.maxOfOrNull { it.value.second } ?: 0
        return RailStationInsight(
            popular = popular,
            trains = preds.size,
            operators = preds.mapNotNull { it.operatorCode?.takeIf { c -> c.isNotBlank() } }.distinct().size,
            weights = if (most > 0) ranked.associate { (id, v) -> id to v.second.toFloat() / most } else emptyMap(),
        )
    }

    /**
     * "8 trains in the next 2 hours", or, from a full board ([of] at
     * [BOARD_MOST]), "8 of the next 40 trains": that is all a full board can
     * say, and the two hours may hold more.
     */
    fun trainsLabel(n: Int, of: Int = 0): String = when {
        of >= BOARD_MOST -> "$n of the next $of trains"
        n == 1 -> "1 train in the next 2 hours"
        else -> "$n trains in the next 2 hours"
    }
}
