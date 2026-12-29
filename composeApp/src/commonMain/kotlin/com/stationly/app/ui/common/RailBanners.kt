package com.stationly.app.ui.common

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.ModeIconStore
import com.stationly.app.platform.performHaptic
import com.stationly.app.resources.Res
import com.stationly.app.resources.national_rail_mark
import com.stationly.app.testing.TestTags
import com.stationly.app.ui.summary.components.CARD_CORNER
import com.stationly.app.ui.summary.components.CARD_RAIL_HEIGHT
import com.stationly.app.ui.summary.components.RailBlue
import com.stationly.core.activity.ActivityEvents
import com.stationly.core.activity.ActivityLog
import com.stationly.core.model.RailMode
import com.stationly.core.util.RailBanner
import com.stationly.core.util.RailNearbyPlaces
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.painterResource
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** How a hide happened, for the funnel (`rail_banner.hidden`'s `how`). */
internal object RailHideHow {
    const val BUTTON = "button"
    const val SWIPE = "swipe"
    const val MENU = "menu"
    const val ACTION = "action"
}

/**
 * "National Rail is new", on the home screen, in one of five quiet looks
 * (owner, 2026-12-26: subtle and Apple-like, the final set), served by
 * `rail.banner.look` and placed by home ([RailBanner.drawnLook]). Built to the
 * UX designer's measures (scratch spec of 2026-12-26, kept in
 * docs/national-rail/OPERATIONS.md):
 *  - [RailBanner.Look.TUCKED]: a slim card tucked behind the first station's
 *    card, as Wallet stacks cards; a tap opens it into a full card in place.
 *  - [RailBanner.Look.ROW]: one row, as Settings offers a suggestion; swiped
 *    toward the start (or held) to hide it. Every other look's fallback.
 *  - [RailBanner.Look.NEARBY]: train stations near the phone; a tap starts that
 *    station's board.
 *  - [RailBanner.Look.CAPSULE]: one small centred pill.
 * The caption ([RailBanner.Look.CAPTION]) stands in the top bar instead:
 * [RailCaptionLockup]. Every look sits last above the boards.
 */
@Composable
internal fun RailHomeBanner(
    banner: RailBanner,
    /** The look home drew this visit. */
    look: RailBanner.Look,
    hasRailStation: Boolean,
    lastClose: Boolean,
    /** Reduce Motion (or a still frame): every change lands at once. */
    still: Boolean,
    /** The gap home leaves under the banner, which the tucked card reaches across. */
    gapBelow: Dp,
    /** [RailBanner.Look.NEARBY] only: the stations near the phone, nearest first. */
    nearby: List<RailNearbyPlaces.Near>,
    /** The add flow, with what was tapped: "add" or "search". */
    onAdd: (target: String) -> Unit,
    /** A nearby station and its place (0 based). */
    onAddStation: (RailNearbyPlaces.Near, Int) -> Unit,
    /** The tucked card opened. */
    onOpened: () -> Unit,
    /** The tucked card is back behind the board (true) or on its way out (false): home keeps the boards' room meanwhile. */
    onFolded: (Boolean) -> Unit,
    onHide: (how: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Someone with a train station already is asked to add another, not "a" one.
    val cta = if (hasRailStation) banner.ctaMore else banner.cta
    val closeLabel = if (lastClose) banner.closeLast else banner.close
    // The visible short word too: on the last close allowed it says so, as the
    // spoken one does (honest action; the spoken label holds the visible word).
    val hideWord = if (lastClose) banner.closeLast else banner.hideShort
    when (look) {
        RailBanner.Look.TUCKED -> RailTuckedBanner(banner, cta, closeLabel, still, gapBelow, { onAdd("add") }, onOpened, onFolded, onHide, modifier)
        RailBanner.Look.ROW -> RailRowBanner(banner, cta, closeLabel, hideWord, still, { onAdd("add") }, onHide, modifier)
        RailBanner.Look.NEARBY -> RailNearbyBanner(banner, closeLabel, hideWord, nearby, onAddStation, { onAdd("search") }, onHide, modifier)
        RailBanner.Look.CAPSULE -> RailCapsuleBanner(banner, cta, closeLabel, { onAdd("add") }, onHide, modifier)
        RailBanner.Look.CAPTION -> Unit
    }
}

/** Ease out, as the shared motion rule has it (cubic 0.2, 0, 0, 1). */
internal val BANNER_EASE_OUT = CubicBezierEasing(0.2f, 0f, 0f, 1f)

// ── 5. Tucked behind ───────────────────────────────────────────────────────

/** How much of the tucked card shows above the first station's card. */
private val PEEK_SHOWN = 36.dp
/** How far it reaches under that card, so it reads as behind it. */
private val PEEK_UNDER = 14.dp
/** Narrower than the cards by this much each side, as a card further back is. */
private val PEEK_INSET = 10.dp
/** Its touch area reaches this far above it, to make 48 dp. */
private val PEEK_TOUCH_ABOVE = 12.dp
private val OPEN_TITLE_ROW = 44.dp

/**
 * A slim National Rail card tucked behind the first station's card: its blue
 * edge, the mark, the name and "New", and a chevron (the tap opens the card,
 * so the peek makes no promise to add: the honest-CTA rule). Opened, it grows
 * in place into a full card with the one sentence, the action and the close;
 * its heading tucks it back. Every visit starts tucked. No hold menu: it was
 * drawn over the first board's name, where "Hide for now" read as hiding that
 * board (UX review, round 2); the open card's close and a screen reader's
 * action hide it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RailTuckedBanner(
    banner: RailBanner, cta: String, closeLabel: String, still: Boolean, gapBelow: Dp,
    onAdd: () -> Unit, onOpened: () -> Unit, onFolded: (Boolean) -> Unit, onHide: (String) -> Unit, modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    // `remember`, not saved: back on home from setup it starts tucked again.
    var opened by remember { mutableStateOf(false) }
    // One movement for everything (height, inset, fill, corners); the words fade in after it starts.
    val p by animateFloatAsState(
        targetValue = if (opened) 1f else 0f,
        animationSpec = tween(if (still) 0 else if (opened) 240 else 200, easing = BANNER_EASE_OUT),
        label = "rail_tucked",
        finishedListener = { if (it == 0f) onFolded(true) },
    )
    val words by animateFloatAsState(
        targetValue = if (opened) 1f else 0f,
        animationSpec = if (still) tween(0) else if (opened) tween(160, delayMillis = 80) else tween(100),
        label = "rail_tucked_words",
    )
    val open: () -> Unit = { onFolded(false); opened = true; onOpened() }
    val tuck: () -> Unit = { onFolded(false); opened = false }
    // Behind the board it is a shade darker than the board, so it reads as further back.
    val dark = scheme.surface.luminance() < 0.3f
    val peekFill = if (dark) scheme.surface.copy(alpha = 0.6f).compositeOver(scheme.background) else scheme.surfaceVariant
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val press by animateFloatAsState(if (pressed) 1f else 0f, spring(dampingRatio = 1f, stiffness = Spring.StiffnessHigh), label = "rail_peek_press")
    val tint = scheme.onSurface
    val shape = RoundedCornerShape(topStart = CARD_CORNER, topEnd = CARD_CORNER, bottomStart = CARD_CORNER * p, bottomEnd = CARD_CORNER * p)
    Column(
        modifier
            .fillMaxWidth()
            // Laid out shorter than it is drawn: tucked, it reaches across the gap and
            // under the first station's card (drawn after it), and its touch area
            // reaches up into the space above.
            .tucked(above = PEEK_TOUCH_ABOVE * (1f - p), under = (PEEK_UNDER + gapBelow) * (1f - p))
            .padding(horizontal = PEEK_INSET * (1f - p)),
    ) {
        // The touch area above the peek: part of it, never a stop of its own.
        Box(
            Modifier
                .fillMaxWidth()
                .height(PEEK_TOUCH_ABOVE * (1f - p))
                .clearAndSetSemantics { }
                .then(if (!opened) Modifier.clickable(interactionSource = interaction, indication = null) { performHaptic(HapticType.TAP); open() } else Modifier),
        )
        Box {
            Surface(
                shape = shape,
                color = lerp(peekFill, scheme.surface, p),
                border = BorderStroke(1.dp, lerp(scheme.outline, RailBlue.copy(alpha = 0.25f), p)),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRing(focused && !opened, shape, scheme.primary)
                    .semantics { isTraversalGroup = true },
            ) {
                Column(Modifier.drawWithContent {
                    drawContent()
                    if (!opened && press > 0.01f) drawRect(tint.copy(alpha = 0.06f * press))
                }) {
                    Box(Modifier.fillMaxWidth().height(CARD_RAIL_HEIGHT).background(RailBlue))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            // At least; larger text grows it (the part under the board stays the same).
                            .heightIn(min = androidx.compose.ui.unit.lerp(PEEK_SHOWN - CARD_RAIL_HEIGHT, OPEN_TITLE_ROW, p))
                            .clearAndSetSemantics {
                                role = Role.Button
                                if (opened) {
                                    heading()
                                    contentDescription = "${banner.title}, ${banner.tag}"
                                    stateDescription = "Expanded"
                                    onClick(label = banner.tuckSpoken) { tuck(); true }
                                } else {
                                    contentDescription = "${banner.title}, ${banner.tag}"
                                    stateDescription = "Collapsed"
                                    onClick(label = banner.openSpoken) { open(); true }
                                    customActions = listOf(CustomAccessibilityAction(closeLabel) { onHide(RailHideHow.ACTION); true })
                                }
                            }
                            .testTag(TestTags.Home.RAIL_BANNER_ADD)
                            .combinedClickable(
                                interactionSource = interaction,
                                indication = null,
                                onClick = { performHaptic(HapticType.TAP); if (opened) tuck() else open() },
                            )
                            .padding(
                                start = androidx.compose.ui.unit.lerp(12.dp, 14.dp, p),
                                end = androidx.compose.ui.unit.lerp(10.dp, touchRoom() + 4.dp, p),
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RailMark(androidx.compose.ui.unit.lerp(16.dp, 18.dp, p))
                        Spacer(Modifier.width(8.dp))
                        NameAndNew(
                            name = {
                                Text(
                                    banner.title, color = scheme.onSurface, fontWeight = FontWeight.Bold,
                                    fontSize = androidx.compose.ui.unit.lerp(14.sp, 15.sp, p), lineHeight = androidx.compose.ui.unit.lerp(18.sp, 20.sp, p),
                                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            },
                            tag = { NewTag(banner.tag) },
                            gap = 6.dp,
                            modifier = Modifier.weight(1f),
                        )
                        // The boards' own "opens": their chevron, tint and size (RailBoardCard),
                        // pointing down; an up one means "collapse" there (UX review, round 2).
                        Icon(
                            Icons.Rounded.ExpandMore, contentDescription = null,
                            tint = scheme.onBackground.copy(alpha = 0.55f),
                            // Gone in the first part of the opening, so it never sits beside the close.
                            modifier = Modifier.size(20.dp).graphicsLayer { alpha = (1f - p * 2.5f).coerceIn(0f, 1f) },
                        )
                    }
                    if (p > 0f) {
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clipToBounds()
                                .revealHeight(p)
                                .graphicsLayer { alpha = words }
                                .padding(horizontal = 14.dp),
                        ) {
                            Spacer(Modifier.height(2.dp))
                            Text(banner.cardBody, color = scheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(4.dp))
                            PillButton(cta, onAdd)
                        }
                    }
                    // Tucked, the part under the board; open, the card's bottom padding.
                    Spacer(Modifier.height(androidx.compose.ui.unit.lerp(PEEK_UNDER, 8.dp, p)))
                }
            }
            if (p > 0f) {
                BannerClose(
                    closeLabel, { onHide(RailHideHow.BUTTON) },
                    Modifier.align(Alignment.TopEnd).padding(top = CARD_RAIL_HEIGHT, end = 4.dp).graphicsLayer { alpha = p },
                    enabled = opened,
                )
            }
        }
    }
}

/** [above] and [under] less height than it measures, drawn from [above] over its top: the rest reaches past it. */
private fun Modifier.tucked(above: Dp, under: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val a = above.roundToPx()
    val height = (placeable.height - a - under.roundToPx()).coerceAtLeast(0)
    layout(placeable.width, height) { placeable.place(0, -a) }
}

/** Shows [fraction] of its height from the top (clip it outside): the open card's words, unfolding. */
private fun Modifier.revealHeight(fraction: Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    layout(placeable.width, (placeable.height * fraction.coerceIn(0f, 1f)).roundToInt()) { placeable.place(0, 0) }
}

/** The open card's action: a 36 dp pill in the app's tint, 48 dp to touch; wraps, never truncates. */
@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val pill = RoundedCornerShape(50)
    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
        Box(
            Modifier
                .heightIn(min = 36.dp)
                .bannerButton(spoken = text, clickLabel = text, onClick = onClick, shape = pill)
                .background(scheme.primaryContainer)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, color = scheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
        }
    }
}

// ── 6. A row, like Settings ────────────────────────────────────────────────

private val TILE = 32.dp

/**
 * One row, as Settings offers a suggestion: a small red tile with the white
 * National Rail arrows, the name over the action, "New" and a chevron. The row
 * is the action. It hides by a swipe toward the start over a "Hide" action (as
 * Mail's rows do; the app tint, not red: hiding is not deleting), or by holding
 * it, or by a screen reader's action of the same name.
 */
@Composable
private fun RailRowBanner(
    banner: RailBanner, cta: String, closeLabel: String, hideWord: String, still: Boolean,
    onAdd: () -> Unit, onHide: (String) -> Unit, modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    // Moved by the finger directly, each step as it comes. Through an Animatable
    // each step was a launched snap, queued behind the release: when the last
    // step and the release came in one frame, that snap cancelled the return and
    // left the row half swiped over "Hide" (UX review, round 2). The return and
    // the slide out are one cancellable job; a new drag stops it.
    var dx by remember { mutableFloatStateOf(0f) }
    var settle by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var widthPx by remember { mutableIntStateOf(1) }
    var menu by remember { mutableStateOf(false) }
    var hiding by remember { mutableStateOf(false) }
    // Toward the start: left in a left-to-right language, right in the others.
    val toward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) 1f else -1f
    val hide: (String) -> Unit = { how ->
        if (!hiding) {
            hiding = true
            performHaptic(HapticType.TAP)
            settle?.cancel()
            settle = scope.launch {
                if (!still) androidx.compose.animation.core.animate(dx, widthPx * toward, animationSpec = tween(180, easing = FastOutLinearInEasing)) { v, _ -> dx = v }
                onHide(how)
            }
        }
    }
    val shape = RoundedCornerShape(CARD_CORNER)
    BoxWithConstraints(modifier.fillMaxWidth().onSizeChanged { widthPx = it.width.coerceAtLeast(1) }) {
        // "New" goes before the words are squeezed under 120 dp (very large text).
        val newWidth = textWidth(banner.tag, TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold)) + 14.dp
        val showNew = maxWidth - (12.dp + TILE + 12.dp) - (8.dp + newWidth) - (8.dp + 14.dp + 12.dp) >= 120.dp
        if (dx != 0f) {
            val uncovered = (abs(dx) / (widthPx * 0.4f)).coerceIn(0f, 1f)
            Box(Modifier.matchParentSize().clip(shape).background(scheme.primaryContainer)) {
                Text(
                    hideWord, color = scheme.onPrimaryContainer, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1,
                    modifier = Modifier.align(Alignment.CenterEnd).padding(horizontal = 20.dp).graphicsLayer { alpha = uncovered },
                )
            }
        }
        Surface(
            shape = shape,
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .offset { IntOffset(dx.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    enabled = !hiding,
                    state = rememberDraggableState { delta ->
                        val next = dx + delta
                        dx = if (toward < 0f) min(0f, next) else max(0f, next)
                    },
                    onDragStarted = { settle?.cancel() },
                    onDragStopped = { velocity ->
                        // Past 40%, or a quick flick that has already travelled 15%: a
                        // short swipe, or a fast scroll that starts on it, never hides.
                        if (abs(dx) > widthPx * 0.4f || (velocity * toward > 1600f && abs(dx) > widthPx * 0.15f)) hide(RailHideHow.SWIPE)
                        else {
                            settle?.cancel()
                            settle = scope.launch {
                                if (still) dx = 0f
                                else androidx.compose.animation.core.animate(dx, 0f, animationSpec = tween(200, easing = BANNER_EASE_OUT)) { v, _ -> dx = v }
                            }
                        }
                    },
                )
                .bannerButton(
                    spoken = "${banner.title}, ${banner.tag}. $cta",
                    clickLabel = cta,
                    onClick = onAdd,
                    shape = shape,
                    pressedScale = null,
                    enabled = !hiding,
                    actions = listOf(CustomAccessibilityAction(closeLabel) { hide(RailHideHow.ACTION); true }),
                    onLongClick = { menu = true },
                ),
        ) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(TILE).clip(RoundedCornerShape(8.dp)).background(RAIL_RED), contentAlignment = Alignment.Center) {
                    RailMark(20.dp, tint = Color.White)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(banner.title, color = scheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(cta, color = scheme.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (showNew) {
                    Spacer(Modifier.width(8.dp))
                    NewTag(banner.tag)
                }
                Spacer(Modifier.width(8.dp))
                // The house Settings row's chevron (SettingsUi): icon, tint and size.
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = scheme.onSurface.copy(alpha = 0.3f), modifier = Modifier.size(20.dp))
            }
            BannerMenu(menu, closeLabel, onDismiss = { menu = false }, onHide = { menu = false; hide(RailHideHow.MENU) })
        }
    }
}

// ── 7. Stations near you ───────────────────────────────────────────────────

private val TOKEN = 54.dp

/**
 * Train stations near the phone, as the share sheet offers people: a round
 * token for each with the National Rail mark and a small "+", its name and how
 * far it is. A tap opens setup at that station's "Where are you going?"; it is
 * never an instant add. With fewer stations than columns, "Search" opens the
 * station list. Found on the phone (`RailNearby`): home never asks for location
 * and never sends it. A fresher list in the first 3 seconds, before any touch,
 * cross-fades in place; later ones wait for the next visit.
 */
@Composable
private fun RailNearbyBanner(
    banner: RailBanner, closeLabel: String, hideWord: String, stations: List<RailNearbyPlaces.Near>,
    onAddStation: (RailNearbyPlaces.Near, Int) -> Unit, onSearch: () -> Unit, onHide: (String) -> Unit, modifier: Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    var shown by remember { mutableStateOf(stations) }
    var touched by remember { mutableStateOf(false) }
    val since = remember { TimeSource.Monotonic.markNow() }
    LaunchedEffect(stations) { if (!touched && since.elapsedNow() <= 3.seconds) shown = stations }
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) { awaitPointerEvent(PointerEventPass.Initial); touched = true }
                }
            },
    ) {
        val fontScale = LocalDensity.current.fontScale
        val columns = if (maxWidth >= 320.dp && fontScale <= 1.15f) 4 else 3
        val columnWidth = (maxWidth - 8.dp * (columns - 1)) / columns
        // Two lines kept for every name when one of them needs two, so the
        // distances stay level; one when all fit, so none floats below its name.
        // A name with a word wider than its column is drawn on one line (ending
        // in an ellipsis), so it counts as one here. Counted as two, it asked a
        // one-line name for two lines at least, which Compose refuses: home
        // crashed at launch for "Sawbridgeworth" in a 74 dp column (UX review,
        // round 2).
        val measurer = rememberTextMeasurer()
        val nameStyle = LocalTextStyle.current.merge(NEARBY_NAME_STYLE)
        val columnPx = with(LocalDensity.current) { columnWidth.roundToPx() }
        val nameLines = remember(shown, columns, columnPx, nameStyle) {
            val wraps = shown.take(columns).any { station ->
                !splitsAWord(measurer, station.name, nameStyle, columnPx) &&
                    measurer.measure(station.name, nameStyle, constraints = Constraints(maxWidth = columnPx.coerceAtLeast(1))).lineCount > 1
            }
            if (wraps) 2 else 1
        }
        Column(Modifier.fillMaxWidth().semantics { isTraversalGroup = true }) {
            Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    banner.nearbyTitle, color = scheme.onSurfaceVariant, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 18.sp,
                    // Starts over the first circle, as "Hide" ends over the last.
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = ((columnWidth - TOKEN) / 2).coerceAtLeast(0.dp)).semantics { heading() },
                )
                Box(
                    Modifier
                        .requiredHeight(touchRoom())
                        .widthIn(min = 48.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable(role = Role.Button, onClickLabel = closeLabel) { performHaptic(HapticType.TAP); onHide(RailHideHow.BUTTON) }
                        .semantics { contentDescription = closeLabel }
                        .testTag(TestTags.Home.RAIL_BANNER_HIDE)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(hideWord, color = scheme.onSurfaceVariant, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp, maxLines = 1)
                }
            }
            Spacer(Modifier.height(4.dp))
            Crossfade(targetState = shown.take(columns), animationSpec = tween(150), label = "rail_nearby") { list ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    for (i in 0 until columns) {
                        val station = list.getOrNull(i)
                        when {
                            station != null -> NearbyToken(
                                name = station.name,
                                under = RailNearbyPlaces.distanceText(station.metres),
                                spoken = banner.tokenSpoken(station.name, RailNearbyPlaces.distanceSpoken(station.metres)),
                                columnWidth = columnWidth,
                                lines = nameLines,
                                nameStyle = nameStyle,
                                onClick = { onAddStation(station, i) },
                                modifier = Modifier.weight(1f).testTag(TestTags.Home.RAIL_BANNER_ADD),
                            ) { RailMark(24.dp) }
                            i == list.size -> NearbyToken(
                                name = banner.search,
                                under = "",
                                spoken = banner.searchSpoken,
                                columnWidth = columnWidth,
                                lines = nameLines,
                                nameStyle = nameStyle,
                                onClick = onSearch,
                                modifier = Modifier.weight(1f),
                                badge = false,
                            ) { Icon(Icons.Rounded.Search, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(22.dp)) }
                            else -> Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyToken(
    name: String, under: String, spoken: String, columnWidth: Dp, lines: Int, nameStyle: TextStyle, onClick: () -> Unit, modifier: Modifier,
    badge: Boolean = true, mark: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val press by animateFloatAsState(if (pressed) 0.94f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessHigh), label = "rail_token_press")
    // A word wider than the column is never split: one line, ending in an ellipsis.
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widthPx = with(density) { columnWidth.roundToPx() }
    val splitsWord = remember(name, widthPx, nameStyle) { splitsAWord(measurer, name, nameStyle, widthPx) }
    // Every name takes the same height, so the distances stay level; by height,
    // never `minLines`, which a one-line name must not be asked for twice.
    val nameHeight = with(density) { (nameStyle.lineHeight * lines).toDp() }
    Column(
        modifier
            .clearAndSetSemantics {
                role = Role.Button
                contentDescription = spoken
                onClick(label = null) { onClick(); true }
            }
            .clickable(interactionSource = interaction, indication = null) { performHaptic(HapticType.TAP); onClick() }
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(TOKEN).graphicsLayer { scaleX = press; scaleY = press }) {
            Box(
                Modifier
                    .size(TOKEN)
                    .focusRing(focused, CircleShape, scheme.primary)
                    .clip(CircleShape)
                    .background(scheme.surface)
                    .border(1.dp, scheme.outline, CircleShape),
                contentAlignment = Alignment.Center,
            ) { mark() }
            if (badge) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .offset(3.dp, 3.dp)
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(scheme.background)
                        .padding(2.dp)
                        .clip(CircleShape)
                        // Opaque, as the top bar's +: four solid amber badges shout on dark.
                        .background(scheme.primaryContainer.compositeOver(scheme.background)),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Rounded.Add, contentDescription = null, tint = scheme.primary, modifier = Modifier.size(10.dp)) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name, color = scheme.onSurface, style = nameStyle,
            maxLines = if (splitsWord) 1 else 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            modifier = Modifier.heightIn(min = nameHeight),
        )
        Text(under, color = scheme.onSurfaceVariant, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
    }
}

private val NEARBY_NAME_STYLE = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 15.sp)

/** Whether [name] has a word wider than [widthPx] in [style]: such a name is drawn on one line. */
private fun splitsAWord(measurer: androidx.compose.ui.text.TextMeasurer, name: String, style: TextStyle, widthPx: Int): Boolean =
    name.split(' ').any { word -> word.isNotEmpty() && measurer.measure(word, style).size.width > widthPx }

// ── 8. A line under the name ───────────────────────────────────────────────

/**
 * The top bar's title with one line under the Stationly name: the mark,
 * "National Rail is here" and a chevron, in the app colour. The whole lockup is
 * one button while the line shows, opening the add flow; a small ✕ after the
 * line hides it (owner, 2026-12-26: the hold-for-a-menu close was not findable). Fits inside today's 64 dp bar:
 * the name lifts 9 dp and nothing below moves; when the line goes, the name
 * settles back.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RailCaptionLockup(
    banner: RailBanner?,
    hasRailStation: Boolean,
    lastClose: Boolean,
    still: Boolean,
    onAdd: () -> Unit,
    onHide: (String) -> Unit,
    wordmark: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val dim by animateFloatAsState(if (pressed) 0.5f else 1f, tween(100), label = "rail_caption_press")
    val captioned = banner != null
    // Kept while it fades, so its words do not vanish under the fade.
    val last = remember { mutableStateOf(banner) }
    if (banner != null) last.value = banner
    val shownBanner = last.value
    BoxWithConstraints(contentAlignment = Alignment.Center) {
        val full = shownBanner?.caption.orEmpty()
        // The theme's text, so its letter spacing matches the rest of the app (UX review, round 2).
        val style = LocalTextStyle.current.merge(TextStyle(fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp))
        val words = if (textWidth(full, style) + 15.dp + 8.dp + CAPTION_CLOSE <= maxWidth) full else shownBanner?.captionShort.orEmpty()
        val cta = shownBanner?.let { if (hasRailStation) it.ctaMore else it.cta }.orEmpty()
        val closeLabel = shownBanner?.let { if (lastClose) it.closeLast else it.close }.orEmpty()
        Column(
            Modifier
                .then(
                    if (captioned) Modifier
                        .clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = "Stationly. ${shownBanner?.caption.orEmpty()}. $cta"
                            onClick(label = cta) { onAdd(); true }
                            customActions = listOf(CustomAccessibilityAction(closeLabel) { onHide(RailHideHow.ACTION); true })
                        }
                        .testTag(TestTags.Home.RAIL_BANNER_ADD)
                        .combinedClickable(
                            interactionSource = interaction,
                            indication = null,
                            onClick = { performHaptic(HapticType.TAP); onAdd() },
                        )
                    else Modifier
                )
                .padding(horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            wordmark()
            androidx.compose.animation.AnimatedVisibility(
                visible = captioned,
                enter = if (still) androidx.compose.animation.EnterTransition.None
                else androidx.compose.animation.fadeIn(tween(150)) + androidx.compose.animation.expandVertically(tween(200, easing = BANNER_EASE_OUT)),
                exit = if (still) androidx.compose.animation.fadeOut(tween(150))
                else androidx.compose.animation.fadeOut(tween(150)) + androidx.compose.animation.shrinkVertically(tween(200, easing = BANNER_EASE_OUT)),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.height(2.dp))
                    // No National Rail mark: right under the red Stationly logo it made two
                    // red marks in 40 dp. The words and the house link chevron (Board) carry it.
                    Row(Modifier.heightIn(min = 16.dp).graphicsLayer { alpha = dim }, verticalAlignment = Alignment.CenterVertically) {
                        Text(words, color = scheme.primary, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = scheme.primary.copy(alpha = 0.8f), modifier = Modifier.size(15.dp))
                        // The close: small and quiet, its own tap (the line itself adds).
                        Box(
                            Modifier.size(CAPTION_CLOSE).clip(CircleShape)
                                .clickable { performHaptic(HapticType.TAP); onHide(RailHideHow.BUTTON) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(Modifier.size(15.dp).background(scheme.onSurface.copy(alpha = 0.07f), CircleShape), contentAlignment = Alignment.Center) {
                                Icon(Icons.Outlined.Close, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(10.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The caption's close: its tap area, kept inside the 64 dp bar. */
private val CAPTION_CLOSE = 24.dp

// ── 9. A small capsule ─────────────────────────────────────────────────────

/**
 * One centred pill, hugging its content: the mark, "National Rail is here", a
 * hairline, "Add", and the close. Everything before the close adds.
 */
@Composable
private fun RailCapsuleBanner(banner: RailBanner, cta: String, closeLabel: String, onAdd: () -> Unit, onHide: (String) -> Unit, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val room = touchRoom()
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessHigh), label = "rail_capsule_press")
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val style = LocalTextStyle.current.merge(TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp))
        val around = 14.dp + 16.dp + 8.dp + 10.dp + 1.dp + 12.dp + textWidth(banner.ctaShort, style) + 12.dp + room
        val words = if (textWidth(banner.caption, style) + around <= maxWidth) banner.caption else banner.captionShort
        Surface(
            shape = CircleShape,
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outline),
            modifier = Modifier
                .widthIn(max = maxWidth)
                .height(room)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .focusRing(focused, CircleShape, scheme.primary)
                .semantics { isTraversalGroup = true },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxHeight()
                        .clearAndSetSemantics {
                            role = Role.Button
                            contentDescription = "${banner.caption}. $cta"
                            onClick(label = cta) { onAdd(); true }
                        }
                        .testTag(TestTags.Home.RAIL_BANNER_ADD)
                        .clickable(interactionSource = interaction, indication = null) { performHaptic(HapticType.TAP); onAdd() }
                        .padding(start = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RailMark(16.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(words, color = scheme.onSurface, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.width(1.dp).height(18.dp).background(scheme.outline))
                    Text(banner.ctaShort, color = scheme.primary, style = style, maxLines = 1, modifier = Modifier.padding(horizontal = 12.dp))
                }
                BannerClose(closeLabel, { onHide(RailHideHow.BUTTON) }, size = room)
            }
        }
    }
}

// ── Shared ─────────────────────────────────────────────────────────────────

/** The National Rail red, for the row's app-style tile. */
private val RAIL_RED = Color(0xFFE32017)

/** The smallest touch target: 44 dp on the iPhone, 48 dp on Android. */
@Composable
private fun touchRoom(): Dp {
    val ios = remember { com.stationly.core.platform.Platform.getPlatformName() == "iOS" }
    return if (ios) 44.dp else 48.dp
}

/** How wide [text] is drawn in [style]. */
@Composable
private fun textWidth(text: String, style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(text, style, density) { with(density) { measurer.measure(text, style).size.width.toDp() } }
}

/** "New", as a small capsule in the app's tint. */
@Composable
private fun NewTag(text: String) {
    val scheme = MaterialTheme.colorScheme
    Text(
        text, color = scheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(scheme.primaryContainer).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** The name and "New" side by side; "New" goes before the name would be cut short. */
@Composable
private fun NameAndNew(name: @Composable () -> Unit, tag: @Composable () -> Unit, gap: Dp, modifier: Modifier = Modifier) {
    Layout(contents = listOf(name, tag), modifier = modifier) { (names, tags), constraints ->
        val g = gap.roundToPx()
        val tagPlaceable = tags.first().measure(Constraints())
        val wants = names.first().maxIntrinsicWidth(Constraints.Infinity)
        val withTag = constraints.maxWidth == Constraints.Infinity || wants + g + tagPlaceable.width <= constraints.maxWidth
        val nameMax = if (withTag && constraints.maxWidth != Constraints.Infinity) constraints.maxWidth - g - tagPlaceable.width else constraints.maxWidth
        val namePlaceable = names.first().measure(Constraints(maxWidth = nameMax.coerceAtLeast(0)))
        val height = max(namePlaceable.height, if (withTag) tagPlaceable.height else 0)
        // Given more room than it needs, it takes it all and keeps to the start.
        val width = max(namePlaceable.width + if (withTag) g + tagPlaceable.width else 0, constraints.minWidth)
        layout(width, height) {
            namePlaceable.place(0, (height - namePlaceable.height) / 2)
            if (withTag) tagPlaceable.place(namePlaceable.width + g, (height - tagPlaceable.height) / 2)
        }
    }
}

/**
 * One button: its words read once, its tap does [onClick] with a buzz, the
 * app's press (a scale for shapes, or a highlight clipped to [shape] when
 * [pressedScale] is null), and a 2 dp ring outside it when focused.
 */
@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.bannerButton(
    spoken: String,
    clickLabel: String,
    onClick: () -> Unit,
    shape: Shape,
    pressedScale: Float? = 0.97f,
    enabled: Boolean = true,
    actions: List<CustomAccessibilityAction> = emptyList(),
    onLongClick: (() -> Unit)? = null,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    val press by animateFloatAsState(
        if (pressed && enabled) 1f else 0f,
        spring(dampingRatio = if (pressedScale != null) 0.7f else 1f, stiffness = Spring.StiffnessHigh),
        label = "banner_press",
    )
    val ring = MaterialTheme.colorScheme.primary
    val tint = MaterialTheme.colorScheme.onSurface
    this
        .graphicsLayer {
            if (pressedScale != null) {
                val s = 1f - (1f - pressedScale) * press
                scaleX = s; scaleY = s
            }
        }
        .focusRing(focused, shape, ring)
        .clip(shape)
        .drawWithContent {
            drawContent()
            if (pressedScale == null && press > 0.01f) drawRect(tint.copy(alpha = 0.06f * press))
        }
        .clearAndSetSemantics {
            role = Role.Button
            contentDescription = spoken
            onClick(label = clickLabel) { if (enabled) onClick(); enabled }
            if (onLongClick != null) onLongClick(label = actions.firstOrNull()?.label) { onLongClick(); true }
            if (actions.isNotEmpty()) customActions = actions
        }
        .combinedClickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            onClick = { performHaptic(HapticType.TAP); onClick() },
            onLongClick = onLongClick,
        )
}

/** A 2 dp ring outside [shape] while [focused] (keyboard, switch access). */
private fun Modifier.focusRing(focused: Boolean, shape: Shape, color: Color): Modifier =
    if (!focused) this else drawWithContent {
        drawContent()
        val grow = 2.dp.toPx()
        val outline = shape.createOutline(Size(size.width + grow * 2, size.height + grow * 2), layoutDirection, this)
        translate(-grow, -grow) { drawOutline(outline, color, style = Stroke(grow)) }
    }

/** The close, quiet: its own stop, after the banner's; a faint disc while pressed. */
@Composable
private fun BannerClose(label: String, onHide: () -> Unit, modifier: Modifier = Modifier, size: Dp = touchRoom(), enabled: Boolean = true) {
    val scheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .size(size)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClickLabel = label) {
                performHaptic(HapticType.TAP); onHide()
            }
            .semantics { contentDescription = label }
            .testTag(TestTags.Home.RAIL_BANNER_HIDE),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(28.dp)
                .focusRing(focused, CircleShape, scheme.primary)
                .clip(CircleShape)
                .background(if (pressed) scheme.onSurface.copy(alpha = 0.08f) else Color.Transparent),
        )
        Icon(Icons.Outlined.Close, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
    }
}

/** The long-press menu: one row, the close label, in the card's colours. */
@Composable
private fun BannerMenu(expanded: Boolean, closeLabel: String, onDismiss: () -> Unit, onHide: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(14.dp),
        containerColor = scheme.surface,
        border = BorderStroke(1.dp, scheme.outline),
    ) {
        DropdownMenuItem(
            text = { Text(closeLabel, color = scheme.onSurface, fontSize = 15.sp) },
            onClick = { performHaptic(HapticType.TAP); onHide() },
            modifier = Modifier.heightIn(min = 48.dp),
        )
    }
}

/** The National Rail mark: the served icon once on the phone, else the one built in (never a gap). */
@Composable
internal fun RailMark(size: Dp, tint: Color? = null) {
    val icon = remember { ModeIconStore.cachedIconBitmap(RailMode.ID) }
    val filter = tint?.let { ColorFilter.tint(it) }
    if (icon != null) {
        Image(bitmap = icon, contentDescription = null, colorFilter = filter, modifier = Modifier.size(size))
    } else {
        Image(painter = painterResource(Res.drawable.national_rail_mark), contentDescription = null, colorFilter = filter, modifier = Modifier.size(size))
    }
}

/**
 * What this phone remembers for the National Rail banner's served rules
 * (`RailBanner.shows`): when it was last hidden on home and how often
 * (`snooze_days`, `max_closes`), when it first showed (`max_days`), and its
 * kept place in the rollout (`percent`). Durable where it describes the phone rather than
 * the account, so signing out neither restarts `max_days` nor moves the
 * phone's place in a rollout. All of it but the place belongs to one
 * `campaign`: a new one starts it afresh.
 */
internal object RailBannerMemory {
    data class Memory(
        val hiddenAtMs: Long?,
        val firstSeenMs: Long?,
        val bucket: Int,
        val closes: Int = 0,
        val campaign: String = "1",
        /** Its place in a split between looks (`rail.banner.looks`), apart from [bucket]. */
        val armBucket: Int = 0,
    )

    /** The last read: what home is first drawn with, so the banner never pops in above a board. */
    var cached: Memory? = null
        private set

    private val reading = kotlinx.coroutines.sync.Mutex()

    /**
     * Starts the first read as the process starts (Android's Application, the
     * iPhone's Compose host), off the main thread, so home's first frame has it.
     * Read inside home instead, it waited behind home's first frame and the
     * banner arrived a frame after the boards (Fold, 2026-12-25).
     */
    fun warmStart() {
        @OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
        kotlinx.coroutines.GlobalScope.launch(kotlinx.coroutines.Dispatchers.Default) { runCatching { read() } }
    }

    /**
     * What this phone remembers, as stored. Needs no served value, so it is
     * safe before any config has loaded: it never clears anything (only
     * [forCampaign] does, once the served campaign is known).
     */
    suspend fun read(): Memory = reading.withLock {
        val storage = com.stationly.core.platform.Platform.storageManager
        // A phone from before campaigns kept campaign 1's memory.
        val kept = runCatching { storage.loadDurable(RailBanner.CAMPAIGN_MEMORY_KEY) }.getOrNull()?.takeIf { it.isNotBlank() } ?: "1"
        // "Hide for now" is this phone's, so it outlives signing out (UX review,
        // round 2). Builds before 2026-12-25 kept it with the account: read
        // there once and moved.
        val hidden = durableOrMoved(storage, RailBanner.HIDDEN_AT_KEY)?.toLongOrNull()
        val closes = durableOrMoved(storage, RailBanner.CLOSES_KEY)?.toIntOrNull() ?: 0
        val first = runCatching { storage.loadDurable(RailBanner.FIRST_SEEN_KEY) }.getOrNull()?.toLongOrNull()
        val bucket = runCatching {
            storage.loadDurable(RailBanner.BUCKET_KEY)?.toIntOrNull()?.takeIf { it in 0..99 }
                ?: (0..99).random().also { storage.saveDurable(RailBanner.BUCKET_KEY, it.toString()) }
        }.getOrDefault(0)
        val armBucket = runCatching {
            storage.loadDurable(RailBanner.ARM_BUCKET_KEY)?.toIntOrNull()?.takeIf { it in 0..99 }
                ?: (0..99).random().also { storage.saveDurable(RailBanner.ARM_BUCKET_KEY, it.toString()) }
        }.getOrDefault(0)
        Memory(hiddenAtMs = hidden, firstSeenMs = first, bucket = bucket, closes = closes, campaign = kept, armBucket = armBucket).also { cached = it }
    }

    /**
     * The memory for the served [campaign]: a different one from the one kept
     * starts afresh on this phone (hidden, closes and first seen forgotten; its
     * place in `percent` kept). Only with a campaign that was
     * actually served: the built-in "1" before a config loads would wipe a
     * newer campaign's snooze on every cold start.
     */
    suspend fun forCampaign(campaign: String): Memory {
        val now = cached ?: read()
        if (now.campaign == campaign) return now
        val storage = com.stationly.core.platform.Platform.storageManager
        reading.withLock {
            runCatching {
                storage.removeDurable(RailBanner.HIDDEN_AT_KEY)
                storage.removeDurable(RailBanner.CLOSES_KEY)
                storage.saveString(RailBanner.HIDDEN_AT_KEY, "")
                storage.saveString(RailBanner.CLOSES_KEY, "")
                storage.removeDurable(RailBanner.FIRST_SEEN_KEY)
                storage.saveDurable(RailBanner.CAMPAIGN_MEMORY_KEY, campaign)
            }
        }
        return read()
    }

    /** [key] from the phone's own storage, or moved there from the account's, where older builds kept it. */
    private suspend fun durableOrMoved(storage: com.stationly.core.platform.StorageManager, key: String): String? {
        runCatching { storage.loadDurable(key) }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        val old = runCatching { storage.loadString(key) }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
        runCatching { storage.saveDurable(key, old); storage.saveString(key, "") }
        return old
    }

    /** The first time it shows on this phone starts `max_days`; later times change nothing. */
    suspend fun markSeen(nowMs: Long = now()) {
        val storage = com.stationly.core.platform.Platform.storageManager
        runCatching {
            if (storage.loadDurable(RailBanner.FIRST_SEEN_KEY)?.toLongOrNull() == null) {
                storage.saveDurable(RailBanner.FIRST_SEEN_KEY, nowMs.toString())
                cached = cached?.copy(firstSeenMs = nowMs)
            }
        }
    }

    /**
     * "Hide for now" on home: snoozed from [nowMs], and the [closes]th time (for
     * `max_closes`). [look] and [arm] say which look was hidden and which this
     * phone was due; [how] how it was hidden (`RailHideHow`).
     */
    suspend fun recordClose(nowMs: Long, closes: Int, campaign: String, look: String? = null, arm: String? = null, how: String? = null, visit: Visit? = null) {
        cached = cached?.copy(hiddenAtMs = nowMs, closes = closes)
        val storage = com.stationly.core.platform.Platform.storageManager
        runCatching {
            storage.saveDurable(RailBanner.HIDDEN_AT_KEY, nowMs.toString())
            storage.saveDurable(RailBanner.CLOSES_KEY, closes.toString())
        }
        ActivityLog.record(
            ActivityEvents.RAIL_BANNER_HIDDEN,
            mapOf("closes" to "$closes", "campaign" to campaign) + looks(look, arm) + listOfNotNull(how?.let { "how" to it }) + props(visit),
        )
    }

    /**
     * Logs a showing at [place], at most once a London day per place, campaign
     * and look ([look] drawn, [arm] due), so the looks can be compared.
     */
    suspend fun logShown(place: RailBanner.Place, campaign: String, look: String? = null, arm: String? = null, visit: Visit? = null, nowMs: Long = now()) {
        val day = kotlinx.datetime.Instant.fromEpochMilliseconds(nowMs)
            .toLocalDateTime(kotlinx.datetime.TimeZone.of("Europe/London")).date.toString()
        val key = "${RailBanner.SHOWN_DAY_KEY}_${place.name.lowercase()}"
        val stamp = listOfNotNull(campaign, look, day).joinToString(":")
        val storage = com.stationly.core.platform.Platform.storageManager
        if (runCatching { storage.loadDurable(key) }.getOrNull() == stamp) return
        runCatching { storage.saveDurable(key, stamp) }
        ActivityLog.record(ActivityEvents.RAIL_BANNER_SHOWN, mapOf("place" to place.name.lowercase(), "campaign" to campaign) + looks(look, arm) + props(visit))
    }

    /**
     * A tap that starts the add flow: [target] add, station (with its [slot]) or search.
     * A home tap keeps the credit for its window: the mode step's tile, tapped
     * on the way through the flow it opened, does not take it (product review,
     * round 2).
     */
    fun logTapped(
        place: RailBanner.Place, campaign: String, look: String? = null, arm: String? = null,
        target: String? = null, slot: Int? = null, visit: Visit? = null,
    ) {
        val nowMs = now()
        val held = addFrom?.takeIf { it.place == RailBanner.Place.HOME.name.lowercase() && nowMs - it.atMs in 0..ADD_WINDOW_MS }
        if (held == null || place == RailBanner.Place.HOME) {
            addFrom = AddFrom(place.name.lowercase(), campaign, nowMs, look, arm, target, visit?.split)
        }
        ActivityLog.record(
            ActivityEvents.RAIL_BANNER_TAPPED,
            mapOf("place" to place.name.lowercase(), "campaign" to campaign) + looks(look, arm) +
                listOfNotNull(target?.let { "target" to it }, slot?.let { "slot" to "$it" }) + props(visit),
        )
    }

    /** The tucked card opened, which is not yet a tap toward adding. */
    fun logOpened(campaign: String, look: String?, arm: String?, visit: Visit? = null) {
        ActivityLog.record(ActivityEvents.RAIL_BANNER_OPENED, mapOf("campaign" to campaign) + looks(look, arm) + props(visit))
    }

    /**
     * What home knows of the phone, kept with each of its banner events, so the
     * looks can be compared fairly (product review, round 2): [split] is the
     * look its place in `rail.banner.looks` gives it, which never changes (its
     * `arm` turns into the later look after a week or a close); [atLimit]
     * whether it already has as many stations as it may (a tap is then refused,
     * not a change of mind); [hasRail] whether a train station is saved already;
     * [personal] what it said about the phone's own stations ("twin", "nearby"
     * or "none"), so the personal notes can be compared with the general words.
     */
    data class Visit(val split: String, val atLimit: Boolean, val hasRail: Boolean, val personal: String = "none")

    private fun props(visit: Visit?): Map<String, String> =
        visit?.let { mapOf("split" to it.split, "at_limit" to "${it.atLimit}", "has_rail" to "${it.hasRail}", "personal" to it.personal) } ?: emptyMap()

    private fun looks(look: String?, arm: String?): Map<String, String> =
        listOfNotNull(look?.let { "look" to it }, arm?.let { "arm" to it }).toMap()

    /** The banner tap that started the add flow under way. */
    private data class AddFrom(
        val place: String, val campaign: String, val atMs: Long, val look: String?, val arm: String?, val target: String?, val split: String?,
    )
    private var addFrom: AddFrom? = null

    /**
     * For `board.added` of a National Rail board: where the add came from when
     * a banner tap started it in the last [ADD_WINDOW_MS] (UX review, round 2:
     * shown, tapped and hidden alone cannot say whether the banner led to a
     * station). Used once: the next board is not counted again.
     */
    fun takeAddSource(nowMs: Long = now()): Map<String, String> {
        val from = addFrom ?: return emptyMap()
        addFrom = null
        if (nowMs - from.atMs !in 0..ADD_WINDOW_MS) return emptyMap()
        return mapOf("from" to "rail_banner", "banner_place" to from.place, "banner_campaign" to from.campaign) +
            listOfNotNull(
                from.look?.let { "banner_look" to it },
                from.arm?.let { "banner_arm" to it },
                from.target?.let { "banner_target" to it },
                from.split?.let { "banner_split" to it },
            )
    }

    private const val ADD_WINDOW_MS = 30 * 60 * 1000L

    private fun now() = kotlinx.datetime.Clock.System.now().toEpochMilliseconds()
}

/**
 * [RailBannerMemory] for the served [campaign] (null until a config has loaded:
 * read only, nothing cleared); starts from the last read so home is decided on
 * its first frame, and is null only before any read, so nothing shows before
 * the rules can be applied.
 */
@Composable
internal fun rememberRailBannerMemory(campaign: String?): androidx.compose.runtime.State<RailBannerMemory.Memory?> =
    androidx.compose.runtime.produceState(
        initialValue = RailBannerMemory.cached?.takeIf { campaign == null || it.campaign == campaign }, campaign,
    ) {
        value = if (campaign == null) RailBannerMemory.read() else RailBannerMemory.forCampaign(campaign)
    }
