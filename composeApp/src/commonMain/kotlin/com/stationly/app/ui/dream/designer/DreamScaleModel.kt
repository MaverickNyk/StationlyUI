package com.stationly.app.ui.dream.designer

import androidx.compose.ui.platform.LocalDensity
import kotlinx.datetime.Clock
import kotlinx.coroutines.delay
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import com.stationly.app.ui.util.LocalStillFrame
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.stationly.app.ui.dream.ClockAndBoardHost
import com.stationly.app.ui.dream.ClockStyle
import com.stationly.app.ui.dream.DarkDreamColors
import com.stationly.app.ui.dream.DreamSnapshot
import com.stationly.app.ui.dream.FullscreenBoardLayout
import com.stationly.app.ui.dream.LightDreamColors
import com.stationly.app.ui.dream.BoardLinePlan
import com.stationly.app.ui.dream.LocalBoardLines
import com.stationly.app.ui.dream.LocalDreamColors
import com.stationly.app.ui.dream.loadDreamSnapshot
import com.stationly.app.ui.dream.loadDreamSnapshots
import com.stationly.core.model.user.PlatformNav
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * The preview is the screensaver itself, made small (owner, 2026-12-05: "show
 * a preview which reflects the real board: station name, platform, departures,
 * mode icon").
 *
 * It lays out the real renderers, the same ones DreamHost uses and with the
 * user's own stations and live times, at the real screen's size in dp, then
 * scales the result down to fit. So a board is exactly as tall, as wordy and
 * as empty as it will be on the night: nothing here is a drawing of a board.
 */

/** The stations' boards for [setup], read from the phone's own store: one per board space, or the one classic board. */
private suspend fun snapshotsFor(setup: DreamSetup): Pair<DreamSnapshot?, List<DreamSnapshot?>> =
    withContext(Dispatchers.Default) {
        if (DreamLayouts.isClassic(setup.layoutId)) loadDreamSnapshot(setup.legacyStationId(), byHub = true) to emptyList()
        else null to loadDreamSnapshots(setup.spaces.filter { it.spaceKind == SpaceKind.BOARD }.map { it.stationId })
    }

/** A preview, taken: the picture and where its spaces are, and when. */
private class Shot(val image: ImageBitmap, val spaces: List<SpaceRect>, val atMs: Long)

/**
 * Previews already taken, so swiping back to one shows it at once. A glance,
 * not a live board: one is taken again after [SHOT_FRESH_MS].
 */
private val shots = LinkedHashMap<ShotKey, Shot>()

/**
 * Everything that changes the picture, compared by value. It was a hash of
 * some of them as a string: two setups could share a picture, and changed
 * served text or fit settings still showed the old one (third PR #111 review).
 */
private data class ShotKey(
    val setup: DreamSetup,
    val screen: DesignScreen,
    val dark: Boolean,
    val clockStyle: ClockStyle,
    val platformNav: PlatformNav,
    val strings: Map<String, String>,
    val config: FitConfig,
)

/** Drop every kept preview. Called when the designer screen leaves, so its pictures do not outlive it. */
internal fun clearDesignerPreviews() = shots.clear()
private const val SHOT_FRESH_MS = 60_000L
private const val SHOTS_KEPT = 16

/**
 * [setup] as it will look on a [screen]-sized display, scaled into this
 * composable's box.
 *
 * A snapshot (owner, 2026-12-05: "just a glance, quick and easy"): the real
 * boards are laid out once, with the user's stations, then kept as a picture,
 * and the picture is what is shown and swiped. Nothing in a preview ticks,
 * turns or scrolls.
 */
@Composable
internal fun DreamScaleModel(
    setup: DreamSetup,
    screen: DesignScreen,
    dark: Boolean,
    clockStyle: ClockStyle,
    platformNav: PlatformNav,
    strings: Map<String, String>,
    config: FitConfig,
    modifier: Modifier = Modifier,
    /** The space being edited, outlined in [accent]; null for none. */
    selectedSpace: Int? = null,
    accent: Color = Color.Unspecified,
    /** Tapping a space; null while the model is only to look at. */
    onSpaceTap: ((Int) -> Unit)? = null,
) {
    val colors = if (dark) DarkDreamColors else LightDreamColors

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = colors.canvas,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f)),
    ) {
        BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            // The dream fills the whole display; the model is that display,
            // shrunk by one factor in both directions so nothing stretches.
            // DesignScreen is the grid's room; the display is 12 dp more each side.
            val fullW = screen.widthDp + 24f
            val fullH = screen.heightDp + 24f
            val scale = minOf(maxWidth.value / fullW, maxHeight.value / fullH)
            // Not keyed on the box's size: the card shrinks and grows as the
            // steps change, and the picture scales with it. Taken again only
            // if the card is now much bigger than the picture.
            val key = remember(setup, screen, dark, clockStyle, platformNav, strings, config) {
                ShotKey(setup, screen, dark, clockStyle, platformNav, strings, config)
            }
            val boxPx = with(LocalDensity.current) { maxWidth.toPx() }
            var shot by remember(key) {
                mutableStateOf(shots[key]?.takeIf { Clock.System.now().toEpochMilliseconds() - it.atMs < SHOT_FRESH_MS })
            }
            if (shot?.let { boxPx > it.image.width * 1.3f } == true) shot = null
            var spaces by remember(key) { mutableStateOf(shot?.spaces ?: emptyList()) }

            val taken = shot
            if (taken != null) {
                Image(taken.image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            } else {
                val loaded by produceState<Pair<DreamSnapshot?, List<DreamSnapshot?>>?>(null, setup) {
                    value = snapshotsFor(setup)
                }
                val layer = rememberGraphicsLayer()
                LaunchedEffect(key, loaded != null) {
                    if (loaded == null) return@LaunchedEffect
                    // Two frames for the boards to lay out, then the picture,
                    // once the card has a size at all.
                    withFrameNanos { }; withFrameNanos { }; delay(120)
                    var tries = 0
                    while ((layer.size.width <= 0 || layer.size.height <= 0) && tries++ < 60) withFrameNanos { }
                    if (layer.size.width <= 0 || layer.size.height <= 0) return@LaunchedEffect
                    val s = Shot(layer.toImageBitmap(), spaces, Clock.System.now().toEpochMilliseconds())
                    shots[key] = s
                    while (shots.size > SHOTS_KEPT) shots.remove(shots.keys.first())
                    shot = s
                }
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawWithContent {
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .requiredSize(fullW.dp, fullH.dp)
                            .graphicsLayer {
                                scaleX = scale; scaleY = scale
                                transformOrigin = TransformOrigin.Center
                            }
                            // The settings screen's own notch is not the screensaver's.
                            .consumeWindowInsets(WindowInsets.displayCutout),
                    ) {
                        val data = loaded ?: return@Box
                        CompositionLocalProvider(
                            LocalDreamColors provides colors,
                            LocalStillFrame provides true,
                            // The screensaver's notch, not this phone's: none.
                            com.stationly.app.ui.util.LocalDreamCutout provides androidx.compose.foundation.layout.PaddingValues(0.dp),
                            // The lines of the screen being modelled, not this one's.
                            LocalBoardLines provides BoardLinePlan.linesFor(minOf(fullW, fullH)),
                        ) {
                            Box(Modifier.fillMaxSize().background(colors.canvas)) { WithDreamMark {
                                when {
                                    setup.layoutId == DreamLayouts.ONE_BOARD ->
                                        data.first?.let { FullscreenBoardLayout(it, strings, platformNav, growToFit = true) }
                                    DreamLayouts.isClassic(setup.layoutId) ->
                                        data.first?.let { ClockAndBoardHost(it, clockStyle, strings, platformNav, growToFit = true) }
                                    else -> DreamGrid(
                                        setup = setup,
                                        boards = data.second,
                                        clockStyle = clockStyle,
                                        sduiStrings = strings,
                                        platformNav = platformNav,
                                        config = config,
                                        onPlaced = { if (it != spaces) spaces = it },
                                    )
                                }
                            } }
                        }
                    }
                }
            }

            // The spaces, to tap and to show which one is being edited: where
            // the grid put them, over the picture.
            if ((onSpaceTap != null || selectedSpace != null) && !DreamLayouts.isClassic(setup.layoutId)) {
                Box(
                    Modifier
                        .requiredSize(fullW.dp, fullH.dp)
                        .graphicsLayer {
                            scaleX = scale; scaleY = scale
                            transformOrigin = TransformOrigin.Center
                        },
                ) {
                    spaces.forEachIndexed { i, r ->
                        val on = i == selectedSpace
                        val ring by animateFloatAsState(if (on) 1f else 0f, tween(180), label = "space_ring")
                        Box(
                            Modifier
                                .offset(r.x.dp, r.y.dp)
                                .size(r.w.dp, r.h.dp)
                                .graphicsLayer { alpha = ring }
                                .border((2.5f / scale).dp, accent, RoundedCornerShape((10f / scale).coerceAtMost(28f).dp))
                                .then(
                                    if (onSpaceTap != null) Modifier.clickable(
                                        interactionSource = null, indication = null,
                                    ) { onSpaceTap(i) } else Modifier,
                                ),
                        )
                    }
                }
            }
        }
    }
}
