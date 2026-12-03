import XCTest

/// Account journeys: who is signed in, signing out and in again.
enum AccountFlow {

    /// Profile → Sign out → login screen.
    @discardableResult
    static func signOut(from home: HomeScreen,
                        file: StaticString = #filePath, line: UInt = #line) -> LoginScreen {
        XCTContext.runActivity(named: "Sign out") { _ in
            home.openProfile().signOut(file: file, line: line)
        }
    }

    /// Login → email → home.
    @discardableResult
    static func signIn(email: String, password: String, from login: LoginScreen,
                       file: StaticString = #filePath, line: UInt = #line) -> HomeScreen {
        XCTContext.runActivity(named: "Sign in with email") { _ in
            login.signInWithEmail(email, password: password, file: file, line: line)
        }
    }

    /// Home → profile → read the supporter state → back. Nil when the server
    /// shows no support card at all.
    static func supporterState(from home: HomeScreen) -> (state: Bool?, home: HomeScreen) {
        XCTContext.runActivity(named: "Read supporter state on profile") { _ in
            let profile = home.openProfile()
            let state = profile.supporterState
            return (state, profile.back())
        }
    }
}

/// Support journeys.
enum SupportFlow {

    /// Home → profile → support sheet. The caller dismisses it.
    static func openSheetFromProfile(from home: HomeScreen,
                                     file: StaticString = #filePath, line: UInt = #line) -> SupportSheet {
        XCTContext.runActivity(named: "Open the support sheet from profile") { _ in
            home.openProfile().openSupport(file: file, line: line)
        }
    }
}
