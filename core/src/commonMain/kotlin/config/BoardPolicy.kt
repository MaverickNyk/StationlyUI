package com.stationly.core.config

import com.stationly.core.model.user.BoardText
import com.stationly.core.model.user.BoardConfig

/**
 * Everything about the departure board that is a JUDGEMENT rather than
 * arithmetic, resolved into one value the whole app reads.
 *
 * ## What belongs here, and what does not
 * Three tests, all of which have to hold:
 *
 *  1. **It is a judgement, not arithmetic.** "How long a departed train stays
 *     up" is a judgement. "Sixty seconds is a minute" is not — that one lives in
 *     `BoardTicker.minutesAt` and must stay there, because changing it does not
 *     tune the board, it makes the label lie: "Due" would start meaning "under
 *     ninety seconds" while "1 min" still meant a minute.
 *  2. **A wrong value degrades, it does not break.** A bad grace period shows a
 *     train slightly too long. A bad fetch timeout kills the board, which is why
 *     the timeouts are not here.
 *  3. **A safe default ships in the binary.** Every field below has one, and the
 *     app renders correctly having never reached the network. That is not a
 *     nicety: a cold install paints before any fetch returns, and an offline
 *     launch never gets one.
 *
 * ## Where the values come from
 * The SDUI home-config map (`GET /sdui/app/home-config`), through
 * [RemoteConfig], which clamps every one of them. Resolved once by
 * [BoardPolicyStore] rather than per read.
 *
 * ## The widget gets a copy, not a fetch
 * The extension is a separate process that never calls the network, so
 * `IosWidgetManager.publishFallbackCopy` republishes these fields into the App
 * Group alongside the fallback copy table, and `WidgetData.ticked(at:)` reads
 * them there. A field added here without a matching field on the Swift side is
 * a field the widget will keep the old value of, and the two surfaces will
 * disagree about the same board — which is the exact bug `BoardTicker` was
 * written to close.
 */
data class BoardPolicy(
    /**
     * How long after its arrival time a train stays on the board.
     *
     * 30s by default — the dwell of a tube train at a London platform, i.e. what
     * the physical indicator does: the "Due" line stays up while the train sits
     * with its doors open. Remote because dwell is not one number across modes;
     * a bus pulls away immediately and a terminating service sits far longer.
     */
    val departedGraceMs: Long = 30_000L,

    /**
     * How old the payload must be before a departed row is worth holding as
     * "Gone".
     *
     * Coupled to [freshMs] on purpose — see [BoardPolicyStore.resolve], which
     * refuses to let the two drift apart silently.
     */
    val retentionMinAgeMs: Long = 60_000L,

    /**
     * The label a retained departed train carries.
     *
     * Length-capped, and that is not cosmetic: the ETA column is the widest-label
     * column on the board and it decides where the destination truncates. Four
     * characters keeps long station names intact where eight would clip them,
     * which is the whole reason this reads "Gone" and not "Departed".
     */
    val departedLabel: String = "Gone",

    /**
     * How many rows per platform are written to SQL at ingest.
     *
     * The reserve the tick layer shifts up from as trains depart, NOT what the
     * board draws. Floored at [BoardConfig.MAX_ROWS_PER_PLATFORM] because a
     * reserve shallower than the deepest board a user can ask for would render
     * that board short no matter what they set.
     */
    val rowReserve: Int = 10,

    /** Footer chronometer: amber → grey. */
    val freshMs: Long = 60_000L,

    /** Footer chronometer: grey → red. */
    val staleMs: Long = 180_000L,

    /**
     * TfL severity strings, worst first, for the single status strip on a
     * multi-line board.
     *
     * Remote because it changes when TfL changes it, which should not need an
     * App Store release. Fails open by construction: an unrecognised severity
     * already sorts above "Good Service", so a truncated list degrades to "shown
     * but ranked low", never to "hidden".
     */
    val severityOrder: List<String> = DEFAULT_SEVERITY_ORDER,

    /**
     * The severities that make a line's indicator RED rather than amber.
     *
     * Red means "you cannot travel on this line right now" — a closure or a
     * suspension. Delays and reduced service stay amber: a train is still
     * coming, and someone who sees red should change their plan rather than
     * expect to wait. That distinction is the whole reason the dot exists.
     *
     * A SUBSET of [severityOrder], and it used to be a separate hand-kept list in
     * `LineStatusRanker` — a third enumeration of one vocabulary, alongside the
     * order here and the display names in `LineStatusSheet`. All three now come
     * off one table in the backend's `lineSeverityService.ts`, so TfL changing
     * its wording cannot leave them disagreeing.
     *
     * Compared case-insensitively: the board holds a formatted
     * "Severity : Reason" string, not a numeric code, and TfL's own casing is
     * not something to depend on.
     */
    val redSeverities: Set<String> = DEFAULT_RED_SEVERITIES,
    /** Displayed countdown minutes <= this triggers the hero urgent state (amber border / dream pulse). */
    val heroUrgencyMin: Int = 1,
    /** Line picker's dropdown option cache TTL. */
    val dropdownCacheTtlMs: Long = 24L * 60 * 60 * 1000L,
    /** How long a board's route text is trusted before re-resolving. */
    val routeTextMaxAgeMs: Long = 14L * 24 * 60 * 60 * 1000L,
    /**
     * Route text (and cached picker lists) resolved before this instant is out
     * of date, whatever its age: the backend changed what a direction is called
     * (a corrected or newly learned platform sign, 2026-12-04). 0 = never.
     */
    val routeTextValidAfterMs: Long = 0L,
    /** Minimum interval between non-forced supporter status fetches. */
    val supportFetchIntervalMs: Long = 60_000L,
    /** Maximum forward walk days for the next peak fare window search. */
    val explorePeakHorizonDays: Int = 14,
    /** Interval between periodic weather station refreshes. */
    val weatherRefreshIntervalMs: Long = 30L * 60 * 1000L,
    /** Max station boards allowed per user. Clamped 1..12. */
    val maxBoards: Int = 4,
    /** Title shown on modal alert/sheet when station quota is reached. */
    val boardsLimitTitle: String = "Station limit reached",
    /** Message shown on modal alert/sheet when station quota is reached. */
    val boardsLimitMessage: String = "You can keep up to 4 stations. Delete one to add another.",
    /** CTA button text on station limit modal. */
    val boardsLimitCta: String = "Got it",
    /**
     * Max distinct lines allowed per station board. Clamped 1..10.
     *
     * The ONLY per-station limit. There is deliberately no separate cap on
     * (line, direction) rows: a TfL line runs inbound and outbound and nothing
     * else, so four lines is at most eight rows on its own. A second ceiling
     * counted in rows could only ever fire before this one and would refuse a
     * user who had picked three lines and ticked both ways on each — a board
     * the line limit says is legal.
     */
    val maxLinesPerStation: Int = 4,
    /** Title on the line-limit modal. */
    val linesLimitTitle: String = "Line limit reached",
    /** Inline message when line limit is reached. */
    val linesLimitMessage: String = "You can pick up to 4 lines at a station. Untick one to choose another.",
    /**
     * National Rail: how old the data may be before a row stops claiming a
     * status. Past this, "On time" or "Exp 07:58" could be wrong in a way the
     * rider acts on, so the row shows only its scheduled time. "Cancelled"
     * survives it: hiding a cancellation sends someone to a train that is not
     * coming. See [com.stationly.core.util.RailBoard].
     */
    val railStatusMaxAgeMs: Long = 25L * 60 * 1000,
    /**
     * National Rail, on the home-screen widgets: the same claim, allowed for
     * longer. A widget's data is old between updates by design (the iPhone's
     * comes every 10 to 15 minutes, when iOS or a nudge allows), so at
     * [railStatusMaxAgeMs] the status column emptied for half of every gap,
     * on every company page at once (owner, 2026-12-24: "it sometimes loses
     * the On time column"). The footer's "ago" says how old the data is; past
     * this, a widget that is really stuck still stops claiming. The home board
     * and the screensaver, updated live, keep [railStatusMaxAgeMs].
     */
    val railWidgetStatusMaxAgeMs: Long = 25L * 60 * 1000,
    /**
     * National Rail's own "X ago" ladder (amber, then grey at this, then red at
     * [railStaleMs]). The Syncer checks a rail board every 2 minutes, backing
     * off to 10 while nothing changes, and sends an unchanged board to phones
     * only every 15 (owner, 2026-12-26: "trains are not like TfL"), so TfL's
     * 1 and 3 minutes would show a healthy rail board grey, then red. Also why
     * the two status limits above went from 5 and 15 minutes to 25: the most a
     * phone waits between updates is about 15 minutes plus one check. Red at
     * 40, past a board with no trains, which is checked only every 30.
     */
    val railFreshMs: Long = 15L * 60 * 1000,
    val railStaleMs: Long = 40L * 60 * 1000,
    /**
     * National Rail: how long past its time a train may stay when the data is
     * NOT fresh. With fresh data the feed decides (Darwin drops a train once it
     * has gone, and a late one is still at the platform after its time); with
     * stale data the clock is the only witness left.
     */
    val railStaleDepartedGraceMs: Long = 2L * 60 * 1000,
    /**
     * National Rail: how long after the last answer the FEED still decides
     * which trains have gone; from here the clock decides (a train past its
     * time, plus [railStaleDepartedGraceMs], is gone). Since 2026-12-26 an
     * unchanged board reaches phones only every 15 minutes, so on a quiet board
     * the clock usually decides, which is what it is for. It used to wait for [railStatusMaxAgeMs]: on a
     * network that blocks push, the widget showed the 07:18 as "On time" at
     * 07:25 (Pixel 11 Pro, 2026-12-21).
     */
    val railFeedTrustMs: Long = 150L * 1000,
    /** TfL train boards in dot matrix: number each platform's trains 1, 2, 3, as its sign does. */
    val rowNumbers: Boolean = true,

    /** How long a widget that turns its own pages shows each one. */
    val widgetTurnMs: Long = 8L * 1000,
    /** What the home boards are set in until the user chooses. */
    val text: BoardText = BoardText.CLASSIC,
    /** National Rail: most rows a rail board keeps (one list, not per platform). */
    val railRowCap: Int = 40,
) {
    /** The rules a home-screen widget ticks a rail board by: [railWidgetStatusMaxAgeMs] for a row's status. */
    fun forWidget(): BoardPolicy = copy(railStatusMaxAgeMs = railWidgetStatusMaxAgeMs)

    companion object {
        /**
         * Declared BEFORE [DEFAULT], and that order is load-bearing rather than
         * stylistic: `DEFAULT` calls the constructor, whose default argument for
         * `severityOrder` is this list. Companion properties initialise top to
         * bottom, so with the two the other way round `DEFAULT` is built while
         * this is still null and the whole object fails to initialise — which on
         * JVM surfaces as `ExceptionInInitializerError` out of every call site
         * that so much as reads a defaulted policy parameter.
         */
        val DEFAULT_SEVERITY_ORDER: List<String> = listOf(
            "Closed",
            "Suspended",
            "Part Suspended",
            "Planned Closure",
            "Part Closure",
            "Part Closed",
            "Severe Delays",
            "Service Closed",
            "Not Running",
            "Reduced Service",
            "Bus Service",
            "Diverted",
            "Minor Delays",
            "Change of frequency",
            "Special Service",
            "Exit Only",
            "No Step Free Access",
            "Issues Reported",
            "Information",
        )

        /**
         * Declared before [DEFAULT] for the same reason as the order list above.
         * Lower-cased at rest so [redSeverities] can be membership-tested without
         * re-normalising on every read.
         */
        val DEFAULT_RED_SEVERITIES: Set<String> = setOf(
            "closed", "suspended", "part suspended", "planned closure",
            "part closure", "part closed", "service closed", "not running",
        )

        /** The compiled-in answer. Used until, and whenever, config is unavailable. */
        val DEFAULT = BoardPolicy()

        // ── Keys ──
        //
        // Named to sit alongside the `board.fallback.*` family already served by
        // the same endpoint, so one backend file holds every board knob.
        const val KEY_GRACE      = "board.tick.departedGraceMs"
        const val KEY_RETENTION  = "board.tick.retentionMinAgeMs"
        const val KEY_LABEL      = "board.tick.departedLabel"
        const val KEY_RESERVE    = "board.tick.rowReserve"
        const val KEY_FRESH      = "board.stale.freshMs"
        const val KEY_STALE      = "board.stale.staleMs"
        const val KEY_SEVERITY   = "board.status.severityOrder"
        const val KEY_RED_SEVERITY = "board.status.redSeverities"
        const val KEY_HERO_URGENCY_MIN = "board.hero.urgency_min"
        const val KEY_DROPDOWN_CACHE_TTL = "selection.dropdown.cache_ttl_ms"
        const val KEY_ROUTE_TEXT_MAX_AGE = "station.route_text.max_age_ms"
        const val KEY_ROUTE_TEXT_VALID_AFTER = "station.route_text.valid_after_ms"
        const val KEY_SUPPORT_FETCH_INTERVAL = "support.fetch.min_interval_ms"
        const val KEY_EXPLORE_PEAK_HORIZON = "explore.fares.max_days_to_peak"
        const val KEY_WEATHER_REFRESH_INTERVAL = "weather.refresh_interval_ms"

        // ── Limits & Quotas Keys ──
        const val KEY_BOARDS_MAX = "limits.boards.max"
        const val KEY_BOARDS_REACHED_TITLE = "limits.boards.reached.title"
        const val KEY_BOARDS_REACHED_MESSAGE = "limits.boards.reached.message"
        const val KEY_BOARDS_REACHED_CTA = "limits.boards.reached.cta"
        const val KEY_LINES_PER_BOARD_MAX = "limits.lines_per_board.max"
        const val KEY_LINES_REACHED_TITLE = "limits.lines.reached.title"
        const val KEY_LINES_REACHED_MESSAGE = "limits.lines.reached.message"

        // ── National Rail ──
        const val KEY_RAIL_STATUS_MAX_AGE = "board.rail.statusMaxAgeMs"
        const val KEY_RAIL_WIDGET_STATUS_MAX_AGE = "board.rail.widgetStatusMaxAgeMs"
        const val KEY_RAIL_FRESH = "board.rail.freshMs"
        const val KEY_RAIL_STALE = "board.rail.staleMs"
        const val KEY_RAIL_STALE_GRACE = "board.rail.staleDepartedGraceMs"
        const val KEY_RAIL_FEED_TRUST = "board.rail.feedTrustMs"
        const val KEY_ROW_NUMBERS = "board.tfl.rowNumbers"
        const val KEY_WIDGET_TURN = "board.widget.turnMs"
        const val KEY_TEXT = "board.text"
        const val KEY_RAIL_ROW_CAP = "board.rail.rowCap"
        // `limits.rows_per_board.max` and `limits.rows.reached.message` are
        // still served, and are deliberately NOT read here — see
        // [maxLinesPerStation]. Left standing on the backend rather than
        // deleted, per the additive-only config rule.

        /** Longest label the ETA column can take without squeezing destinations. */
        const val MAX_LABEL_LEN = 6
    }
}
