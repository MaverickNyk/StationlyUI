package com.stationly.core.config

import com.stationly.core.model.user.BoardText
import com.stationly.core.model.user.BoardConfig

/**
 * The one resolved [BoardPolicy] the app reads, and the only place the SDUI map
 * is turned into one.
 *
 * ## Why a store and not a parameter everywhere
 * The policy is needed in two kinds of place and they cannot share a mechanism:
 *
 *  - **Render**, where a Compose surface already holds the config map and could
 *    pass it down.
 *  - **Ingest**, where [com.stationly.core.usecase.SyncPredictionsUseCase] runs
 *    on a stream frame in `core`, several times a minute, with no UI above it
 *    and no map in scope. It needs [BoardPolicy.rowReserve] to decide how deep
 *    to write SQL.
 *
 * Threading a map from the ViewModel into the stream path to serve one integer
 * would invert the dependency for no gain. So the resolved value is held here
 * and both sides read it.
 *
 * ## What is deliberately NOT here
 * The tick itself. [com.stationly.core.util.BoardTicker] stays pure and takes a
 * policy as a defaulted parameter — its whole test suite depends on being able
 * to hand it one. This store only decides what that default is at runtime.
 *
 * ## Staleness is fine
 * [current] is whatever the last [refresh] resolved, and a config change
 * therefore lands on the next fetch rather than instantly. That matches
 * `ThemeRepository`, which applies its palette on the next launch, and it is the
 * right posture: a board that re-derived its own rules mid-glance would be worse
 * than one a minute behind.
 */
object BoardPolicyStore {

    /**
     * The policy in force. [BoardPolicy.DEFAULT] until something resolves one,
     * which is the honest answer on a cold install and the safe one everywhere
     * else — never zeroes, never an empty list.
     */
    var current: BoardPolicy = BoardPolicy.DEFAULT
        private set

    /**
     * The station limit as the LAST adopted map stated it, or null where that map
     * did not mention it (so [current] holds the compiled default). For a caller
     * that must not act on an assumed limit: `BoardQuota.fitMerge`.
     */
    var servedMaxBoards: Int? = null
        private set

    /** Reset policy back to default for test isolation. */
    fun resetForTest() {
        current = BoardPolicy.DEFAULT
        servedMaxBoards = null
    }

    /** Adopt a freshly-fetched config map. Called after the home-config sync. */
    fun refresh(strings: Map<String, String>) {
        if (strings.isEmpty()) return
        current = resolve(strings)
        servedMaxBoards = if (BoardPolicy.KEY_BOARDS_MAX in strings) current.maxBoards else null
    }

    /**
     * The map, clamped into a policy.
     *
     * ## The freshness pair is validated, not just clamped
     * [BoardPolicy.retentionMinAgeMs] and [BoardPolicy.freshMs] are both 60s in
     * the defaults ON PURPOSE: the footer turning grey and the rows turning
     * "Gone" are the same statement about the same payload, and a board where
     * one happens without the other is a board disagreeing with itself. Once
     * they are two independently settable keys they will drift, so a payload
     * that sets one and not the other gets the other moved with it.
     *
     * Setting BOTH explicitly is honoured as written — that is someone who has
     * decided the two mean different things, and the config is allowed to say
     * so.
     */
    fun resolve(strings: Map<String, String>): BoardPolicy {
        val fresh = RemoteConfig.long(
            strings, BoardPolicy.KEY_FRESH,
            default = BoardPolicy.DEFAULT.freshMs, min = 15_000L, max = 600_000L,
        )

        // Retention follows freshness unless it is set in its own right — see
        // the note above. `fresh` is already clamped, and the retention clamp is
        // the wider of the two ranges, so the coupling can never produce a value
        // outside it.
        val railFresh = RemoteConfig.long(
            strings, BoardPolicy.KEY_RAIL_FRESH,
            default = BoardPolicy.DEFAULT.railFreshMs, min = 60_000L, max = 3_600_000L,
        )
        val retentionDefault =
            if (strings.containsKey(BoardPolicy.KEY_FRESH)) fresh
            else BoardPolicy.DEFAULT.retentionMinAgeMs

        return BoardPolicy(
            departedGraceMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_GRACE,
                default = BoardPolicy.DEFAULT.departedGraceMs, min = 0L, max = 120_000L,
            ),
            retentionMinAgeMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_RETENTION,
                default = retentionDefault, min = 15_000L, max = 600_000L,
            ),
            departedLabel = RemoteConfig.text(
                strings, BoardPolicy.KEY_LABEL,
                default = BoardPolicy.DEFAULT.departedLabel, maxLen = BoardPolicy.MAX_LABEL_LEN,
            ),
            rowReserve = RemoteConfig.int(
                strings, BoardPolicy.KEY_RESERVE,
                default = BoardPolicy.DEFAULT.rowReserve,
                // Never shallower than the deepest board a user can ask for, or
                // that board renders short however they set it.
                min = BoardConfig.MAX_ROWS_PER_PLATFORM,
                max = 20,
            ),
            freshMs = fresh,
            // Ordered after fresh so the ladder can never inverted-clamp: red
            // must not come before grey.
            staleMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_STALE,
                default = maxOf(BoardPolicy.DEFAULT.staleMs, fresh),
                min = fresh, max = 3_600_000L,
            ),
            severityOrder = RemoteConfig.list(
                strings, BoardPolicy.KEY_SEVERITY,
                default = BoardPolicy.DEFAULT_SEVERITY_ORDER,
            ),
            // Normalised on the way in, once, so every `toneOf` call is a plain
            // set membership test rather than a lowercase per read.
            redSeverities = RemoteConfig.list(
                strings, BoardPolicy.KEY_RED_SEVERITY,
                default = BoardPolicy.DEFAULT_RED_SEVERITIES.toList(),
            ).map { it.lowercase() }.toSet(),
            heroUrgencyMin = RemoteConfig.int(
                strings, BoardPolicy.KEY_HERO_URGENCY_MIN,
                default = BoardPolicy.DEFAULT.heroUrgencyMin, min = 0, max = 10,
            ),
            dropdownCacheTtlMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_DROPDOWN_CACHE_TTL,
                default = BoardPolicy.DEFAULT.dropdownCacheTtlMs, min = 3_600_000L, max = 604_800_000L,
            ),
            routeTextMaxAgeMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_ROUTE_TEXT_MAX_AGE,
                default = BoardPolicy.DEFAULT.routeTextMaxAgeMs, min = 86_400_000L, max = 7_776_000_000L,
            ),
            routeTextValidAfterMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_ROUTE_TEXT_VALID_AFTER,
                default = BoardPolicy.DEFAULT.routeTextValidAfterMs, min = 0L, max = Long.MAX_VALUE,
            ),
            supportFetchIntervalMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_SUPPORT_FETCH_INTERVAL,
                default = BoardPolicy.DEFAULT.supportFetchIntervalMs, min = 5_000L, max = 600_000L,
            ),
            explorePeakHorizonDays = RemoteConfig.int(
                strings, BoardPolicy.KEY_EXPLORE_PEAK_HORIZON,
                default = BoardPolicy.DEFAULT.explorePeakHorizonDays, min = 1, max = 60,
            ),
            weatherRefreshIntervalMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_WEATHER_REFRESH_INTERVAL,
                default = BoardPolicy.DEFAULT.weatherRefreshIntervalMs, min = 300_000L, max = 7_200_000L,
            ),
            maxBoards = RemoteConfig.int(
                strings, BoardPolicy.KEY_BOARDS_MAX,
                default = BoardPolicy.DEFAULT.maxBoards, min = 1, max = 12,
            ),
            boardsLimitTitle = RemoteConfig.text(
                strings, BoardPolicy.KEY_BOARDS_REACHED_TITLE,
                default = BoardPolicy.DEFAULT.boardsLimitTitle, maxLen = 60,
            ),
            boardsLimitMessage = RemoteConfig.text(
                strings, BoardPolicy.KEY_BOARDS_REACHED_MESSAGE,
                default = BoardPolicy.DEFAULT.boardsLimitMessage, maxLen = 300,
            ),
            boardsLimitCta = RemoteConfig.text(
                strings, BoardPolicy.KEY_BOARDS_REACHED_CTA,
                default = BoardPolicy.DEFAULT.boardsLimitCta, maxLen = 40,
            ),
            maxLinesPerStation = RemoteConfig.int(
                strings, BoardPolicy.KEY_LINES_PER_BOARD_MAX,
                default = BoardPolicy.DEFAULT.maxLinesPerStation, min = 1, max = 10,
            ),
            linesLimitTitle = RemoteConfig.text(
                strings, BoardPolicy.KEY_LINES_REACHED_TITLE,
                default = BoardPolicy.DEFAULT.linesLimitTitle, maxLen = 60,
            ),
            linesLimitMessage = RemoteConfig.text(
                strings, BoardPolicy.KEY_LINES_REACHED_MESSAGE,
                default = BoardPolicy.DEFAULT.linesLimitMessage, maxLen = 300,
            ),
            railStatusMaxAgeMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_RAIL_STATUS_MAX_AGE,
                default = BoardPolicy.DEFAULT.railStatusMaxAgeMs, min = 60_000L, max = 1_800_000L,
            ),
            railWidgetStatusMaxAgeMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_RAIL_WIDGET_STATUS_MAX_AGE,
                default = BoardPolicy.DEFAULT.railWidgetStatusMaxAgeMs, min = 60_000L, max = 1_800_000L,
            ),
            railFreshMs = railFresh,
            // After fresh, so red never comes before grey.
            railStaleMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_RAIL_STALE,
                default = maxOf(BoardPolicy.DEFAULT.railStaleMs, railFresh),
                min = railFresh, max = 3_600_000L,
            ),
            railStaleDepartedGraceMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_RAIL_STALE_GRACE,
                default = BoardPolicy.DEFAULT.railStaleDepartedGraceMs, min = 0L, max = 900_000L,
            ),
            railFeedTrustMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_RAIL_FEED_TRUST,
                default = BoardPolicy.DEFAULT.railFeedTrustMs, min = 30_000L, max = 900_000L,
            ),
            widgetTurnMs = RemoteConfig.long(
                strings, BoardPolicy.KEY_WIDGET_TURN,
                default = BoardPolicy.DEFAULT.widgetTurnMs, min = 4_000L, max = 60_000L,
            ),
            rowNumbers = RemoteConfig.flag(strings, BoardPolicy.KEY_ROW_NUMBERS, BoardPolicy.DEFAULT.rowNumbers),
            text = BoardText.of(strings[BoardPolicy.KEY_TEXT]) ?: BoardPolicy.DEFAULT.text,
            railRowCap = RemoteConfig.int(
                strings, BoardPolicy.KEY_RAIL_ROW_CAP,
                default = BoardPolicy.DEFAULT.railRowCap, min = 5, max = 40,
            ),
        )
    }
}
