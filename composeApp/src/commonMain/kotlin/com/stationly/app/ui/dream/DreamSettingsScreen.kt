package com.stationly.app.ui.dream

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import com.stationly.app.ui.dream.designer.clearDesignerPreviews
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.Image
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.platform.ModeIconStore
import com.stationly.app.platform.screensaverIsStartedBySystem
import com.stationly.app.ui.common.MINI_DEPARTURES
import com.stationly.app.ui.common.MiniBoard
import com.stationly.app.ui.common.MiniBoardClock
import com.stationly.app.ui.common.MiniBoardStatus
import com.stationly.app.ui.summary.components.lineColorForTheme
import com.stationly.app.ui.theme.TflAmber
import com.stationly.app.ui.util.HomeConfigCache
import com.stationly.core.model.UserSelection
import com.stationly.core.util.LineShortNames
import com.stationly.core.platform.Platform
import com.stationly.core.service.NetworkModule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.performHaptic
import com.stationly.app.ui.common.pressScale
import com.stationly.app.ui.common.SegmentedRow
import com.stationly.core.model.user.PlatformNav
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import com.stationly.app.ui.dream.designer.DesignerState
import com.stationly.app.ui.dream.designer.DesignerTab
import com.stationly.app.ui.dream.designer.DreamDesigner
import com.stationly.app.ui.dream.designer.DreamSetup
import com.stationly.app.ui.dream.designer.FitConfig
import com.stationly.app.ui.dream.designer.PreviewTurn
import com.stationly.app.ui.dream.designer.DeviceSize
import com.stationly.app.ui.dream.designer.SpaceKind
import com.stationly.core.config.FeatureFlags
import com.stationly.core.config.SduiConfig

/**
 * Screensaver configuration screen — port of Android's
 * `dream/DreamSettingsActivity.kt` Compose content. On Android this is
 * reached from system Settings (the Daydream gear); iOS has no system
 * screensaver surface, so it lives as an in-app route (Profile →
 * Screensaver) with a Start button on top — that button is the iOS stand-in
 * for the system "preview/start" affordance.
 *
 * Layout (Pixel-screensaver-picker inspired): big preview of the active
 * layout, chip selector, theme tiles (hidden for fullscreen — pinned dark),
 * clock-style tiles (hidden for fullscreen), station picker when the user
 * has more than one board.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DreamSettingsScreen(onBack: () -> Unit, onStartDream: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary

    // SDUI string map — cache-first (Android HomeConfigStore parity), then a
    // best-effort network refresh; hardcoded fallbacks keep it functional.
    var strings by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // Nothing is drawn until the cached config is adopted: it carries the
    // `dream.designer` flag, and drawing first would show the old screen for
    // a moment and then swap (as DreamHost waits too).
    var configRead by remember { mutableStateOf(false) }
    // `dream.designer` as it was when the cached config was adopted, latched
    // for as long as this screen is open. The network config adopted a moment
    // later can flip the flag, and the draft below is keyed on it: without the
    // latch an admin toggle mid-edit would swap screens and drop the unsaved
    // draft (PR #111 review). Set in the same step that sets [configRead], so
    // no frame ever reads the flag unlatched (second review, 2026-12-08). The
    // next visit picks up the new value.
    var designerLatch by rememberSaveable { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(Unit) {
        // Adopted, not only read: the served map carries the feature flags
        // (`dream.designer`), and on Android this screen is opened from system
        // Settings, often in a fresh process where nothing else has adopted it.
        HomeConfigCache.load().takeIf { it.isNotEmpty() }?.let { strings = it; SduiConfig.refresh(it) }
        if (designerLatch == null) designerLatch = FeatureFlags.DREAM_DESIGNER in FeatureFlags.on.value
        configRead = true
        runCatching { NetworkModule.sduiApi.getHomeConfig().strings }
            .onSuccess { strings = it; HomeConfigCache.save(it); SduiConfig.refresh(it) }
    }

    var layout     by remember { mutableStateOf(DreamSettings.getLayout()) }
    // Saveable: in the designer these are a draft until Done, and turning
    // the phone rebuilds the screen.
    var theme      by rememberSaveable { mutableStateOf(DreamSettings.getTheme()) }
    var clockStyle by rememberSaveable { mutableStateOf(DreamSettings.getClockStyle()) }
    var stationId  by remember { mutableStateOf(DreamSettings.getStationId()) }
    var platformNav by rememberSaveable { mutableStateOf(DreamSettings.getPlatformNav()) }

    var stations by remember { mutableStateOf<List<UserSelection>>(emptyList()) }
    LaunchedEffect(Unit) {
        stations = withContext(Dispatchers.Default) { Platform.sqlStorage.getAllSelections() }
    }

    // ── The designer (`dream.designer`), docs/SCREENSAVER_DESIGNER_PLAN.md §8 ─
    //
    // With the flag on, the screen below gives way to [DreamDesigner]: the
    // preview fixed at the top, tabs under it, choices as cards that swipe.
    // With it off, this screen is exactly what it was.
    val flags by FeatureFlags.on.collectAsState()
    // Latched above; the live flag only until the latch is set.
    val designerOn = designerLatch ?: (FeatureFlags.DREAM_DESIGNER in flags)
    // The designer works on a draft: nothing is saved until the last step's
    // Done (owner, 2026-12-05: "only save once the user completes all the
    // steps"). Leaving before that keeps the screensaver as it was.
    var setup by rememberSaveable(designerOn, stateSaver = DreamSetupSaver) { mutableStateOf(DreamSettings.getSetup()) }
    var saved by remember { mutableStateOf(false) }
    var pendingExit by remember { mutableStateOf<(() -> Unit)?>(null) }
    LaunchedEffect(saved) {
        if (saved) {
            kotlinx.coroutines.delay(SAVED_BANNER_MS)
            pendingExit?.let { go -> pendingExit = null; go() }
        }
    }
    // Saved, so turning the phone (which rebuilds the screen) keeps the step.
    var tab by rememberSaveable { mutableStateOf(DesignerTab.LAYOUT) }
    // Which way round the window was last seen; null until the first frame.
    var seenWide by rememberSaveable { mutableStateOf<Boolean?>(null) }
    // The turn the user picked, per device size; null means "let the designer
    // pick", which it does from the screen's size (PreviewTurn.smartDefault).
    var turnPicks by remember { mutableStateOf(mapOf<DeviceSize, PreviewTurn?>()) }
    // The saved turn per size, read from storage once per screen, not on
    // every recomposition (third PR #111 review).
    val storedTurns = remember { mutableMapOf<DeviceSize, PreviewTurn?>() }
    // The designer's preview pictures are big; none outlive the screen.
    DisposableEffect(Unit) { onDispose { clearDesignerPreviews() } }
    var selectedSpace by rememberSaveable(designerOn) {
        mutableStateOf(setup.spaces.indexOfFirst { it.spaceKind == SpaceKind.BOARD }.coerceAtLeast(0))
    }
    val fontScale = LocalDensity.current.fontScale
    val fitConfig = remember(strings) { FitConfig.from(strings) }
    val appDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    // No haptic here: the card, chip or switch that called this gave its own.
    fun saveSetup(next: DreamSetup) {
        setup = next.normalised()
        if (designerOn) return
        DreamSettings.setSetup(setup)
        layout = setup.legacyLayout()
        stationId = setup.legacyStationId()
    }
    // Done: everything at once, a moment's "saved", then away.
    fun commitDesign(then: () -> Unit) {
        if (saved) return
        // The old station key holds a stop, not a hub (see setSetup).
        val first = setup.normalised().legacyStationId()
        val stop = first?.let { id -> stations.firstOrNull { it.station == id }?.station ?: stations.firstOrNull { it.groupingId == id }?.station ?: id }
        DreamSettings.setSetup(setup, legacyStationId = stop)
        DreamSettings.setTheme(theme)
        DreamSettings.setClockStyle(clockStyle)
        DreamSettings.setPlatformNav(platformNav)
        layout = setup.legacyLayout()
        stationId = stop
        // The success buzz comes as the banner's check finishes drawing.
        saved = true
        pendingExit = then
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = strings["dream.settings.title"] ?: "Screensaver",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onBackground)
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor    = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { inner ->
        if (!configRead) {
            Box(Modifier.padding(inner).fillMaxSize())
        } else if (designerOn) {
            BoxWithConstraints(Modifier.padding(inner).fillMaxSize()) {
                // The screensaver fills the whole screen, bars and all, so
                // the top bar, status bar and navigation bar are added back.
                val dir = LocalLayoutDirection.current
                val barsW = (inner.calculateLeftPadding(dir) + inner.calculateRightPadding(dir)).value
                val barsH = (inner.calculateTopPadding() + inner.calculateBottomPadding()).value
                val fullW = maxWidth.value + barsW
                val fullH = maxHeight.value + barsH
                val size = DeviceSize.of(fullW, fullH)
                // Turning the phone turns the preview (owner, 2026-12-05: "if I
                // rotate the screen the preview orientation should change").
                // Opening the screen still starts on the smart or saved turn;
                // only a rotation seen while it is open overrides that.
                val windowWide = fullW > fullH
                val followed = if (windowWide) PreviewTurn.LANDSCAPE else PreviewTurn.UPRIGHT
                val rotated = seenWide != null && seenWide != windowWide
                val turn = (if (rotated) followed else null)
                    ?: turnPicks[size]
                    ?: storedTurns.getOrPut(size) { PreviewTurn.fromStored(DreamSettings.getPreviewTurn(size.key)) }
                    ?: PreviewTurn.smartDefault(fullW, fullH)
                LaunchedEffect(windowWide) {
                    if (seenWide != null && seenWide != windowWide) {
                        turnPicks = turnPicks + (size to followed)
                        DreamSettings.setPreviewTurn(size.key, followed.name)
                    }
                    seenWide = windowWide
                }
                DreamDesigner(
                    state = DesignerState(setup, theme, clockStyle, platformNav),
                    options = remember(stations) { dreamStationOptions(stations) },
                    strings = strings,
                    accent = accent,
                    windowW = fullW,
                    windowH = fullH,
                    tab = tab,
                    onTab = { tab = it },
                    turn = turn,
                    onTurn = {
                        turnPicks = turnPicks + (size to it)
                        DreamSettings.setPreviewTurn(size.key, it.name)
                    },
                    selectedSpace = selectedSpace,
                    onSelectSpace = { selectedSpace = it },
                    fontScale = fontScale,
                    config = fitConfig,
                    systemDark = appDark,
                    onSetup = { saveSetup(it) },
                    onTheme = { performHaptic(HapticType.SELECTION); theme = it },
                    onClockStyle = { performHaptic(HapticType.SELECTION); clockStyle = it },
                    onPlatformNav = { platformNav = it },
                    onStart = if (screensaverIsStartedBySystem) null else { { commitDesign(onStartDream) } },
                    onDone = { commitDesign(onBack) },
                    systemNote = if (screensaverIsStartedBySystem) {
                        strings["dream.settings.whenitshows"]
                            ?: ("Your screensaver appears on its own while the phone " +
                                "is charging or docked, or idle on the lock screen. " +
                                "Which of those is up to you, in Settings, Display, Screen saver.")
                    } else null,
                )
                DesignSaved(
                    visible = saved,
                    title = strings["dream.designer.saved.title"] ?: "Your screensaver is set",
                    body = if (screensaverIsStartedBySystem)
                        strings["dream.designer.saved.body"] ?: "Charge or dock your phone and it will be there, your stations live at a glance."
                    else strings["dream.designer.saved.body.start"] ?: "Start it any time from here, your stations live at a glance.",
                    accent = accent,
                    onSkip = { pendingExit?.let { go -> pendingExit = null; go() } },
                )
            }
            return@Scaffold
        }
        Column(
            modifier = Modifier
                .padding(inner)
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // ── Big preview of the active layout ────────────────────
                //
                // The station name in it is the REAL one — whichever board the
                // picker at the bottom of this screen has selected, or the
                // first if it is on Auto. The departures under it are not (see
                // MINI_DEPARTURES); the name is what the picker changes, so it is
                // the one thing the preview has to answer honestly.
                BigLayoutPreview(
                    layout = layout,
                    theme = theme,
                    clockStyle = clockStyle,
                    stationName = stations.firstOrNull { it.station == stationId }?.stationName
                        ?: stations.firstOrNull()?.stationName
                        ?: "Stationly",
                )

                // ── Start button, or the sentence that replaces it ──────
                //
                // iOS has no system screensaver, so the app is the only thing
                // that can present one and this button is the whole entry
                // point. Android's is a system service the OS starts, and the
                // Android build arrives on this screen FROM system Settings —
                // so a button there is either a lie or a round trip back to
                // where they just were. See screensaverIsStartedBySystem.
                if (screensaverIsStartedBySystem) {
                    Text(
                        text = strings["dream.settings.whenitshows"]
                            ?: "Your screensaver appears on its own while the phone " +
                            "is charging or docked, or idle on the lock screen. " +
                            "Which of those is up to you, in Settings → Display → " +
                            "Screen saver.",
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                } else {
                    Button(
                        onClick = onStartDream,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor   = MaterialTheme.colorScheme.onPrimary,
                        ),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.fillMaxWidth().height(52.dp),
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            strings["dream.settings.start"] ?: "Start screensaver",
                            fontWeight = FontWeight.Bold, fontSize = 15.sp
                        )
                    }
                }

                // ── Layout chips ────────────────────────────────────────
                LayoutChipRow(
                    selected = layout,
                    accent = accent,
                    strings = strings,
                    onPick = {
                        performHaptic(HapticType.SELECTION)
                        layout = it
                        DreamSettings.setLayout(it)
                    },
                )

                // ── Theme picker (hidden for fullscreen — pinned dark) ──
                if (layout != DreamLayout.FULLSCREEN_BOARD) {
                    Section(label = strings["dream.settings.section.theme"] ?: "Theme") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            DreamTheme.entries.forEach { t ->
                                ThemeTile(
                                    theme = t,
                                    selected = t == theme,
                                    accent = accent,
                                    strings = strings,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        performHaptic(HapticType.SELECTION)
                                        theme = t
                                        DreamSettings.setTheme(t)
                                    },
                                )
                            }
                        }
                    }
                }

                // ── Clock style (only for clock-and-board) ──────────────
                if (layout == DreamLayout.CLOCK_AND_BOARD) {
                    Section(label = strings["dream.settings.section.clock"] ?: "Clock style") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            ClockStyle.entries.forEach { style ->
                                ClockStyleTile(
                                    style = style,
                                    selected = style == clockStyle,
                                    accent = accent,
                                    strings = strings,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        performHaptic(HapticType.SELECTION)
                                        clockStyle = style
                                        DreamSettings.setClockStyle(style)
                                    },
                                )
                            }
                        }
                    }
                }

                // ── How platforms are reached ───────────────────────────
                //
                // The old screensaver (designer off) keeps its choice, exactly
                // as it was. The designer's boards turn their own pages, so it
                // has no such choice.
                Section(label = strings["dream.settings.section.platforms"] ?: "Platforms") {
                    SegmentedRow(
                        options = PlatformNav.entries,
                        selected = platformNav,
                        onSelect = {
                            platformNav = it
                            DreamSettings.setPlatformNav(it)
                        },
                        label = { it.label },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = when (platformNav) {
                            PlatformNav.SCROLL ->
                                "Every platform in one list. You'll need to reach over and " +
                                    "scroll to see past the first few."
                            PlatformNav.STEP ->
                                "One platform at a time, with an arrow either side of its " +
                                    "name. A station with one platform shows it without the arrows."
                        },
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }

                // ── Station picker (only when there is a choice to make) ─
                //
                // `dreamStationOptions`, not the raw board list. The setting is
                // one naptan, so one row per naptan: listing boards drew a row
                // per line per direction, all named the same, all writing the
                // same value, all lighting up together.
                // The old screen's picker: one per stop, exactly as it was.
                val stationOptions = remember(stations) { dreamStationOptions(stations, byHub = false) }
                if (stationOptions.size > 1) {
                    Section(label = strings["dream.settings.section.station"] ?: "Station to display") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            StationPickCard(
                                title    = strings["dream.settings.station.auto.title"]    ?: "Auto",
                                subtitle = strings["dream.settings.station.auto.subtitle"] ?: "Match the top board on your home screen",
                                lineColor = accent.copy(alpha = 0.55f),
                                selected = stationId == null,
                                accent = accent,
                                onClick = {
                                    performHaptic(HapticType.SELECTION)
                                    stationId = null
                                    DreamSettings.setStationId(null)
                                },
                            )
                            stationOptions.forEach { option ->
                                StationPickCard(
                                    mode = option.mode,
                                    title = option.name,
                                    // The row describes the STATION, so it
                                    // names every line there. The old subtitle
                                    // named one board's line and direction,
                                    // which was wrong for every row after the
                                    // first — and through LineShortNames, not a
                                    // raw title-case, which is what put "Dlr"
                                    // on every DLR header.
                                    subtitle = LineShortNames.listLines(option.lines)
                                        .ifBlank { option.mode.replaceFirstChar { c -> c.uppercase() } },
                                    lineColor = lineColorForTheme(
                                        option.lines.firstOrNull(),
                                        MaterialTheme.colorScheme.background.luminance() < 0.5f,
                                    ).let { c -> if (c == TflAmber) accent else c },
                                    selected = stationId == option.stationId,
                                    accent = accent,
                                    onClick = {
                                        performHaptic(HapticType.SELECTION)
                                        stationId = option.stationId
                                        DreamSettings.setStationId(option.stationId)
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/* ── SECTION wrapper — small uppercase label above a content block ──────── */

@Composable
private fun Section(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = label.uppercase(),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 2.sp,
        )
        content()
    }
}

/* ── BIG LAYOUT PREVIEW — 16:9 mock of the active layout ────────────────── */

@Composable
private fun BigLayoutPreview(
    layout: DreamLayout,
    theme: DreamTheme,
    clockStyle: ClockStyle,
    stationName: String,
) {
    val previewIsDark = when {
        layout == DreamLayout.FULLSCREEN_BOARD -> true
        theme == DreamTheme.DARK               -> true
        theme == DreamTheme.LIGHT              -> false
        else /* SYSTEM */ -> MaterialTheme.colorScheme.background.luminance() < 0.5f
    }
    val canvasColor   = if (previewIsDark) DarkDreamColors.canvas   else LightDreamColors.canvas
    val onCanvasColor = if (previewIsDark) DarkDreamColors.onCanvas else LightDreamColors.onCanvas
    val previewAccent = if (previewIsDark) DarkDreamColors.brandAccent else LightDreamColors.brandAccent

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f),
        shape = RoundedCornerShape(20.dp),
        color = canvasColor,
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f),
        ),
        tonalElevation = 0.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when (layout) {
                DreamLayout.CLOCK_AND_BOARD ->
                    BigClockBoardPreview(previewAccent, onCanvasColor, clockStyle, stationName)
                DreamLayout.FULLSCREEN_BOARD ->
                    BigFullscreenPreview(stationName)
            }
        }
    }
}

@Composable
private fun BigClockBoardPreview(
    accent: Color,
    onCanvas: Color,
    clockStyle: ClockStyle,
    stationName: String,
) {
    Row(
        modifier = Modifier.fillMaxSize().padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Left 30% — clock cluster, mirrors the chosen ClockStyle. Same split
        // the real DreamHost uses.
        Column(
            modifier = Modifier.weight(0.30f).fillMaxHeight(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (clockStyle) {
                ClockStyle.DIGITAL -> Text(
                    text = "08:42",
                    color = accent,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 28.sp,
                    letterSpacing = (-1.2).sp,
                )
                ClockStyle.ANALOG -> PreviewAnalogClock(accent, onCanvas, size = 64.dp)
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Mon 18",
                color = onCanvas.copy(alpha = 0.65f),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "12°",
                color = onCanvas.copy(alpha = 0.65f),
                fontSize = 10.sp,
            )
        }
        // Right 70% — the board itself.
        PreviewBoard(
            stationName = stationName,
            rowCount = 3,
            showClock = false,
            modifier = Modifier.weight(0.70f).fillMaxHeight(),
        )
    }
}

@Composable
private fun BigFullscreenPreview(stationName: String) {
    PreviewBoard(
        stationName = stationName,
        rowCount = 4,
        showClock = true,
        modifier = Modifier.fillMaxSize().padding(12.dp),
    )
}

/**
 * A real departure board, in miniature.
 *
 * This used to be four grey [Box]es of decreasing width. They said "something
 * goes here" when the question the screen is asking is "which of these two
 * layouts do you want" — and you cannot answer that from placeholder bars,
 * because what actually differs between the layouts is how much BOARD you get
 * and where the clock sits relative to it.
 *
 * The board itself is [MiniBoard], shared with the station card's layout picker:
 * two previews of the same board that disagreed about what is on it would look
 * like two different products. What this adds is the part that is specific to
 * the dream — the status strip, and the clock the fullscreen layout carries
 * inside the board while the cluster layout has its own on the left.
 */
@Composable
private fun PreviewBoard(
    stationName: String,
    rowCount: Int,
    showClock: Boolean,
    modifier: Modifier = Modifier,
) {
    MiniBoard(
        modifier = modifier,
        header = stationName,
        departures = MINI_DEPARTURES.take(rowCount),
    ) {
        Spacer(Modifier.weight(1f))
        MiniBoardStatus()
        if (showClock) MiniBoardClock()
    }
}

/* ── LAYOUT CHIP ROW ────────────────────────────────────────────────────── */

@Composable
private fun LayoutChipRow(
    selected: DreamLayout,
    accent: Color,
    strings: Map<String, String>,
    onPick: (DreamLayout) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DreamLayout.entries.forEach { l ->
                LayoutChip(
                    selected = l == selected,
                    accent = accent,
                    label = strings["dream.settings.layout.${l.storedAs}.name"]
                        ?: l.displayName,
                    modifier = Modifier.weight(1f),
                    onClick = { onPick(l) },
                )
            }
        }
        Text(
            text = strings["dream.settings.layout.${selected.storedAs}.desc"]
                ?: selected.description,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
            fontSize = 12.sp,
            lineHeight = 16.sp,
        )
    }
}

@Composable
private fun LayoutChip(
    selected: Boolean,
    accent: Color,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        if (selected) accent
        else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f),
        label = "chip_border",
    )
    val borderWidth by animateDpAsState(
        if (selected) 2.dp else 1.dp,
        label = "chip_border_width",
    )
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) accent.copy(alpha = 0.10f)
                else MaterialTheme.colorScheme.surface,
            )
            .border(borderWidth, borderColor, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = label,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurface,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/* ── THEME TILE — mini board mockup rendered in that theme ──────────────── */

@Composable
internal fun ThemeTile(
    theme: DreamTheme,
    selected: Boolean,
    accent: Color,
    strings: Map<String, String>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        if (selected) accent
        else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
        label = "theme_border",
    )
    val borderWidth by animateDpAsState(
        if (selected) 2.dp else 1.dp,
        label = "theme_border_width",
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) accent.copy(alpha = 0.06f)
                else MaterialTheme.colorScheme.surface,
            )
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ThemeMockup(theme = theme)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = strings["dream.settings.theme.${theme.storedAs}"]
                    ?: theme.displayName,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                softWrap = false,
            )
            if (selected) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

/**
 * Mini board mockup in the given theme. SYSTEM splits light/dark halves so
 * the user sees both states at once.
 */
@Composable
private fun ThemeMockup(theme: DreamTheme) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 10f)
            .clip(RoundedCornerShape(8.dp))
            .border(
                1.dp,
                MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
                RoundedCornerShape(8.dp),
            ),
    ) {
        when (theme) {
            DreamTheme.LIGHT  -> MiniBoardMockup(canvas = LightDreamColors.canvas, accent = LightDreamColors.brandAccent)
            DreamTheme.DARK   -> MiniBoardMockup(canvas = DarkDreamColors.canvas,  accent = DarkDreamColors.brandAccent)
            DreamTheme.SYSTEM -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        MiniBoardMockup(canvas = LightDreamColors.canvas, accent = LightDreamColors.brandAccent, halfMode = true)
                    }
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        MiniBoardMockup(canvas = DarkDreamColors.canvas, accent = DarkDreamColors.brandAccent, halfMode = true)
                    }
                }
            }
        }
    }
}

/**
 * A lit row, abstracted to a bar.
 *
 * Only for the theme and clock-style tiles, which are ~40dp square. Real
 * departure text is illegible at that size, and the question those tiles ask is
 * about the canvas AROUND the board, not the board. The big preview above shows
 * actual departures — see [PreviewBoard].
 */
@Composable
private fun MiniBar(widthFraction: Float, alpha: Float, color: Color, heightDp: Dp) {
    Box(
        modifier = Modifier
            .fillMaxWidth(widthFraction)
            .height(heightDp)
            .clip(RoundedCornerShape(1.dp))
            .background(color.copy(alpha = alpha))
    )
}

@Composable
private fun MiniBoardMockup(canvas: Color, accent: Color, halfMode: Boolean = false) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(canvas)
            .padding(if (halfMode) 4.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFF080808))
                .border(0.7.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                .padding(if (halfMode) 2.dp else 4.dp),
            verticalArrangement = Arrangement.spacedBy(1.5.dp),
        ) {
            MiniBar(widthFraction = 0.75f, alpha = 0.95f, color = accent, heightDp = 2.5.dp)
            Spacer(Modifier.height(1.dp))
            repeat(if (halfMode) 2 else 3) {
                MiniBar(widthFraction = 1f, alpha = 0.55f, color = accent, heightDp = 2.dp)
            }
        }
    }
}

/* ── CLOCK STYLE TILE ───────────────────────────────────────────────────── */

@Composable
internal fun ClockStyleTile(
    style: ClockStyle,
    selected: Boolean,
    accent: Color,
    strings: Map<String, String>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val borderColor by animateColorAsState(
        if (selected) accent else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
        label = "clock_tile_border",
    )
    val borderWidth by animateDpAsState(
        if (selected) 2.dp else 1.dp,
        label = "clock_tile_border_width",
    )

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface)
            .border(borderWidth, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (style) {
                ClockStyle.DIGITAL -> Text(
                    text = "08:42",
                    color = accent,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Black,
                    fontSize = 30.sp,
                    letterSpacing = (-1.5).sp,
                    maxLines = 1,
                    softWrap = false,
                )
                ClockStyle.ANALOG -> MiniAnalogClock(accent)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = strings["dream.settings.clock.${style.storedAs}"]
                    ?: style.displayName,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (selected) {
                Spacer(Modifier.width(8.dp))
                SelectedTick(accent, size = 16.dp)
            }
        }
    }
}

@Composable
private fun PreviewAnalogClock(accent: Color, onCanvas: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f
        val r = (this.size.minDimension / 2f) - 2.dp.toPx()
        drawCircle(accent, r, Offset(cx, cy), style = Stroke(2.dp.toPx()))
        val hourAngle = (-PI / 2 + PI / 6).toFloat()
        drawLine(
            color = accent,
            start = Offset(cx, cy),
            end = Offset(cx + cos(hourAngle) * r * 0.5f, cy + sin(hourAngle) * r * 0.5f),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        val minuteAngle = (-PI / 2 + PI * 1.4).toFloat()
        drawLine(
            color = onCanvas.copy(alpha = 0.90f),
            start = Offset(cx, cy),
            end = Offset(cx + cos(minuteAngle) * r * 0.78f, cy + sin(minuteAngle) * r * 0.78f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(accent, 2.5.dp.toPx(), Offset(cx, cy))
    }
}

@Composable
private fun MiniAnalogClock(accent: Color) {
    val handFg = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
    Canvas(modifier = Modifier.size(72.dp)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = (size.minDimension / 2f) - 3.dp.toPx()
        drawCircle(accent, r, Offset(cx, cy), style = Stroke(2.dp.toPx()))
        val hourAngle = (-PI / 2 + PI / 6).toFloat()
        drawLine(
            color = accent,
            start = Offset(cx, cy),
            end = Offset(cx + cos(hourAngle) * r * 0.5f, cy + sin(hourAngle) * r * 0.5f),
            strokeWidth = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
        )
        val minuteAngle = (-PI / 2 + PI * 1.4).toFloat()
        drawLine(
            color = handFg,
            start = Offset(cx, cy),
            end = Offset(cx + cos(minuteAngle) * r * 0.78f, cy + sin(minuteAngle) * r * 0.78f),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round,
        )
        drawCircle(accent, 2.5.dp.toPx(), Offset(cx, cy))
    }
}

/* ── STATION CARD — row with a line-colour dot ──────────────────────────── */

@Composable
private fun StationPickCard(
    title: String,
    subtitle: String,
    lineColor: Color,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
    /**
     * The transport mode, when this row is a real station.
     *
     * Null on the "Auto" row, which is not a station and has no roundel to
     * draw — it falls back to the line dot, which is the accent there.
     */
    mode: String? = null,
) {
    val borderColor by animateColorAsState(
        if (selected) accent.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.05f),
        label = "station_border",
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) accent.copy(alpha = 0.06f) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                // `pressScale`, not a bare `clickable`: Material's ripple is
                // the loudest tell that a Compose app is not a native one, and
                // every other card in the app shrinks instead. The haptic is
                // fired by the caller here, which knows this is a SELECTION.
                .pressScale(onClick = onClick, haptic = null)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The backend's own roundel for this mode — the same cached bitmap
            // the home card, the station list, the widget config and the widget
            // itself draw, so a station looks like itself on every surface a
            // user can configure it from. The line dot stays as the fallback
            // (and as the whole of the "Auto" row, which is not a station).
            val icon = mode?.let { m -> remember(m) { ModeIconStore.cachedIconBitmap(m) } }
            if (icon != null) {
                Image(bitmap = icon, contentDescription = null, modifier = Modifier.size(22.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(lineColor)
                        .border(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f), CircleShape)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                    fontSize = 12.sp,
                )
            }
            if (selected) SelectedTick(accent)
        }
    }
}

@Composable
private fun SelectedTick(accent: Color, size: Dp = 22.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(accent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Filled.Check,
            contentDescription = "Selected",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(size - 8.dp),
        )
    }
}

/** How long the "set" moment shows before the designer closes (a tap closes it sooner). */
private const val SAVED_BANNER_MS = 2_600L

private val DreamSetupSaver = androidx.compose.runtime.saveable.Saver<DreamSetup, String>(
    save = { it.toJson() },
    restore = { DreamSetup.fromJson(it) },
)

/**
 * The design is saved (owner, 2026-12-05: "a big banner, your screensaver is
 * configured, and when it will be there, with proper haptics"). The screen
 * dims, a ring pops in and its check draws itself, with a success haptic as
 * it lands; then the designer closes on its own. A tap anywhere closes it
 * sooner.
 */
@Composable
private fun DesignSaved(visible: Boolean, title: String, body: String, accent: Color, onSkip: () -> Unit) {
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(180)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(160)),
    ) {
        val pop = remember { androidx.compose.animation.core.Animatable(0.6f) }
        val draw = remember { androidx.compose.animation.core.Animatable(0f) }
        val words = remember { androidx.compose.animation.core.Animatable(0f) }
        LaunchedEffect(Unit) {
            pop.animateTo(1f, androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 500f))
        }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(140)
            draw.animateTo(1f, androidx.compose.animation.core.tween(360, easing = androidx.compose.animation.core.FastOutSlowInEasing))
            performHaptic(HapticType.SUCCESS)
        }
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(260)
            words.animateTo(1f, androidx.compose.animation.core.tween(280))
        }
        Box(
            Modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .clickable(interactionSource = null, indication = null, onClick = onSkip),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                Modifier.widthIn(max = 420.dp).padding(horizontal = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(96.dp).graphicsLayer { scaleX = pop.value; scaleY = pop.value }
                        .clip(CircleShape).background(accent),
                    contentAlignment = Alignment.Center,
                ) {
                    val ink = MaterialTheme.colorScheme.onPrimary
                    Canvas(Modifier.size(44.dp)) {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(size.width * 0.12f, size.height * 0.54f)
                            lineTo(size.width * 0.40f, size.height * 0.80f)
                            lineTo(size.width * 0.90f, size.height * 0.22f)
                        }
                        val measure = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
                        val part = androidx.compose.ui.graphics.Path()
                        measure.getSegment(0f, measure.length * draw.value, part, true)
                        drawPath(part, ink, style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                    }
                }
                Spacer(Modifier.height(28.dp))
                Text(
                    title,
                    fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = words.value; translationY = (1f - words.value) * 12.dp.toPx() },
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    body,
                    fontSize = 16.sp, lineHeight = 23.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.graphicsLayer { alpha = words.value; translationY = (1f - words.value) * 16.dp.toPx() },
                )
            }
        }
    }
}
