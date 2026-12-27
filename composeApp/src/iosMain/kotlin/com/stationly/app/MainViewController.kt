package com.stationly.app

import androidx.compose.ui.window.ComposeUIViewController
import com.stationly.app.platform.IosPlatformAuthProvider
import platform.UIKit.UIViewController

@Suppress("FunctionName", "unused")
fun MainViewController(
    startLoggedIn: Boolean = false,
    deepLinkOobCode: String? = null
): UIViewController {
    val authProvider = IosPlatformAuthProvider()
    // Who is signed in, before warmStartApp's config load can read the flags
    // (as on Android, StationlyApplication; PR #126 review). App sets the same.
    com.stationly.core.config.FeatureFlags.signedInUid = { authProvider.currentUserUid() }
    warmStartApp()
    return ComposeUIViewController {
        App(
            authProvider    = authProvider,
            startLoggedIn   = startLoggedIn,
            deepLinkOobCode = deepLinkOobCode
        )
    }
}

/**
 * Drop Skia's process-wide caches (glyphs, fonts, decoded resources), called
 * by Swift just before it rebuilds the Compose host after a long time in the
 * background (I12-17, `RenderRecovery` in ContentView.swift).
 *
 * Why: after a night in the background the app sometimes comes back with
 * every piece of text invisible while icons and shapes still draw, until a
 * force quit (owner, 2026-12-08). That is Compose Multiplatform's open
 * CMP-5978 (iOS, 1.7 to at least 1.13, cause unknown upstream). A fresh host
 * gets a fresh Metal context and glyph atlas; purging here means it does not
 * inherit a damaged glyph cache from the old one either.
 */
fun resetGraphicsCaches() {
    org.jetbrains.skia.Graphics.purgeAllCaches()
}
