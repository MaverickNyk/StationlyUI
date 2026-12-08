import XCTest

/// Smoke: does the app start, and can a person get to every top-level screen
/// and back? Read-only. Run before anything else; a red smoke run means the
/// rest of the regression would only repeat the same failure.
final class SmokeTests: StationlyTestCase {

    func testLaunchReachesHomeOrLogin() {
        // The one test that must start cold, whatever ran before it.
        launchApp()
        step("Launch lands on a usable screen") {
            switch landing() {
            case .home(let home):
                XCTAssertTrue(home.isShown)
            case .login(let login):
                XCTAssertTrue(login.offersApple, "Sign in with Apple is missing from the login screen")
                XCTAssertTrue(login.offersGoogle, "Google sign-in is missing from the login screen")
            case .neither:
                XCTFail("No usable screen after launch")
            }
        }
    }

    func testTopBarReachesEveryScreenAndBack() throws {
        var home = try homeWithRoom()
        step("Profile and back") { home = home.openProfile().back() }
        step("Home settings and back") { home = home.openSettings().back() }
        step("Add station and back, without saving") {
            home = home.tapAddStation().backToHome()
        }
        XCTAssertTrue(home.isShown)
    }

    func testBoardsShowAfterLaunch() throws {
        let home = try signedInHome()
        try XCTSkipIf(home.isEmpty, "No stations on this phone; nothing to check")
        step("Every station card has a name") {
            let names = home.stationNames
            XCTAssertFalse(names.isEmpty, "Home is not empty but shows no station names")
            XCTAssertFalse(names.contains(where: { $0.trimmingCharacters(in: .whitespaces).isEmpty }),
                           "A station card has a blank name: \(names)")
        }
    }
}
