package com.stationly.app.ui.selection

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
