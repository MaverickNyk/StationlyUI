package com.stationly.app.ui.summary.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.stationly.app.ui.common.LocalOpenUrl
import com.stationly.app.testing.TestTags
import com.stationly.app.ui.theme.LocalThemeTokens
import com.stationly.app.ui.util.RailNetwork
import com.stationly.core.util.LineStatusRanker.Tone

/**
 * What the home screen's status card opens for someone whose stations are all
 * National Rail: how each is running, worst first, and what National Rail says
 * about it, in full. The twin of [LineStatusSheet], which shows [RailStations]
 * under its lines for someone with both.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RailStatusSheet(network: RailNetwork, strings: Map<String, String>, onDismiss: () -> Unit) {
    val t = LocalThemeTokens.current
    val openUrl = LocalOpenUrl.current
    val sheetState = rememberModalBottomSheetState()
    val exit = rememberSheetExit(sheetState, onDismiss)
    SheetStateSync(sheetState, onDismiss)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = t.canvas, scrimColor = t.scrim) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding()
                .padding(horizontal = 20.dp).testTag(TestTags.Home.RAIL_STATUS),
        ) {
            SheetChrome(heading = strings["explore.status.sheet.heading"] ?: "Network status", onDismiss = { exit(null) })
            Spacer(Modifier.height(14.dp))
            Text(network.headline(strings), color = t.textPrimary, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 26.sp)
            Spacer(Modifier.height(6.dp))
            if (!network.paused) Text(
                strings["explore.rail.sheet.basis"] ?: "From the trains on your boards now. Late is 5 minutes or more.",
                color = t.textMuted, fontSize = 13.sp, lineHeight = 19.sp,
            )
            Spacer(Modifier.height(18.dp))
            RailStations(network, strings)
            Spacer(Modifier.height(16.dp))
            SheetLinkButton(label = strings["explore.rail.sheet.link"] ?: "See full status on National Rail") {
                exit { openUrl(strings["explore.rail.statusUrl"] ?: RAIL_STATUS_URL, "National Rail") }
            }
            Spacer(Modifier.height(28.dp))
        }
    }
}

private const val RAIL_STATUS_URL = "https://www.nationalrail.co.uk/status-and-disruptions/"

/** A card a station: how many of its trains are late or cancelled, then what National Rail says about it. */
@Composable
internal fun RailStations(network: RailNetwork, strings: Map<String, String>) {
    val t = LocalThemeTokens.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        network.worstFirst.forEach { s ->
            val tone = if (s.known) t.toneColor(s.tone) else t.textSubtle
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(14.dp))
                    .background(t.card).border(1.dp, t.borderSubtle, RoundedCornerShape(14.dp)),
            ) {
                Box(Modifier.width(3.dp).fillMaxHeight().background(tone))
                Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(s.name, color = t.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (network.paused) RailNetwork.pausedLine(strings) else RailNetwork.counts(s, strings),
                        color = if (s.known && s.tone != Tone.GREEN) tone else t.textMuted,
                        fontWeight = if (s.known && s.tone != Tone.GREEN) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 13.sp, lineHeight = 19.sp,
                    )
                    s.messages.forEach { message ->
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(Icons.Outlined.Info, contentDescription = null, tint = t.textSubtle, modifier = Modifier.padding(top = 2.dp).size(15.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(message, color = t.textMuted, fontSize = 13.sp, lineHeight = 19.sp)
                        }
                    }
                }
            }
        }
    }
}
