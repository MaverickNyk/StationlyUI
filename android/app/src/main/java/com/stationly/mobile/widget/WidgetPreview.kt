package com.stationly.mobile.widget

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.widget.RemoteViews
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * The drawing last sent to the widget whose settings are open.
 *
 * The provider hands over every drawing it pushes ([drawn]), so the settings
 * page shows the widget itself: not a likeness of it, and never a redraw behind.
 */
internal object WidgetPreviews {
    private val latest = MutableStateFlow<RemoteViews?>(null)
    val shown: StateFlow<RemoteViews?> = latest.asStateFlow()

    @Volatile private var watching = AppWidgetManager.INVALID_APPWIDGET_ID

    fun watch(appWidgetId: Int) {
        if (watching != appWidgetId) latest.value = null
        watching = appWidgetId
    }

    fun stop(appWidgetId: Int) {
        if (watching != appWidgetId) return
        watching = AppWidgetManager.INVALID_APPWIDGET_ID
        latest.value = null
    }

    fun drawn(appWidgetId: Int, views: RemoteViews) {
        if (appWidgetId == watching) latest.value = views
    }
}

/**
 * The widget, at the shape it has on the home screen, above the settings that
 * change it. The widget itself is behind this page, so without this a choice
 * could only be judged by going back to look.
 */
@Composable
internal fun WidgetPreview(appWidgetId: Int, stationName: String, modifier: Modifier = Modifier, isRail: Boolean = false) {
    val context = LocalContext.current
    DisposableEffect(appWidgetId) {
        WidgetPreviews.watch(appWidgetId)
        onDispose { WidgetPreviews.stop(appWidgetId) }
    }
    LaunchedEffect(appWidgetId) {
        withContext(Dispatchers.IO) { runCatching { DepartureWidgetProvider.updateOne(context, appWidgetId) } }
    }
    val views by WidgetPreviews.shown.collectAsState()
    val (width, height) = remember(appWidgetId, isRail) {
        val manager = AppWidgetManager.getInstance(context)
        // Sized as the widget sizes itself: a rail one measures upright on a
        // phone whose home screen never turns, so turned sideways here the frame
        // was the wrong shape for its drawing (PR #126 review).
        val upright = isRail && WidgetSize.homeStaysUpright(context)
        val (w, h) = WidgetSize.measured(context, manager.getAppWidgetOptions(appWidgetId), upright)
        (if (w > 0) w else FALLBACK_WIDTH_DP).dp to (if (h > 0) h else FALLBACK_HEIGHT_DP).dp
    }
    WidgetFrame(views, width, height, "Preview of the $stationName widget", modifier, appWidgetId)
}

/** [views] as a launcher would host them, [width] by [height], scaled down to fit. */
@Composable
internal fun WidgetFrame(
    views: RemoteViews?, width: Dp, height: Dp, description: String,
    modifier: Modifier = Modifier, appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID, tallest: Dp = TALLEST,
) {
    BoxWithConstraints(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val scale = minOf(1f, maxWidth / width, tallest / height)
        Box(Modifier.size(width * scale, height * scale).clearAndSetSemantics { contentDescription = description }) {
            AndroidView(
                modifier = Modifier
                    .requiredSize(width, height)
                    .graphicsLayer { scaleX = scale; scaleY = scale },
                factory = { ctx ->
                    AppWidgetHostView(ctx).apply {
                        setAppWidget(appWidgetId, AppWidgetManager.getInstance(ctx).getAppWidgetInfo(appWidgetId))
                        setPadding(0, 0, 0, 0)
                    }
                },
                update = { host -> if (views != null) host.updateAppWidget(views) },
            )
            // A picture: its buttons are for the one on the home screen.
            Box(
                Modifier.matchParentSize().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                },
            )
        }
    }
}

/** Shown for a widget whose launcher has not said how big it is. */
private const val FALLBACK_WIDTH_DP = 360
private const val FALLBACK_HEIGHT_DP = 180

/** So a tall widget still leaves its settings on the screen with it. */
private val TALLEST = 250.dp
