package com.stationly.app.ui.dream.designer

import androidx.compose.runtime.saveable.rememberSaveable
import com.stationly.app.ui.dream.canonicalStationIds
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.mutableStateMapOf
import com.stationly.app.ui.dream.LocalBoardPages
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.ModeIconStore
import com.stationly.app.platform.performHaptic
import com.stationly.app.ui.common.pressScale
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import com.stationly.app.ui.common.MINI_DEPARTURES
import com.stationly.app.ui.common.MiniBoard
import com.stationly.app.ui.common.SegmentedRow
import com.stationly.app.ui.dream.ClockStyle
import com.stationly.app.ui.dream.ClockStyleTile
import com.stationly.app.ui.dream.DarkDreamColors
import com.stationly.app.ui.dream.DreamStationOption
import com.stationly.app.ui.dream.DreamTheme
import com.stationly.app.ui.dream.LightDreamColors
import com.stationly.app.ui.dream.ThemeTile
import com.stationly.app.ui.dream.resolveBoardStations
import com.stationly.core.model.user.PlatformNav
import com.stationly.core.util.LineShortNames
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * The screensaver designer (plan §8), as one screen:
 *
 *   - the preview, always on screen, so every choice shows at once (owner,
 *     2026-12-05: "the preview is quickly visible no matter what settings user
 *     choose"). It is the real screensaver made small (DreamScaleModel.kt);
 *   - the layouts as a carousel of those previews (LayoutCarousel.kt), then
 *     the later steps under the same preview, shrunk to the top.
 *
 * Shown by DreamSettingsScreen while `dream.designer` is on. Every word is
 * served (`dream.designer.*`), with the text here as the fallback.
 */

/** Which way round the screensaver is being designed for. */
enum class PreviewTurn {
    LANDSCAPE, UPRIGHT;

    companion object {
        /**
         * The way round this device most likely shows its screensaver, before
         * the user says otherwise (owner, 2026-12-05: "be smart").
         *
         * A phone charges standing up on a stand or lying by the bed, and a
         * board reads best tall there: upright. A tablet or an open foldable
         * sits on a stand or a dock like a small TV: on its side. Which way
         * the phone is held while the settings are open says nothing about
         * the stand, so the window's shape is not used, only its size.
         */
        fun smartDefault(windowW: Float, windowH: Float): PreviewTurn =
            if (DeviceSize.of(windowW, windowH) == DeviceSize.LARGE) LANDSCAPE else UPRIGHT

        fun fromStored(value: String?): PreviewTurn? = entries.firstOrNull { it.name == value }
    }
}

/**
 * Phone sized or bigger, by the shorter side of the window: 600 dp is
 * Android's own line between a phone and a tablet, and an open foldable is
 * past it. A turn the user picks is kept per size, so turning the preview on
 * the folded phone is not what the open one starts on.
 */
enum class DeviceSize(val key: String) {
    PHONE("phone"), LARGE("large");

    companion object {
        fun of(windowW: Float, windowH: Float): DeviceSize =
            if (minOf(windowW, windowH) >= 600f) LARGE else PHONE
    }
}

enum class DesignerTab { LAYOUT, SHAPE, SPACES, STYLE }

/**
 * The screen the screensaver will run on, in dp, as the settings screen
 * measured it, turned the way the user is designing for. The dream pads the
 * edges by 12 dp; so does this.
 */
data class DesignScreen(val widthDp: Float, val heightDp: Float) {
    val ratio: Float get() = (widthDp / heightDp.coerceAtLeast(1f)).coerceIn(0.4f, 2.6f)

    companion object {
        fun of(windowW: Float, windowH: Float, turn: PreviewTurn): DesignScreen {
            val long = maxOf(windowW, windowH) - 24f
            val short = minOf(windowW, windowH) - 24f
            return if (turn == PreviewTurn.LANDSCAPE) DesignScreen(long, short) else DesignScreen(short, long)
        }
    }
}

private fun str(strings: Map<String, String>, key: String, fallback: String) = strings["dream.designer.$key"] ?: fallback

/** The name a board space will show: the chosen station, or the one it will get. */
fun previewStationNames(setup: DreamSetup, options: List<DreamStationOption>): Map<Int, String?> {
    val boardIdx = boardSlots(setup.spaces)
    val resolved = resolveBoardStations(
        canonicalStationIds(setup.spaces.filter { it.spaceKind == SpaceKind.BOARD }.map { it.stationId }, options),
        options.map { it.stationId },
    )

    return boardIdx.mapValues { (_, b) -> resolved.getOrNull(b)?.let { id -> options.firstOrNull { it.stationId == id }?.name } }
}

/**
 * [setup] with every board's station as the picker names it (its hub). A
 * setup carried over from the old screensaver holds a stop's code; picking
 * that station's hub for another space must find and clear it there, which
 * [DreamSetupEdits.withSpace] does by id (code review, 2026-12-07).
 */
fun canonicalSetup(setup: DreamSetup, options: List<DreamStationOption>): DreamSetup {
    if (options.isEmpty()) return setup
    val spaces = setup.spaces.map { s ->
        if (s.spaceKind != SpaceKind.BOARD || s.stationId == null) s
        else s.copy(stationId = canonicalStationIds(listOf(s.stationId), options).single())
    }
    return if (spaces == setup.spaces) setup else setup.copy(spaces = spaces)
}

/** Everything the designer shows and changes. One value, so the screen has one source of truth. */
data class DesignerState(
    val setup: DreamSetup,
    val theme: DreamTheme,
    val clockStyle: ClockStyle,
    val platformNav: PlatformNav,
)

/**
 * The whole designer, as steps with Next and Back (owner, 2026-12-05):
 *
 *   1. Layout: the previews fill the screen as a carousel to swipe through,
 *      every layout and last "Design yours".
 *   2. Shape (Design yours only), then Stations, then Style: the picked layout
 *      shrinks into a smaller preview that stays at the top, and the step's
 *      choices sit under it.
 *
 * Night dimming was dropped (owner, 2026-12-05: "a lot of the devices already
 * have it"); a setup saved with it still reads.
 *
 * [onStart] is the in-app Start (iOS); null where the system starts the
 * screensaver (Android), and [systemNote] says how instead. [onDone] leaves.
 */
@Composable
fun DreamDesigner(
    state: DesignerState,
    options: List<DreamStationOption>,
    strings: Map<String, String>,
    accent: Color,
    windowW: Float,
    windowH: Float,
    tab: DesignerTab,
    onTab: (DesignerTab) -> Unit,
    turn: PreviewTurn,
    onTurn: (PreviewTurn) -> Unit,
    selectedSpace: Int,
    onSelectSpace: (Int) -> Unit,
    fontScale: Float,
    config: FitConfig,
    systemDark: Boolean,
    onSetup: (DreamSetup) -> Unit,
    onTheme: (DreamTheme) -> Unit,
    onClockStyle: (ClockStyle) -> Unit,
    onPlatformNav: (PlatformNav) -> Unit,
    onStart: (() -> Unit)?,
    onDone: () -> Unit,
    systemNote: String?,
    modifier: Modifier = Modifier,
) {
    val setup = state.setup
    val screen = DesignScreen.of(windowW, windowH, turn)
    val dark = when {
        setup.layoutId == DreamLayouts.ONE_BOARD -> true
        state.theme == DreamTheme.DARK -> true
        state.theme == DreamTheme.LIGHT -> false
        else -> systemDark
    }
    val space = selectedSpace.coerceIn(0, (setup.spaces.size - 1).coerceAtLeast(0))
    // Shaping is a step only for the user's own layout.
    val custom = setup.layoutId == DreamLayouts.CUSTOM
    val steps = if (custom) DesignerTab.entries else DesignerTab.entries - DesignerTab.SHAPE
    val stepIndex = steps.indexOf(tab).coerceAtLeast(0)
    val picking = tab == DesignerTab.LAYOUT
    fun go(to: DesignerTab) { if (to != tab) onTab(to) }
    // A step this layout does not have (Shape, after the setup stopped being
    // the user's own) moves on to the next one rather than being stood on.
    LaunchedEffect(tab, custom) { if (tab !in steps) onTab(DesignerTab.SPACES) }
    // Stations as the picker names them, once the user's stations are known.
    // Keyed on the setup too: it is a no-op once done, and a change made in
    // the same frame (the first layout taken on opening) must not undo it.
    LaunchedEffect(options, setup) { canonicalSetup(setup, options).let { if (it != setup) onSetup(it) } }
    // Back steps back before it leaves the screen.
    @OptIn(ExperimentalComposeUiApi::class)
    BackHandler(enabled = !picking) {
        performHaptic(HapticType.SELECTION)
        go(steps[(stepIndex - 1).coerceAtLeast(0)])
    }

    // Every layout (owner, 2026-12-05: "all the options"), the ones that are
    // tight on this screen saying so under them, then the user's own.
    // A few layouts, only as many stations as the user has, then their own.
    val stations = options.size
    val offered = remember(setup.customRows, setup.layoutId, screen.ratio > 1f, stations) {
        DreamLayouts.picksFor(ScreenShape.of(screen.widthDp, screen.heightDp), stations, keep = setup.layoutId) +
            DreamLayouts.custom(setup.customRows ?: DreamLayouts.customStart(stations))
    }
    // Customising always opens on the first layout, not on the one saved
    // (owner, 2026-12-07: it opened at the end, on Design yours). The draft
    // follows the card in the middle once the user moves it (see below);
    // nothing is saved until Done. Once per visit: turning the phone or
    // coming back to this step keeps where the user is.
    var opened by rememberSaveable { mutableStateOf(false) }
    val pager = rememberPagerState(initialPage = 0) { offered.size }
    var liveId by remember { mutableStateOf(if (opened) setup.layoutId else offered.first().id) }
    LaunchedEffect(setup.layoutId) { if (opened) liveId = setup.layoutId }
    // Turning changes what is offered: stay on the layout in the middle.
    LaunchedEffect(offered.map { it.id }) {
        if (!opened) return@LaunchedEffect
        val i = offered.indexOfFirst { it.id == liveId }
        if (i >= 0 && i != pager.currentPage) pager.scrollToPage(i)
    }
    // Stations seen while browsing layouts, so going to one board and back
    // keeps the other three.
    var pool by remember { mutableStateOf(DreamSetupEdits.mergePool(setup, emptyList())) }
    LaunchedEffect(setup.spaces) { pool = DreamSetupEdits.mergePool(setup, pool) }
    fun commit(def: DreamLayoutDef) {
        if (def.id == setup.layoutId) return
        onSelectSpace(0)
        onSetup(DreamSetupEdits.withLayoutKeeping(setup, def, pool))
    }
    // Opening only marks the visit. It no longer puts the first card into the
    // draft: someone who opened the designer, changed only the theme and
    // tapped Done had their saved layout replaced (final PR #111 review). The
    // carousel still opens on the first card (owner, 2026-12-07); a layout
    // goes into the draft only when it is swiped to, tapped, or carried on
    // from with the forward arrow.
    LaunchedEffect(Unit) { opened = true }

    // Stations whose board turns through pages in the layout in the middle,
    // as the boards themselves report it: a space too small to show them at
    // once is said, not hidden (owner, 2026-12-05).
    val turns = remember(turn) { mutableStateMapOf<String, Int>() }

    val springy = spring<Float>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)
    val focus by animateFloatAsState(if (picking) 1f else 0f, springy, label = "carousel_focus")

    BoxWithConstraints(modifier.fillMaxSize()) {
    // A window wider than tall puts the preview on the left and the steps on
    // the right, and the preview keeps its size there.
    val wide = maxWidth > maxHeight * 1.2f
    // The carousel is as tall as its middle preview needs, up to 60% of the
    // window; while picking, it floats in the middle of the free space, and
    // Next glides it up to the top as it shrinks.
    val maxStage = if (wide) maxHeight.value - 16f else (maxHeight.value * 0.68f).coerceAtLeast(220f)
    val fitW = minOf(maxWidth.value * (if (wide) 0.56f else 1f) * 0.80f, (maxStage - 24f) * screen.ratio)
    val fullH = if (wide) maxStage else (fitW / screen.ratio + 24f).coerceAtMost(maxStage)
    val smallH = if (wide) fullH else (maxHeight.value * 0.30f).coerceIn(170f, 300f).coerceAtMost(fullH)
    val stageH by animateFloatAsState(if (picking) fullH else smallH, springy, label = "stage_h")
    // Title, dots and buttons take about 190 dp under the carousel.
    val floatTop = if (wide) 0f else ((maxHeight.value - fullH - 170f) / 2f).coerceAtLeast(0f)
    val topGap by animateFloatAsState(if (picking) floatTop else 0f, springy, label = "stage_top")

    // Tapping the layout in the middle, while choosing, takes it, as Next
    // does (owner, 2026-12-05): Design yours goes to shaping, the rest to
    // stations. A card off to the side is only swiped to.
    fun tapToChoose(def: DreamLayoutDef, isCurrent: Boolean): Modifier =
        if (!picking || !isCurrent) Modifier
        else Modifier.clickable(
            interactionSource = null, indication = null,
            onClick = {
                performHaptic(HapticType.TAP)
                commit(def)
                go(if (def.id == DreamLayouts.CUSTOM) DesignerTab.SHAPE else DesignerTab.SPACES)
            },
        )

    // On a wide screen, Design yours' rows are columns (DreamLayouts.custom).
    val sideways = ScreenShape.of(screen.widthDp, screen.heightDp) == ScreenShape.WIDE

    val stage: @Composable () -> Unit = {
        LayoutCarousel(
            state = pager,
            layouts = offered,
            screen = screen,
            heightDp = stageH,
            fullHeightDp = fullH,
            focus = focus,
            onCentre = { liveId = it.id },
            onSettle = { commit(it) },
        ) { def, isCurrent, pageModifier ->
            val pageSetup = remember(def, setup, pool) {
                if (def.id == setup.layoutId) setup else DreamSetupEdits.withLayoutKeeping(setup, def, pool)
            }
            val fresh = def.id == DreamLayouts.CUSTOM && setup.layoutId != DreamLayouts.CUSTOM
            if (fresh) {
                // Not yet yours: a blueprint with a pencil, unlike every preview.
                DesignYoursCard(
                    rows = def.customRows ?: DreamLayouts.CUSTOM_START,
                    screen = screen, accent = accent,
                    label = strings["dream.layout.${DreamLayouts.CUSTOM}.name"] ?: "Design yours",
                    modifier = pageModifier.then(tapToChoose(def, isCurrent)),
                )
            } else if (def.id == DreamLayouts.CUSTOM) Box(pageModifier.then(tapToChoose(def, isCurrent))) {
                // Yours: still the drawing, each space named; the pencil stays.
                BlueprintModel(
                    setup = pageSetup, screen = screen, accent = accent,
                    names = previewStationNames(pageSetup, options),
                    clockLabel = str(strings, "space.clock", "Clock"),
                    selectedSpace = if (tab == DesignerTab.SPACES && isCurrent) space else null,
                    onSpaceTap = if (picking || !isCurrent) null else { i -> onSelectSpace(i); go(DesignerTab.SPACES) },
                    modifier = Modifier.fillMaxSize(),
                )
                // No pencil on it: the dashed drawing is what says "yours",
                // and a badge sat on a space's name.
            } else Box(pageModifier.then(tapToChoose(def, isCurrent))) {
                CompositionLocalProvider(LocalBoardPages provides { name, pages -> turns["${def.id}|$name"] = pages }) {
                DreamScaleModel(
                    setup = pageSetup,
                    screen = screen,
                    dark = dark || def.id == DreamLayouts.ONE_BOARD,
                    clockStyle = state.clockStyle,
                    platformNav = state.platformNav,
                    strings = strings,
                    config = config,
                    modifier = Modifier.fillMaxSize(),
                    selectedSpace = if (tab == DesignerTab.SPACES && isCurrent) space else null,
                    accent = accent,
                    onSpaceTap = if (picking || !isCurrent) null else { i -> onSelectSpace(i); go(DesignerTab.SPACES) },
                )
                }
            }
        }
    }

    val controls: @Composable ColumnScope.() -> Unit = {
        // Title, with the turn button beside it.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                val (title, sub) = when (tab) {
                    DesignerTab.LAYOUT -> {
                        val def = offered.firstOrNull { it.id == liveId } ?: setup.layout
                        val fresh = def.id == DreamLayouts.CUSTOM && setup.layoutId != DreamLayouts.CUSTOM
                        (strings["dream.layout.${def.id}.name"] ?: def.name) to if (fresh) {
                            strings["dream.designer.custom.sub"] ?: "Split the screen your way"
                        } else layoutSummary(
                            def,
                            // A board space with no station left shows the clock.
                            if (def.id == setup.layoutId) previewStationNames(setup, options).let { names ->
                                setup.spaces.mapIndexed { i, s -> if (s.spaceKind == SpaceKind.BOARD && names[i] == null) SpaceKind.CLOCK else s.spaceKind }
                            } else def.defaults,
                            DreamFit.fits(def, screen.widthDp, screen.heightDp, setup.readingDistance, fontScale, config = config),
                            strings,
                        )
                    }
                    DesignerTab.SHAPE -> str(strings, "step.shape", "Shape it") to
                        if (sideways) str(strings, "step.shape.sub_wide", "Columns left to right, spaces stacked")
                        else str(strings, "step.shape.sub", "Rows top to bottom, spaces side by side")
                    DesignerTab.SPACES -> str(strings, "step.stations", "Choose stations") to
                        str(strings, "step.stations.sub", "Tap a space above, then pick what it shows")
                    DesignerTab.STYLE -> str(strings, "step.style", "Make it yours") to
                        str(strings, "step.style.sub", "Clock, colours and text size")
                }
                StepCaption(title, sub)
            }
            TurnButton(
                turn, accent,
                if (turn == PreviewTurn.LANDSCAPE) str(strings, "turn.to_upright", "Show it upright")
                else str(strings, "turn.to_side", "Show it on its side"),
            ) { onTurn(if (turn == PreviewTurn.LANDSCAPE) PreviewTurn.UPRIGHT else PreviewTurn.LANDSCAPE) }
        }
        // Which layout is in the middle, moving as it is swiped. Past the
        // first step the carousel is still, so the dots fade (keeping their
        // height, so nothing under them jumps).
        Box(Modifier.fillMaxWidth().graphicsLayer { alpha = focus }) {
            LayoutDots(pager.currentPage, offered.size, accent)
        }
        val paging = turns.filter { (k, v) -> v > 1 && k.substringBefore('|') == liveId }
            .keys.map { shortStationName(it.substringAfter('|')) }.filter { it.isNotBlank() }.distinct()
        // The last words shown, kept while the note fades out.
        var note by remember { mutableStateOf("") }
        if (paging.isNotEmpty()) note = pagingNote(paging, strings)
        AnimatedVisibility(visible = tab == DesignerTab.LAYOUT && paging.isNotEmpty()) {
            Text(
                note,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 4.dp),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                fontSize = 12.sp, lineHeight = 17.sp,
            )
        }

        // The step's choices, sliding in from the side you are heading.
        AnimatedContent(
            targetState = tab,
            transitionSpec = {
                val dir = if (targetState.ordinal > initialState.ordinal) 1 else -1
                (slideInHorizontally(spring(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)) { it / 4 * dir } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(180)) { -it / 6 * dir } + fadeOut(tween(140)))
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "designer_step",
        ) { step ->
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                when (step) {
                    DesignerTab.LAYOUT -> Unit
                    DesignerTab.SHAPE -> ShapeEditor(
                        rows = setup.layout.customRows ?: DreamLayouts.customStart(stations),
                        maxSpaces = DreamLayouts.customMaxSpaces(stations),
                        maxPerRow = if (sideways) DreamFit.mostStacked(screen.heightDp, setup.readingDistance, fontScale, config)
                            else DreamFit.mostSideBySide(screen.widthDp, setup.readingDistance, fontScale, config),
                        sideways = sideways,
                        accent = accent,
                        strings = strings,
                    ) { rows, removed -> onSelectSpace(0); onSetup(DreamSetupEdits.withCustomRows(setup, rows, pool, removed)) }
                    DesignerTab.SPACES -> SpacesTab(
                        setup, options, previewStationNames(setup, options), space, accent, strings, onSelectSpace,
                    ) { i, s -> onSetup(DreamSetupEdits.withSpace(setup, i, s)) }
                    DesignerTab.STYLE -> StyleTab(state, accent, strings, systemNote, onSetup, onTheme, onClockStyle, onPlatformNav)
                }
            }
        }

        // Back and Next, quiet and where the thumb is: a small arrow back on
        // the left (and the edge swipe, through BackHandler), the step bars
        // in the middle, a round arrow on the right that becomes a tick (or
        // play, where the app starts the screensaver) on the last step.
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val canBack = stepIndex > 0
            val backAlpha by animateFloatAsState(if (canBack) 1f else 0f, tween(180), label = "back_in")
            RoundButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                label = str(strings, "back", "Back"),
                primary = false, accent = accent,
                modifier = Modifier.graphicsLayer { alpha = backAlpha },
                enabled = canBack,
            ) { go(steps[stepIndex - 1]) }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                StepBars(stepIndex, steps.size, accent)
            }
            val last = stepIndex == steps.lastIndex
            RoundButton(
                icon = when {
                    !last -> Icons.AutoMirrored.Filled.ArrowForward
                    onStart != null -> Icons.Filled.PlayArrow
                    else -> Icons.Filled.Check
                },
                label = when {
                    !last -> str(strings, "next", "Next")
                    onStart != null -> strings["dream.settings.start"] ?: "Start"
                    else -> str(strings, "done", "Done")
                },
                primary = true, accent = accent,
            ) {
                when {
                    // Next from the layouts takes the one in the middle, even
                    // if the carousel has not come to rest and saved it yet.
                    picking -> {
                        val centred = offered.firstOrNull { it.id == liveId }
                        if (centred != null) commit(centred)
                        go(if (liveId == DreamLayouts.CUSTOM) DesignerTab.SHAPE else DesignerTab.SPACES)
                    }
                    !last -> go(steps[stepIndex + 1])
                    onStart != null -> onStart()
                    else -> onDone()
                }
            }
        }
    }

    if (wide) {
        Row(Modifier.fillMaxSize()) {
            // The cards beside the middle one fade out toward this pane's
            // edges rather than being cut off at the middle of the screen.
            Box(
                Modifier.weight(1.3f).fillMaxHeight()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            Brush.horizontalGradient(
                                0f to Color.Transparent, 0.10f to Color.Black,
                                0.90f to Color.Black, 1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
                contentAlignment = Alignment.Center,
            ) { stage() }
            Column(Modifier.weight(1f).fillMaxHeight().padding(top = 8.dp), content = controls)
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Spacer(Modifier.height(topGap.dp))
            stage()
            controls()
        }
    }
    }
}

/** Where you are in the steps: a short bar per step, the current one long and lit. */
@Composable
private fun LayoutDots(index: Int, count: Int, accent: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        repeat(count) { i ->
            val on = i == index
            val w by animateDpAsState(if (on) 18.dp else 6.dp, spring(dampingRatio = 0.7f), label = "layout_dot")
            Box(
                Modifier.padding(horizontal = 3.dp).size(w, 6.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (on) accent else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.15f)),
            )
        }
    }
}

/** Which step of how many: short bars, the ones done and the current one lit. */
@Composable
private fun StepBars(index: Int, count: Int, accent: Color) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(count) { i ->
            val lit by animateFloatAsState(if (i <= index) 1f else 0f, tween(220), label = "step_bar")
            Box(
                Modifier.size(14.dp, 3.dp).clip(RoundedCornerShape(2.dp))
                    .background(lerp(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f), accent.copy(alpha = 0.85f), lit)),
            )
        }
    }
}

/** A round icon button: the accent for going on, quiet for going back. The icon swaps with a little turn. */
@Composable
private fun RoundButton(
    icon: ImageVector,
    label: String,
    primary: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier.size(if (primary) 56.dp else 44.dp).clip(CircleShape)
            .background(if (primary) accent else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
            .then(if (enabled) Modifier.pressScale(onClick = onClick, haptic = HapticType.TAP, scale = 0.9f) else Modifier)
            .semantics { role = Role.Button; contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = { (fadeIn(tween(160)) + scaleIn(tween(200), initialScale = 0.6f)).togetherWith(fadeOut(tween(100))) },
            label = "round_icon",
        ) { ic ->
            Icon(
                ic, null,
                tint = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                modifier = Modifier.size(if (primary) 24.dp else 20.dp),
            )
        }
    }
}

/* ── Swipeable rows ────────────────────────────────────────────────────── */

/** A small label over a carousel, lined up with the cards' first edge. */
@Composable
private fun RowLabel(text: String) {
    Text(
        text.uppercase(),
        modifier = Modifier.padding(horizontal = 20.dp),
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
        fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp,
    )
}

/**
 * Cards that swipe sideways and settle with one card's edge at the margin. The
 * next card peeks in, so it is plain there is more. Opens on [startIndex].
 */
@Composable
private fun Carousel(startIndex: Int, content: LazyListScope.() -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(Unit) {
        if (startIndex > 0) state.scrollToItem(startIndex)
        // A light tick as each card passes the margin, like the detents of a
        // dial: the row feels turned rather than slid. Only while a finger or a
        // fling is moving it, never for the opening jump.
        snapshotFlow { state.firstVisibleItemIndex }
            .distinctUntilChanged()
            .drop(1)
            .collect { if (state.isScrollInProgress) performHaptic(HapticType.SELECTION) }
    }
    LazyRow(
        state = state,
        flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

/** The look every card in the designer shares: picked is outlined, lifted and ticked. */
@Composable
private fun ChoiceCard(
    selected: Boolean,
    accent: Color,
    /** Fixed for a card in a carousel; null fills the width it is given. */
    width: Dp?,
    enabled: Boolean = true,
    label: String,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    val border by animateColorAsState(if (selected) accent else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f), label = "card_border")
    val borderW by animateDpAsState(if (selected) 2.dp else 1.dp, label = "card_border_w")
    // Picking springs the card up a little, with a small overshoot.
    val scale by animateFloatAsState(
        if (selected) 1f else 0.96f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow),
        label = "card_scale",
    )
    Box(
        (if (width != null) Modifier.width(width) else Modifier.fillMaxWidth()).scale(scale)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) accent.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surface)
            .border(borderW, border, RoundedCornerShape(18.dp))
            // Pressing gives under the finger with a tap; a greyed card says no
            // with a short buzz rather than doing nothing.
            .pressScale(
                onClick = { if (enabled) onClick() else performHaptic(HapticType.ERROR) },
                haptic = if (enabled) HapticType.TAP else null,
            )
            .semantics { this.selected = selected; contentDescription = label; role = Role.RadioButton }
            .alpha(if (enabled) 1f else 0.45f),
    ) {
        content()
        if (selected) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(8.dp).size(22.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp)) }
        }
    }
}

/* ── Spaces tab ────────────────────────────────────────────────────────── */

@Composable
private fun SpacesTab(
    setup: DreamSetup,
    options: List<DreamStationOption>,
    names: Map<Int, String?>,
    space: Int,
    accent: Color,
    strings: Map<String, String>,
    onSelectSpace: (Int) -> Unit,
    onChange: (Int, DreamSpace) -> Unit,
) {
    val current = setup.spaces.getOrNull(space) ?: return
    val kinds = DreamSetupEdits.kindsFor(setup.layoutId)

    // Which space: one chip each. Tapping a space in the preview does the same.
    if (setup.spaces.size > 1) {
        Carousel(startIndex = space) {
            itemsIndexed(setup.spaces) { i, s ->
                val on = i == space
                Row(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (on) accent else MaterialTheme.colorScheme.surface)
                        .border(1.dp, if (on) accent else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f), RoundedCornerShape(50))
                        .clickable(role = Role.Tab) { if (!on) { performHaptic(HapticType.SELECTION); onSelectSpace(i) } }
                        .semantics { selected = on }
                        .padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val fg = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    Box(Modifier.size(24.dp).clip(CircleShape).background(fg.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = fg)
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (s.spaceKind == SpaceKind.BOARD) names[i]?.let(::shortStationName) ?: kindName(SpaceKind.CLOCK, strings) else kindName(s.spaceKind, strings),
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = fg,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 160.dp),
                    )
                }
            }
        }
    }

    // What it shows: a board or the clock (with its date and weather).
    if (kinds.isNotEmpty()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RowLabel(str(strings, "shows", "Space %d shows").replace("%d", "${space + 1}"))
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                kinds.forEach { kind ->
                    Box(Modifier.weight(1f)) {
                        ChoiceCard(
                            selected = current.spaceKind == kind, accent = accent, width = null,
                            label = kindName(kind, strings),
                            onClick = { onChange(space, DreamSpace(kind.storedAs, current.stationId)) },
                        ) {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                KindGlyph(kind, accent)
                                Text(kindName(kind, strings), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
    }

    if (current.spaceKind == SpaceKind.BOARD) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RowLabel(str(strings, "station", "Station"))
            val sameName = options.groupBy { shortStationName(it.name) }.filterValues { it.size > 1 }.keys
            val all = listOf<DreamStationOption?>(null) + options
            // A stop code saved before stations were grouped is its station.
            fun canon(id: String?) = id?.let { canonicalStationIds(listOf(it), options).single() }
            val currentId = canon(current.stationId)
            Carousel(startIndex = all.indexOfFirst { it?.stationId == currentId }.coerceAtLeast(0)) {
                itemsIndexed(all, key = { _, o -> o?.stationId ?: "auto" }) { _, o ->
                    val picked = currentId == o?.stationId
                    val elsewhere = o?.let { opt ->
                        setup.spaces.indexOfFirst { it.spaceKind == SpaceKind.BOARD && canon(it.stationId) == opt.stationId }.takeIf { it >= 0 && it != space }
                    }
                    StationCard(
                        option = o,
                        autoName = if (o == null) names[space] else null,
                        showTowards = o != null && shortStationName(o.name) in sameName,
                        elsewhere = elsewhere,
                        selected = picked,
                        accent = accent,
                        strings = strings,
                    ) { onChange(space, current.copy(stationId = o?.stationId)) }
                }
            }
        }
    } else if (kinds.isEmpty()) {
        Text(
            str(strings, "clock_space", "This space shows the clock, with the date and weather. Pick its look in Style."),
            modifier = Modifier.padding(horizontal = 20.dp),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f), fontSize = 13.sp, lineHeight = 18.sp,
        )
    }
}

@Composable
private fun KindGlyph(kind: SpaceKind, accent: Color) {
    Box(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0A0A0A)), contentAlignment = Alignment.Center) {
        if (kind == SpaceKind.BOARD) {
            Column(Modifier.fillMaxWidth(0.7f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(3) { j ->
                    Box(Modifier.fillMaxWidth(if (j == 0) 0.55f else 0.9f).height(4.dp).clip(RoundedCornerShape(2.dp))
                        .background(Color(0xFFFFC819).copy(alpha = if (j == 0) 0.9f else 0.45f)))
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("08:42", color = Color(0xFFFFC819), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Black, fontSize = 18.sp)
                Spacer(Modifier.width(8.dp))
                Text("☁️ 9°", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
            }
        }
    }
}

private fun kindName(kind: SpaceKind, strings: Map<String, String>): String = when (kind) {
    SpaceKind.BOARD -> str(strings, "kind.board", "Station board")
    SpaceKind.CLOCK -> str(strings, "kind.clock", "Clock and weather")
    SpaceKind.EMPTY -> str(strings, "kind.empty", "Empty")
}

/** A station as a card: its mode's roundel, its name, its lines. Null is "Auto". */
@Composable
private fun StationCard(
    option: DreamStationOption?,
    autoName: String?,
    showTowards: Boolean,
    elsewhere: Int?,
    selected: Boolean,
    accent: Color,
    strings: Map<String, String>,
    onClick: () -> Unit,
) {
    // The name people say ("Peckham Rye"), as the boards show it.
    val title = option?.name?.let(::shortStationName) ?: str(strings, "auto", "Auto")
    ChoiceCard(selected = selected, accent = accent, width = 176.dp, label = title, onClick = onClick) {
        Column(Modifier.fillMaxWidth().height(132.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val icon = remember(option?.mode) { option?.mode?.let { ModeIconStore.cachedIconBitmap(it) } }
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.size(26.dp))
            } else {
                Box(Modifier.size(26.dp).clip(CircleShape).background(accent.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                    Text("A", color = accent, fontWeight = FontWeight.Black, fontSize = 13.sp)
                }
            }
            Text(
                title, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val sub = when {
                option == null -> autoName?.let { str(strings, "auto_now", "Now: %s").replace("%s", shortStationName(it)) }
                    ?: str(strings, "auto_sub", "Next station not shown")
                elsewhere != null -> str(strings, "in_space", "In space %d, moves here").replace("%d", "${elsewhere + 1}")
                showTowards && option.towards.isNotBlank() -> str(strings, "towards", "Towards %s").replace("%s", option.towards)
                else -> LineShortNames.listLines(option.lines).ifBlank { option.mode.replaceFirstChar { it.uppercase() } }
            }
            Text(
                sub, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = if (elsewhere != null) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
        }
    }
}

/* ── Style tab ─────────────────────────────────────────────────────────── */

@Composable
private fun StyleTab(
    state: DesignerState,
    accent: Color,
    strings: Map<String, String>,
    systemNote: String?,
    onSetup: (DreamSetup) -> Unit,
    onTheme: (DreamTheme) -> Unit,
    onClockStyle: (ClockStyle) -> Unit,
    onPlatformNav: (PlatformNav) -> Unit,
) {
    val setup = state.setup
    val pad = Modifier.padding(horizontal = 20.dp)
    val hasClock = setup.spaces.any { it.spaceKind == SpaceKind.CLOCK }
    if (hasClock) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RowLabel(strings["dream.settings.section.clock"] ?: "Clock style")
            Row(pad, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ClockStyle.entries.forEach { s ->
                    ClockStyleTile(s, s == state.clockStyle, accent, strings, Modifier.weight(1f)) { onClockStyle(s) }
                }
            }
        }
    }
    if (setup.layoutId != DreamLayouts.ONE_BOARD) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            RowLabel(strings["dream.settings.section.theme"] ?: "Theme")
            Row(pad, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DreamTheme.entries.forEach { t ->
                    ThemeTile(t, t == state.theme, accent, strings, Modifier.weight(1f)) { onTheme(t) }
                }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        RowLabel(str(strings, "section.distance", "Read from"))
        Row(pad, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Distance.entries.forEach { d ->
                Box(Modifier.weight(1f)) {
                    val title = if (d == Distance.ARM) str(strings, "distance.arm", "Arm's length") else str(strings, "distance.room", "Across the room")
                    ChoiceCard(
                        selected = setup.readingDistance == d, accent = accent, width = null, label = title,
                        onClick = { onSetup(setup.copy(distance = d.storedAs)) },
                    ) {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.height(30.dp), contentAlignment = Alignment.BottomStart) {
                                Text("Aa", fontSize = if (d == Distance.ARM) 16.sp else 26.sp, fontWeight = FontWeight.Black, color = accent)
                            }
                            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text(
                                if (d == Distance.ARM) str(strings, "distance.arm.desc", "Normal text, the most on screen")
                                else str(strings, "distance.room.desc", "Larger text, up to 4 spaces"),
                                fontSize = 12.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                            )
                        }
                    }
                }
            }
        }
    }
    // No "Platforms" choice: a board turns through its platforms by itself,
    // because nobody scrolls or taps a screensaver (owner, 2026-12-05).
    systemNote?.let {
        Text(
            it, modifier = pad,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f), fontSize = 12.sp, lineHeight = 17.sp,
        )
    }
}

/** Which stations take turns showing their platforms here, and what would show them at once. */
private fun pagingNote(stations: List<String>, strings: Map<String, String>): String {
    if (stations.isEmpty()) return ""
    val who = when (stations.size) {
        1 -> stations[0]
        2 -> "${stations[0]} and ${stations[1]}"
        else -> "${stations.dropLast(1).joinToString(", ")} and ${stations.last()}"
    }
    val tail = strings["dream.designer.paging"] ?: "shows its platforms in turn here. A bigger space shows them all at once."
    val tails = strings["dream.designer.paging.many"] ?: "show their platforms in turn here. Bigger spaces show them all at once."
    return "$who ${if (stations.size == 1) tail else tails}"
}
