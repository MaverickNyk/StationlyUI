import XCTest

/// Account: sign out, then sign in again with the email test account.
///
/// DESTRUCTIVE for the phone's owner: it signs them out. Runs only with the
/// runner's `--allow-sign-out` and a test account in `uitest.local`
/// (`UITEST_EMAIL`, `UITEST_PASSWORD`). The phone is left signed in to the
/// TEST account; the owner signs back in to their own by hand.
final class AccountTests: StationlyTestCase {

    override func setUpWithError() throws {
        try XCTSkipUnless(TestConfig.allowSignOut, "Signs the phone out: run with scripts/ios-uitest.sh account --allow-sign-out")
        try super.setUpWithError()
    }

    func testSignOutThenSignInWithEmail() throws {
        let email = try TestConfig.require("UITEST_EMAIL", for: "Email sign-in")
        let password = try TestConfig.require("UITEST_PASSWORD", for: "Email sign-in")

        var login: LoginScreen
        switch landing() {
        case .home(let home):
            login = step("Sign out") { AccountFlow.signOut(from: home) }
        case .login(let screen):
            login = screen
        case .neither:
            return XCTFail("No usable screen after launch")
        }

        step("Login screen offers every way in") {
            XCTAssertTrue(login.offersApple)
            XCTAssertTrue(login.offersGoogle)
        }
        let home = step("Sign in with the test account") {
            AccountFlow.signIn(email: email, password: password, from: login)
        }
        step("Home is showing, signed in") {
            XCTAssertTrue(home.waitUntilShown(Timeout.network).isShown)
        }
        step("Still signed in after a relaunch") {
            launchApp()
            XCTAssertTrue(HomeScreen(app: app).root.appears(within: Timeout.launch),
                          "Relaunch went to login: the session did not persist")
        }
    }
}
