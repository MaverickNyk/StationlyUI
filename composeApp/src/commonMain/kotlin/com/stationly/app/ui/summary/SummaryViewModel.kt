package com.stationly.app.ui.summary
import com.stationly.core.session.AuthIdentity
import com.stationly.core.session.SessionStore

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.UserSelection
import com.stationly.core.model.sdui.SduiAppComponent
import com.stationly.core.platform.Platform
import com.stationly.core.repository.DepartureRepository
import com.stationly.core.repository.SelectionRepository
import com.stationly.core.service.NetworkModule
import com.stationly.core.usecase.FormatDeparturesUseCase
import com.stationly.core.usecase.StationLifecycleUseCase
import com.stationly.core.config.BoardPolicyStore
import com.stationly.core.config.SduiConfig
import com.stationly.core.config.BoardQuota
import com.stationly.core.usecase.SyncPredictionsUseCase
import com.stationly.core.model.StationNotice
import com.stationly.core.repository.StationNoticeStore
import com.stationly.app.ui.station.RouteTextBackfill
import com.stationly.core.util.MultiLineBoardProcessor
import com.stationly.core.util.FreshData
import com.stationly.core.util.FreshDataNotifier
import com.stationly.core.util.GlobalBoardProcessor
import com.stationly.core.util.LineNameStore
import com.stationly.core.util.StationlyFormatters
import kotlinx.coroutines.delay
import com.stationly.core.model.user.BoardConfig
import com.stationly.core.model.user.HomeLayout
import com.stationly.core.repository.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.stationly.app.platform.performHaptic
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.getConnectivityFlow
import com.stationly.app.platform.NotificationAuthState
import com.stationly.app.platform.notificationAuthState

class SummaryViewModel(
    private val selectionRepository: SelectionRepository = SelectionRepository(
        Platform.storageManager,
        Platform.sqlStorage
    ),
    private val departureRepository: DepartureRepository = DepartureRepository(
        NetworkModule.tflApi,
        Platform.storageManager,
        Platform.sqlStorage,
        SyncPredictionsUseCase(Platform.sqlStorage)
    )
) : ViewModel() {

    private val sduiApi = NetworkModule.sduiApi

    private val formatDeparturesUseCase = FormatDeparturesUseCase()
    private val stationLifecycleUseCase = StationLifecycleUseCase(
        selectionRepository = selectionRepository,
        departureRepository = departureRepository,
        notificationManager = Platform.notificationManager,
        widgetManager = Platform.widgetManager,
        sqlStorage = Platform.sqlStorage,
        storageManager = Platform.storageManager
    )

    private val _uiState = MutableStateFlow(SummaryUiState())
    val uiState: StateFlow<SummaryUiState> = _uiState.asStateFlow()

    private val _selections = MutableStateFlow<List<UserSelection>>(emptyList())
    val selections: StateFlow<List<UserSelection>> = _selections.asStateFlow()

    private val _predictions = MutableStateFlow<Map<String, List<PredictionDisplay>>>(emptyMap())
    val predictions: StateFlow<Map<String, List<PredictionDisplay>>> = _predictions.asStateFlow()

    /*
     * Every per-selection map below is keyed by [UserSelection.boardKey].
     *
     * They used to be keyed by `selection.station` alone, which was correct
     * only while the product was single-line: one station could appear at most
     * once. Now that a user can track several lines at the same station, a
     * station id no longer identifies a board — two selections at King's Cross
     * would land on the same key and the second one written would silently
     * erase the first's departures, SDUI payload and freshness timestamp.
     */

    private val _lineStatuses = MutableStateFlow<Map<String, String>>(emptyMap())
    val lineStatuses: StateFlow<Map<String, String>> = _lineStatuses.asStateFlow()

    private val _failedLineStatusKeys = MutableStateFlow<Set<String>>(emptySet())
    val failedLineStatusKeys: StateFlow<Set<String>> = _failedLineStatusKeys.asStateFlow()

    private val _stationUpdates = MutableStateFlow<Map<String, Long>>(emptyMap())
    val stationUpdates: StateFlow<Map<String, Long>> = _stationUpdates.asStateFlow()

    /** National Rail station messages, by board key. Empty for every TfL board. */
    private val _stationMessages = MutableStateFlow<Map<String, List<com.stationly.core.model.StationMessage>>>(emptyMap())
    val stationMessages: StateFlow<Map<String, List<com.stationly.core.model.StationMessage>>> = _stationMessages.asStateFlow()

    /** How far ahead each National Rail board is known to be complete, by board key; no entry where its list was cut short. */
    private val _railCoverage = MutableStateFlow<Map<String, Long>>(emptyMap())
    val railCoverage: StateFlow<Map<String, Long>> = _railCoverage.asStateFlow()

    private val _announcement = MutableStateFlow<SduiAppComponent.Announcement?>(null)
    val announcement: StateFlow<SduiAppComponent.Announcement?> = _announcement.asStateFlow()

    // Starts with what this process has already adopted (the cached copy, read
    // as the process started: `warmStartApp`), so home's first frame is drawn
    // with the served settings rather than the compiled fallbacks; empty if
    // that read has not finished, and then the cache is read below as before.
    private val _homeConfig = MutableStateFlow<Map<String, String>>(SduiConfig.strings)
    val homeConfig: StateFlow<Map<String, String>> = _homeConfig.asStateFlow()

    // ── No force-update state here any more ──────────────────────────────
    //
    // The gate moved to `ReleaseGate` (core) and renders from `App`, because a
    // verdict about the INSTALL cannot live on one screen: this version only
    // ever fired on home, so a launch into a board, a widget tap or a deep link
    // never reached it. It also had no memory, so "Maybe Later" was a
    // `remember` in `SummaryScreen` and lasted until the user navigated away.

    private val _showNotificationDeniedBanner = MutableStateFlow(false)
    val showNotificationDeniedBanner: StateFlow<Boolean> = _showNotificationDeniedBanner.asStateFlow()

    /**
     * Every board's configuration — expanded, view, arrangement, position.
     *
     * Passed straight through from [UserSettings] rather than mirrored into a
     * flow of this VM's own: the board settings screen writes the same
     * configuration from a different destination, and a mirror would go stale
     * the moment it did.
     *
     * This flow also carries the ORDER, since a board's position is part of its
     * configuration — so a reorder made in home settings reaches the cards on
     * the same emission a rows-per-platform change does, and there is no second
     * list to observe or to keep in step.
     */
    val boardConfigs: StateFlow<Map<String, BoardConfig>> = UserSettings.configs

    /** Closures and the like, by stop id. Empty unless the feature is on. */
    val stationNotices: StateFlow<Map<String, StationNotice>> = StationNoticeStore.all

    /** Stacked list or one station per swipeable page — see [HomeLayout]. */
    val homeLayout: StateFlow<HomeLayout> = UserSettings.layout

    /**
     * Whether the two flows above are answering from disk yet.
     *
     * Both report a DEFAULT until [UserSettings.ensureLoaded] lands — an empty
     * map, `HomeLayout.LIST` — and a default is indistinguishable from a real
     * value. The home screen renders no board until this is true, so the first
     * frame it paints is the configured one rather than a guess it then has to
     * correct.
     */
    val prefsLoaded: StateFlow<Boolean> = UserSettings.loaded

    /**
     * Guards [refreshStaleBoards] — see the note there about cold start.
     *
     * ## This declaration MUST stay above `init`, and that is not a style rule
     * `viewModelScope` is `Main.immediate`, so a coroutine `init` launches runs
     * SYNCHRONOUSLY during construction — before any property declared below
     * `init` has been initialised. `init` launches `refreshStaleBoards`, which
     * reads this lock, so declaring it below cost a Kotlin/Native SIGSEGV on
     * every launch: not a null-pointer exception, an immediate signal 11 with a
     * crash report naming only `MetalRedrawer.draw`.
     *
     * The project has paid for this once already — see `BOARD_AND_DREAM_UI.md`
     * §14, which documents the identical crash on the station settings screen.
     */
    private val staleRefreshLock = Mutex()

    // ── Route text backfill state ──────────────────────────────────────────
    //
    // Declared ABOVE `init` on purpose. `init` launches fetchHomeConfig on
    // Main.immediate, which runs at once and reads these; declared below it they
    // were still unset (null mutex, 0 instead of -1) and the app crashed on
    // launch (Pixel 10 Pro Fold, 2026-12-04).

    /** Serialises [backfillRouteText]: the launch pass and a cutoff-driven rerun. */
    private val routeTextMutex = Mutex()

    /**
     * The rename cutoff the last [backfillRouteText] ran with; -1 until the
     * first pass, which runs only once the boards are loaded.
     */
    private var routeTextCutoffSeen = -1L

    init {
        viewModelScope.launch { UserSettings.ensureLoaded() }
        // Before the first board is drawn, so a row that names its line uses
        // the backend's short form rather than falling back to the local table
        // for one render and then changing under the user. Cheap — one small
        // string read — and an empty result is a legal state, so this cannot
        // delay or fail the board. See LineNameStore.
        viewModelScope.launch { LineNameStore.ensureLoaded() }
        viewModelScope.launch { fetchAnnouncement() }
        viewModelScope.launch { fetchHomeConfig() }
        viewModelScope.launch {
            loadUserInitial()
            registerDeviceSession()
            // Android does this from StationlyApplication.onCreate; Summary is
            // the iOS equivalent "first authenticated surface". Without it a
            // keychain-restored session (or a rotated token) never reaches the
            // backend and every uid-targeted push fails NotRegistered.
        }
        checkNotificationDeniedBanner()
        viewModelScope.launch {
            getConnectivityFlow().collect { online ->
                _uiState.value = _uiState.value.copy(isOnline = online)
            }
        }
        viewModelScope.launch {
            selectionRepository.initialize()
            // EVERY stale board, not just the first — see refreshStaleBoards.
            // This is the cold-start path: the sooner it starts the more of it
            // overlaps with the screen composing, so it is deliberately the
            // first thing after the selections are known.
            refreshStaleBoards(selectionRepository.selections.value)
            // After the departures. Both sides of an unlettered stop read "Bus 498"
            // without it, and a board saved before a direction was renamed keeps
            // the old name (King's Cross "Eastbound", 2026-12-04) until it runs.
            backfillRouteText()
        }
        // Ask about closures whenever the answer could have changed: the flag
        // turning on (it arrives with home-config, often just after the launch
        // refresh asked with it still off, and that ask was a silent no-op), or
        // the set of stops changing (a board just added at a closed stop).
        // Found on an iPhone, 2026-11-30 (I12-13): with no FCM topic to cover the
        // gap, a new board at a closed stop showed buses until the next resume.
        // `refresh` skips a repeat within 20 s, so this costs one request per
        // real change.
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                com.stationly.core.config.FeatureFlags.on,
                selectionRepository.selections,
            ) { flags, selections ->
                (com.stationly.core.config.FeatureFlags.STATION_STATUS in flags) to
                    selections.map { it.station }.toSet()
            }
                .distinctUntilChanged()
                .collect { (on, stops) ->
                    if (!on || stops.isEmpty()) return@collect
                    runCatching {
                        StationNoticeStore.ensureLoaded()
                        StationNoticeStore.refresh(selectionRepository.selections.value) {
                            NetworkModule.tflApi.getStationNotices(it)
                        }
                    }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                }
        }
        // National Rail switched on or off from the backend (iOS; Android's
        // `StationlyApplication` does this for the whole process). Off: each
        // rail board reloads, which rewrites the widget with the paused words.
        // Back on: the rail boards are fetched whole, since none was fetched
        // while paused, then reloaded. The first value (no flags yet) is
        // skipped; a cold start that then adopts "on" fetches its rail boards
        // once more than it needs to, from the backend's cache, which is the
        // price of never missing a real switch-on (two config updates can
        // arrive as one).
        if (Platform.getPlatformName() == "iOS") viewModelScope.launch {
            com.stationly.core.config.FeatureFlags.on
                .map { com.stationly.core.config.FeatureFlags.NATIONAL_RAIL in it }
                .distinctUntilChanged()
                .drop(1)
                .collect { on ->
                    val rail = _selections.value.filter { com.stationly.core.model.RailMode.isRail(it.mode, it.line) }
                    if (rail.isEmpty()) return@collect
                    if (on) {
                        runCatching { departureRepository.refreshBoards(rail, ::reloadBoard) }
                            .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
                    } else {
                        rail.forEach(::reloadBoard)
                    }
                }
        }
        viewModelScope.launch {
            selectionRepository.selections.collect { newSelections ->
                _selections.value = newSelections
                maybeWarmModeIcons(newSelections)
                newSelections.forEach(::reloadBoard)
                if (newSelections.isNotEmpty() && _uiState.value.activeStationId == null) {
                    val primary = newSelections.first()
                    _uiState.value = _uiState.value.copy(
                        activeStationId = primary.station,
                        activeLineId = primary.line
                    )
                }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(30_000)
                // The poll re-reads SQL that nothing has changed since the last
                // push. On Android every SQL write already redraws the widgets
                // (FreshDataNotifier, ProcessPredictionsUseCase) and the minute
                // watchdog ticks them, so redrawing here too only restarted the
                // status marquee every 30 s, even with the app in the
                // background (2026-11-23). iOS has no push path into WidgetKit,
                // so it keeps reloading from here.
                val pollRedrawsWidget = Platform.getPlatformName() == "iOS"
                _selections.value.forEach { loadPredictions(it, pushToWidget = pollRedrawsWidget) }
            }
        }
        // Instant refresh when an FCM push lands while the app is active:
        // ProcessPredictionsUseCase emits after writing predictions to SQLite, so
        // we reload the board immediately rather than waiting on the 30 s poll.
        viewModelScope.launch {
            FreshDataNotifier.events.collect { what ->
                // Only the boards the event actually touched. This is the
                // hottest path in the app on iOS — the live stream emits per
                // station every few seconds, and reloading everything meant a
                // SQL read plus a board re-derivation for all N selections on
                // every frame, nearly all of them re-reading unchanged rows.
                // Android has always been targeted (its prefs pings are keyed
                // `predictions_<station>_<line>`); this is that precision.
                when (what) {
                    is FreshData.Station -> _selections.value
                        .filter { it.station.equals(what.stationId, ignoreCase = true) }
                        .forEach { loadPredictions(it) }

                    // A LineStatus_* push only touches the status table — reload
                    // the board's status strip, like Android's home VM does on
                    // its line_status_data prefs ping.
                    is FreshData.Line -> _selections.value
                        .filter { it.line.equals(what.lineId, ignoreCase = true) }
                        .forEach { loadLineStatus(it) }

                    // The emitter could not name a scope, so nothing can be
                    // ruled out. Correct, and the reason to keep naming them.
                    FreshData.All -> _selections.value.forEach(::reloadBoard)
                }
            }
        }
    }

    // Safety-net warm-up, mirroring Android SummaryViewModel: a selection can
    // exist with no cached mode icon (cloud restore skips the Selection
    // screen, so loadModes() never fired). Fetch /modes once and populate the
    // App-Group icon cache, then re-push the widget so it picks the icon up.
    private var iconWarmupAttempted = false
    private fun maybeWarmModeIcons(selections: List<UserSelection>) {
        if (selections.isEmpty() || iconWarmupAttempted) return
        if (selections.none { !com.stationly.app.platform.ModeIconStore.hasIcon(it.mode) }) return
        iconWarmupAttempted = true
        viewModelScope.launch {
            try {
                val modes = sduiApi.getDropdownData("/modes")
                val entries = modes.map {
                    com.stationly.app.platform.ModeIconEntry(
                        modeName = it.id,
                        iconUrl  = it.iconUrl?.replace(
                            com.stationly.core.config.AppConfig.PROD_API_URL,
                            com.stationly.core.config.AppConfig.apiBaseUrl
                        ),
                        tintHex  = it.tintHex,
                    )
                }
                val iconVersion = modes.firstOrNull { !it.iconVersion.isNullOrBlank() }?.iconVersion
                if (entries.isNotEmpty()) {
                    com.stationly.app.platform.ModeIconStore.sync(entries, iconVersion)
                    _selections.value.firstOrNull()?.let { loadPredictions(it) }
                }
            } catch (_: Exception) {
                // Drawn roundel fallback stays until the next launch retries.
            }
        }
    }

    private fun loadPredictions(selection: UserSelection, pushToWidget: Boolean = true) {
        viewModelScope.launch {
            try {
                val rawPreds = Platform.sqlStorage.getPredictions(
                    selection.station, selection.line, selection.direction
                )
                // EVERY row SQL holds, not the three that fit on screen.
                //
                // This called `processPredictions(rawPreds)`, whose default cap
                // is 3 per platform — and that quietly broke the board's ability
                // to tick. `SyncPredictionsUseCase` stores 8 per platform
                // precisely so the countdown has trains behind the visible ones
                // to shift up as they depart (see MultiLineBoardProcessor.rowReserve);
                // trimming to 3 here threw the reserves away before the board
                // ever saw them, so a card went 3 rows → 2 → 1 → empty over three
                // minutes and stayed empty until the next push. The widget reads
                // SQL directly and kept all 8, so the two surfaces disagreed
                // within a minute of every update.
                //
                // The display cap belongs to the BOARD, where it is the user's
                // own `rowsPerPlatform` and is applied after the departed rows
                // have been shed. This call is now only a sort. (Android's own
                // ViewModel has always passed MAX_VALUE here; the Compose port
                // dropped it.)
                val dbPreds = GlobalBoardProcessor.processPredictions(
                    rawPreds, perPlatformCap = Int.MAX_VALUE
                )
                val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                // Android keeps "now" — unchanged behaviour. iOS uses the real
                // last-sync time so the "ago" timer reflects genuine backend
                // freshness instead of resetting on every periodic SQL re-read
                // below, which would otherwise make a live stream look exactly
                // like 30s polling from the UI's point of view.
                //
                // An empty board is a SYNCED board, not an unsynced one. The
                // old first branch was `dbPreds.isEmpty() -> 0L`, which short-
                // circuited before the lookup below and froze the "X ago" timer
                // on any stop with no upcoming departures — a quiet bus stop at
                // midday read "we last heard from the backend when the last bus
                // was due", which is the opposite of the truth. SyncStatusEntity
                // is upserted on EVERY sync regardless of row count (see the
                // table comment in StationlyDatabase.sq) precisely so the timer
                // can say when we last CHECKED. 0L now means only what it says:
                // this stop has never synced, so there is no age to show.
                val rail = com.stationly.core.model.RailMode.isRail(selection.mode, selection.line)
                if (rail) {
                    val messages = Platform.sqlStorage.getStationMessages(
                        selection.station, selection.line, selection.direction
                    )
                    if (_stationMessages.value[selection.boardKey] != messages) {
                        _stationMessages.value = _stationMessages.value + (selection.boardKey to messages)
                    }
                    val covers = Platform.sqlStorage.getRailCoverage(selection.station, selection.line, selection.direction)
                    if (_railCoverage.value[selection.boardKey] != covers) {
                        _railCoverage.value =
                            if (covers == null) _railCoverage.value - selection.boardKey else _railCoverage.value + (selection.boardKey to covers)
                    }
                }
                val predsTimestamp = when {
                    // A rail board withdraws its statuses once the data is old
                    // (RailBoard), so it needs the REAL sync time on every
                    // platform. Android's "now" below would make every rail
                    // board look fresh forever, the one thing that rule exists
                    // to prevent.
                    rail -> Platform.sqlStorage.getLastUpdatedTimestamp(
                        selection.station, selection.line, selection.direction
                    ) ?: 0L
                    Platform.getPlatformName() == "iOS" ->
                        Platform.sqlStorage.getLastUpdatedTimestamp(
                            selection.station, selection.line, selection.direction
                        ) ?: if (dbPreds.isEmpty()) 0L else now
                    dbPreds.isEmpty() -> 0L
                    else -> now
                }

                val currentMap = _predictions.value.toMutableMap()
                currentMap[selection.boardKey] = dbPreds
                _predictions.value = currentMap

                if (predsTimestamp > 0) {
                    val updates = _stationUpdates.value.toMutableMap()
                    updates[selection.boardKey] = predsTimestamp
                    _stationUpdates.value = updates

                    if (predsTimestamp > _uiState.value.lastUpdated) {
                        _uiState.value = _uiState.value.copy(lastUpdated = predsTimestamp)
                    }

                    // Real line status (severity : reason) so the widget footer
                    // matches the in-app board / Android widget instead of always
                    // defaulting to "Good Service".
                    val dbStatus = Platform.sqlStorage.getLineStatus(selection.mode, selection.line)
                    val widgetStatus = dbStatus?.let { s ->
                        val reason = StationlyFormatters.formatStatusReason(s.reason ?: "").trim()
                        if (reason.isNotEmpty()) "${s.statusSeverityDescription}: $reason"
                        else s.statusSeverityDescription
                    }
                    if (pushToWidget) Platform.widgetManager.updateWidget(
                        com.stationly.core.model.WidgetState(
                            stationName = selection.stationName,
                            lineName = selection.line,
                            predictions = dbPreds,
                            status = widgetStatus,
                            lastUpdated = predsTimestamp / 1000,
                            direction = selection.direction,
                            mode = selection.mode,
                            // Name the board. Blank means "redraw every widget",
                            // and this runs once per board on every poll: 8 boards
                            // were 8 full sweeps of 8 widgets (64 renders) every
                            // 30 s, each one restarting the status marquee
                            // (2026-11-23). Named, Android redraws only that
                            // board's widgets, merged with the push burst. iOS
                            // ignores the id (it reloads every timeline).
                            stationId = selection.station,
                        )
                    )
                }
            } catch (_: Exception) {
                // Silently ignore — stale data remains visible
            }
        }
    }

    private fun loadLineStatus(selection: UserSelection) {
        val key = "${selection.mode}_${selection.line}".lowercase()
        viewModelScope.launch {
            try {
                val dbStatus = Platform.sqlStorage.getLineStatus(selection.mode, selection.line)
                if (dbStatus != null) {
                    var cleanReason = StationlyFormatters.formatStatusReason(dbStatus.reason ?: "").trim()
                    if (cleanReason.isNotEmpty()) cleanReason = ": $cleanReason"
                    val formattedStatus = "${dbStatus.statusSeverityDescription}$cleanReason"
                    _lineStatuses.value = _lineStatuses.value.toMutableMap().also { it[key] = formattedStatus }
                    _failedLineStatusKeys.value = _failedLineStatusKeys.value - key
                }
            } catch (_: Exception) {
                _failedLineStatusKeys.value = _failedLineStatusKeys.value + key
            }
        }
    }

    /**
     * Whether this board's cached rows are too old to show without refetching.
     *
     * Split out from the fetch so the whole set can be judged first and then
     * fetched in ONE fan-out — see [refreshStaleBoards].
     */
    /**
     * Repaint one board from SQLite: its departures and its status strip.
     *
     * The pair was written out at four call sites (the selections collector,
     * the fresh-data collector, the cold-start/foreground refresh and
     * pull-to-refresh), which is four places to forget the second half — and
     * forgetting `loadLineStatus` gives a board with fresh trains under a stale
     * status strip, which looks like a backend bug rather than a missing line.
     */
    private fun reloadBoard(selection: UserSelection) {
        loadPredictions(selection)
        loadLineStatus(selection)
    }

    private suspend fun isStale(selection: UserSelection): Boolean {
        val existingPreds = Platform.sqlStorage.getPredictions(
            selection.station, selection.line, selection.direction
        )
        val existingStatus = Platform.sqlStorage.getLineStatus(selection.mode, selection.line)
        val lastUpdatedByStation = _stationUpdates.value[selection.boardKey] ?: 0L
        val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
        return existingPreds.isEmpty() || existingStatus == null ||
            now - lastUpdatedByStation > 60_000
    }

    /**
     * Bring every stale board up to date at once.
     *
     * ## This used to refresh exactly one station
     * Launch called `refreshDataIfStale(selections.firstOrNull())`. Everything
     * after the first board therefore painted from SQLite and waited for the
     * 30 s poll or a stream frame to become true — so on a cold start the
     * second station onwards showed departures that could be minutes old, with
     * nothing on screen saying so.
     *
     * Now the whole set is judged, and whatever is stale is fetched
     * concurrently and deduplicated. The cost is the same one round trip
     * whether the user tracks one station or seven.
     */
    private suspend fun refreshStaleBoards(selections: List<UserSelection>) {
        // Not only with stale departures: a board kept fresh by pushes has none,
        // and this is what recovers a closure push the phone never got.
        viewModelScope.launch {
            StationNoticeStore.ensureLoaded()
            StationNoticeStore.refresh(selections) { NetworkModule.tflApi.getStationNotices(it) }
        }
        // Cold start fires this from `init` AND from the screen's first
        // ON_RESUME, within milliseconds of each other. Both would pass the
        // staleness test — neither has written anything yet — and every stop
        // would be fetched twice, the second run merely blocking on the first's
        // per-station lock before repeating its work.
        //
        // `tryLock` rather than `withLock` because the right answer to "a
        // refresh is already in flight" is to do nothing: it is fetching the
        // same stops, and its `onUpdated` will repaint the same boards.
        if (!staleRefreshLock.tryLock()) return
        try {
            val stale = selections.filter { isStale(it) }
            if (stale.isEmpty()) return
            departureRepository.refreshBoards(stale, ::reloadBoard)
        } finally {
            staleRefreshLock.unlock()
        }
    }

    fun refreshAll() {
        // Android keeps its haptic here — unchanged behaviour. iOS moved it to
        // the moment the pull crosses the trigger threshold (see
        // `SummaryScreen`), which is where the platform puts it; firing here as
        // well double-buzzed when the user released quickly.
        if (Platform.getPlatformName() != "iOS") performHaptic(HapticType.TAP)
        _uiState.value = _uiState.value.copy(isRefreshing = true)
        // ── Deliberately NOT calling LiveStream.notifyPullToRefresh() ──
        //
        // It force-resubscribed every station and line at once, which was the
        // right thing when a pull did nothing else. The fan-out below now asks
        // for each stop explicitly, and `ensureStation` force-subscribes as part
        // of that — so keeping both meant every pull sent a blanket resubscribe
        // AND a per-station one, and the server replays a cached snapshot for
        // each, doubling the frames a refresh costs.
        //
        // The two things that call justified are both still covered: a dead
        // socket is reconnected by `openIfNeeded` inside `ensureStation`, and
        // the forced snapshot is exactly what `ensureStation` is asking for. It
        // also resubscribed stations the user no longer has on screen, which the
        // fan-out cannot do.
        viewModelScope.launch {
            try {
                // One concurrent, deduplicated fan-out instead of a serial loop
                // over every selection — see DepartureRepository.refreshBoards
                // for the arithmetic. Boards repaint as each stop lands rather
                // than all together at the end, so the first one is on screen
                // in a single round trip instead of the sum of all of them.
                val result = departureRepository.refreshBoards(_selections.value, ::reloadBoard)
                val now = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
                if (result.allFailed) {
                    // Every stop failed, which is the network rather than a
                    // stop having a bad time. A partial failure deliberately
                    // does NOT raise the banner: the boards that did refresh
                    // are fresh, and the ones that did not already show it in
                    // their own "ago" timer.
                    _uiState.value = _uiState.value.copy(isRefreshing = false, isBackendOffline = true)
                    performHaptic(HapticType.ERROR)
                    scheduleAutoRetry()
                } else {
                    _uiState.value = _uiState.value.copy(isRefreshing = false, lastUpdated = now)
                    performHaptic(HapticType.SUCCESS)
                }
            } catch (_: Exception) {
                _uiState.value = _uiState.value.copy(
                    isRefreshing = false,
                    isBackendOffline = true
                )
                performHaptic(HapticType.ERROR)
                scheduleAutoRetry()
            }
        }
    }

    /**
     * The "+" in the top bar.
     *
     * The quota is checked HERE rather than in the selection flow because the
     * navigation is the thing being refused: once `navigate("selection")` runs,
     * this screen is torn down and any sheet it was about to raise goes with it.
     * A refusal has to happen before the tap turns into a destination, not after.
     *
     * Reads `_selections` directly. It is the same flow the screen collects to
     * draw the cards, so there is exactly one count and no way for the gate and
     * the eye to disagree.
     */
    fun onAddBoardClicked(onProceed: () -> Unit) {
        if (BoardQuota.canAddStation(_selections.value.map { it.groupingId })) {
            // No success haptic: the "+" never had one, and a refusal reads as a
            // refusal only if the accepted tap stays silent.
            onProceed()
        } else {
            performHaptic(HapticType.ERROR)
            _uiState.value = _uiState.value.copy(showStationLimitDialog = true)
        }
    }

    fun dismissStationLimitDialog() {
        _uiState.value = _uiState.value.copy(showStationLimitDialog = false)
    }

    private suspend fun loadUserInitial() {
        // Both platforms publish the identity from an auth-state listener at
        // launch, and a cold start can out-run either one and read nothing
        // (the intermittent "?" avatar). Polling briefly resolves the avatar
        // the instant the keys land, rather than pinning "?" until the next
        // foreground. Mirrors ProfileViewModel's poll.
        //
        // Read through SessionStore, not raw string literals. The literals are
        // how this got its longest-lived bug: iOS's AuthBridge was the only
        // writer these keys had ever had, Android held the same values on
        // FirebaseAuth.currentUser and published none of them, and so every
        // Android device showed "?" forever. Naming the keys in one place is
        // what makes a missing writer visible; see AuthIdentity.
        suspend fun storedName(): String? =
            SessionStore.get(SessionStore.Key.DISPLAY_NAME)
                ?: SessionStore.get(SessionStore.Key.EMAIL)

        var name = storedName()
        var waited = 0L
        while (name == null && waited < 3000L) {
            delay(120L)
            waited += 120L
            name = storedName()
        }
        // Firebase profile photo (Google sign-in). Rendered as the top-bar
        // avatar; falls back to the monogram when absent.
        val photoUrl = SessionStore.get(SessionStore.Key.PHOTO_URL)
        _uiState.value = _uiState.value.copy(
            userInitial = AuthIdentity.monogram(name),
            photoUrl = photoUrl,
        )
    }

    /**
     * Re-register this device's backend session (`/user/sync/profile` with
     * deviceId + deviceInfo). LoginViewModel does this at explicit sign-in,
     * but an iOS keychain-restored session (Firebase survives app
     * delete/reinstall in the keychain) never passes through login — without
     * this the backend's per-device session record goes missing or stale.
     * Idempotent backend upsert, best-effort, runs after loadUserInitial so
     * the identity keys have settled.
     */
    private suspend fun registerDeviceSession() {
        try {
            // Through SessionStore, not raw literals. Every one of these was a
            // separate spelling of a key declared elsewhere, and this block read
            // five of them — so a rename anywhere else would have left this
            // silently posting a login with empty fields.
            val uid = SessionStore.uid() ?: return
            sduiApi.syncProfile(
                com.stationly.core.model.sdui.SyncProfileRequest(
                    uid            = uid,
                    email          = SessionStore.get(SessionStore.Key.EMAIL) ?: "",
                    displayName    = SessionStore.get(SessionStore.Key.DISPLAY_NAME),
                    photoURL       = SessionStore.get(SessionStore.Key.PHOTO_URL),
                    signInProvider = AuthIdentity.providerIdFor(
                        SessionStore.get(SessionStore.Key.SIGNIN_PROVIDER)
                    ),
                    deviceId       = com.stationly.app.platform.DeviceIdentity.deviceId(),
                    deviceInfo     = com.stationly.app.platform.DeviceIdentity.deviceInfo()
                )
            )
        } catch (_: Exception) {}
    }

    private suspend fun fetchAnnouncement() {
        try {
            val screen = NetworkModule.sduiApi.getHomeAnnouncement()
            val component = screen.components.filterIsInstance<SduiAppComponent.Announcement>().firstOrNull()
            if (component != null) {
                val dismissKey = component.dismissKey ?: component.id
                val dismissed = Platform.storageManager.loadString("dismissed_announcement_$dismissKey") == "true"
                if (!dismissed) _announcement.value = component
            }
        } catch (_: Exception) {}
    }

    /**
     * Fill in, or rename, what boards' directions are called. See
     * [RouteTextBackfill]. Once per board per process.
     */
    private suspend fun backfillRouteText() = routeTextMutex.withLock {
        // A cutoff newer than the last pass's: boards that pass answered may
        // be outdated under it, so they are asked about again, not skipped as
        // tried. Under the lock, so a pass still running cannot re-add them
        // after the clear (code review, 2026-12-07).
        val cutoff = BoardPolicyStore.current.routeTextValidAfterMs
        if (routeTextCutoffSeen >= 0 && cutoff > routeTextCutoffSeen) RouteTextBackfill.forgetTried()
        routeTextCutoffSeen = cutoff
        runCatching {
            RouteTextBackfill.run(selectionRepository, oncePerProcess = true) {
                (MultiLineBoardProcessor.isBus(it.mode) && RouteTextBackfill.lacksText(it)) || RouteTextBackfill.isOutdated(it)
            }
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    /**
     * Adopt a home config, then rename boards if it moved the cutoff past the
     * one the launch pass used.
     *
     * The launch pass runs once the boards load, in a different coroutine from
     * this fetch, so it can read the policy BEFORE the served cutoff arrives.
     * Without this the renamed direction showed only from the next cold start.
     * Boards the launch pass already handled are not asked about twice.
     */
    private fun adoptHomeConfig(config: Map<String, String>) {
        SduiConfig.refresh(config)
        val seen = routeTextCutoffSeen
        if (seen >= 0 && BoardPolicyStore.current.routeTextValidAfterMs > seen) {
            viewModelScope.launch { backfillRouteText() }
        }
    }

    private suspend fun fetchHomeConfig() {
        // Cache-first (Android HomeConfigStore parity): cold launches render
        // last-synced SDUI copy instantly instead of flashing the hardcoded
        // fallbacks until the network returns.
        // Ingest starts on the first stream frame, which can beat this request
        // home. Adopting the CACHE first means SQL is written at the served
        // reserve depth from the outset rather than at the compiled one for
        // the first few frames — see BoardPolicyStore. Already in hand when the
        // process adopted it at start (see `_homeConfig`): adopted again here
        // all the same, for what only this view model does with it.
        (_homeConfig.value.takeIf { it.isNotEmpty() }
            ?: com.stationly.app.ui.util.HomeConfigCache.load()
                .takeIf { it.isNotEmpty() }
                ?.also { _homeConfig.value = it })
            ?.let { adoptHomeConfig(it) }
        try {
            val config = NetworkModule.sduiApi.getHomeConfig().strings
            _homeConfig.value = config
            com.stationly.app.ui.util.HomeConfigCache.save(config)
            // The board's own rules travel in the same map as its copy — grace,
            // retention, the "Gone" label, reserve depth, the freshness ladder
            // and the status severity order. Resolved and clamped once here;
            // every surface reads BoardPolicyStore.current from now on.
            adoptHomeConfig(config)
        } catch (_: Exception) {}
    }

    // ── No "add a widget" or "set as screensaver" promo ──────────────────
    //
    // Both were ports of Android nudges that do not survive the crossing, and
    // they were removed on 2026-08-23 rather than kept for parity's sake.
    //
    // The widget promo asked for a gesture iOS gives the app no way to help
    // with: `isRequestPinAppWidgetSupported` is Android's, and there is no API
    // that adds a widget on the user's behalf, so the card had no CTA and could
    // only recite Home Screen instructions at someone who had not asked.
    //
    // The screensaver promo advertised a surface iOS has no system slot for.
    // On Android the dream is chosen in system Settings and the promo takes you
    // there; here it is an ordinary in-app screen, reachable from home settings
    // like every other setting. A banner for one row of the settings screen is
    // an advert, not a signpost.
    //
    // What remains on the home screen is the announcement banner and the
    // notification-denied banner — one is a message, the other is a permission
    // the user can grant. Both are acted on, not dismissed past.

    /**
     * Surface the "notifications are off" banner when the OS says the user
     * denied permission. Without it, line-status auto-alerts and admin pushes
     * silently no-op with no way for the user to find out.
     *
     * Android has to consult its own "we asked" SharedPrefs flag because
     * `checkSelfPermission` can't tell denial from never-prompted; iOS reports
     * `notDetermined` natively, so DENIED alone is the whole condition.
     * Re-runs on every foreground, so flipping the switch back on in Settings
     * clears the banner without another nudge.
     */
    fun checkNotificationDeniedBanner() {
        viewModelScope.launch {
            _showNotificationDeniedBanner.value =
                notificationAuthState() == NotificationAuthState.DENIED
        }
    }

    fun dismissNotificationDeniedBanner() {
        _showNotificationDeniedBanner.value = false
    }

    fun dismissAnnouncement() {
        val current = _announcement.value ?: return
        val key = current.dismissKey ?: current.id
        viewModelScope.launch {
            Platform.storageManager.saveString("dismissed_announcement_$key", "true")
            _announcement.value = null
        }
    }

    fun reloadSelectionsFromDb() {
        viewModelScope.launch {
            // Identity keys (name/photo) are written by Swift AuthBridge and can
            // change after this VM was created (sign-in completes, display name
            // edited on the Profile screen) — re-read them on every foreground.
            loadUserInitial()
            selectionRepository.initialize()
            // ── The foreground fetch ──
            //
            // Until this existed, coming back from another app showed whatever
            // was in SQLite when we left and nothing went to the network: the
            // 30 s loop only re-READS SQL, and `notifyForeground` merely reopens
            // the socket without asking it for anything. So the board sat on
            // stale rows until a stream frame happened to arrive — which, on a
            // socket that has just been reopened, is exactly when it is slowest.
            //
            // In its own coroutine so it starts NOW rather than queueing behind
            // the token check below, and only for boards that are actually
            // stale, so a five-second trip to the app switcher costs nothing.
            launch { refreshStaleBoards(selectionRepository.selections.value) }
            // Cheap when nothing changed (one string compare, no network) —
            // catches a token that rotated while we were backgrounded.
        }
        // Same ON_RESUME re-evaluation Android does: the user may have flipped
        // notifications in Settings while we were backgrounded.
        checkNotificationDeniedBanner()
    }

    fun clearError() {
        _uiState.value = _uiState.value.copy(isBackendOffline = false)
    }

    fun retryLoad() {
        _uiState.value = _uiState.value.copy(isBackendOffline = false)
        refreshAll()
    }

    private fun scheduleAutoRetry() {
        viewModelScope.launch {
            delay(30_000)
            if (_uiState.value.isBackendOffline) retryLoad()
        }
    }
}
