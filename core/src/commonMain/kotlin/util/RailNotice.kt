package com.stationly.core.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.daysUntil

/**
 * Which of a National Rail station's notices are about its trains: no service,
 * a strike, disruption, buses instead. The backend and the Syncer put those
 * first (`rankNotices`). An empty board says one of them where it would say
 * "The next one will show here" (UX review, 2026-12-25: on Christmas Day St
 * Pancras said that over "no service across the National Rail network").
 *
 * A board with no trains reads whatever it says as the reason, so a notice is
 * lifted into its rows only if (UX review rounds 2 and 3):
 * - it does not open on the building: "Lifts are out of order at this
 *   station. Customers needing step-free access may experience delays." is
 *   about the lifts;
 * - a sentence of it says trains are not running (no service, a strike,
 *   suspended, cancelled, a line closed, buses instead), not that they might:
 *   "Trains to Heathrow may be delayed" is no reason for "No more trains
 *   tonight";
 * - that sentence is about today. It names today ("today", "Friday 25
 *   December"), or a span that holds it ("from Saturday 26 December until
 *   Monday 28 December", "between Friday and Sunday"), or names no day while
 *   nothing else in the notice names another ("This takes place on Sunday 3
 *   January"). A day trains come back ("Services resume on Saturday 26
 *   December", "until Monday") is not another day, unless it has passed.
 * The strip still carries every notice whole.
 *
 * [isService] uses the same words as the backend's `SERVICE_NOTICE` and
 * `FACILITY_NOTICE`, and the same first-sentence rule as its `rankNotices`, in
 * lockstep; the lifting rule is the app's own.
 */
object RailNotice {
    private val SERVICE = Regex(
        "\\b(no (train )?services?|no trains|strikes?|industrial action|disrupt\\w*|cancel+ed|cancellations?|delay(s|ed)?|suspen\\w*|engineering works|replacement bus\\w*|buses replace|line (is )?(closed|blocked))\\b",
        RegexOption.IGNORE_CASE,
    )
    // Trains are not running: why a board can be empty. Narrower than SERVICE,
    // which also orders delays and disruption for the strip.
    private val STOPPED = Regex(
        "\\b(no (train )?services?|no trains|strikes?|industrial action|suspen\\w*|cancel+ed|cancellations?|engineering works|replacement bus\\w*|buses replace|(line|station)s? (is |are )?(closed|blocked)|(not|\\w+n't) (be )?(running|run|stopping|stop|calling|call))\\b",
        RegexOption.IGNORE_CASE,
    )
    // Only that it might happen.
    private val HEDGE = Regex("\\b(may|might|could|possibl[ey]|likely)\\b", RegexOption.IGNORE_CASE)
    private val FACILITY = Regex(
        "\\b(lifts?|escalators?|toilets?|ticket offices?|ticket machines?|car parks?|step[- ]free|waiting rooms?|wi-?fi|accessib\\w*)\\b",
        RegexOption.IGNORE_CASE,
    )
    private const val MONTHS = "january|february|march|april|may|june|july|august|september|october|november|december"
    private val WEEKDAY = Regex("\\b(monday|tuesday|wednesday|thursday|friday|saturday|sunday)s?\\b", RegexOption.IGNORE_CASE)
    // "3 January", "3rd January", "January 3": a day and its month, never a lone
    // "may" ("customers may experience delays").
    private val DAY_MONTH = Regex("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+($MONTHS)\\b", RegexOption.IGNORE_CASE)
    private val MONTH_DAY = Regex("\\b($MONTHS)\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b", RegexOption.IGNORE_CASE)
    private val TOMORROW = Regex("\\b(tomorrow|next week)\\b", RegexOption.IGNORE_CASE)
    private val WEEKEND = Regex("\\bweekends?\\b", RegexOption.IGNORE_CASE)
    // "from Saturday until Monday", "between Friday and Sunday".
    private val WEEKDAY_SPAN = Regex(
        "\\b(?:from|between)\\s+(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b.*?\\b(?:until|till|to|through|and)\\s+(monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b",
        RegexOption.IGNORE_CASE,
    )
    private val WEEK = listOf("monday", "tuesday", "wednesday", "thursday", "friday", "saturday", "sunday")
    private val TODAY_WORD = Regex("\\b(today|tonight|this (morning|afternoon|evening))\\b", RegexOption.IGNORE_CASE)
    // Words just before a day that make it the day trains come back.
    private val END_WORDS = setOf(
        "until", "till", "resume", "resumes", "resuming", "reopen", "reopens", "reopening",
        "restart", "restarts", "return", "returns",
    )

    /** About the trains, and not about the building first (the strip's order). */
    fun isService(text: String): Boolean =
        SERVICE.containsMatchIn(text) && !FACILITY.containsMatchIn(sentences(text).firstOrNull() ?: text)

    /**
     * Whether the sentence of [text] a board would say ([news]) is about
     * [today]: it names today, or names no day while no other sentence names
     * another. A notice naming no day at all is today's.
     */
    fun isToday(text: String, today: LocalDate): Boolean {
        val all = sentences(text)
        val shown = news(text) ?: return true
        return when (day(shown, today)) {
            Day.TODAY -> true
            Day.OTHER -> false
            Day.NONE -> all.none { it != shown && day(it, today) == Day.OTHER }
        }
    }

    /**
     * The first of [messages] that can stand under an empty board's title, or
     * null. With [today] (London), one about another day is passed over.
     */
    fun service(messages: List<String>, today: LocalDate? = null): String? =
        messages.firstOrNull { liftable(it, today) }

    private fun liftable(notice: String, today: LocalDate?): Boolean {
        val all = sentences(notice)
        if (all.isEmpty() || FACILITY.containsMatchIn(all.first())) return false
        if (all.none(::saysStopped)) return false
        return today == null || isToday(notice, today)
    }

    /**
     * The sentence of [notice] to put on the board: its first saying trains
     * are not running, else its first about the trains, else its first
     * ("Please allow extra time. There is no service between Oxford and
     * Banbury." says the second).
     */
    fun news(notice: String): String? {
        val all = sentences(notice)
        return all.firstOrNull(::saysStopped)
            ?: all.firstOrNull { SERVICE.containsMatchIn(it) && !FACILITY.containsMatchIn(it) }
            ?: all.firstOrNull()
    }

    /** Where one sentence ends: after a word's last letters, not "St." or "approx.". Built once. */
    private val SENTENCE_END = Regex("(?<=[a-z0-9][a-z0-9][.!]) +")

    /** [text] a sentence at a time, for the rows of a board: "…today. Please check…" is two. */
    fun sentences(text: String): List<String> =
        text.split(SENTENCE_END)
            .map { it.trim().trimEnd('.', ' ') }
            .filter { it.isNotEmpty() }

    private fun saysStopped(sentence: String): Boolean {
        if (!STOPPED.containsMatchIn(sentence) || FACILITY.containsMatchIn(sentence)) return false
        // "3 May" is a date, not a maybe.
        val undated = MONTH_DAY.replace(DAY_MONTH.replace(sentence, " "), " ")
        return !HEDGE.containsMatchIn(undated)
    }

    private enum class Day { NONE, TODAY, OTHER }

    /**
     * Which day [s] is about. A span that holds today, or a weekday or date
     * that is today, wins; then one that is not. The word "today" counts only
     * when no day is named, so a stale "today, Friday 25 December" read on the
     * 26th is another day.
     */
    private fun day(s: String, today: LocalDate): Day {
        val weekday = today.dayOfWeek.name.lowercase()
        // "28 December 2 replacement buses" also reads as "December 2": a
        // month-first date that overlaps a day-first one is not a date of its
        // own (PR #126 re-review: the overlap made `spans` cut backwards).
        val dayFirst = DAY_MONTH.findAll(s).toList()
        val monthFirst = MONTH_DAY.findAll(s).filter { m ->
            dayFirst.none { it.range.first <= m.range.last && m.range.first <= it.range.last }
        }
        val dates =
            dayFirst.map { it to dateNear(it.groupValues[1], it.groupValues[2], today) } +
                monthFirst.map { it to dateNear(it.groupValues[2], it.groupValues[1], today) }
        val known = dates.mapNotNull { it.second }
        if (spans(s, dates).any { today in it }) return Day.TODAY
        // Weekdays alone only where no date pins the week: "from Saturday 26
        // December until Monday 28 December" is not today a week later.
        if (known.isEmpty()) WEEKDAY_SPAN.find(s)?.let { span ->
            val from = WEEK.indexOf(span.groupValues[1].lowercase())
            val until = WEEK.indexOf(span.groupValues[2].lowercase())
            val now = WEEK.indexOf(weekday)
            if ((now - from + 7) % 7 <= (until - from + 7) % 7) return Day.TODAY
        }
        var named = false
        var other = false
        for (m in WEEKDAY.findAll(s)) {
            if (endsAt(s, m)) continue // "until Monday": no date to compare
            if (m.groupValues[1].lowercase() == weekday) named = true else other = true
        }
        for ((m, date) in dates) {
            if (endsAt(s, m)) {
                if (date != null && date < today) other = true // came back already
                continue
            }
            if (date == today) named = true else other = true
        }
        for (m in TOMORROW.findAll(s)) if (!endsAt(s, m)) other = true
        for (m in WEEKEND.findAll(s)) {
            if (endsAt(s, m)) continue
            if (weekday == "saturday" || weekday == "sunday") named = true else other = true
        }
        return when {
            named -> Day.TODAY
            other -> Day.OTHER
            TODAY_WORD.containsMatchIn(s) -> Day.TODAY
            else -> Day.NONE
        }
    }

    /**
     * The spans of days [s] names ("from 20 December until 4 January",
     * "between Saturday 26 December and Monday 28 December", "26 to 28
     * December"), as opposed to days apart: "on Saturday 26 December and Monday
     * 28 December" names two days and not the Sunday between, and "on Friday 25
     * December; services resume on Sunday 27 December" names a closed day and
     * the day back (PR #126 review). Each pair of neighbouring dates is read
     * from the words between them, so a third date elsewhere in the sentence
     * ("… until 28 December (next closure 4 January)") neither hides a span nor
     * stretches it (PR #126 re-review).
     */
    private fun spans(s: String, dates: List<Pair<MatchResult, LocalDate?>>): List<ClosedRange<LocalDate>> {
        val placed = dates.mapNotNull { (m, d) -> d?.let { m to it } }.sortedBy { it.first.range.first }
        return placed.zipWithNext().mapNotNull { (a, b) ->
            // Dates that touch have no words between them to read.
            if (b.first.range.first <= a.first.range.last) return@mapNotNull null
            val gap = s.substring(a.first.range.last + 1, b.first.range.first)
            val joiner = WEEKDAY.replace(gap, " ").replace(Regex("[,\\s]+"), " ").trim().lowercase()
            val span = joiner in SPAN_WORDS ||
                (joiner == "and" && SPAN_OPEN.containsMatchIn(s.substring(0, a.first.range.first)))
            if (span && a.second <= b.second) a.second..b.second else null
        }
    }

    private val SPAN_WORDS = setOf("until", "till", "to", "through", "thru", "-", "–", "up to and including")
    // "between [Saturday] 26 December and …": the "and" of a span, not a list.
    private val SPAN_OPEN = Regex("\\bbetween\\s+(?:(?:monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\s+)?$", RegexOption.IGNORE_CASE)

    /** Whether [m] is the day trains come back: "resume on Saturday", "until 4 January". */
    private fun endsAt(s: String, m: MatchResult): Boolean =
        s.substring(0, m.range.first).lowercase().split(Regex("[^a-z']+"))
            .filter { it.isNotEmpty() }.takeLast(4).any { it in END_WORDS }

    /** "3 January" as the nearest such date to [today] (a notice has no year). */
    private fun dateNear(day: String, month: String, today: LocalDate): LocalDate? {
        val d = day.toIntOrNull() ?: return null
        val m = runCatching { Month.valueOf(month.uppercase()) }.getOrNull() ?: return null
        fun at(year: Int) = runCatching { LocalDate(year, m, d) }.getOrNull()
        val near = at(today.year) ?: return null
        val gap = today.daysUntil(near)
        return when {
            gap < -183 -> at(today.year + 1)
            gap > 183 -> at(today.year - 1)
            else -> near
        }
    }
}
