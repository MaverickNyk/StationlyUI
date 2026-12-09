package com.stationly.app.testing

/**
 * Switches the device UI tests use, set once at launch and never by a user.
 *
 * iOS sets them in `AppDelegate` from the launch arguments XCUITest passes, and
 * only in a DEBUG build (`#if DEBUG`), so a TestFlight or App Store binary
 * cannot be put into this mode by anything. Android never sets them.
 */
object UiTestMode {

    /**
     * Hold back the prompts the app raises on its own: the rating prompt, the
     * one-time What's new screen and the support ask (on opening, and after a
     * board is added). Each would appear over whatever a test is doing, at a
     * moment that depends on the phone's history, so a suite would pass or
     * fail depending on the phone it ran on.
     *
     * Held back, not consumed: nothing is marked as shown, so the person who
     * owns the phone still gets their What's new on their next own launch.
     * Tests of those prompts launch without this switch.
     *
     * Launch argument: `-StationlyUITestQuiet`.
     */
    var quietPrompts: Boolean = false
}
