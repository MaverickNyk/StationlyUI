package com.stationly.app.ui.util

import com.stationly.core.model.FilterMode
import com.stationly.core.model.RailStatus
import com.stationly.core.model.UserSelection
import com.stationly.core.util.RailRow

/**
 * The words on a National Rail board and train sheet. Pure, so every phrase is
 * unit tested (`RailCopyTest`) rather than found on a device.
 *
 * House style: plain English, no em or en dashes.
 */
object RailCopy {

    /** "Calling at Woking", "Calling at Woking or Guildford", "Terminating at Brighton", or "All departures". */
    fun boardSubtitle(selection: UserSelection): String {
        val names = selection.viaStationNames.ifEmpty { selection.destinations }.filter { it.isNotBlank() }
        if (selection.filterMode == FilterMode.ALL || names.isEmpty()) return "All departures"
        val list = when (names.size) {
            1 -> names[0]
            2 -> "${names[0]} or ${names[1]}"
            else -> "${names[0]}, ${names[1]} or ${names.size - 2} more"
        }
        return if (selection.filterMode == FilterMode.DESTINATIONS) "Terminating at $list" else "Calling at $list"
    }

    /** "as of 07:31", or "" before the first sync. */
    fun asOf(clock: String): String = if (clock.isBlank()) "" else "as of $clock"

    /** The platform column: the number, or "-" until announced. */
    fun platformColumn(row: RailRow): String = row.platform.ifBlank { "-" }

    /** The sheet's platform line: "Platform 9", or "Not announced yet". Never for a bus. */
    fun platformLine(row: RailRow): String = when {
        row.isBus -> "Replacement bus"
        row.platform.isBlank() -> "Not announced yet"
        else -> "Platform ${row.platform}"
    }

    /** Whole minutes late, when Darwin gave a later time; null when on time, early or unknown. */
    fun minutesLate(row: RailRow, expectedMs: Long?): Int? {
        val std = row.scheduledMs ?: return null
        val exp = expectedMs ?: return null
        val m = ((exp - std) / 60_000L).toInt()
        return m.takeIf { it > 0 }
    }

    /** "8 min late", "Running late, no time yet", "On time", "Cancelled", or "" when the data is stale. */
    fun statusLine(row: RailRow, expectedMs: Long?): String = when {
        row.status == RailStatus.CANCELLED -> "Cancelled"
        row.statusStale -> ""
        row.status == RailStatus.ON_TIME -> "On time"
        row.status == RailStatus.DELAYED -> "Running late, no time yet"
        row.status == RailStatus.EXPECTED -> minutesLate(row, expectedMs)
            ?.let { "Expected ${row.expected}, $it min late" } ?: "Expected ${row.expected}"
        else -> "No live report"
    }

    /** "South Western Railway · 10 coaches". Blank parts dropped. */
    fun operatorLine(row: RailRow): String = listOfNotNull(
        row.operator,
        row.coaches?.let { if (it == 1) "1 coach" else "$it coaches" },
    ).joinToString(" · ")

    /** Why a stale board shows no statuses. */
    /** A rail board that has never had data: not a claim that no trains run. */
    const val WAITING_NOTE = "Waiting for live times"

    const val STALE_NOTE = "Live times paused. Showing the timetable."

    /** Under a filter that matched nothing, the board shows every train (fail open). */
    fun failOpenNote(selection: UserSelection): String =
        "No trains ${boardSubtitle(selection).replaceFirstChar { it.lowercase() }} soon. Showing every train."

    /** The badge for a TfL service on a rail board. */
    fun lineHintLabel(hint: String?): String? = when (hint) {
        "elizabeth-line" -> "Elizabeth line"
        "overground" -> "Overground"
        else -> null
    }
}
