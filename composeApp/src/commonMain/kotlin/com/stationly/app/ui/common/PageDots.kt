package com.stationly.app.ui.common

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp

/** The board's amber, for its page dots. */
private val PAGE_DOT_AMBER = Color(0xFFFFC819)

/** The gap between two dots, as a share of one dot. */
internal const val PAGE_DOTS_GAP = 0.9f

/** How wide [BoardPageDots] is. */
internal fun pageDotsWidth(count: Int, size: Dp): Dp = size * count + size * PAGE_DOTS_GAP * (count - 1).coerceAtLeast(0)

/**
 * A board's pages as small dots, the one showing lit, wherever a board turns
 * its own pages: the home board, the screensaver and (drawn natively, to the
 * same look) both widgets (owner, 2026-12-24: "subtle and consistent so it
 * looks familiar"). Nothing to press. The lit dot moves with a short fade.
 */
@Composable
internal fun BoardPageDots(page: Int, count: Int, size: Dp, modifier: Modifier = Modifier, lit: Color = PAGE_DOT_AMBER) {
    Row(
        modifier.semantics { contentDescription = "Page ${page + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(size * PAGE_DOTS_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(count) { i ->
            val on by animateFloatAsState(if (i == page) 1f else 0f, tween(220), label = "page_dot")
            Box(Modifier.size(size).background(lit.copy(alpha = 0.25f + 0.75f * on), CircleShape))
        }
    }
}
