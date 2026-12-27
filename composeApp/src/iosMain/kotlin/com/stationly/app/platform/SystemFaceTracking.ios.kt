package com.stationly.app.platform

import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em

/** San Francisco's own tracking, as a share of the size: iOS uses -0.006 em at 13 pt to -0.025 em at 17 pt; -0.02 sits closest across the sizes the app uses. */
actual val systemFaceTracking: TextUnit? = (-0.02).em
