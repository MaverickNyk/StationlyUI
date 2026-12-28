package com.stationly.app.ui.dream

import com.stationly.app.ui.util.LocalStillFrame
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.ui.util.RailCopy
import com.stationly.app.ui.util.rememberMinuteTick
import com.stationly.app.ui.util.rememberTickedPredictions
import com.stationly.core.model.PredictionDisplay
import com.stationly.core.model.RailStatus
import com.stationly.core.util.RailOneLine
import com.stationly.core.util.RailOperators
import com.stationly.core.util.RailQuiet
import com.stationly.core.util.RailRow
import com.stationly.core.util.StationlyFormatters
import com.stationly.app.ui.summary.components.lineColorForTheme
import com.stationly.app.ui.summary.components.BoardMark
import com.stationly.app.ui.summary.components.RailOperatorLogos

/**
 * Dream summary group — line/station header, next-train hero, empty state.
 * Port of Android `dream/DreamSummary.kt`.
 */

/**
 * What sits above the board in the clock and board layout: the station's line
 * and how it is running, then the next train.
 */
@Composable
internal fun StationSummary(snapshot: DreamSnapshot, lineColor: Color, dim: DreamDims) {
    val selection = snapshot.selection ?: return
    val rail = snapshot.rail
    if (rail != null) {
        val nowMs by rememberMinuteTick()
        val rows = remember(rail, nowMs) { rail.rows(nowMs) }
        val logos by RailOperatorLogos.logos.collectAsState()
        val sole = remember(rows) { RailOperators.soleOperator(rows) }
        StationHeader(
            // Format matches the home card's: the one company that runs every
            // train here, else the network. In the company's own lettering
            // where it reads this small, as the board's company tabs.
            label = sole?.name ?: StationlyFormatters.formatModeName(selection.mode),
            mark = sole?.code?.let { logos[it] }?.takeIf { it.onBoard },
            lineColor = lineColor,
            isDisrupted = rows.any { it.status == RailStatus.CANCELLED },
            // National Rail switched off: say so, rather than nothing.
            statusLine = if (rail.paused) RailCopy.PAUSED else RailCopy.health(rows),
            dim = dim,
        )
        rows.firstOrNull { it.status != RailStatus.CANCELLED }?.let { next ->
            // Where several companies run, the next train says whose it is:
            // where one does, the label above already has.
            val company = if (sole != null) null
                else next.operatorCode?.let { RailOperators.badge(it, next.operator) }
            RailNextTrainHero(next, lineColor, dim, company = company, art = company?.code?.let { logos[it] }?.takeIf { it.onBoard })
        }
        return
    }
    StationHeader(
        // Format matches the home screen's line pill exactly
        // ("Piccadilly Line") so the same station looks the
        // same on the home card and on the dream.
        label = "${prettyLineName(selection.line)} Line",
        lineColor = lineColor,
        isDisrupted = snapshot.isDisrupted,
        statusLine = snapshot.statusLine,
        dim = dim,
    )
    // Hero through the shared tick layer, sorted by ETA AFTER ticking so it
    // picks the soonest train ACROSS platforms (SQL order goes stale).
    StationlyFormatters
        .sortPredictions(rememberTickedPredictions(snapshot.predictions))
        .firstOrNull { it.destination.isNotBlank() && it.eta.isNotBlank() }
        ?.let { NextTrainHero(prediction = it, lineColor = lineColor, dim = dim) }
}

/**
 * Floating header — no boxed Surface. Line pill (left) + live status (right).
 */
@Composable
private fun StationHeader(
    label: String,
    lineColor: Color,
    /** The company's own lettering, drawn in place of [label] (which it then names to a screen reader). */
    mark: com.stationly.app.ui.summary.components.RailLogoArt? = null,
    isDisrupted: Boolean,
    statusLine: String,
    dim: DreamDims,
) {
    val directionSize = dim.directionSize
    val statusSize    = dim.statusSize
    val themeColors   = LocalDreamColors.current
    val onCanvas      = themeColors.onCanvas

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                color = lineColor.copy(alpha = 0.18f),
                shape = RoundedCornerShape(6.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(lineColor)
                    )
                    Spacer(Modifier.width(7.dp))
                    if (mark != null) {
                        BoardMark(mark, label, type = directionSize, maxWidth = (directionSize.value * 9f).dp, tint = onCanvas)
                    } else Text(
                        text = label,
                        color = onCanvas,
                        fontSize = directionSize,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.2.sp,
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            // Subtle live-pulse on the status dot — tells the user the dream
            // is actually listening, not just frozen on the last paint.
            val transition = rememberInfiniteTransition(label = "status_pulse")
            val pulseAnim by transition.animateFloat(
                initialValue = 0.55f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    tween(durationMillis = 1100, easing = EaseInOut),
                    RepeatMode.Reverse,
                ),
                label = "pulse_alpha"
            )
            val pulse = if (LocalStillFrame.current) 1f else pulseAnim
            if (statusLine.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
                if (isDisrupted) {
                    Icon(
                        imageVector = Icons.Outlined.Warning,
                        contentDescription = null,
                        tint = themeColors.danger,
                        modifier = Modifier.size(statusSize.value.dp + 2.dp),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(themeColors.live.copy(alpha = pulse))
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = statusLine.substringAfter("· ").ifBlank { statusLine },
                    // `danger` on disruption so the colour-semantics match the
                    // home Board exactly on either theme.
                    color = if (isDisrupted) themeColors.danger else onCanvas.copy(alpha = 0.70f),
                    fontSize = statusSize,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.4.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Station name intentionally omitted here — the dot-matrix board
        // below already shows it. Direction likewise (the next-train card's
        // "→ Destination" is the meaningful cue). Matches Android.
    }
}

/**
 * Next-train card. Visually mirrors the home screen's NextDepartureRow:
 * line-tinted surface, pulsing live dot, "NEXT DEPARTURE" label,
 * → destination, platform pill, monospace ETA hero and an ETA depletion bar.
 */
@Composable
private fun NextTrainHero(
    prediction: PredictionDisplay,
    lineColor: Color,
    dim: DreamDims,
) {
    val themeColors = LocalDreamColors.current
    val isLightCanvas = themeColors === LightDreamColors

    // `prediction.eta` is already through tickPredictions (minute-aligned
    // re-derive + per-platform bump) upstream in DreamHost — re-running the
    // rounding here would miss the bump. That rule is now shared: see
    // StationlyFormatters.displayedMinutes, which exists to state it once.
    val countdown = StationlyFormatters.displayedMinutes(prediction)
    val isDue = countdown == 0

    // ETA tile colour — semantic in dark theme (line colour as signage cue),
    // brand amber in light. "Due"/"1 min" use the brand amber, no pulse.
    val brandHi      = themeColors.brandAccent
    val etaBase      = if (isLightCanvas) brandHi else lineColor
    val etaColor = when {
        isDue || countdown <= com.stationly.core.config.BoardPolicyStore.current.heroUrgencyMin -> brandHi
        else                                                                                    -> etaBase
    }

    HeroCard(
        label = "NEXT DEPARTURE",
        destination = prediction.destination,
        // Platform subtitle — raw platform value, no "Platform"
        // prefixing (mirrors home logic).
        platform = prediction.platform.takeIf { it.isNotBlank() && !it.equals("null", true) },
        value = if (isDue) "Due" else StationlyFormatters.heroCountdown(countdown).first,
        unit = if (isDue) null else StationlyFormatters.heroCountdown(countdown).second,
        valueColor = etaColor,
        // Depletion bar progress — full at 10+ min, empty at 0.
        progress = (countdown / 10f).coerceIn(0f, 1f),
        lineColor = lineColor,
        dim = dim,
    )
}

/** [NextTrainHero] for a National Rail train: its time and status, which is how a rail board tells it, and the minutes as a hint. */
@Composable
private fun RailNextTrainHero(
    row: RailRow,
    lineColor: Color,
    dim: DreamDims,
    company: com.stationly.core.util.RailOperatorBadge? = null,
    art: com.stationly.app.ui.summary.components.RailLogoArt? = null,
) {
    val themeColors = LocalDreamColors.current
    val minutes = row.departsInMin
    val ink = themeColors.onCanvas.copy(alpha = 0.75f)
    HeroCard(
        company = company?.let { c ->
            {
                if (art != null) BoardMark(art, c.name, type = dim.platSize, maxWidth = (dim.platSize.value * 8f).dp, tint = ink)
                else Text(c.name, color = ink, fontSize = dim.platSize, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
        label = if (minutes != null) "NEXT DEPARTURE IN ${RailQuiet.span(minutes).uppercase()}" else "NEXT DEPARTURE",
        destination = row.destination,
        platform = if (row.isBus || row.platform.isNotBlank()) RailCopy.platformLine(row) else null,
        value = row.scheduled,
        unit = row.statusLabel.ifBlank { null },
        valueColor = if (themeColors === LightDreamColors || RailOneLine.isLate(row)) themeColors.brandAccent else lineColor,
        progress = ((minutes ?: 0) / 10f).coerceIn(0f, 1f),
        lineColor = lineColor,
        dim = dim,
    )
}

/** The next-train card's frame: label, destination and platform on the left, the time on the right, a bar that runs down. */
@Composable
private fun HeroCard(
    label: String,
    destination: String,
    platform: String?,
    value: String,
    unit: String?,
    valueColor: Color,
    progress: Float,
    lineColor: Color,
    dim: DreamDims,
    /** Who runs the train, beside its platform; null where the station's label already says. */
    company: (@Composable () -> Unit)? = null,
) {
    val labelSize  = dim.labelSize
    val destSize   = dim.destSize
    val platSize   = dim.platSize
    val etaSize    = dim.etaSize
    val minSize    = dim.minSize
    val onCanvas     = LocalDreamColors.current.onCanvas
    val onCanvasMute = onCanvas.copy(alpha = 0.55f)

    // Slow live-dot pulse only, so the card breathes without flickering.
    val infiniteTransition = rememberInfiniteTransition(label = "dream_next_train")
    val livePulseAnim by infiniteTransition.animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(
            tween(1400, easing = EaseInOut), RepeatMode.Reverse,
        ),
        label = "live_dot_alpha",
    )
    val livePulse = if (LocalStillFrame.current) 1f else livePulseAnim

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = onCanvas.copy(alpha = 0.04f),  // subtle "card" tint on canvas
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, lineColor.copy(alpha = 0.30f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(lineColor.copy(alpha = 0.06f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left column — live dot + label, destination, platform pill
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size((labelSize.value * 0.45f).dp.coerceAtLeast(5.dp))
                                .graphicsLayer { alpha = livePulse }
                                .background(lineColor, CircleShape)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            label,
                            color = onCanvasMute,
                            fontSize = labelSize,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 1.2.sp,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "→ $destination",
                        color = onCanvas,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = destSize,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        letterSpacing = (-0.2).sp,
                    )
                    if (platform != null || company != null) {
                        Spacer(Modifier.height(5.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (platform != null) Surface(
                                color = onCanvas.copy(alpha = 0.08f),
                                shape = RoundedCornerShape(5.dp),
                            ) {
                                Text(
                                    text = platform,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    color = onCanvas.copy(alpha = 0.75f),
                                    fontSize = platSize,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 0.3.sp,
                                )
                            }
                            if (company != null) {
                                if (platform != null) Spacer(Modifier.width(9.dp))
                                company()
                            }
                        }
                    }
                }

                // Right column — ETA hero + min label
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = value,
                        color = valueColor,
                        fontWeight = FontWeight.Black,
                        fontSize = etaSize,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = (-1).sp,
                    )
                    if (unit != null) {
                        Text(
                            unit,
                            color = valueColor.copy(alpha = 0.60f),
                            fontSize = minSize,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.5.sp,
                        )
                    }
                }
            }

            // Depletion bar — along the card's bottom edge, shrinking as the
            // train gets closer.
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(2.dp)
                    .align(Alignment.BottomStart)
                    .background(valueColor.copy(alpha = 0.85f))
            )
        }
    }
}

/**
 * Shown when the user has no saved stations yet — keeps the dream from
 * looking broken on a fresh install.
 */
@Composable
internal fun EmptyStatePanel() {
    val themeColors = LocalDreamColors.current
    val onCanvas    = themeColors.onCanvas
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = "STATIONLY",
            color = themeColors.brandAccent.copy(alpha = 0.85f),
            fontWeight = FontWeight.Black,
            fontSize = 36.sp,
            letterSpacing = 4.sp,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Add a board on the home screen\nto see live departures here.",
            color = onCanvas.copy(alpha = 0.50f),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.4.sp,
        )
    }
}

/* ─── helpers ────────────────────────────────────────────────────────────── */

/**
 * Theme-aware line colour for dream canvas composables — canonical TfL
 * palette on the light canvas, brightened dark-theme overrides on the dark
 * canvas (via the shared [lineColorForTheme]).
 */
@Composable
internal fun lineColorOf(line: String?): Color {
    val isDark = LocalDreamColors.current === DarkDreamColors
    return lineColorForTheme(line, isDark)
}

internal fun prettyLineName(line: String): String =
    line.replaceFirstChar { it.uppercase() }
