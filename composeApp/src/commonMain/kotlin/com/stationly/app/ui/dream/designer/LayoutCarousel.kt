package com.stationly.app.ui.dream.designer

import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.performHaptic
import com.stationly.app.ui.common.pressScale
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.abs

/*
 * The layout carousel (owner, 2026-12-05: "a full screen layout scroll, like
 * picking album covers, but smoother"): the previews themselves are what you
 * swipe. The one in the middle is full size; its neighbours sit behind it,
 * smaller and dimmer, so it is plain there is more either side. A flick can
 * carry across several layouts and settles on one.
 *
 * The same carousel stays on screen for the later steps, shrunk to a smaller
 * preview at the top ([focus] goes from 1 to 0). It never swaps for another
 * view, so the layout you picked visibly becomes the preview you then fill in.
 */

/**
 * [layouts] across a pager [heightDp] tall. [focus] is 1 while picking a
 * layout and 0 past that step: the neighbours fade out, swiping stops, and
 * the middle preview scales down to fit the shorter [heightDp].
 *
 * The previews are laid out once, for [fullHeightDp], and only scale, so
 * shrinking never re-lays-out tiny board text frame by frame.
 */
@Composable
internal fun LayoutCarousel(
    state: PagerState,
    layouts: List<DreamLayoutDef>,
    screen: DesignScreen,
    heightDp: Float,
    fullHeightDp: Float,
    focus: Float,
    onCentre: (DreamLayoutDef) -> Unit,
    onSettle: (DreamLayoutDef) -> Unit,
    modifier: Modifier = Modifier,
    page: @Composable (def: DreamLayoutDef, isCurrent: Boolean, modifier: Modifier) -> Unit,
) {
    val latestCentre by rememberUpdatedState(onCentre)
    val latestSettle by rememberUpdatedState(onSettle)
    val latestLayouts by rememberUpdatedState(layouts)

    LaunchedEffect(state) {
        // A click as each layout reaches the middle, like the detents of a
        // knob; the caption under it follows at once.
        snapshotFlow { state.currentPage }.distinctUntilChanged().drop(1).collect { i ->
            if (state.isScrollInProgress) performHaptic(HapticType.SELECTION)
            latestLayouts.getOrNull(i)?.let { latestCentre(it) }
        }
    }
    LaunchedEffect(state) {
        snapshotFlow { state.settledPage }.distinctUntilChanged().drop(1).collect { i ->
            latestLayouts.getOrNull(i)?.let { latestSettle(it) }
        }
    }

    BoxWithConstraints(modifier.fillMaxWidth().height(heightDp.dp)) {
        val fullW = maxWidth.value
        // The middle preview at full height: narrow enough that the
        // neighbours show an edge, as tall as the stage allows.
        val pw = minOf(fullW * 0.80f, (fullHeightDp - 24f) * screen.ratio)
        val ph = pw / screen.ratio
        val shrink = ((heightDp - 16f) / ph).coerceIn(0.1f, 1f)
        HorizontalPager(
            state = state,
            pageSize = PageSize.Fixed(pw.dp),
            contentPadding = PaddingValues(horizontal = ((fullW - pw) / 2f).coerceAtLeast(0f).dp),
            beyondViewportPageCount = 1,
            snapPosition = SnapPosition.Center,
            userScrollEnabled = focus > 0.5f,
            flingBehavior = PagerDefaults.flingBehavior(
                state = state,
                pagerSnapDistance = PagerSnapDistance.atMost(4),
                // Settles quickly with no bounce: firm, like a detent.
                snapAnimationSpec = spring(dampingRatio = 0.9f, stiffness = 320f),
            ),
            // The list can change size (stations load, the screen turns) a
            // frame before the pager hears of it: never index past its end.
            key = { i -> layouts.getOrNull(i)?.id ?: "page_$i" },
            modifier = Modifier.fillMaxSize(),
        ) { i ->
            val def = layouts.getOrNull(i) ?: return@HorizontalPager
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // Distance from the middle, in pages, read in the draw phase
                // so swiping never recomposes the previews.
                fun off() = (state.currentPage - i) + state.currentPageOffsetFraction
                Box(
                    Modifier.requiredSize(pw.dp, ph.dp).graphicsLayer {
                        val o = off()
                        val d = abs(o).coerceAtMost(1.5f)
                        val s = (1f - 0.16f * d) * shrink
                        scaleX = s; scaleY = s
                        // Neighbours sit a little smaller beside the middle
                        // one. Flat, never tipped: a tilt skews the board's
                        // text and reads as a distorted picture.
                        translationX = o * pw * 0.06f * density
                        // The middle one lifts off the page; the lift goes as
                        // it moves aside.
                        shape = CardShape
                        clip = false
                        shadowElevation = (1f - d.coerceAtMost(1f)) * (8f + 12f * focus) * density
                        ambientShadowColor = ShadowTint
                        spotShadowColor = ShadowTint
                        // Past the first neighbour, fade; past this step, the
                        // neighbours go entirely.
                        alpha = if (d < 0.5f) 1f
                            else ((1.25f - 0.5f * d).coerceIn(0f, 1f) * focus)
                        transformOrigin = TransformOrigin.Center
                    },
                ) {
                    page(def, i == state.currentPage, Modifier.fillMaxSize())
                    // Neighbours dim under a dark veil rather than going see-
                    // through: on a light page see-through dark looks muddy.
                    Box(
                        Modifier.fillMaxSize().clip(CardShape)
                            .graphicsLayer { alpha = (abs(off()).coerceAtMost(1f) * 0.38f) }
                            .background(Color.Black),
                    )
                }
            }
        }
    }
}

/** The preview card's corner, shared so the veil and lift match it exactly. */
private val CardShape = RoundedCornerShape(22.dp)
private val ShadowTint = Color.Black.copy(alpha = 0.45f)

/** A round button holding a little phone that turns, with a spring, the way the preview is. */
@Composable
internal fun TurnButton(turn: PreviewTurn, accent: Color, label: String, onClick: () -> Unit) {
    val angle by animateFloatAsState(
        if (turn == PreviewTurn.LANDSCAPE) 90f else 0f,
        spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow),
        label = "turn_angle",
    )
    Box(
        Modifier.size(44.dp).clip(CircleShape)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.06f))
            .pressScale(onClick = { performHaptic(HapticType.SELECTION); onClick() }, haptic = null, scale = 0.9f)
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.rotate(angle).size(12.dp, 19.dp)
                .border(1.8.dp, accent, RoundedCornerShape(3.dp)),
        )
    }
}

/** A title and a line under it, settling in when either changes. */
@Composable
internal fun StepCaption(title: String, sub: String) {
    AnimatedContent(
        targetState = title to sub,
        transitionSpec = {
            (fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 4 })
                .togetherWith(fadeOut(tween(100)))
        },
        label = "step_caption",
    ) { (t, s) ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                t, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                color = MaterialTheme.colorScheme.onBackground, textAlign = TextAlign.Center,
            )
            Text(
                s, fontSize = 13.sp, maxLines = 1, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
            )
        }
    }
}

/** "4 stations, clock": what the layout holds as set up ([kinds]), not as it first comes. */
internal fun layoutSummary(def: DreamLayoutDef, kinds: List<SpaceKind>, fits: Boolean, strings: Map<String, String>): String {
    val boards = kinds.count { it == SpaceKind.BOARD }
    val stations = when (boards) {
        1 -> strings["dream.designer.stations.one"] ?: "1 station"
        else -> (strings["dream.designer.stations.n"] ?: "%d stations").replace("%d", "$boards")
    }
    return stations + if (kinds.contains(SpaceKind.CLOCK)) (strings["dream.designer.with_clock"] ?: ", clock") else ""
}

/**
 * The user's own layout, row by row: each row picks how many spaces sit side
 * by side in it, drawn as little bars rather than numbers, and rows can be
 * added or taken away. The preview above changes as each is tapped.
 */
@Composable
internal fun ShapeEditor(
    rows: List<Int>,
    /** No more spaces than the user has stations for, and a clock. */
    maxSpaces: Int,
    /** No more side by side than stay readable on this screen. */
    maxPerRow: Int = DreamLayouts.CUSTOM_MAX_PER_ROW,
    /** A wide screen: the rows are columns, their spaces one above the other. */
    sideways: Boolean = false,
    accent: Color,
    strings: Map<String, String>,
    /** [removedRow] is set when the change is removing that row. */
    onRows: (rows: List<Int>, removedRow: Int?) -> Unit,
) {
    val ink = MaterialTheme.colorScheme.onBackground
    // Why a choice is greyed out, for a moment, when it is tapped (owner,
    // 2026-12-05: a tap that does nothing is frustrating).
    var hint by remember { mutableStateOf<String?>(null) }
    var hintTick by remember { mutableStateOf(0) }
    LaunchedEffect(hintTick) { if (hint != null) { kotlinx.coroutines.delay(2_800); hint = null } }
    val whyNot = if (maxSpaces >= DreamLayouts.CUSTOM_MAX_SPACES)
        (strings["dream.designer.shape.max"] ?: "Up to %d spaces, so every board stays easy to read.").replace("%d", "$maxSpaces")
    else
        (strings["dream.designer.shape.limit"] ?: "Up to %d spaces: one for each of your stations, and a clock.").replace("%d", "$maxSpaces")
    val tooNarrow = (if (sideways) strings["dream.designer.shape.short"] ?: "Up to %d one above the other on this screen, so every board stays readable."
        else strings["dream.designer.shape.narrow"] ?: "Up to %d side by side on this screen, so every board stays readable.")
        .replace("%d", "$maxPerRow")
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        rows.forEachIndexed { r, n ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(ink.copy(alpha = 0.04f)).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    (if (sideways) strings["dream.designer.shape.column"] ?: "Column %d"
                        else strings["dream.designer.shape.row"] ?: "Row %d").replace("%d", "${r + 1}"),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = ink,
                    modifier = Modifier.weight(1f),
                )
                for (k in 1..DreamLayouts.CUSTOM_MAX_PER_ROW) {
                    val room = maxSpaces - (rows.sum() - n)
                    // What a row has now is always allowed, even if the
                    // stations have since gone below what the shape needs.
                    val allowed = k == n || (k <= room && k <= maxPerRow)
                    val on = k == n
                    val tint by animateFloatAsState(if (on) 1f else 0f, tween(160), label = "shape_pick")
                    Box(
                        Modifier.padding(start = 8.dp).size(52.dp, 38.dp).clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.16f * tint))
                            .border(1.5.dp, accent.copy(alpha = 0.9f * tint), RoundedCornerShape(12.dp))
                            .graphicsLayer { alpha = if (allowed) 1f else 0.3f }
                            .pressScale(
                                onClick = {
                                    if (allowed && !on) {
                                        performHaptic(HapticType.SELECTION)
                                        onRows(rows.toMutableList().also { it[r] = k }, null)
                                    } else if (!allowed) {
                                        performHaptic(HapticType.ERROR)
                                        hint = if (k > maxPerRow) tooNarrow else whyNot; hintTick++
                                    }
                                },
                                haptic = null, scale = 0.92f,
                            )
                            .semantics {
                                role = Role.Button
                                contentDescription = (if (sideways) strings["dream.designer.shape.stacked"] ?: "%d one above the other"
                                    else strings["dream.designer.shape.spaces"] ?: "%d side by side").replace("%d", "$k")
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val bar = if (on) accent else ink.copy(alpha = 0.35f)
                        if (sideways) Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            repeat(k) {
                                Box(Modifier.size(22.dp, ((22 - 2 * (k - 1)) / k).dp).clip(RoundedCornerShape(3.dp)).background(bar))
                            }
                        } else Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            repeat(k) {
                                Box(Modifier.size(((26 - 3 * (k - 1)) / k).dp, 18.dp).clip(RoundedCornerShape(3.dp)).background(bar))
                            }
                        }
                    }
                }
                if (rows.size > 1) {
                    Box(
                        Modifier.padding(start = 8.dp).size(32.dp).clip(CircleShape)
                            .pressScale(
                                onClick = {
                                    performHaptic(HapticType.SELECTION)
                                    onRows(rows.filterIndexed { i, _ -> i != r }, r)
                                },
                                haptic = null, scale = 0.9f,
                            )
                            .semantics { role = Role.Button; contentDescription = if (sideways) strings["dream.designer.shape.remove_column"] ?: "Remove column" else strings["dream.designer.shape.remove"] ?: "Remove row" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(12.dp, 2.dp).background(ink.copy(alpha = 0.5f)))
                    }
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = hint != null,
            enter = androidx.compose.animation.fadeIn(tween(160)) + androidx.compose.animation.expandVertically(tween(160)),
            exit = androidx.compose.animation.fadeOut(tween(400)) + androidx.compose.animation.shrinkVertically(tween(400)),
        ) {
            Text(
                hint ?: whyNot,
                fontSize = 13.sp, lineHeight = 18.sp, color = ink.copy(alpha = 0.7f),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            )
        }
        val canAdd = rows.size < DreamLayouts.CUSTOM_MAX_ROWS && rows.sum() < maxSpaces
        if (canAdd) {
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(18.dp))
                    .border(1.5.dp, ink.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                    .pressScale(
                        onClick = { performHaptic(HapticType.SELECTION); onRows(rows + 1, null) },
                        haptic = null, scale = 0.97f,
                    )
                    .semantics { role = Role.Button },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (sideways) strings["dream.designer.shape.add_column"] ?: "Add a column"
                    else strings["dream.designer.shape.add"] ?: "Add a row",
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = accent,
                )
            }
        }
    }
}

/**
 * "Design yours" before it is yours: not a preview but a blueprint, so it
 * reads at a glance as the one you make rather than one more ready-made
 * layout. Paper tinted with the accent, the spaces of the starting shape in
 * dashed outline, and a pencil in the middle.
 */
@Composable
internal fun DesignYoursCard(rows: List<Int>, screen: DesignScreen, accent: Color, label: String, modifier: Modifier) {
    val paper = MaterialTheme.colorScheme.background
    Box(
        modifier.clip(RoundedCornerShape(22.dp)).background(lerp(paper, accent, 0.10f))
            .drawBehind {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx()))
                val stroke = Stroke(width = 1.6.dp.toPx(), pathEffect = dash)
                val inset = 1.dp.toPx()
                drawRoundRect(
                    accent.copy(alpha = 0.7f), topLeft = Offset(inset, inset),
                    size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    cornerRadius = CornerRadius(22.dp.toPx()), style = stroke,
                )
                // The starting shape, laid out as the screensaver lays it out.
                val def = DreamLayouts.custom(rows)
                val sx = size.width / screen.widthDp
                val sy = size.height / screen.heightDp
                DreamFit.layoutFor(def, def.defaults, screen.widthDp, screen.heightDp, Distance.ARM, 1f).forEach { r ->
                    drawRoundRect(
                        accent.copy(alpha = 0.45f),
                        topLeft = Offset(r.x * sx, r.y * sy),
                        size = Size(r.w * sx, r.h * sy),
                        cornerRadius = CornerRadius(10.dp.toPx()), style = stroke,
                    )
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier.size(64.dp).clip(CircleShape).background(accent),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Edit, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
            }
            Text(
                label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = accent,
                modifier = Modifier.padding(top = 12.dp)
                    .clip(RoundedCornerShape(50)).background(paper.copy(alpha = 0.9f))
                    .padding(horizontal = 14.dp, vertical = 6.dp),
            )
        }
    }
}

/**
 * Your own layout, once it is yours: still the drawing, not a picture of the
 * screensaver (owner, 2026-12-05), with each space named for what it shows.
 * Light to draw, so changing its shape is instant. Tapping a space picks it.
 */
@Composable
internal fun BlueprintModel(
    setup: DreamSetup,
    screen: DesignScreen,
    accent: Color,
    names: Map<Int, String?>,
    clockLabel: String,
    selectedSpace: Int?,
    onSpaceTap: ((Int) -> Unit)?,
    modifier: Modifier,
) {
    val paper = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onBackground
    BoxWithConstraints(
        modifier.clip(RoundedCornerShape(22.dp)).background(lerp(paper, accent, 0.10f))
            .drawBehind {
                val dash = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx()))
                val inset = 1.dp.toPx()
                drawRoundRect(
                    accent.copy(alpha = 0.7f), topLeft = Offset(inset, inset),
                    size = Size(size.width - 2 * inset, size.height - 2 * inset),
                    cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(width = 1.6.dp.toPx(), pathEffect = dash),
                )
            },
    ) {
        // Placed exactly as the screensaver places them: boards as tall as
        // their lines, the group in the middle (owner, 2026-12-05: the
        // drawing showed a layout the screensaver never draws).
        val fontScale = LocalDensity.current.fontScale
        val placed = remember(setup, screen, fontScale) {
            DreamFit.layoutFor(setup.layout, setup.spaces.map { it.spaceKind }, screen.widthDp, screen.heightDp, setup.readingDistance, fontScale)
        }
        val sx = maxWidth.value / screen.widthDp
        val sy = maxHeight.value / screen.heightDp
        val measurer = rememberTextMeasurer()
        placed.forEachIndexed { i, r ->
            val space = setup.spaces.getOrNull(i) ?: return@forEachIndexed
            val on = i == selectedSpace
            val label = when (space.spaceKind) {
                SpaceKind.BOARD -> names[i]?.let(::shortStationName) ?: clockLabel
                SpaceKind.CLOCK -> clockLabel
                else -> ""
            }
            val isClock = label == clockLabel
            Box(
                Modifier
                    .offset((r.x * sx).dp, (r.y * sy).dp)
                    .size((r.w * sx).dp, (r.h * sy).dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = if (on) 0.22f else 0.08f))
                    .drawBehind {
                        val stroke = if (on) Stroke(width = 2.2.dp.toPx())
                            else Stroke(width = 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
                        val inset = stroke.width / 2
                        drawRoundRect(
                            accent.copy(alpha = if (on) 1f else 0.5f), topLeft = Offset(inset, inset),
                            size = Size(size.width - 2 * inset, size.height - 2 * inset),
                            cornerRadius = CornerRadius(10.dp.toPx()), style = stroke,
                        )
                    }
                    .then(
                        if (onSpaceTap != null) Modifier.clickable(interactionSource = null, indication = null) { onSpaceTap(i) }
                        else Modifier,
                    )
                    .padding(6.dp),
                contentAlignment = Alignment.Center,
            ) {
                // As big as it can be (up to 14 sp) with every word whole:
                // measured, so a name never breaks inside a word.
                val roomPx = with(LocalDensity.current) { (r.w * sx - 14f).coerceAtLeast(1f).dp.toPx() }
                val base = LocalTextStyle.current
                val fit = remember(label, roomPx, on, base) {
                    val words = label.split(' ').filter { it.isNotEmpty() }
                    (14 downTo 8).firstOrNull { sp ->
                        val style = base.merge(TextStyle(fontSize = sp.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium))
                        words.all { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= roomPx }
                    }?.toFloat()
                }
                // A word too long even at the smallest size: one line, cut
                // with an ellipsis, never broken inside the word.
                val size = fit ?: 8f
                Text(
                    label,
                    color = if (isClock) ink.copy(alpha = 0.55f) else ink.copy(alpha = 0.85f),
                    fontSize = size.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center, maxLines = if (fit != null) 2 else 1, overflow = TextOverflow.Ellipsis,
                    softWrap = fit != null,
                    lineHeight = (size * 1.2f).sp,
                )
            }
        }
    }
}

/** "Earl's Court" from "Earl's Court Underground Station": the name people say. */
internal fun shortStationName(name: String): String =
    listOf(" Underground Station", " Rail Station", " DLR Station", " Overground Station", " Station")
        .fold(name.trim()) { n, tail -> n.removeSuffix(tail) }

/** The pencil on your own layout once it is yours: small, in the corner. */
@Composable
internal fun PencilBadge(accent: Color, modifier: Modifier) {
    Box(
        modifier.size(30.dp).clip(CircleShape).background(accent),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.Edit, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
    }
}
