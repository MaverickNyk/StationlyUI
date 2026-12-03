import XCTest

/// One station's settings (from the tune icon on its card).
struct StationSettingsScreen: Screen {
    let app: XCUIApplication
    static let rootID = A11yID.StationSettings.screen

    /// "Delete this station", then "Delete" in the dialog. Back on home once
    /// the delete has gone through.
    func deleteStation(file: StaticString = #filePath, line: UInt = #line) -> HomeScreen {
        let delete = app.element(id: A11yID.StationSettings.delete)
        if !(delete.exists && delete.isHittable) { delete.scrollIntoView(in: root) }
        delete.tapWhenReady(file: file, line: line)
        app.element(id: A11yID.Dialog.confirm).tapWhenReady(file: file, line: line)
        return HomeScreen(app: app).waitUntilShown(Timeout.network, file: file, line: line)
    }

    func back() -> HomeScreen {
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
        return HomeScreen(app: app).waitUntilShown()
    }
}

/// App-wide settings (the gear on home).
struct HomeSettingsScreen: Screen {
    let app: XCUIApplication
    static let rootID = A11yID.HomeSettings.screen

    func back() -> HomeScreen {
        app.element(id: A11yID.HomeSettings.back).tapWhenReady()
        return HomeScreen(app: app).waitUntilShown()
    }
}

/// Profile: who is signed in, the support card, sign out.
struct ProfileScreen: Screen {
    let app: XCUIApplication
    static let rootID = A11yID.Profile.screen

    /// The display name. Waits for it, because the name loads after the screen.
    var name: String {
        app.element(id: A11yID.Profile.name).waitToExist(Timeout.network, "the profile name").label
    }

    /// Supporter, as the screen shows it: the supporter version of the support
    /// card. Waits for either card, because both depend on the profile request.
    /// Nil when neither card is shown (support switched off on the server).
    var supporterState: Bool? {
        let supporter = app.element(id: A11yID.Profile.supportCardSupporter)
        let ask = app.element(id: A11yID.Profile.supportCardAsk)
        let deadline = Date().addingTimeInterval(Timeout.network)
        while Date() < deadline {
            if supporter.exists { return true }
            if ask.exists { return false }
            root.swipeUp(velocity: .slow)
            Thread.sleep(forTimeInterval: 0.5)
        }
        return nil
    }

    /// The support sheet, from the card's button.
    func openSupport(file: StaticString = #filePath, line: UInt = #line) -> SupportSheet {
        let open = app.element(id: A11yID.Profile.supportOpen)
        if !(open.exists && open.isHittable) { open.scrollIntoView(in: root) }
        open.tapWhenReady(Timeout.network, file: file, line: line)
        return SupportSheet(app: app).waitUntilShown()
    }

    /// Sign out. Lands on the login screen.
    func signOut(file: StaticString = #filePath, line: UInt = #line) -> LoginScreen {
        let button = app.element(id: A11yID.Profile.signOut)
        if !(button.exists && button.isHittable) { button.scrollIntoView(in: root, maxSwipes: 12) }
        button.tapWhenReady(file: file, line: line)
        return LoginScreen(app: app).waitUntilShown(Timeout.network, file: file, line: line)
    }

    func back() -> HomeScreen {
        app.element(id: A11yID.Profile.back).tapWhenReady()
        return HomeScreen(app: app).waitUntilShown()
    }
}

/// The sign-in landing page and its email form.
struct LoginScreen: Screen {
    let app: XCUIApplication
    static let rootID = A11yID.Login.screen

    var offersApple: Bool { app.element(id: A11yID.Login.apple).exists }
    var offersGoogle: Bool { app.element(id: A11yID.Login.google).exists }

    /// "Other ways to sign in" → "Continue with email" → fill → submit.
    /// The form's fields are served (`auth.field.<id>`); `email` and
    /// `password` are the ids the sign-in form uses today.
    func signInWithEmail(_ email: String, password: String,
                         file: StaticString = #filePath, line: UInt = #line) -> HomeScreen {
        app.element(id: A11yID.Login.otherWays).tapWhenReady(file: file, line: line)
        app.element(id: A11yID.Login.email).tapWhenReady(file: file, line: line)
        app.element(id: A11yID.Login.fieldPrefix + "email").replaceText(email, file: file, line: line)
        app.element(id: A11yID.Login.fieldPrefix + "password").replaceText(password, file: file, line: line)
        app.element(id: A11yID.Login.submit).tapWhenReady(file: file, line: line)
        let home = HomeScreen(app: app)
        if !home.root.appears(within: Timeout.network) {
            let error = app.element(id: A11yID.Login.error)
            XCTFail("Email sign-in did not reach home\(error.exists ? ": \(error.label)" : "")", file: file, line: line)
        }
        return home
    }
}

/// The support sheet (tiers, pay). Tests never tap Pay: that opens Apple's
/// payment sheet, which takes real (sandbox) money and a password.
struct SupportSheet: Screen {
    let app: XCUIApplication
    static let rootID = A11yID.Support.sheet

    /// Each tier chip's label: the amount as shown (Apple's price when the
    /// App Store has answered) plus what it funds.
    var tierLabels: [String] {
        app.elements(id: A11yID.Support.tier).allElementsBoundByIndex.map(\.label)
    }

    var payLabel: String { app.element(id: A11yID.Support.pay).label }

    /// Swipe the sheet away. Back on whatever was underneath.
    func dismiss() {
        root.swipeDown(velocity: .fast)
        if !root.waitToDisappear(5) {
            // A tall sheet can absorb the first swipe as a scroll.
            app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.08)).tap()
            _ = root.waitToDisappear()
        }
    }
}
