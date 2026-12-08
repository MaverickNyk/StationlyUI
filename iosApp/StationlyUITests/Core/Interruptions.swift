import XCTest

/// Things that can appear over the app at a moment no test chose.
///
/// Two kinds:
///  - **The app's own prompts** (What's new, the support ask, the rating
///    prompt). Normally held back by quiet mode (`-StationlyUITestQuiet`, see
///    `UiTestMode.kt`). `clearAppPrompts` is the belt to that brace, and the
///    way through for tests that launch without quiet mode.
///  - **iOS's system alerts** (notification and location permission). These
///    live in SpringBoard, not the app, so they are found through it.
enum Interruptions {

    private static let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")

    /// Dismiss any app prompt that is showing. Returns what it dismissed, for
    /// the log. Cheap when there is nothing: each probe is an `exists` check.
    @discardableResult
    static func clearAppPrompts(_ app: XCUIApplication) -> [String] {
        var cleared: [String] = []
        let whatsNewDone = app.element(id: A11yID.WhatsNew.done)
        if whatsNewDone.exists {
            whatsNewDone.tapWhenReady()
            _ = app.element(id: A11yID.WhatsNew.screen).waitToDisappear(5)
            cleared.append("What's new")
        }
        let bannerDismiss = app.element(id: A11yID.Support.bannerDismiss)
        if bannerDismiss.exists && bannerDismiss.isHittable {
            bannerDismiss.tapWhenReady()
            cleared.append("support ask banner")
        }
        return cleared
    }

    /// Answer a system permission alert if one is up. Notifications and
    /// location are answered "Don't Allow" unless `allow` is set, so a test
    /// run never changes what the phone's owner chose.
    @discardableResult
    static func answerSystemAlert(allow: Bool = false) -> String? {
        let alert = springboard.alerts.firstMatch
        guard alert.exists else { return nil }
        let title = alert.label
        let preferred = allow
            ? ["Allow", "Allow While Using App", "Allow Once", "OK"]
            : ["Don’t Allow", "Don't Allow", "Not Now", "Cancel", "OK"]
        for name in preferred where alert.buttons[name].exists {
            alert.buttons[name].tap()
            return "\(title) → \(name)"
        }
        return nil
    }
}
