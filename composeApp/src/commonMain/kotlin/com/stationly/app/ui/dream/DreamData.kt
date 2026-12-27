package com.stationly.app.ui.dream

import com.stationly.core.model.LineStatus
import com.stationly.core.model.BoardNotice
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.repository.RailStation
import com.stationly.core.repository.StationNoticeStore
import com.stationly.core.model.UserSelection
import com.stationly.core.model.user.BoardConfig
import com.stationly.core.repository.UserSettings
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.platform.Platform
import kotlinx.datetime.Clock

/**
 * Read-only snapshot of everything the dream needs to render at a single
 * instant. Recomputed cheaply on every refresh tick — all data lives in SQL,
 * no network. Port of Android `dream/DreamData.kt`.
 */
data class DreamSnapshot(
    val selection: UserSelection?,
    val predictions: List<PredictionDisplay>,
    val lineStatus: LineStatus?,
    /**
     * One feed per board at this station — the input `MultiLineBoardProcessor`
     * takes, exactly as the widget builds it.
     *
     * Raw and UNTICKED on purpose. The rows have to be rebuilt each minute
     * against the current clock or a screensaver left on overnight goes on
     * saying "2 min" until the next push, so [DreamBoard] ticks these and
     * groups them rather than being handed finished rows.
     */
    val feeds: List<MultiLineBoardProcessor.Feed> = emptyList(),
    /** Departures per platform block — the station's own setting, default 3. */
    val rowCap: Int = BoardConfig.DEFAULT_ROWS_PER_PLATFORM,
    /** Wall-clock millis at which the data was last synced — drives the "X ago" timer. */
    val lastUpdatedMs: Long = Clock.System.now().toEpochMilliseconds(),
    /** What TfL says about the station; the one that hides departures if any does. */
    val notice: BoardNotice? = null,
    /** Whether any board here is still open. */
    val someOpen: Boolean = true,
    /**
     * Set for a National Rail station, instead of [feeds]: it has no platform
     * blocks, countdowns or line status for the fields above to carry.
     */
    val rail: RailStation? = null,
) {
    val hasData: Boolean get() = selection != null

    /** Headline that goes in the status strip. */
    val statusLine: String get() {
        val sel = selection ?: return ""
        notice?.let { return "${sel.line.replaceFirstChar { c -> c.uppercase() }} · ${it.strip}" }
        val status = lineStatus?.statusSeverityDescription?.takeIf { it.isNotBlank() }
            ?: "Good Service"
        return "${sel.line.replaceFirstChar { it.uppercase() }} · $status"
    }

    val isDisrupted: Boolean get() {
        if (notice != null) return true
        val s = lineStatus?.statusSeverityDescription?.lowercase()?.trim()
        return s != null && !s.startsWith("good service")
    }
}

/**
 * Build a DreamSnapshot for the given station id (or pick the first selection
 * the user has if [preferredStationId] is null or no longer exists).
 *
 * Pure SQL read — call from a background dispatcher.
 */
/**
 * Every board at the station the dream is pointed at.
 *
 * ## A station is not a board
 * The dream used to resolve its setting with `firstOrNull { it.station == id }`
 * and render that ONE board. A station routinely carries several — four lines
 * at an interchange, both directions of each — so the screensaver named
 * "King's Cross St. Pancras Underground Station" and drew Piccadilly, Platform
 * 6, Eastbound. Three trains and then a screen of black, with nothing on it to
 * say the other three lines existed.
 *
 * Precisely the defect the widget had, fixed the same way and for the same
 * reason: `first` on a list that has more than one answer silently discards
 * the rest, and a departure board that shows less than the user asked for
 * looks exactly like a station that is quiet.
 *
 * ## The fallbacks are deliberate
 * A [preferredStationId] naming a station the user has since deleted, or none
 * at all (the "Auto" row), falls back to the first board's WHOLE station —
 * never to that one board. The screensaver runs unattended; a panel that is
 * empty all night is worse than one showing the top station.
 *
 * ## The hub (designer on), or the stop (the old screensaver)
 * With `dream.designer` on, a station is its hub (`groupingId`), as on the home
 * screen and the widget: both sides of a road's bus stop, every line and
 * direction the user follows there, are one board (owner, 2026-12-05). A
 * stop's own code, which every setup saved before this holds, finds its hub,
 * so an existing user's one-direction choice opens on the whole station.
 *
 * With it off ([byHub] false) this is exactly the old rule: the stop the
 * setting names, and only it. A hub id (written by the designer) still finds
 * its first stop rather than falling back to the top station.
 */
fun dreamBoardsFor(
    selections: List<UserSelection>,
    preferredStationId: String?,
    byHub: Boolean = true,
): List<UserSelection> {
    if (!byHub) {
        val anchor = selections.firstOrNull { it.station == preferredStationId }
            ?: selections.firstOrNull { it.groupingId == preferredStationId }
            ?: selections.firstOrNull()
            ?: return emptyList()
        return selections.filter { it.station == anchor.station }
    }
    val anchor = selections.firstOrNull { it.groupingId == preferredStationId }
        ?: selections.firstOrNull { it.station == preferredStationId }
        ?: selections.firstOrNull()
        ?: return emptyList()
    return selections.filter { it.groupingId == anchor.groupingId }
}

/** One station's snapshot; [byHub] as in [dreamBoardsFor] (designer on: true). */
fun loadDreamSnapshot(preferredStationId: String?, byHub: Boolean): DreamSnapshot =
    loadDreamSnapshot(preferredStationId, Platform.sqlStorage.getAllSelections(), byHub)

/**
 * Which station each board space shows (plan §6). [requested] is one entry per
 * board space, in layout order; [available] is the user's stations in home
 * order ([dreamStationOptions]).
 *
 * - A chosen station that still exists keeps its space; the first space to ask
 *   for a station gets it, so no station shows twice.
 * - Every other space (not chosen, or chosen and since deleted) takes the next
 *   station not already shown, in home order.
 * - When none is left the space gets null, and the screensaver draws a clock
 *   there rather than an empty panel.
 *
 * Pure: the whole rule is a unit test.
 */
fun resolveBoardStations(requested: List<String?>, available: List<String>): List<String?> {
    val used = mutableSetOf<String>()
    val pinned = requested.map { id -> id?.takeIf { it in available && used.add(it) } }
    val spare = available.filter { it !in used }.iterator()
    return pinned.map { it ?: if (spare.hasNext()) spare.next() else null }
}

/**
 * One snapshot per board space, for a layout with several stations. One read
 * of the user's boards for all of them; the per-board SQL reads are the same
 * ones a single station makes. Null where [resolveBoardStations] found no
 * station for the space.
 */
fun loadDreamSnapshots(requested: List<String?>): List<DreamSnapshot?> {
    val selections = Platform.sqlStorage.getAllSelections()
    val options = dreamStationOptions(selections)
    val available = options.map { it.stationId }
    return resolveBoardStations(canonicalStationIds(requested, options), available).map { id ->
        id?.let { loadDreamSnapshot(it, selections, byHub = true) }
    }
}

private fun loadDreamSnapshot(preferredStationId: String?, selections: List<UserSelection>, byHub: Boolean): DreamSnapshot {
    val boards = dreamBoardsFor(selections, preferredStationId, byHub)
    val selection = boards.firstOrNull()
        ?: return DreamSnapshot(null, emptyList(), null)

    RailStation.of(boards)?.let { rail ->
        return DreamSnapshot(
            selection, rail.predictions, lineStatus = null,
            // 0 when never synced: the board shows no "ago" at all rather than
            // "0:00 ago" for a station that has not heard yet (PR #126 review).
            lastUpdatedMs = rail.syncedAtMs ?: 0L,
            rail = rail,
        )
    }

    // One feed per board at this station, the way the widget and the home
    // screen build them. The dream used to read the FIRST board's predictions
    // and render those alone; see dreamBoardsFor.
    // What TfL says about the station itself; see BoardNotice. A board it closes
    // has no departures, and the board below says why.
    val now = Clock.System.now().toEpochMilliseconds()
    val stored = boards.associateWith { b ->
        runCatching { Platform.sqlStorage.getPredictions(b.station, b.line, b.direction) }.getOrNull().orEmpty()
    }
    val notices = boards.mapNotNull { b ->
        StationNoticeStore.forBoard(b, now, stored[b].orEmpty().map { it.platform })?.let { b to it }
    }.toMap()

    val feeds = boards.map { b ->
        MultiLineBoardProcessor.Feed(
            stationId = b.station,
            line = b.line,
            direction = b.direction,
            terminus = b.singleTerminus,
            nextStop = b.directionTowards,
            predictions = if (notices[b]?.hides == true) emptyList() else stored[b].orEmpty(),
        )
    }

    // The UNION, so a station with one quiet line and one busy one reads as
    // having data. The fallback copy ("no upcoming departures") is driven off
    // this, and judging it by one board put that message over a board that had
    // trains on three other platforms.
    val predictions = feeds.flatMap { it.predictions }
    // Of a board still open, if any is: a closed one's line is not the story.
    val spoken = boards.firstOrNull { notices[it]?.hides != true } ?: selection
    val lineStatus  = Platform.sqlStorage.getLineStatus(spoken.mode, spoken.line)

    // The station's own "Show up to N per platform", default 3 — the same
    // setting the home screen and the widget obey, read the same way.
    val rowCap = UserSettings.configOf(selection.groupingId).rowCap
    // "X ago" should reflect when the data was last synced from the backend
    // (FCM landed / REST returned), NOT when this snapshot was loaded from SQL.
    // The NEWEST across every board this snapshot covers. With the designer a
    // board is the whole hub (both poles of a bus stop, every line); reading
    // only the first selection's showed a stale "X ago", and could raise
    // signal-lost over a station that was half live (PR #111 review,
    // 2026-12-08). The home board does the same for a grouped card.
    val lastUpdatedMs = boards
        .mapNotNull { Platform.sqlStorage.getLastUpdatedTimestamp(it.station, it.line, it.direction) }
        .maxOrNull()
        ?: Platform.sqlStorage.getLastUpdatedTimestamp(selection.station, selection.line, selection.direction)
        ?: Clock.System.now().toEpochMilliseconds()
    return DreamSnapshot(
        selection, predictions, lineStatus, feeds, rowCap, lastUpdatedMs,
        notice = notices.values.sortedByDescending { it.hides }.firstOrNull(),
        someOpen = boards.any { notices[it]?.hides != true },
    )
}

/**
 * One station the screensaver can be pointed at.
 *
 * Everything a picker row needs, and nothing about any one BOARD — see
 * [dreamStationOptions] for why that distinction is the whole point.
 */
data class DreamStationOption(
    /** The station's hub (`groupingId`): the value a setup stores for it. */
    val stationId: String,
    val name: String,
    val mode: String,
    /** Every line tracked here, de-duplicated, in the order they were added. */
    val lines: List<String>,
    /**
     * Where the first board here heads ("towards Brixton"), or blank. Two bus
     * stops across the road from each other share a name and their routes, so
     * this is what tells them apart in a picker.
     */
    val towards: String = "",
    /** The stop codes grouped here (both sides of a road's bus stop). */
    val members: List<String> = emptyList(),
)

/**
 * The choices the screensaver's station picker can actually offer.
 *
 * ## One row per CHOICE, not one per board
 * The setting is a single station, and [loadDreamSnapshot] resolves it through
 * [dreamBoardsFor]. The picker used to list
 * `getAllSelections()` raw — one row per (station, line, direction) — so at an
 * interchange it drew a row per tracked line per direction, all with the same
 * name, differing only in a subtitle.
 *
 * Every one of those rows wrote the same naptan. So they all lit up together
 * when any was tapped, and the screensaver showed whichever board sorted first
 * rather than the one the user chose. It was a picker offering a choice it had
 * no way to honour.
 *
 * Collapsing on the key the setting stores makes the rows and the outcomes
 * one-to-one.
 *
 * ## The hub, as everywhere else
 * A station is its `groupingId`, the hub, as on the home screen and the widget
 * (owner, 2026-12-05: both sides of Smithwood Close are one board). The hub is
 * what is stored now, and [dreamBoardsFor] shows every board at it, both poles
 * of a bus stop included. Setups saved with one pole's naptan still find their
 * hub (`canonicalStationIds`, and the naptan fallback in [dreamBoardsFor]).
 */
fun dreamStationOptions(selections: List<UserSelection>, byHub: Boolean = true): List<DreamStationOption> =
    selections
        // Designer on: one per station as the home screen groups them (its
        // hub), so the two sides of a bus stop are one board, not two (owner,
        // 2026-12-05). Off: one per stop, exactly as the old picker was.
        .groupBy { if (byHub) it.groupingId else it.station }
        .map { (stationId, boards) ->
            DreamStationOption(
                stationId = stationId,
                name = boards.first().stationName,
                mode = boards.first().mode,
                lines = boards.map { it.line }.distinct(),
                towards = boards.map { it.directionTowards }.distinct().singleOrNull().orEmpty(),
                members = boards.map { it.station }.distinct(),
            )
        }

/**
 * [requested] with every id made the station's own: a stop's code, which a
 * setup saved before stations were grouped by hub, becomes the hub it is in.
 */
fun canonicalStationIds(requested: List<String?>, options: List<DreamStationOption>): List<String?> =
    requested.map { id ->
        id?.let { options.firstOrNull { o -> o.stationId == it || it in o.members }?.stationId ?: it }
    }

/**
 * How long the screensaver holds one platform before turning to the next.
 *
 * Eight seconds, and the number is a reading speed rather than a taste. A page
 * is a header and up to five departures; a glance from across a room takes two
 * to three seconds to find the one you want on it, and the eye needs to land
 * more than once because nobody watches a screensaver continuously. Much
 * shorter and the board is a slideshow you cannot read; much longer and a
 * four-platform station takes most of a minute to say everything it knows,
 * which on a surface people look at for two seconds at a time means it never
 * finishes saying it.
 *
 * Only applies when the screensaver is set to step. In scroll mode every
 * platform is already on screen and there is nothing to turn.
 */
const val DREAM_PAGE_DWELL_MS: Long = 12_000L // room for the slow roll (owner, 2026-12-05)

/** The old screensaver's dwell (designer off), unchanged. */
const val DREAM_PAGE_DWELL_LEGACY_MS: Long = 8_000L
