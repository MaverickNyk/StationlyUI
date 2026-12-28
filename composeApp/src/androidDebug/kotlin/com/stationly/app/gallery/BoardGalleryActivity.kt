package com.stationly.app.gallery

import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.stationly.app.ui.dream.BoardLinePlan
import com.stationly.app.ui.dream.ClockAndBoardHost
import com.stationly.app.ui.dream.ClockStyle
import com.stationly.app.ui.dream.DarkDreamColors
import com.stationly.app.ui.dream.FullscreenBoardLayout
import com.stationly.app.ui.dream.LightDreamColors
import com.stationly.app.ui.dream.LocalBoardLines
import com.stationly.app.ui.dream.LocalDreamColors
import com.stationly.app.ui.dream.designer.Distance
import com.stationly.app.ui.dream.designer.DreamGrid
import com.stationly.app.ui.dream.designer.DreamLayouts
import com.stationly.app.ui.dream.designer.DreamSetup
import com.stationly.app.ui.dream.designer.FitConfig
import com.stationly.app.ui.dream.designer.WithDreamMark
import com.stationly.core.model.user.PlatformNav
import com.stationly.app.ui.summary.components.RailStationBoard
import com.stationly.app.ui.summary.components.StationBoard
import com.stationly.app.ui.theme.AppTheme
import com.stationly.app.ui.theme.StationlyTheme

/**
 * Every kind of board on one phone, from made-up trains: how each combination
 * of network, lines, companies, settings and trouble is checked without adding
 * and removing somebody's stations.
 *
 *     adb shell am start -n com.stationly.mobile/com.stationly.app.gallery.BoardGalleryActivity \
 *         --es board rail-busy [--es theme dark] [--ef font 1.3]
 *
 * `--es dream one_board` (or any layout's id) shows the named boards on the
 * screensaver instead, a board to a space; `--es turn wide` lays the phone on
 * its side and `--es far yes` reads it from across the room.
 *
 * Debug builds only (this source set). The boards are the app's own composables.
 */
class BoardGalleryActivity : ComponentActivity() {
    private var asked by mutableStateOf(Asked())

    private data class Asked(
        val board: String = "rail-busy", val theme: String = "light", val font: Float = 1f,
        val dream: String? = null, val far: Boolean = false,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        read(intent)
        setContent {
            StationlyTheme(if (asked.theme == "dark") AppTheme.DARK else AppTheme.LIGHT) {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale * asked.font)) {
                    val cases = remember(asked.board) { GalleryBoards.named(asked.board) }
                    asked.dream?.let { layout ->
                        GalleryDream(cases, layout, far = asked.far, dark = asked.theme != "light")
                        return@CompositionLocalProvider
                    }
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (cases.isEmpty()) Text("No board named ${asked.board}. There are: ${GalleryBoards.names}")
                        cases.forEach { case -> androidx.compose.runtime.key(case.name) {
                            Text(case.name, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val height = if (cases.size == 1) 640.dp else 420.dp
                            if (case.rail) RailStationBoard(
                                stationName = case.station, mode = case.mode, sections = case.sections,
                                modifier = Modifier.fillMaxWidth(), maxHeight = height,
                                homeConfig = case.strings, isOnline = case.online, config = case.config, paused = case.paused,
                            ) else StationBoard(
                                stationName = case.station, mode = case.mode, sections = case.sections, notices = case.notices,
                                modifier = Modifier.fillMaxWidth(), maxHeight = height,
                                homeConfig = case.strings, isOnline = case.online, showHero = case.hero, boardPrefs = case.config,
                            )
                        } }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        read(intent)
    }

    private fun read(intent: Intent) {
        asked = Asked(
            board = intent.getStringExtra("board") ?: "rail-busy",
            theme = intent.getStringExtra("theme") ?: "light",
            font = intent.getFloatExtra("font", 1f),
            dream = intent.getStringExtra("dream"),
            far = intent.hasExtra("far"),
        )
        requestedOrientation = if (intent.getStringExtra("turn") == "wide") ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        WindowCompat.getInsetsController(window, window.decorView).run {
            if (asked.dream == null) show(WindowInsetsCompat.Type.systemBars()) else hide(WindowInsetsCompat.Type.systemBars())
        }
    }
}

@androidx.compose.runtime.Composable
private fun <T> remember(key: Any?, make: () -> T): T = androidx.compose.runtime.remember(key) { make() }

/** [cases] on the screensaver, laid out as DreamHost lays the user's own stations out. */
@androidx.compose.runtime.Composable
private fun GalleryDream(cases: List<GalleryBoards.Case>, layoutId: String, far: Boolean, dark: Boolean) {
    val shots = remember(cases) { cases.map(GalleryBoards::snapshot) }
    val setup = remember(layoutId to far) {
        DreamSetup(layoutId = layoutId, distance = (if (far) Distance.ROOM else Distance.ARM).storedAs).normalised()
    }
    val colors = if (dark) DarkDreamColors else LightDreamColors
    BoxWithConstraints(Modifier.fillMaxSize().background(colors.canvas)) {
        CompositionLocalProvider(
            LocalDreamColors provides colors,
            LocalBoardLines provides BoardLinePlan.linesFor(minOf(maxWidth, maxHeight).value),
        ) {
            WithDreamMark {
                when (layoutId) {
                    DreamLayouts.ONE_BOARD -> FullscreenBoardLayout(shots.first(), emptyMap(), PlatformNav.SCROLL, growToFit = true)
                    DreamLayouts.CLOCK_AND_BOARD -> ClockAndBoardHost(shots.first(), ClockStyle.DIGITAL, emptyMap(), PlatformNav.SCROLL, growToFit = true)
                    else -> DreamGrid(setup, shots, ClockStyle.DIGITAL, emptyMap(), PlatformNav.SCROLL, FitConfig())
                }
            }
        }
    }
}
