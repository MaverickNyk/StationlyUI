package com.stationly.app.platform

import androidx.compose.runtime.Composable

/**
 * Whether the person has asked their phone for less motion: iOS Reduce Motion,
 * or Android's "Remove animations" (animator duration scale 0).
 *
 * Read once where it is used: the one animation that asks (the National Rail
 * banner's sign lighting up) runs for under a second, so a change made while
 * it is on screen is picked up next time.
 */
@Composable
expect fun rememberReduceMotion(): Boolean
