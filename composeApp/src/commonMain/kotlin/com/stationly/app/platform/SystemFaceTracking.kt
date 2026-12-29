package com.stationly.app.platform

import androidx.compose.ui.unit.TextUnit

/**
 * Letter spacing for text in the phone's own face, where the platform needs it;
 * null where the theme's own spacing is right.
 *
 * iOS: the shared UI is drawn by Skia, which lays San Francisco out from its
 * raw advances. UIKit also applies the face's size-specific tracking (about
 * -0.23 pt at 15 pt), so the same words in a SwiftUI view are visibly tighter.
 * Without it, and with Material's added spacing (+0.5 sp on body text) on top,
 * every word on the iPhone read loose next to the Android app (owner,
 * 2026-12-22: "the train fonts are not as displayed on Android").
 *
 * Android: null. Roboto with Material's spacing is the look people know.
 */
expect val systemFaceTracking: TextUnit?
