import XCTest

/// Quiet mode, proven against a prompt that is actually due.
///
/// NOT part of `regression`: whether a prompt is due depends on the phone's
/// history and on staging's settings. Run it as `prompts` when quiet mode or
/// the rating prompt changes, after making the rating prompt due (staging
/// `REVIEW_ASK_PLATFORMS=android,ios` and `REVIEW_ASK_MIN_DAYS=1`, and nothing stamped on the phone; see
/// docs/IOS_UI_TESTS.md §5). The quiet test runs first (alphabetical) and
/// must leave the prompt due, which is itself part of what it proves: quiet
/// mode holds back without stamping.
///
/// Changes the phone: the second test lets the rating prompt fire, which
/// stamps "asked" (60 days before this phone's staging app asks again).
final class PromptTests: StationlyTestCase {

    /// Apple's rating prompt is a remote view: it surfaces as an alert in the
    /// app's hierarchy or in SpringBoard's, depending on the iOS version.
    private func ratingPrompt() -> XCUIElement? {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        for alert in [app.alerts.firstMatch, springboard.alerts.firstMatch] where alert.exists {
            return alert
        }
        let enjoying = app.anyElement(labelContains: "Enjoying")
        return enjoying.exists ? enjoying : nil
    }

    /// The rating prompt waits for fresh times, then a few seconds more.
    private let promptWindow: TimeInterval = 12

    func testA_QuietLaunchRaisesNoPrompt() throws {
        launchApp(quiet: true)
        let home = try signedInHome()
        step("Nothing appears over home for \(Int(promptWindow))s") {
            let deadline = Date().addingTimeInterval(promptWindow)
            while Date() < deadline {
                XCTAssertNil(ratingPrompt(), "A rating prompt appeared despite quiet mode")
                XCTAssertFalse(app.element(id: A11yID.WhatsNew.screen).exists, "What's new appeared despite quiet mode")
                XCTAssertFalse(app.element(id: A11yID.Support.banner).exists, "The support ask appeared despite quiet mode")
                Thread.sleep(forTimeInterval: 1)
            }
            XCTAssertTrue(home.isShown)
        }
    }

    func testB_WithoutQuietModeTheRatingPromptComes() throws {
        launchApp(quiet: false)
        _ = try signedInHome()
        let prompt = step("Apple's rating prompt appears") { () -> XCUIElement? in
            let deadline = Date().addingTimeInterval(promptWindow + 8)
            while Date() < deadline {
                if let p = ratingPrompt() { return p }
                Thread.sleep(forTimeInterval: 0.5)
            }
            return nil
        }
        guard let prompt else {
            return XCTFail("No rating prompt without quiet mode. Is it due? (staging REVIEW_ASK_PLATFORMS and MIN_DAYS, the phone's stamp)")
        }
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = "rating-prompt"
        shot.lifetime = .keepAlways
        add(shot)
        step("Dismiss it") {
            for name in ["Not Now", "Cancel", "Close"] where prompt.buttons[name].exists {
                prompt.buttons[name].tap()
                return
            }
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.1)).tap()
        }
    }
}
