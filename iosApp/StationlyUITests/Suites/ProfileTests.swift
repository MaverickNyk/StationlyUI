import XCTest

/// Profile: the signed-in account as the app shows it. Read-only.
final class ProfileTests: StationlyTestCase {

    func testProfileShowsTheAccount() throws {
        let profile = try signedInHome().openProfile()
        step("A name is shown") {
            XCTAssertFalse(profile.name.trimmingCharacters(in: .whitespaces).isEmpty)
        }
        step("Sign out is offered") {
            let signOut = app.element(id: A11yID.Profile.signOut)
            if !signOut.exists { signOut.scrollIntoView(in: profile.root, maxSwipes: 12) }
            XCTAssertTrue(signOut.exists, "No sign-out button on profile")
        }
        _ = profile.back()
    }

    /// The badge on home and the card on profile agree, and (when told what to
    /// expect) match the account's real state on the server.
    func testSupporterStateIsConsistent() throws {
        var home = try signedInHome()
        let (state, back) = AccountFlow.supporterState(from: home)
        home = back
        try XCTSkipIf(state == nil, "The server shows no support card (support switched off?)")
        step("Home badge agrees with profile (\(state! ? "supporter" : "not a supporter"))") {
            XCTAssertEqual(home.showsSupporterBadge, state!,
                           "Home avatar says supporter=\(home.showsSupporterBadge), profile says \(state!)")
        }
        if let expected = TestConfig.expectSupporter {
            step("Matches UITEST_EXPECT_SUPPORTER=\(expected)") {
                XCTAssertEqual(state, expected)
            }
        }
    }

    func testProfileBackReturnsHome() throws {
        let home = try signedInHome().openProfile().back()
        XCTAssertTrue(home.isShown)
    }
}
