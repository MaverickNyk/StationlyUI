package com.stationly.app.ui.summary.components

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * National Rail's peak and off-peak, as honestly as one card can say it
 * (owner, 2026-12-25: "off peak and on peak ... make it detailed for national
 * rail as well").
 *
 * There is no one national rule: each route and ticket sets its own times.
 * What is true almost everywhere, and what this card says:
 *   - Weekday mornings are peak until 09:30. On routes where contactless pay as
 *     you go works (London and the South East) National Rail defines it as
 *     04:30 to 09:30; elsewhere it runs from the first train, which is the same
 *     thing in practice. (nationalrail.co.uk/peak)
 *   - Weekday evenings, 16:00 to 19:00, are peak for trains leaving London
 *     (from or via London Zones 1 to 9). So the card names London rather than
 *     claiming a peak for everyone.
 *   - Weekends and bank holidays are off-peak all day.
 *   - ScotRail has had no peak fares since 1 September 2025 (said in the sheet).
 * The sheet says plainly that times vary, and links to National Rail's own page.
 */
internal enum class RailFareKind { PEAK, OFF_PEAK, LONDON_EVENING_PEAK, OFF_PEAK_ALL_DAY }

internal data class RailFareState(
    val kind: RailFareKind,
    /** When it changes ("09:30", "tomorrow 04:30", "Mon 04:30"). */
    val untilLabel: String?,
) {
    val isPeak: Boolean get() = kind == RailFareKind.PEAK || kind == RailFareKind.LONDON_EVENING_PEAK
}

internal val RAIL_MORNING_PEAK_START: LocalTime = LocalTime(4, 30)
internal val RAIL_MORNING_PEAK_END: LocalTime = LocalTime(9, 30)
internal val RAIL_EVENING_PEAK_START: LocalTime = LocalTime(16, 0)
internal val RAIL_EVENING_PEAK_END: LocalTime = LocalTime(19, 0)

/** Pure, so the rule is a unit test (`RailFaresTest`). [now] is London time. */
internal fun railFareState(now: LocalDateTime, bankHolidays: Set<LocalDate>, maxDaysToPeak: Int = 14): RailFareState {
    val date = now.date
    val time = now.time
    // Off-peak until the next weekday's morning peak, walking past weekends and
    // bank holidays (two weeks at most, as the TfL card).
    fun nextMorningPeak(): String {
        var d = date.plus(1, DateTimeUnit.DAY)
        var walked = 1
        while (!railPeakDay(d, bankHolidays) && walked < maxDaysToPeak) {
            d = d.plus(1, DateTimeUnit.DAY)
            walked++
        }
        return railUntil(now, LocalDateTime(d, RAIL_MORNING_PEAK_START))
    }
    if (!railPeakDay(date, bankHolidays)) return RailFareState(RailFareKind.OFF_PEAK_ALL_DAY, nextMorningPeak())
    return when {
        time < RAIL_MORNING_PEAK_START -> RailFareState(RailFareKind.OFF_PEAK, railUntil(now, LocalDateTime(date, RAIL_MORNING_PEAK_START)))
        time < RAIL_MORNING_PEAK_END -> RailFareState(RailFareKind.PEAK, railUntil(now, LocalDateTime(date, RAIL_MORNING_PEAK_END)))
        time < RAIL_EVENING_PEAK_START -> RailFareState(RailFareKind.OFF_PEAK, railUntil(now, LocalDateTime(date, RAIL_EVENING_PEAK_START)))
        time < RAIL_EVENING_PEAK_END -> RailFareState(RailFareKind.LONDON_EVENING_PEAK, railUntil(now, LocalDateTime(date, RAIL_EVENING_PEAK_END)))
        else -> RailFareState(RailFareKind.OFF_PEAK, nextMorningPeak())
    }
}

private fun railPeakDay(date: LocalDate, bankHolidays: Set<LocalDate>): Boolean =
    date.dayOfWeek != DayOfWeek.SATURDAY && date.dayOfWeek != DayOfWeek.SUNDAY && date !in bankHolidays

private fun railUntil(now: LocalDateTime, change: LocalDateTime): String {
    val hhmm = formatHhMm(change.time)
    return when (now.date.daysUntil(change.date)) {
        0 -> hhmm
        1 -> "tomorrow $hhmm"
        else -> "${shortDayName(change.dayOfWeek)} $hhmm"
    }
}

/** The card's words for [s], every one served (`explore.fares.rail.*`). */
internal fun railFareCardTitle(s: RailFareState, strings: Map<String, String>): String = when (s.kind) {
    RailFareKind.PEAK -> strings["explore.fares.rail.peak.title"] ?: "Peak"
    RailFareKind.LONDON_EVENING_PEAK -> strings["explore.fares.rail.evening.title"] ?: "Evening Peak"
    RailFareKind.OFF_PEAK, RailFareKind.OFF_PEAK_ALL_DAY -> strings["explore.fares.rail.offpeak.title"] ?: "Off-Peak"
}

internal fun railFareCardSubtitle(s: RailFareState, strings: Map<String, String>): String = when {
    s.kind == RailFareKind.LONDON_EVENING_PEAK -> strings["explore.fares.rail.evening.subtitle"] ?: "Leaving London"
    s.untilLabel == null -> strings["explore.fares.rail.allday.subtitle"] ?: "All day today"
    else -> (strings["explore.fares.sheet.until"] ?: "Until {t}").replace("{t}", s.untilLabel)
}

/** The sheet's headline for [s]. */
internal fun railFareHeadline(s: RailFareState, strings: Map<String, String>): String = when (s.kind) {
    RailFareKind.PEAK -> strings["explore.fares.rail.sheet.title.peak"] ?: "Peak on most routes"
    RailFareKind.LONDON_EVENING_PEAK -> strings["explore.fares.rail.sheet.title.evening"] ?: "Peak if you're leaving London"
    RailFareKind.OFF_PEAK -> strings["explore.fares.rail.sheet.title.offpeak"] ?: "Off-peak on most routes"
    RailFareKind.OFF_PEAK_ALL_DAY -> strings["explore.fares.rail.sheet.title.allday"] ?: "Off-peak all day"
}
