package com.stationly.app.ui.dream.designer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.stationly.app.ui.common.StationlyLogo

/**
 * The one Stationly mark on the screensaver: small and quiet, at the bottom
 * in the middle, whatever the layout (owner, 2026-12-05: it was on every
 * board). Sized from the screen, so a tablet's is a little bigger than a
 * phone's, and the layouts are given the screen less the strip it sits in,
 * so it never lies over a board.
 */
object DreamMark {
    /** The mark's size, from the screen's short side. */
    fun sizeDp(widthDp: Float, heightDp: Float): Float = (minOf(widthDp, heightDp) * 0.042f).coerceIn(14f, 26f)

    /** The strip at the bottom the mark sits in, the mark and a little air above and below. */
    fun bandDp(widthDp: Float, heightDp: Float): Float = sizeDp(widthDp, heightDp) * 1.7f

    /**
     * The height the layout is given: the screen less the band, less the
     * layout's own bottom edge, which the band stands in for.
     */
    fun contentHeightDp(widthDp: Float, heightDp: Float): Float =
        heightDp - (bandDp(widthDp, heightDp) - DreamFit.edgeYDp(heightDp)).coerceAtLeast(0f)

    /** How strongly it shows: there, but never the thing you look at. */
    const val ALPHA = 0.5f
}

/** [content] laid out above the mark's strip, the mark under it. */
@Composable
fun WithDreamMark(content: @Composable BoxScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = maxWidth.value
        val h = maxHeight.value
        val size = DreamMark.sizeDp(w, h)
        val band = DreamMark.bandDp(w, h)
        Box(Modifier.fillMaxWidth().height(DreamMark.contentHeightDp(w, h).dp), content = content)
        StationlyLogo(
            size = size.dp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = ((band - size) / 2f).dp)
                .graphicsLayer { alpha = DreamMark.ALPHA },
        )
    }
}
