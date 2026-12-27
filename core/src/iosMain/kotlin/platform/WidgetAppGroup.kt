package com.stationly.core.platform

import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.user.BoardConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * The wire format between KMP and the WidgetKit extension for MULTI-STATION
 * widgets.
 *
 * ## Why there is a wire format at all
 * The extension is a separate process. It cannot call Kotlin and it cannot open
 * the app's SQLite file, so everything it renders has to be pushed into the App
 * Group's NSUserDefaults ahead of time. Until multi-station widgets landed that
 * was a handful of flat keys describing ONE board; a widget configured with a
 * station needs a directory of stations and a payload per station, which is more
 * structure than flat keys can carry.
 *
 * ## The rule for changing anything here
 * Every field is mirrored by hand in Swift (`AppGroupStorage.swift`). Nothing
 * checks the two agree — a renamed field decodes as absent, which the extension
 * renders as an empty board rather than failing, i.e. the silent failure mode.
 * Add fields, never rename them, and change both sides in one commit.
 */
@Serializable
data class WidgetStationRef(
    /** Grouping id (the hub) — one card on the home screen, one widget here. */
    val id: String,
    val name: String,
    /** "tube", "bus", "dlr" — the picker turns this into a roundel. */
    val mode: String,
    /** DISPLAY names ("Hammersmith & City"), for the picker's subtitle. */
    val lines: List<String> = emptyList(),
    /**
     * Canonical line IDs ("hammersmith-city"), for anything that has to MATCH
     * rather than render.
     *
     * Added because [lines] holds display names and the two are not
     * interchangeable: the backend scopes disruption pushes by line id, so a
     * device registering "Hammersmith & City" would never match a
     * `hammersmith-city` incident and would silently receive nothing. Tube
     * lines whose display name is just the id capitalised hid this — it only
     * breaks on the ones with punctuation, which are exactly the ones people
     * notice.
     *
     * Defaulted so a board written by an older build still decodes.
     */
    val lineIds: List<String> = emptyList(),
)

/** One tracked (line, direction) at a station, as the extension needs it. */
@Serializable
data class WidgetFeed(
    /** The naptan these departures are FETCHED from — the pole, not the hub. */
    val station: String,
    val line: String,
    val direction: String,
    /**
     * [line] in short display form ("Cir.", "H&C"), resolved by KMP.
     *
     * The extension's OWN refresh rebuilds rows from the REST payload, and it
     * walks these feeds to decide which lines to keep — so this is where it
     * learns what to label them. Without it, line prefixes written by a push
     * would vanish the moment the user tapped refresh, which is precisely the
     * "board that changes shape depending on who last wrote it" that kept
     * prefixes off the widget until now.
     *
     * Same rule as [PredictionDisplay.lineShort]: resolved here so there is one
     * naming map in the project rather than one per process.
     */
    val lineShort: String = "",
    /**
     * The board's resolved allow-list, so the extension's OWN refresh applies
     * the same filter the app does.
     *
     * Without it the widget rebuilt its rows straight from the REST payload and
     * showed every departure in the direction — a board narrowed to "through
     * Bank" in the app sat beside an unfiltered widget of the same board on the
     * same home screen.
     *
     * Carried rather than re-derived because resolving a filter needs route
     * data, which the extension has no way to fetch and no business knowing.
     * Empty means no filter, exactly as it does everywhere else.
     *
     * Defaulted so a board written by an older build still decodes.
     */
    val destinationIds: List<String> = emptyList(),
    /**
     * Branch tokens a departure's own `viaKey` must be one of, alongside
     * [destinationIds]. Empty means "do not narrow by branch".
     *
     * See `stationly-backend/docs/BRANCH_VIA_KEYS.md`.
     */
    val viaKeys: List<String> = emptyList(),
    /**
     * A National Rail board set to "Terminating at" (`FilterMode.DESTINATIONS`):
     * only a train that ENDS at one of [destinationIds], never one that only
     * calls there, as `RailFilter.matches` reads it. False ("calling at"), and
     * from older builds. Without it the extension's own refresh put trains
     * calling at the chosen station back on a "Terminating at" board (code
     * review, 2026-12-25). Mirrors `BoardFeed.railEndsOnly` in the extension.
     */
    val railEndsOnly: Boolean = false,
)

/**
 * One block of the board — a platform on rail, a pole on bus — exactly as
 * [MultiLineBoardProcessor.Group] built it.
 *
 * ## Why the grouping is carried rather than re-derived
 * The extension used to group the flat [WidgetBoard.predictions] list by
 * `platform` itself, and that is wrong for buses in a way no amount of care in
 * Swift can fix: TfL letters stops only at multi-stop interchanges, so at an
 * ordinary hub every pole reports `platform = ""` and they all collapse into ONE
 * block with both directions interleaved. Smithwood Close tracked both ways is
 * two naptans, 7 predictions, every one with a blank platform.
 *
 * The pole identity only exists BEFORE the merge, so only KMP can group on it —
 * which is [MultiLineBoardProcessor.groupKeyFor]'s whole subject. Sending the
 * blocks means the widget renders the same board the home screen does, from the
 * same code, including the ordering rules (unassigned last, the pin, the sort)
 * that the extension has no way to know about.
 */
@Serializable
data class WidgetGroup(
    /**
     * Stable identity: the platform string on rail, the pole naptan on bus.
     *
     * This is what the extension's OWN refresh re-associates its freshly-fetched
     * rows against — it cannot call [MultiLineBoardProcessor], so matching on
     * this key is how a refreshed board keeps the blocks (and the [header]s) KMP
     * decided on. See `WidgetRefreshService.regroup`.
     */
    val key: String,
    /** "Northern Platform 1 Westbound", "Bus 39, 34 Stop N" — KMP's own text. */
    val header: String,
    /**
     * [header] and its shorter forms, widest first — the extension measures and
     * takes the first that fits.
     *
     * A pager header is the tightest text on the widget: two arrow slots and a
     * "3/6" page marker are taken out of its width before the title gets any.
     * Without the ladder the only fallbacks are scaling the type down (which
     * makes the board's loudest row its smallest) or ellipsising, which eats the
     * platform number off the right-hand end — the one thing the header exists
     * to say. Sent rather than derived for the same reason as [header]: the
     * rules are `MultiLineBoardProcessor.headerVariants` and there is one copy.
     */
    val headerVariants: List<String> = emptyList(),
    /** The backend's platform label verbatim: "Platform 8", "Stop C", "". */
    val label: String,
    /** Whether rows in this block should carry their line prefix. */
    val mixesLines: Boolean = false,
    /**
     * Whether this block is a bus pole, which decides the SHAPE of that prefix —
     * a bare "39" rather than rail's bracketed "(Cir.)". See
     * [MultiLineBoardProcessor.Group.isBus].
     *
     * Sent rather than re-derived from the board's `mode` so the extension keeps
     * no line vocabulary of its own; defaulted false so a board written by an
     * older build decodes unchanged.
     */
    val isBus: Boolean = false,
    val predictions: List<PredictionDisplay> = emptyList(),
    /**
     * National Rail: [predictions] are every train this page has
     * (`RailPages.WidgetPage.complete`), so the extension may say "No more
     * trains tonight" under the last. False everywhere else, and from older
     * builds: then it never does.
     */
    val railComplete: Boolean = false,
)

/**
 * A paused National Rail board's words: see [WidgetBoard.railPaused]. [byApp]:
 * written by the app because its rail flag is off for this phone or account,
 * which the extension's own refresh must never lift, though the backend may
 * still answer (code review, 2026-12-25). The extension's own pause, from a
 * `rail_off` answer, has none, and clears when a fetch works.
 */
@Serializable
data class WidgetRailPaused(val title: String, val detail: String, val footer: String, val byApp: Boolean = false)

/**
 * One station's whole board: every line and direction the user tracks there,
 * merged into one platform-grouped list of departures.
 *
 * [feeds] is what makes the extension's own refresh button work for a station
 * rather than for a single line. The predictions endpoint answers per naptan
 * with every line on it, so the extension needs to know which (line, direction)
 * pairs to keep — without that it would either show the user lines they never
 * asked for or, worse, quietly drop half the board it is meant to be refreshing.
 */
@Serializable
data class WidgetBoard(
    /** Grouping id — matches [WidgetStationRef.id] and the configuration. */
    val id: String,
    /** Naptan for the extension's REST refresh. See [WidgetFeed.station]. */
    val stationId: String,
    val stationName: String,
    /**
     * National Rail: [stationName] and its shorter forms, longest first
     * ([com.stationly.core.util.RailOneLine.placeVariants]: "London St Pancras
     * International", "St Pancras International", "St Pancras Intl"), so the
     * header can say the longest that fits rather than cut the name off, as
     * the Android widget does. Empty for TfL, whose header truncates.
     */
    val stationNameVariants: List<String> = emptyList(),
    /**
     * National Rail "Trains to show": the station's picked company codes, empty
     * for every company (and for TfL). The extension's own refresh keeps a fresh
     * train of any other company off the board (`WidgetRefreshService.regroupRail`).
     */
    val railPicked: List<String> = emptyList(),
    /**
     * National Rail "Time to get here", in minutes; 0 for none (and for TfL).
     * The extension hides each train once it is too soon to catch, minute by
     * minute as the timeline moves on, as `RailBoard.reachable` does in the app.
     */
    val railWalkMin: Int = 0,
    /**
     * National Rail: epoch ms up to which the backend says the board is
     * complete (CONTRACT §4 `coversUntil`), or null where it gave none. What
     * lets the extension say "No more trains tonight" and "No trains in the
     * next 4 hours" as the Android widget does (`RailQuiet`). The extension's
     * own refresh rewrites it from each fetch.
     */
    val railCoversUntilMs: Long? = null,
    /**
     * CANONICAL line id ("hammersmith-city"), blank when the station tracks
     * several — see `IosWidgetManager.buildBoard`.
     *
     * An identity, never display text: the extension's legacy refresh path uses
     * it as the lookup key into the predictions payload. [lineDisplay] is the
     * one to render.
     */
    val lineName: String,
    /**
     * [lineName] as a person reads it ("Hammersmith & City").
     *
     * A second field rather than a nicer [lineName] because the two have
     * genuinely different jobs and one string cannot do both — the refresh needs
     * the canonical id to key on, and the fallback header needs a name. Swift
     * used to bridge the gap with `lineName.capitalized`, which is how an H&C
     * station rendered "Hammersmith-City".
     */
    val lineDisplay: String = "",
    val direction: String,
    val mode: String,
    val status: String? = null,
    /** Epoch SECONDS, matching the legacy `widget_last_updated` key. */
    val lastUpdated: Long = 0L,
    /**
     * National Rail switched off (`FeatureFlags.NATIONAL_RAIL`): the words the
     * extension shows in place of the trains, as the Android widget does. The
     * board is written with no trains and no strip beside it. Null on every
     * other board, and on a rail board while the switch is on. Mirrors
     * `WidgetRailPaused` in AppGroupStorage.swift; the extension's own refresh
     * sets it when the backend says `rail_off` and clears that when a fetch
     * works, but never clears this one ([WidgetRailPaused.byApp]).
     */
    val railPaused: WidgetRailPaused? = null,
    val feeds: List<WidgetFeed> = emptyList(),
    /**
     * How many departures the user asked to see under each header —
     * `BoardConfig.rowsPerPlatform`, already clamped.
     *
     * ## Why it is on the wire rather than applied before sending
     * [WidgetGroup.predictions] carries RESERVES, not display depth
     * (`MultiLineBoardProcessor.rowReserve`): the extension re-derives its
     * labels every minute from one timeline, so trimming to what fits would
     * leave it nothing to shift up as trains depart. The cap therefore has to be
     * applied on the far side, at render — which means the far side has to be
     * told what it is.
     *
     * The extension cannot read it for itself. `UserSettings` writes to
     * the app's own NSUserDefaults suite, not the App Group, so the widget has
     * never been able to see this setting — which is why it hardcoded three rows
     * and disagreed with the home board for anyone who moved the slider.
     *
     * A renderer still clamps this to what its family can physically draw: a
     * medium widget has room for three rows whatever the setting says.
     *
     * Defaulted so a board written by an older build decodes to the depth that
     * build was using — which is the same default the setting itself has, hence
     * the constant rather than a literal.
     */
    val rowCap: Int = BoardConfig.DEFAULT_ROWS_PER_PLATFORM,
    /**
     * The board as blocks — what the extension actually renders and pages
     * between. See [WidgetGroup].
     */
    val groups: List<WidgetGroup> = emptyList(),
    /**
     * A station closure, decided in shared code for the extension to draw
     * (I12-13). Null when none applies or the feature flag is off. See
     * [com.stationly.core.util.WidgetNotice].
     */
    val notice: com.stationly.core.util.WidgetNotice? = null,
    /**
     * [groups] flattened, in the same order — IN MEMORY ONLY.
     *
     * `@Transient` because it is derived: writing it as well as [groups] put
     * every departure on the wire TWICE, and the extension then parsed both
     * copies on every timeline build and every render — in a process iOS
     * cold-launches for a single tap. A board of five platforms went from ~6KB
     * to ~12KB for no reader.
     *
     * The property stays because `writeLegacy` needs a flat list for the
     * pre-multi-station keys, and it takes this object in memory rather than
     * reading the JSON back. So the flattening is still computed once and used
     * once; it just no longer travels.
     */
    @Transient
    val predictions: List<PredictionDisplay> = emptyList(),
)

// ─────────────────────────────────────────────────────────────────────────────
// The "nothing to show, and here is why" table
// ─────────────────────────────────────────────────────────────────────────────

/**
 * One resolved message: a bold title and zero or more detail lines.
 *
 * Mirrors `BoardFallbackCopy` in `core/util/BoardFallback.kt`, which is where
 * the wording comes from. This exists as a separate type only because that one
 * is not `@Serializable` and does not need to be — it is read in-process by the
 * Compose boards, where nothing crosses a process boundary.
 */
@Serializable
data class WidgetFallbackCopy(
    val title: String,
    val detail: List<String> = emptyList(),
)

/**
 * Every message an empty board can print, plus the thresholds that select
 * between them. Written by `IosWidgetManager.publishFallbackCopy`, read by
 * `BoardFallbackTable` in the widget target.
 *
 * ## Why the whole table travels rather than the answer
 * WidgetKit builds an hour of timeline entries in one pass, and which message
 * is correct MOVES inside that hour: a board becomes "Live updates paused" six
 * minutes after its payload, and "Service ended for tonight" at midnight. A
 * finished string chosen at write time would be frozen onto entries that appear
 * long after it stopped being true.
 *
 * So KMP supplies the words and the boundaries; the extension owns the clock and
 * picks the row. Same division as `WidgetGroup.headerVariants`, for the same
 * reason.
 *
 * ## Keys are enum NAMES
 * [BoardFallbackKind.name], so `OFFLINE`, `LATE_NIGHT` and so on. Deliberately
 * not ordinals: a kind inserted in the middle would silently re-map every
 * message on a device whose widget had not been rebuilt.
 */
@Serializable
data class WidgetFallbackTable(
    val copy: Map<String, WidgetFallbackCopy> = emptyMap(),
    /** Minutes of age past which a board is "Live updates paused". */
    val signalLostMin: Long = 6,
    /**
     * The closed-network windows, as MINUTES PAST LOCAL MIDNIGHT.
     *
     * Not "HH:mm" and not a `LocalTime`: Swift has no `LocalTime`, and a string
     * would have to be re-parsed on the far side with its own idea of what
     * malformed means. An integer is the one shape both halves already agree
     * about, and the parsing stays on the Kotlin side next to the SDUI keys it
     * comes from.
     */
    val lateNightStartMin: Int = 0,
    val lateNightEndMin: Int = 270,
    val earlyMorningEndMin: Int = 360,

    // ── Board policy ───────────────────────────────────────────────────────
    //
    // The same `BoardPolicy` the app renders with, carried here because the
    // extension is a separate process that never calls the network: everything
    // it knows, the app republished. Riding along in THIS table rather than in a
    // key of its own is deliberate — both halves are resolved from one
    // home-config map, published by one memoised function, and read once per
    // timeline build. A second key would mean a second write, a second decode,
    // and the standing possibility of the two disagreeing about which fetch they
    // came from.
    //
    // Every field is defaulted on both sides, so an extension running against an
    // older published table simply keeps the compiled values rather than
    // decoding to nothing.

    /** Milliseconds past its arrival a train stays on the board. */
    val departedGraceMs: Long = 30_000L,
    /** Payload age past which departed rows are held rather than dropped. */
    val retentionMinAgeMs: Long = 60_000L,
    /** What a retained departed row reads. Sizes the ETA column — keep it short. */
    val departedLabel: String = "Gone",
    /** Chronometer amber → grey, in ms of payload age. */
    val freshMs: Long = 60_000L,
    /** Chronometer grey → red, in ms of payload age. */
    val staleMs: Long = 180_000L,
    /**
     * National Rail: payload age past which a widget row stops claiming a
     * status. The WIDGET's age ([com.stationly.core.config.BoardPolicy.railWidgetStatusMaxAgeMs]),
     * under the name the extension reads.
     */
    val railStatusMaxAgeMs: Long = 1_500_000L,
    /** National Rail: grace past its time a train keeps once the data is stale. */
    val railStaleDepartedGraceMs: Long = 120_000L,
    /** National Rail: how long after a sync the feed alone decides that a train has gone ([com.stationly.core.config.BoardPolicy.railFeedTrustMs]). */
    val railFeedTrustMs: Long = 150_000L,
    /** National Rail's own "ago" ladder ([com.stationly.core.config.BoardPolicy.railFreshMs], [com.stationly.core.config.BoardPolicy.railStaleMs]). */
    val railFreshMs: Long = 900_000L,
    val railStaleMs: Long = 2_400_000L,
    /** How long a widget that turns its own pages shows each one (served `board.widget.turnMs`). */
    val widgetTurnMs: Long = 8_000L,
    /**
     * A National Rail board's words for its silences, by served key
     * (`board.rail.wait` and the rest, [com.stationly.core.util.RailQuiet.KEYS]).
     * Empty from an app build before them: the extension then keeps its own
     * copies of the compiled words.
     */
    val railCopy: Map<String, String> = emptyMap(),

    /**
     * What a widget says when it has no board to draw for a CONFIGURATION
     * reason, keyed by [WidgetStateCopy] state name.
     *
     * Distinct from [copy] above, which covers a board that exists and is empty
     * ("Service ended for tonight"). These four cover a widget that has no board
     * at all: signed out, no stations, never configured, or configured for a
     * station the user has since removed.
     *
     * They travel in the same table for the same reason the tick policy does —
     * one publish, one decode, one read per timeline build — but they are a
     * separate map because they are a total switch over a DIFFERENT enum, and
     * merging the two would let a board state silently answer for a
     * configuration one.
     */
    val configCopy: Map<String, WidgetFallbackCopy> = emptyMap(),

    /**
     * Roundel tint per transport mode, as `#RRGGBB` — see
     * [com.stationly.core.config.LinePalette].
     *
     * The widget draws the same roundel as the board's station strip, so it has
     * to be the same table. `WidgetTheme.modeColor` was the fourth hand-kept copy
     * of these five values; it now reads this and decides nothing.
     */
    val modeColors: Map<String, String> = emptyMap(),
    /** Tint for a mode nobody has mapped. TfL corporate red. */
    val modeColorDefault: String = "#DC241F",
)

/**
 * The four states a widget can be in with no board to show, and what it says in
 * each.
 *
 * ## Why these were the last hardcoded strings on the widget
 * The board's own fallback copy has been server-driven since the table existed.
 * These four were not, and they are the ones a CONFUSED user reads: every other
 * message on the widget is seen by someone whose widget is working. These are
 * seen by someone whose widget is blank and who has to be told, in about six
 * words, which of four different things to do about it.
 *
 * ## The wording rules that produced the defaults
 * Kept here rather than in the renderer because they are the argument for the
 * strings, and whoever retunes them from the backend should be able to find it.
 *
 *  - **No apology and no alarm.** `NEEDS_STATION` in particular is a setup step,
 *    not an error, and it can appear on several widgets at once — adding the
 *    first station after a spell with none un-masks every stale configuration
 *    together, which is exactly when alarmed wording reads as a broken app.
 *  - **Name the whole gesture.** "Touch and hold, then tap Edit Widget", because
 *    touch-and-hold alone only opens the jiggle menu and someone who has never
 *    configured a widget has no reason to know there is a second step.
 *  - **The phone's words, not ours.** "Touch and hold" rather than "long press";
 *    "Edit Widget" exactly as the menu spells it.
 */
object WidgetStateCopy {
    /** State names, matching Swift's `WidgetData.EmptyReason` cases. */
    const val SIGNED_OUT = "SIGNED_OUT"
    const val NO_STATIONS = "NO_STATIONS"
    const val NEEDS_STATION = "NEEDS_STATION"
    const val REMOVED = "REMOVED"

    val STATES = listOf(SIGNED_OUT, NO_STATIONS, NEEDS_STATION, REMOVED)

    /**
     * Compiled defaults, and the SDUI key each one is overridden by.
     *
     * `REMOVED`'s title is only reached when the removed station has no name to
     * show — normally its own name takes that slot, because that is what tells
     * the user which of several widgets needs attention without opening any of
     * them.
     */
    fun keyFor(state: String, part: String): String =
        "widget.state.${state.lowercase()}.$part"

    fun defaultTitle(state: String): String = when (state) {
        SIGNED_OUT -> "Signed out"
        NO_STATIONS -> "No stations yet"
        NEEDS_STATION -> "Choose a station"
        REMOVED -> "Station removed"
        else -> ""
    }

    fun defaultDetail(state: String): String = when (state) {
        SIGNED_OUT -> "Open Stationly to sign in"
        NO_STATIONS -> "Open Stationly to add one"
        NEEDS_STATION -> "Touch and hold, then tap Edit Widget"
        REMOVED -> "Not in your stations. Touch and hold, then tap Edit Widget"
        else -> ""
    }
}
