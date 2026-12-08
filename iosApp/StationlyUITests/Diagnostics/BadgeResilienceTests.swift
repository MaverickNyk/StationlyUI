import XCTest

/// A supporter's badge survives a failed profile request.
///
/// Reproduces what the first full regression did by accident on 2026-11-30:
/// a burst of launches pushes the account over staging's `/user` rate limit
/// (60 per 15 minutes), the profile request gets 429, and the app has no fresh
/// answer. Before the fix the badge vanished for the session; now the app shows
/// the server's previous answer up to the end the server gave it
/// (`SupportState.serverActiveUntilMs`).
///
/// NOT part of `regression`, and it costs something: the account's profile
/// requests on staging are refused for up to 15 minutes afterwards. Signed in
/// as an ACTIVE supporter only (it skips otherwise). Confirm the 429 in the
/// staging log for the final launch, or the test proves nothing.
final class BadgeResilienceTests: StationlyTestCase {

    override var relaunchForEachTest: Bool { true }

    private var launches: Int { Int(TestConfig.value("UITEST_BURST_LAUNCHES") ?? "") ?? 18 }

    func testBadgeSurvivesARateLimitedProfileRequest() throws {
        let home = try signedInHome()
        try XCTSkipUnless(home.showsSupporterBadge, "Needs an active supporter, with the badge showing before the burst")

        step("Burst of \(launches) launches (each makes several /user calls)") {
            for _ in 0..<launches {
                launchApp()
                _ = app.element(id: A11yID.Home.screen).appears(within: Timeout.launch)
                Thread.sleep(forTimeInterval: 2)
            }
        }
        print("=== BADGE TEST: final launch now; its profile request should be refused (429) ===")
        step("Final launch: the badge still shows, from the remembered answer") {
            launchApp()
            let after = HomeScreen(app: app).waitUntilShown(Timeout.launch)
            Thread.sleep(forTimeInterval: 6)   // past the first fetch and its first retry
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "badge-after-burst"
            shot.lifetime = .keepAlways
            add(shot)
            XCTAssertTrue(after.showsSupporterBadge, "The supporter badge vanished when the profile request failed")
        }
    }
}
