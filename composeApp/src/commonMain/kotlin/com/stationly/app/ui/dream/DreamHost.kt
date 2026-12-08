package com.stationly.app.ui.dream

import com.stationly.core.platform.Platform
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.platform.KeepScreenAwake
import com.stationly.app.ui.theme.AppTheme
import com.stationly.app.ui.theme.LocalAppTheme
import com.stationly.app.ui.util.HomeConfigCache
import com.stationly.core.config.SduiConfig
import com.stationly.app.ui.util.rememberTickedPredictions
import com.stationly.core.service.NetworkModule
import com.stationly.core.util.FreshDataNotifier
import com.stationly.core.util.StationlyFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import com.stationly.core.model.user.PlatformNav
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.unit.IntOffset
import com.stationly.app.ui.dream.designer.BurnIn
import com.stationly.app.ui.dream.designer.DreamGrid
import com.stationly.app.ui.dream.designer.DreamLayouts
import com.stationly.app.ui.dream.designer.DreamSetup
import com.stationly.app.ui.dream.designer.DreamSetupEdits
import com.stationly.app.ui.dream.designer.WithDreamMark
import com.stationly.app.ui.dream.designer.FitConfig
import com.stationly.app.ui.dream.designer.SpaceKind
import com.stationly.core.config.FeatureFlags

/**
 * Top-level dream composable — port of Android `dream/DreamHost.kt`, hosted
 * as an in-app route instead of a system DreamService (iOS has no
 * third-party screensaver API; keep-awake while composed is the iOS
 * equivalent of "runs while docked").
 *
 * Refresh model — event-driven, no polling: FCM/refresh writes SQL then
 * emits [FreshDataNotifier]; we re-read SQL on each emission (plus once on
 * entry). **This is Android's refresh path too, since AV2-6.2** — its
 * `StationlyDreamService` hosts this composable, in the same process the FCM
 * service emits from, so the `ACTION_DREAM_REFRESH` broadcast this comment used
 * to point at is deleted. One signal, one delivery.
 */
@Composable
fun DreamHost(onExit: () -> Unit) {
    KeepScreenAwake()

    val theme by remember { mutableStateOf(DreamSettings.getTheme()) }
    val clockStyle by remember { mutableStateOf(DreamSettings.getClockStyle()) }
    val platformNav by remember { mutableStateOf(DreamSettings.getPlatformNav()) }

    // SDUI strings (board.fallback.*, mode labels, platform prefixes) —
    // cache-first like Android's HomeConfigStore read, then a best-effort
    // network refresh; hardcoded fallbacks keep every label functional offline.
    var sduiStrings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // Nothing is drawn until the cached config has been read: it carries the
    // `dream.designer` flag, and drawing first would show the old layout for a
    // moment and then swap to the user's real one.
    var configRead by remember { mutableStateOf(false) }
    // `dream.designer` as it was when the cached config was adopted, for the
    // whole session: the network config a moment later can flip it, and a
    // running screensaver must not swap old for new in front of someone
    // (final PR #111 review; as DreamSettingsScreen's latch). Next start
    // picks up the new value.
    var designerLatch by remember { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        // ── The strings AND the rules ───────────────────────────────────────
        //
        // `sduiStrings` is the copy this screen prints. The same payload also
        // carries how the board BEHAVES — how long a departed train stays up and
        // what it says while it does, when a timestamp starts going amber, which
        // line status counts as the worst — and until now the dream took the
        // copy and left the rules, so a screensaver ran on compiled values while
        // the app in front of it ran on served ones. `SduiConfig.refresh` is the
        // one place a map is adopted; it takes both stores with it.
        HomeConfigCache.load().takeIf { it.isNotEmpty() }?.let {
            sduiStrings = it
            SduiConfig.refresh(it)
        }
        if (designerLatch == null) designerLatch = FeatureFlags.DREAM_DESIGNER in FeatureFlags.on.value
        configRead = true
        runCatching { NetworkModule.sduiApi.getHomeConfig().strings }
            .onSuccess { sduiStrings = it; HomeConfigCache.save(it); SduiConfig.refresh(it) }
    }

    // ── What to show: the designer's setup, or the two classic layouts ──────
    //
    // With `dream.designer` off this is exactly the old screensaver: the setup
    // is read from the old keys, which only ever describe the two classic
    // layouts. With it on, the saved setup (or, before one is saved, the same
    // setup migrated from the old keys). Docs: SCREENSAVER_DESIGNER_PLAN.md.
    val flags by FeatureFlags.on.collectAsState()
    val designerOn = designerLatch ?: (FeatureFlags.DREAM_DESIGNER in flags)
    val saved = remember(designerOn) {
        if (designerOn) DreamSettings.getSetup()
        else DreamSetup.fromLegacy(DreamSettings.getLayout(), DreamSettings.getStationId())
    }
    // How many stations the user has: a layout with more boards than that
    // steps down to one that has as many (DreamSetupEdits.fitToStations), so
    // nobody sees a board space filled with a spare clock. Read off the main
    // thread, before anything is drawn, and again with every refresh.
    var stationCount by remember { mutableStateOf<Int?>(null) }
    suspend fun countStations() {
        val n = withContext(Dispatchers.Default) {
            runCatching { dreamStationOptions(Platform.sqlStorage.getAllSelections()).size }.getOrDefault(0)
        }
        if (n != stationCount) stationCount = n
    }
    LaunchedEffect(designerOn) { if (designerOn) countStations() }
    val setup = remember(saved, designerOn, stationCount) {
        val n = stationCount
        if (designerOn && n != null) DreamSetupEdits.fitToStations(saved, n) else saved
    }
    val classic = DreamLayouts.isClassic(setup.layoutId)
    val fullscreen = setup.layoutId == DreamLayouts.ONE_BOARD
    val preferredStation = setup.legacyStationId()
    val requestedBoards = remember(setup) {
        setup.spaces.filter { it.spaceKind == SpaceKind.BOARD }.map { it.stationId }
    }

    var snapshot by remember { mutableStateOf(DreamSnapshot(null, emptyList(), null)) }
    var boards by remember { mutableStateOf<List<DreamSnapshot?>?>(null) }
    // One read for whichever the layout needs: one station, or one per board space.
    suspend fun reload() {
        if (classic) snapshot = withContext(Dispatchers.Default) { loadDreamSnapshot(preferredStation, byHub = designerOn) }
        else boards = withContext(Dispatchers.Default) { loadDreamSnapshots(requestedBoards) }
    }

    // Initial load + reload on every fresh-data signal.
    LaunchedEffect(setup, designerOn) {
        // Before the first snapshot: it reads the station's "Show up to N per
        // platform", and an unloaded store answers with defaults for every
        // board. A dream runs in the app's process but not necessarily after
        // any screen has opened, so nothing else here has done this.
        runCatching { com.stationly.core.repository.UserSettings.ensureLoaded() }
        com.stationly.core.repository.StationNoticeStore.ensureLoaded()
        reload()
        FreshDataNotifier.events.collect { if (designerOn) countStations(); reload() }
    }

    // A closure starts, ends and expires by the clock, with no signal to wait for.
    // The same tick moves the burn-in shift.
    val minute by com.stationly.app.ui.util.rememberMinuteTick()
    LaunchedEffect(minute) {
        if (com.stationly.core.config.FeatureFlags.isOn(com.stationly.core.config.FeatureFlags.STATION_STATUS)) {
            // As the first load does: whichever finishes last is then right.
            runCatching { com.stationly.core.repository.UserSettings.ensureLoaded() }
            com.stationly.core.repository.StationNoticeStore.ensureLoaded()
            reload()
        }
    }

    val burnIn = remember(sduiStrings) { BurnIn.from(sduiStrings) }
    val fitConfig = remember(sduiStrings) { FitConfig.from(sduiStrings) }

    // Resolve the effective dark/light. DARK/LIGHT → hard override; SYSTEM →
    // follow the APP's theme choice (and if that is also SYSTEM, the device).
    // Fullscreen layout is the dot-matrix signage panel — always dark.
    val appTheme = LocalAppTheme.current.theme
    val systemDark = isSystemInDarkTheme()
    val isDark = when {
        fullscreen                             -> true
        theme == DreamTheme.DARK               -> true
        theme == DreamTheme.LIGHT              -> false
        else /* SYSTEM */                      -> when (appTheme) {
            AppTheme.DARK   -> true
            AppTheme.LIGHT  -> false
            AppTheme.SYSTEM -> systemDark
        }
    }
    val colors = when {
        isDark -> DarkDreamColors
        else -> LightDreamColors
    }

    // Exit affordance — Android dreams exit via the power button; an in-app
    // route needs its own way out. A tap on the canvas reveals a small Done
    // pill (auto-hides after 4s) so the dream stays chrome-free at rest.
    var showExit by remember { mutableStateOf(false) }
    LaunchedEffect(showExit) {
        if (showExit) { delay(4000); showExit = false }
    }

    // A board's line budget comes from the screen: more lines on a tablet.
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val boardLines = BoardLinePlan.linesFor(minOf(maxWidth, maxHeight).value)
    CompositionLocalProvider(LocalDreamColors provides colors, LocalBoardLines provides boardLines) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { showExit = !showExit }
        ) {
            // The burn-in shift moves everything below a few dp. Read in the
            // layout phase from the minute tick, so it never recomposes a board.
            val content = if (designerOn) {
                Modifier.fillMaxSize().offset {
                    val (x, y) = burnIn.pixelsAt(minute, density)
                    IntOffset(x, y)
                }
            } else Modifier.fillMaxSize()
            Box(content) {
                // One quiet Stationly mark for the whole screen, under the
                // layout; see DreamMark. The old screensaver keeps its own.
                val layouts: @Composable () -> Unit = {
                    when {
                        !configRead || (designerOn && stationCount == null) -> Unit
                        fullscreen -> FullscreenBoardLayout(snapshot, sduiStrings, platformNav, growToFit = designerOn)
                        classic -> ClockAndBoardHost(snapshot, clockStyle, sduiStrings, platformNav, growToFit = designerOn)
                        else -> DreamGrid(
                            setup = setup,
                            boards = boards,
                            clockStyle = clockStyle,
                            sduiStrings = sduiStrings,
                            platformNav = platformNav,
                            config = fitConfig,
                        )
                    }
                }
                if (designerOn && configRead && stationCount != null) WithDreamMark { layouts() } else layouts()
            }

            AnimatedVisibility(
                visible = showExit,
                enter = fadeIn(), exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopEnd)
            ) {
                Text(
                    "Done",
                    color = colors.onCanvas.copy(alpha = 0.85f),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(top = 54.dp, end = 20.dp)
                        .background(colors.onCanvas.copy(alpha = 0.10f), RoundedCornerShape(50))
                        .clickable(onClick = onExit)
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                )
            }
        }
    }
    }
}

/**
 * "Clock cluster + departure board" composition — 30:70 landscape split,
 * 35:65 portrait stack (owner-validated ratios; do not change them to fix
 * sizing — fix sizing via [DreamDims]).
 */
@Composable
internal fun ClockAndBoardHost(
    snapshot: DreamSnapshot,
    clockStyle: ClockStyle,
    sduiStrings: Map<String, String>,
    platformNav: PlatformNav,
    /** Fill spare room with more departures; see DreamBoard. Designer only. */
    growToFit: Boolean = false,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // Keep the cluster out of the notch; the fullscreen layout
            // mirrors cutouts symmetrically itself.
            .windowInsetsPadding(WindowInsets.displayCutout),
    ) {
        val isLandscape = maxWidth > maxHeight

        // The device's short edge — same value in either orientation, so
        // rotation doesn't change which device class we render for.
        val shortEdgeDp = minOf(maxWidth, maxHeight).value

        // Responsive scale for everything OTHER than the clock.
        val scale = (shortEdgeDp / 400f).coerceIn(0.85f, 1.50f)
        val dim = DreamDims.fromScreen(scale, shortEdgeDp)

        val hPad = ((if (isLandscape) 28f else 14f) * scale).dp
        val vPad = (22f * scale).dp

        // Cap the content width so tablets don't stretch edge-to-edge.
        val maxContentDp = if (isLandscape) 1400.dp else 800.dp
        val contentMaxWidth = minOf(maxWidth - hPad * 2, maxContentDp)

        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = hPad, vertical = vPad)
                .widthIn(max = contentMaxWidth)
                .fillMaxHeight()
        ) {
            if (isLandscape) {
                LandscapeLayout(snapshot, clockStyle, dim, sduiStrings, platformNav, growToFit)
            } else {
                PortraitLayout(snapshot, clockStyle, dim, sduiStrings, platformNav, growToFit)
            }
        }
    }
}

/**
 * Responsive size set used by every dream composable. All values derive from
 * the device's short edge so a given device produces the same fonts and dial
 * sizes in both orientations.
 */
internal data class DreamDims(
    val titleSize: TextUnit,
    val directionSize: TextUnit,
    val statusSize: TextUnit,
    val labelSize: TextUnit,
    val destSize: TextUnit,
    val platSize: TextUnit,
    val etaSize: TextUnit,
    val minSize: TextUnit,
    val analogClockDp: Dp,
    val digitalTimeSize: TextUnit,
    val boardTextScale: Float,
) {
    companion object {
        fun fromScreen(s: Float, shortEdgeDp: Float): DreamDims {
            val k = s
            // Clock MAXIMUMS — ClockPanel fills its slot up to these caps.
            val digitalMaxSp = (shortEdgeDp * 0.12f + 50f).coerceIn(95f, 170f)
            val analogMaxDp  = (shortEdgeDp * 0.42f).coerceIn(180f, 380f)
            return DreamDims(
                titleSize        = (20f * k).sp,
                directionSize    = (12f * k).sp,
                statusSize       = (12f * k).sp,
                labelSize        = (9f * k).sp,
                destSize         = (15f * k).sp,
                platSize         = (11f * k).sp,
                etaSize          = (22f * k).sp,
                minSize          = (10f * k).sp,
                analogClockDp    = analogMaxDp.dp,
                digitalTimeSize  = digitalMaxSp.sp,
                // Board rows derive directly from shortEdgeDp (NOT the 1.5-capped
                // layout scale) so tablets reach the 1.6× row cap.
                boardTextScale   = (shortEdgeDp / 400f).coerceIn(0.95f, 1.60f),
            )
        }
    }
}

/* ─────────────────────────────────────────────────────────────────────────
 * LAYOUTS — Portrait: top 35% clock cluster / bottom 65% board.
 *           Landscape: left 30% clock cluster / right 70% board.
 * ───────────────────────────────────────────────────────────────────────── */

@Composable
private fun LandscapeLayout(
    snapshot: DreamSnapshot,
    clockStyle: ClockStyle,
    dim: DreamDims,
    sduiStrings: Map<String, String>,
    platformNav: PlatformNav,
    growToFit: Boolean = false,
) {
    val lineColor = lineColorOf(snapshot.selection?.line)
    // Hero through the shared tick layer, sorted by ETA AFTER ticking so it
    // picks the soonest train ACROSS platforms (SQL order goes stale).
    val tickedNextDeparture = StationlyFormatters
        .sortPredictions(rememberTickedPredictions(snapshot.predictions))
        .firstOrNull { it.destination.isNotBlank() && it.eta.isNotBlank() }
    Row(
        modifier = Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // ── Left 30% — clock + date / weather strip (fills its slot).
        Box(
            modifier = Modifier
                .weight(0.30f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            ClockAmbientGlow(lineColor, fitToPanel = growToFit)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ClockPanel(clockStyle, dim)
                Spacer(Modifier.height(18.dp))
                DateAndWeatherStrip(dim)
            }
        }

        // ── Right 70% — summary header + next-train hero + board.
        BoxWithConstraints(
            modifier = Modifier
                .weight(0.70f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            // Board caps at ~75% of the right panel; below that it wraps.
            val boardMaxHeight = maxHeight * 0.75f
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.88f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (snapshot.hasData) {
                    StationHeader(
                        selection = snapshot.selection!!,
                        lineColor = lineColor,
                        isDisrupted = snapshot.isDisrupted,
                        statusLine = snapshot.statusLine,
                        dim = dim,
                    )
                    tickedNextDeparture?.let {
                        NextTrainHero(prediction = it, lineColor = lineColor, dim = dim)
                    }
                    DreamBoard(
                        snapshot = snapshot,
                        platformNav = platformNav,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = boardMaxHeight),
                        textScale = dim.boardTextScale,
                        showHeader = true,
                        sduiStrings = sduiStrings,
                        growToFit = growToFit,
                        fitHeightDp = boardMaxHeight.value,
                    )
                } else {
                    EmptyStatePanel()
                }
            }
        }
    }
}

@Composable
private fun PortraitLayout(
    snapshot: DreamSnapshot,
    clockStyle: ClockStyle,
    dim: DreamDims,
    sduiStrings: Map<String, String>,
    platformNav: PlatformNav,
    growToFit: Boolean = false,
) {
    val lineColor = lineColorOf(snapshot.selection?.line)
    val tickedNextDeparture = StationlyFormatters
        .sortPredictions(rememberTickedPredictions(snapshot.predictions))
        .firstOrNull { it.destination.isNotBlank() && it.eta.isNotBlank() }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // Top 35% — clock + date/weather strip as one cluster.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.35f),
            contentAlignment = Alignment.Center,
        ) {
            ClockAmbientGlow(lineColor, fitToPanel = growToFit)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ClockPanel(clockStyle, dim)
                Spacer(Modifier.height(16.dp))
                DateAndWeatherStrip(dim)
            }
        }

        // Bottom 65% — station + next-train + board.
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.65f),
        ) {
            val boardMaxHeight = maxHeight * 0.65f
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (snapshot.hasData) {
                    StationHeader(
                        selection = snapshot.selection!!,
                        lineColor = lineColor,
                        isDisrupted = snapshot.isDisrupted,
                        statusLine = snapshot.statusLine,
                        dim = dim,
                    )
                    tickedNextDeparture?.let {
                        NextTrainHero(prediction = it, lineColor = lineColor, dim = dim)
                    }
                    DreamBoard(
                        snapshot = snapshot,
                        platformNav = platformNav,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = boardMaxHeight),
                        textScale = dim.boardTextScale,
                        showHeader = true,
                        sduiStrings = sduiStrings,
                        growToFit = growToFit,
                        fitHeightDp = boardMaxHeight.value,
                    )
                } else {
                    EmptyStatePanel()
                }
            }
        }
    }
}
