import XCTest

/// Quick back-and-forth between screens never leaves a blank screen.
///
/// Owner, 2026-12-08: going Home → Profile → Home in a fast loop ended on a
/// blank screen. These tests tap the way an impatient person does: the next
/// tap lands as soon as the control exists, while the slide is still running,
/// and sometimes twice. Read-only: nothing on the account changes.
final class NavigationTests: StationlyTestCase {

    /// Taps without waiting for the screen to settle.
    private func tapNow(_ id: String, within timeout: TimeInterval = Timeout.screen) {
        let e = app.element(id: id)
        if e.waitForExistence(timeout: timeout) { e.tap() }
    }

    /// Home is on screen and has content: its root, and a station card or the
    /// empty-state button. A root with nothing in it is the blank screen.
    private func assertHomeIsUsable(_ context: String) {
        let home = HomeScreen(app: app)
        XCTAssertTrue(home.root.waitForExistence(timeout: Timeout.screen),
                      "\(context): home is not on screen (blank screen?)")
        let content = app.element(id: A11yID.Home.stationName).waitForExistence(timeout: Timeout.screen)
            || app.element(id: A11yID.Home.emptyAdd).exists
        XCTAssertTrue(content, "\(context): home shows no station and no empty state (blank screen?)")
        XCTAssertTrue(app.element(id: A11yID.Home.profile).isHittable,
                      "\(context): the profile button is not tappable")
    }

    func testFastProfileLoopEndsOnHome() throws {
        _ = try signedInHome()
        for round in 1...15 {
            step("Round \(round): Profile, then straight back") {
                tapNow(A11yID.Home.profile)
                tapNow(A11yID.Profile.back)
            }
        }
        Thread.sleep(forTimeInterval: 1.5)
        assertHomeIsUsable("After 15 fast rounds")
    }

    /// The screen point at the centre of a control, to tap again later even
    /// if the control itself has gone (a thumb hits a spot, not an element).
    private func spot(_ id: String) -> XCUICoordinate? {
        let e = app.element(id: id)
        guard e.waitForExistence(timeout: Timeout.screen) else { return nil }
        let f = e.frame
        return app.coordinate(withNormalizedOffset: .zero).withOffset(CGVector(dx: f.midX, dy: f.midY))
    }

    /// The owner's case: Profile on home and Back on profile are the same
    /// corner, so tapping that corner quickly alternates them, and a tap can
    /// land on Profile's Back while it is still sliding away.
    func testTappingTheTopLeftCornerQuicklyEndsOnHome() throws {
        _ = try signedInHome()
        let corner = try XCTUnwrap(spot(A11yID.Home.profile))
        step("Tap the corner 30 times, 0.15 to 0.6 s apart") {
            for i in 0..<30 {
                corner.tap()
                Thread.sleep(forTimeInterval: [0.15, 0.3, 0.45, 0.6][i % 4])
            }
        }
        step("Leave profile if the last tap opened it") {
            Thread.sleep(forTimeInterval: 1.5)
            if app.element(id: A11yID.Profile.back).exists { app.element(id: A11yID.Profile.back).tap() }
            Thread.sleep(forTimeInterval: 1.5)
        }
        assertHomeIsUsable("After 30 quick taps on the top-left corner")
    }

    /// The owner's speed: back and forth inside 0.2 s. A system double tap
    /// puts two taps about 0.1 s apart on the same spot, faster than any two
    /// separate XCUITest taps (each waits for the app to settle).
    func testDoubleTappingTheCornerEndsOnHome() throws {
        _ = try signedInHome()
        let corner = try XCTUnwrap(spot(A11yID.Home.profile))
        for round in 1...12 {
            step("Round \(round): double tap the top-left corner") { corner.doubleTap() }
        }
        step("Settle, and leave profile if that is where it stopped") {
            Thread.sleep(forTimeInterval: 1.5)
            if app.element(id: A11yID.Profile.back).exists { app.element(id: A11yID.Profile.back).tap() }
            Thread.sleep(forTimeInterval: 1.5)
        }
        assertHomeIsUsable("After 12 double taps on the top-left corner")
    }

    /// One Profile, then Back twice inside 0.2 s: the second tap lands on
    /// Profile's Back while it is sliding away.
    func testOneProfileThenDoubleTapBackEndsOnHome() throws {
        var home = try signedInHome()
        for round in 1...6 {
            step("Round \(round): open Profile, wait, double tap Back") {
                _ = home.openProfile()
                Thread.sleep(forTimeInterval: 0.8)
                spot(A11yID.Profile.back)?.doubleTap()
                Thread.sleep(forTimeInterval: 1.5)
            }
            if app.element(id: A11yID.Profile.back).exists { app.element(id: A11yID.Profile.back).tap(); Thread.sleep(forTimeInterval: 1.0) }
            assertHomeIsUsable("Round \(round)")
            home = HomeScreen(app: app)
        }
    }

    func testDoubleTapBackOnProfileEndsOnHome() throws {
        _ = try signedInHome()
        for round in 1...5 {
            step("Round \(round): Profile, then back twice") {
                tapNow(A11yID.Home.profile)
                if let back = spot(A11yID.Profile.back) {
                    back.tap()
                    Thread.sleep(forTimeInterval: 0.12)
                    back.tap()
                }
            }
            Thread.sleep(forTimeInterval: 1.5)
            // The second tap may have opened Profile again from home: that is fine.
            if app.element(id: A11yID.Profile.back).exists { app.element(id: A11yID.Profile.back).tap() }
            Thread.sleep(forTimeInterval: 1.0)
            assertHomeIsUsable("Round \(round)")
        }
    }

    func testDoubleTapProfileThenBackEndsOnHome() throws {
        _ = try signedInHome()
        step("Profile twice, quickly") {
            if let p = spot(A11yID.Home.profile) {
                p.tap()
                Thread.sleep(forTimeInterval: 0.12)
                p.tap()
            }
        }
        step("One back returns home") {
            tapNow(A11yID.Profile.back)
            Thread.sleep(forTimeInterval: 1.5)
        }
        assertHomeIsUsable("After a double tap on Profile and one back")
    }
}
