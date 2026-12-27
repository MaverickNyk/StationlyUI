package com.stationly.app.ui.summary.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.stationly.app.ui.common.LedBoard
import com.stationly.app.ui.common.LedText
import com.stationly.app.ui.common.ledGrid
import com.stationly.app.ui.common.wholeLeds
import com.stationly.core.model.user.BoardText
import com.stationly.core.util.MultiLineBoardProcessor

/**
 * Three lines of a board in one lettering, at the size the home screen draws
 * them and with its own rows, so what is chosen in settings is what is got.
 */
@Composable
internal fun BoardTextSample(rail: Boolean, text: BoardText) {
    val phoneText = LocalTextStyle.current
    LedBoard(text) {
        val grid = ledGrid()
        val gap = if (grid.classic) ClassicRowGap else grid.dots(ROW_GAP_DOTS)
        CompositionLocalProvider(LocalTextStyle provides if (grid.classic && !rail) phoneText else LocalTextStyle.current) {
            Column(
                Modifier.fillMaxWidth().background(PanelBg, RoundedCornerShape(10.dp)).padding(6.dp).clearAndSetSemantics {},
                Arrangement.spacedBy(gap),
            ) {
                if (rail) listOf("18:04" to "Oxford", "18:12" to "Reading", "18:20" to "Bristol").forEach { (time, place) ->
                    ActiveStrip {
                        Row(Modifier.fillMaxWidth().wholeLeds(grid).padding(horizontal = grid.dots(BOARD_MARGIN))) {
                            LedText(time, Modifier.width(grid.dots(33)))
                            LedText(place, Modifier.weight(1f))
                        }
                    }
                } else {
                    ActiveStrip { PlatformHeaderText("Platform 3") }
                    listOf("Brixton" to "2 min", "Brixton" to "5 min").forEachIndexed { i, (place, wait) ->
                        ActiveStrip { BoardDeparture(MultiLineBoardProcessor.Row.Departure(linePrefix = "", destination = place, eta = wait, number = i + 1)) }
                    }
                }
            }
        }
    }
}
