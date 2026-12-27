package com.stationly.app.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import com.stationly.app.platform.HapticType
import com.stationly.app.platform.performHaptic
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The furniture every settings screen is built from.
 *
 * There are three of these screens now — home, one station, the screensaver —
 * and until this file existed each had grown its own copy of the same six
 * pieces: a section label, a caption, a bordered card, a hairline divider, a
 * navigating row and a picker tile. The copies were already drifting in padding,
 * corner radius and label alpha, which is the kind of difference a user cannot
 * name but reads as the app being assembled from parts.
 *
 * Everything here is deliberately unconfigurable beyond what two callers
 * genuinely need. A component with a knob for every difference is a second way
 * of writing the same divergence.
 */

/**
 * Heading above a block.
 *
 * Marked as a heading, so VoiceOver's rotor and TalkBack's heading navigation
 * can jump section to section instead of reading every row on the way.
 * [trailing] is a quiet fact about the block on the right of the same line,
 * such as how many stations it holds; it is read with the heading.
 */
@Composable
fun SettingsSectionLabel(text: String, trailing: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 4.dp, end = 4.dp, bottom = 10.dp)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f),
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(
                trailing,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.45f),
            )
        }
    }
}

/**
 * One quiet line under a control, saying what it does. Keep it short.
 *
 * [minLines] reserves height for a caption whose WORDS change with the setting
 * above it. Without it the block is as tall as whichever sentence is showing, so
 * a caption that wraps to two lines in one state and one in the other resizes
 * the page under the user's finger at the exact moment they tap — everything
 * below jumps. Prefer the [SettingsCaption] overload taking every variant, which
 * measures them instead of guessing; use this when the variants cannot be
 * enumerated because they are built from live data.
 */
@Composable
fun SettingsCaption(text: String, minLines: Int = 1) {
    Text(
        text,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        minLines = minLines,
        // 0.6, not 0.5: on the light theme 0.5 fell under 4.5:1 contrast.
        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
        modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp),
    )
}

/**
 * A caption that changes with the control above it, without the page moving.
 *
 * Every variant is laid out, one on top of another, so the block is always as
 * tall as the LONGEST of them and the height cannot depend on which is showing.
 * Only the selected one is painted; the rest sit at zero alpha.
 *
 * This is measured rather than reserved with a line count, because a line count
 * is a guess about a width and a font scale. The same two sentences wrap
 * differently on an SE and at accessibility text sizes, and a caption that stops
 * jumping on the test device and starts again on someone else's has not been
 * fixed.
 *
 * The swap is a cross-fade rather than a cut. The height is already still, so
 * the only thing left moving is the words, and fading them reads as one caption
 * rewording itself instead of two captions trading places.
 */
@Composable
fun SettingsCaption(variants: List<String>, selected: Int) {
    Box(modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp)) {
        variants.forEachIndexed { index, text ->
            val isShown = index == selected
            val fade by animateFloatAsState(if (isShown) 1f else 0f, label = "caption_fade")
            Text(
                text,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                modifier = Modifier
                    .alpha(fade)
                    // The unpainted variants are still in the layout, so without
                    // this a screen reader would read every state of the setting
                    // as though all of them were true at once.
                    .then(if (isShown) Modifier else Modifier.clearAndSetSemantics {}),
            )
        }
    }
}

/** A bordered surface holding a group of rows. */
@Composable
fun SettingsCard(
    borderColor: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.10f),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column(content = content)
    }
}

/** Hairline between rows, inset past the icon column so it reads as a group. */
@Composable
fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 52.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.07f))
    )
}

/**
 * A row that goes somewhere: icon, title, one line of subtitle, chevron.
 *
 * The chevron is not optional. Every row using this navigates — to another
 * screen, or out to iOS Settings — and a row that leads somewhere without
 * saying so is the one thing iOS users reliably expect to be told.
 *
 * Presses fill rather than scale: a full-width row shrinking pulls its own edges
 * away from the screen's, which reads as the layout breaking. See [pressHighlight].
 */
@Composable
fun SettingsActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    /** For the device UI tests ([com.stationly.app.testing.TestTags]); no effect on what is shown. */
    testTag: String? = null,
    /**
     * The row's current state on the right, before the arrow, the way iOS
     * Settings shows "On" beside a row. Only when it is known for certain.
     */
    value: String? = null,
    /**
     * The arrow at the end. A chevron goes deeper into the app; a row that
     * leaves for the phone's own settings passes an outward arrow, so nobody
     * is surprised to land somewhere else.
     */
    trailingIcon: ImageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
) {
    Row(
        modifier = Modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .pressHighlight(onClick = onClick, enabled = enabled)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint.copy(alpha = 0.8f), modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = tint)
            Spacer(Modifier.height(3.dp))
            Text(
                subtitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (value != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                value,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            trailingIcon,
            null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f),
            modifier = Modifier.size(if (trailingIcon == Icons.AutoMirrored.Rounded.KeyboardArrowRight) 20.dp else 16.dp),
        )
    }
}

/**
 * One option in a picker, chosen by looking at it rather than by reading it.
 *
 * The [artwork] slot is the whole point: both places this is used are choosing
 * between LAYOUTS, and a layout is a picture. A sentence describing one makes
 * the user render it in their head and compare that against another sentence.
 *
 * Selection is carried by the border rather than a fill, because the artwork
 * inside already owns the tile's colour and a tinted fill behind a dark board
 * preview does nothing at all. [showTick] adds a second, redundant cue where the
 * artwork is dark enough that a 2dp border alone is easy to miss.
 */
@Composable
fun PickerTile(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: Dp = 12.dp,
    showTick: Boolean = false,
    /**
     * False when the artwork already says what it is (the Board text samples
     * carry their name in their own header line). The caption row goes, the
     * tick moves to the tile's corner, and [label] is still what a screen
     * reader announces.
     */
    showLabel: Boolean = true,
    artwork: @Composable ColumnScope.() -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val borderColor by animateColorAsState(
        if (selected) accent else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.12f),
        label = "tile_border",
    )
    val borderWidth by animateDpAsState(if (selected) 2.dp else 1.dp, label = "tile_border_width")
    val tick: @Composable () -> Unit = {
        Box(
            modifier = Modifier.size(16.dp).background(accent, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.Check,
                null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(11.dp),
            )
        }
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .border(BorderStroke(borderWidth, borderColor), RoundedCornerShape(16.dp))
            .pressScale(onClick = onClick)
            // The choice is shown by a border and a weight, which VoiceOver and
            // TalkBack cannot see: "List" was read the same chosen or not. One
            // of a set, so announced as one, as the board chips are.
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                this.selected = selected
                if (!showLabel) contentDescription = label
            },
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            artwork()
            if (showLabel) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = if (selected) 1f else 0.6f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (showTick) TextAlign.Start else TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    if (showTick && selected) tick()
                }
            }
        }
        if (!showLabel && showTick && selected) {
            // Top corner: over the end of the board's centred header line,
            // which is empty there, never over a departure's time.
            Box(Modifier.align(Alignment.TopEnd).padding(4.dp)) { tick() }
        }
    }
}

/**
 * The last thing on a settings page: "Done", which says the choices are kept and
 * takes the user back.
 *
 * Every choice above it is already saved the moment it is made, so this saves
 * nothing new. It is here for the people who look for a way to finish (owner,
 * 2026-12-24: "for some users this visual cue would be helpful"): the tick draws
 * itself, the word becomes [savedLabel], and the page goes back a beat later, so
 * the confirmation is seen rather than implied.
 *
 * The app's confirm button (the selection flow's "Save"), sized for the end of a
 * page: solid primary, never a gradient, a tick and not a flourish. Pressing it
 * twice does nothing more.
 */
@Composable
fun SettingsDoneButton(
    label: String,
    savedLabel: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String? = null,
) {
    var saved by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(if (pressed && !saved) 0.97f else 1f, tween(110), label = "done_press")
    // The tick is drawn: at rest it is whole; tapped, it draws in from nothing.
    val draw = remember { Animatable(1f) }
    LaunchedEffect(saved) {
        if (!saved) return@LaunchedEffect
        draw.snapTo(0f)
        draw.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
        delay(160)
        onDone()
    }
    val onPrimary = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier
            .fillMaxWidth()
            .height(50.dp)
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .graphicsLayer { scaleX = press; scaleY = press }
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primary)
            .clickable(interactionSource = interaction, indication = null, enabled = !saved) {
                performHaptic(HapticType.SUCCESS)
                saved = true
            }
            .semantics { role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DrawnTick(progress = draw.value, color = onPrimary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(
                if (saved) savedLabel else label,
                color = onPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.2.sp,
            )
        }
    }
}

/** A tick stroked from its short arm to its long one, [progress] of the way. */
@Composable
private fun DrawnTick(progress: Float, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.18f, h * 0.53f)
            lineTo(w * 0.41f, h * 0.76f)
            lineTo(w * 0.84f, h * 0.29f)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), part, true)
        drawPath(part, color, style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
