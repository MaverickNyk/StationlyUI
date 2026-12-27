package com.stationly.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import com.stationly.app.platform.ApplySystemBarAppearance
import com.stationly.core.model.sdui.SduiThemeTokens
import kotlinx.coroutines.launch

/**
 * Theme entry points — Compose-Multiplatform port of android/.../ui/theme/Theme.kt.
 *
 *   [StationlyThemeHost]  ← App.kt wraps everything in this
 *        ├─ reads the AppTheme preference (Light / Dark / System)
 *        ├─ reads cached SduiThemeTokens from shared storage
 *        ├─ kicks off ThemeRepository.refreshInBackground() (writes the cache;
 *        │   does NOT re-apply mid-session — colour flips on next launch)
 *        ├─ merges defaults ⊕ cached overrides → final ThemeTokens
 *        └─ provides LocalAppTheme, LocalThemeTokens, MaterialTheme.colorScheme
 *
 * SYSTEM defers to [isSystemInDarkTheme]; flipping system dark mode while the
 * app is open re-renders correctly because Compose observes that signal.
 *
 * Unlike Android (synchronous SharedPrefs read before first frame), the shared
 * storage manager is suspend, so the preference + overrides load in a
 * LaunchedEffect and apply on the following recomposition. The first frame uses
 * system-default tokens; this is the closest iOS analog to Android's
 * "applied on next launch" cache model.
 */
@Composable
fun StationlyTheme(
    theme: AppTheme = AppTheme.SYSTEM,
    tokens: ThemeTokens? = null,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (theme) {
        AppTheme.DARK   -> true
        AppTheme.LIGHT  -> false
        AppTheme.SYSTEM -> isSystemInDarkTheme()
    }
    val resolvedTokens = tokens ?: if (darkTheme) DefaultDarkTokens else DefaultLightTokens

    CompositionLocalProvider(LocalThemeTokens provides resolvedTokens) {
        MaterialTheme(
            colorScheme = resolvedTokens.toColorScheme(darkTheme),
            typography  = MaterialTheme.typography.let { t -> com.stationly.app.platform.systemFaceTracking?.let { t.tracked(it) } ?: t },
        ) {
            // Edge-to-edge canvas backdrop. The iOS host (ContentView) draws the
            // Compose surface UNDER the status bar + home-indicator safe areas
            // (`.ignoresSafeArea()`), but a per-screen Scaffold only paints its
            // own bounds — so the bottom safe-area strip showed the window
            // through ("dark bg not black to the bottom"). This fills the whole
            // window with the theme canvas behind every screen. Theme-aware, so
            // it follows the light/dark toggle. No-op on Android (composeApp's
            // androidTarget is unused by the shipped app).
            Box(modifier = Modifier.fillMaxSize().background(resolvedTokens.canvas)) {
                content()
            }
        }
    }
}

/**
 * Whether the active app theme is dark — derived from the resolved canvas
 * luminance, so it's correct no matter how the theme was chosen (explicit
 * Light/Dark or System). Use for the occasional light/dark branch that lives
 * OUTSIDE the Material colour slots (e.g. brand-fixed social buttons, the
 * dot-matrix line-colour lift). One definition instead of repeating the
 * `…background.luminance() < 0.5f` check at every call site.
 */
@Composable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun StationlyThemeHost(content: @Composable () -> Unit) {
    var theme by remember { mutableStateOf(AppTheme.SYSTEM) }
    var overrides by remember { mutableStateOf(SduiThemeTokens()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        theme = AppSettings.getTheme()
        overrides = ThemeRepository.loadCachedOverrides()
        ThemeRepository.refreshInBackground()
    }

    val darkTheme = when (theme) {
        AppTheme.DARK   -> true
        AppTheme.LIGHT  -> false
        AppTheme.SYSTEM -> isSystemInDarkTheme()
    }
    val base = if (darkTheme) DefaultDarkTokens else DefaultLightTokens
    val activeOverrides = if (darkTheme) overrides.dark else overrides.light
    val mergedTokens = base.merge(activeOverrides, overrides.constants)

    val themeState = AppThemeState(
        theme = theme,
        onChange = { new ->
            scope.launch { AppSettings.setTheme(new) }
            theme = new
        },
    )
    // The system bars belong to the APP's theme, not the phone's. A user running
    // their phone dark with Stationly on Light was getting white status-bar
    // icons on a cream canvas — see ApplySystemBarAppearance. Called here
    // because this is where AppTheme.SYSTEM has just become a boolean, and it
    // recomposes when the user flips the toggle.
    ApplySystemBarAppearance(darkTheme)

    CompositionLocalProvider(LocalAppTheme provides themeState) {
        StationlyTheme(theme = theme, tokens = mergedTokens, content = content)
    }
}

/**
 * Project [ThemeTokens] onto Material 3's `ColorScheme` so every screen that
 * reads `MaterialTheme.colorScheme.*` keeps working. Non-M3 tokens (`due`,
 * `live`, `brandSignage`, `roundelRed`) are read via `LocalThemeTokens.current`.
 */
internal fun ThemeTokens.toColorScheme(darkTheme: Boolean): ColorScheme {
    val base = if (darkTheme) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary            = primary,
        onPrimary          = onPrimary,
        primaryContainer   = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary          = primary,
        onSecondary        = onPrimary,
        tertiary           = roundelRed,
        onTertiary         = onPrimary,
        background         = canvas,
        onBackground       = textPrimary,
        surface            = card,
        onSurface          = textPrimary,
        surfaceVariant     = cardElevated,
        onSurfaceVariant   = textMuted,
        outline            = borderSubtle,
        outlineVariant     = borderSubtle,
        scrim              = scrim,
        error              = error,
        onError            = onPrimary,
    )
}

/**
 * [this] with every style's letter spacing set to [spacing]: the phone's own
 * face where the platform needs its own spacing (see `systemFaceTracking`).
 */
private fun androidx.compose.material3.Typography.tracked(spacing: androidx.compose.ui.unit.TextUnit) = copy(
    displayLarge = displayLarge.copy(letterSpacing = spacing),
    displayMedium = displayMedium.copy(letterSpacing = spacing),
    displaySmall = displaySmall.copy(letterSpacing = spacing),
    headlineLarge = headlineLarge.copy(letterSpacing = spacing),
    headlineMedium = headlineMedium.copy(letterSpacing = spacing),
    headlineSmall = headlineSmall.copy(letterSpacing = spacing),
    titleLarge = titleLarge.copy(letterSpacing = spacing),
    titleMedium = titleMedium.copy(letterSpacing = spacing),
    titleSmall = titleSmall.copy(letterSpacing = spacing),
    bodyLarge = bodyLarge.copy(letterSpacing = spacing),
    bodyMedium = bodyMedium.copy(letterSpacing = spacing),
    bodySmall = bodySmall.copy(letterSpacing = spacing),
    labelLarge = labelLarge.copy(letterSpacing = spacing),
    labelMedium = labelMedium.copy(letterSpacing = spacing),
    labelSmall = labelSmall.copy(letterSpacing = spacing),
)
