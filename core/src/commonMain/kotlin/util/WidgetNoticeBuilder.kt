package com.stationly.core.util

import com.stationly.core.model.BoardNotice
import com.stationly.core.model.StationNotice
import com.stationly.core.model.UserSelection
import kotlinx.serialization.Serializable

/**
 * A station closure as the iOS widget receives it (I12-13): written by the app
 * beside the board in the App Group, drawn by the Swift extension, which has no
 * Kotlin and so cannot run [StationNotice.forBoard] itself. Every decision is
 * made here, in shared code, by the same rules the Android widget uses
 * (`DepartureWidgetProvider.noticesFor`); Swift only draws.
 *
 * Mirrors `WidgetNotice` in `iosApp/StationlyWidget/AppGroupStorage.swift`.
 * Both sides change together. Optional on the wire: an older extension ignores
 * it, and a board without one is drawn exactly as before.
 */
@Serializable
data class WidgetNotice(
    /** "Station closed", "Exit only", "Closes 23:35": the served title. */
    val title: String,
    /** The status strip's bold part, and the rest (see [BoardNotice.stripWith]). */
    val strip: String,
    val stripText: String = "",
    /**
     * Every board at this station is hidden by the notice: the message replaces
     * the departures, the title over [rowsNarrow] or [rowsWide]. False when
     * some board is still open: its trains show, and the strip carries the notice.
     */
    val closed: Boolean = false,
    /** The lines under the title on the small widget (about 20 characters a cell). */
    val rowsNarrow: List<String> = emptyList(),
    /** The same for medium and large (about 34 characters a cell). */
    val rowsWide: List<String> = emptyList(),
    /**
     * The feeds the notice hides, as "station|line|direction". The extension's own
     * refresh must skip them, or it would fetch a closed board's trains straight
     * back onto the widget.
     */
    val hidden: List<String> = emptyList(),
    /**
     * Epoch SECONDS (as `WidgetBoard.lastUpdated`) after which this decision may
     * no longer hold: a "closing" notice starts hiding at its `from`, every
     * notice ends at its `to` or `expiresAt`. Past it the extension ignores the
     * notice until the app writes a fresh one, so a closure that has ended can
     * never stay on a widget for good.
     */
    val validUntil: Long = 0L,
)

object WidgetNoticeBuilder {

    /** Characters a message cell holds, by width (`BoardMetrics.small` / medium+large). */
    const val NARROW_CHARS = 20
    const val WIDE_CHARS = 34

    /**
     * Message lines under the title. With no departures a paged board (small,
     * medium) has three cells, the title and two lines; large has four in its
     * upper half. Two everywhere, so wording is only ever chosen if it fits the
     * tightest board it can land on, never cut off mid-sentence.
     */
    const val NARROW_ROWS = 2
    const val WIDE_ROWS = 2

    /**
     * The feed key in [WidgetNotice.hidden]; Swift builds the same from
     * `BoardFeed.noticeKey`. The stop id is part of it: one card can hold
     * several stops of a hub that share a line and direction, and closing one
     * must not hide the others (PR #115 review).
     */
    fun feedKey(station: String, line: String, direction: String) = "$station|$line|$direction"

    /**
     * The station's notice for the widget, or null when none applies.
     *
     * @param noticed each of the station's boards that a notice touches, with
     *   what it says for that board ([StationNotice.forBoard]).
     * @param raw the stored notices by station id, for their times.
     * @param openStatus the worst line status among the boards still open, as
     *   (label, reason), or null.
     */
    fun build(
        boards: List<UserSelection>,
        noticed: Map<UserSelection, BoardNotice>,
        raw: Map<String, StationNotice>,
        openStatus: Pair<String, String>?,
        nowMs: Long,
    ): WidgetNotice? {
        // Android's pick: a notice that hides first, since it is the bigger story.
        val (selection, notice) = noticed.entries.sortedByDescending { it.value.hides }.firstOrNull()
            ?.let { it.key to it.value } ?: return null
        val hidden = boards.filter { noticed[it]?.hides == true }
        val closed = hidden.size == boards.size
        val (strip, stripText) = notice.stripWith(openStatus.takeIf { !closed })
        val until = raw[selection.station]?.let { n ->
            listOf(if (nowMs < n.from) n.from else Long.MAX_VALUE, n.to, n.expiresAt)
                .filter { it > nowMs }.minOrNull()
        }
        return WidgetNotice(
            title = notice.title,
            strip = strip,
            stripText = stripText,
            closed = closed,
            rowsNarrow = if (closed) notice.rows(NARROW_ROWS) { it.length <= NARROW_CHARS } else emptyList(),
            rowsWide = if (closed) notice.rows(WIDE_ROWS) { it.length <= WIDE_CHARS } else emptyList(),
            hidden = hidden.map { feedKey(it.station, it.line, it.direction) },
            validUntil = (until ?: nowMs) / 1000,
        )
    }
}
