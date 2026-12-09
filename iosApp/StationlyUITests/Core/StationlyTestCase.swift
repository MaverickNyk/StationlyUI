import XCTest

/// Base class for every suite.
///
/// ## What each test gets
///  - `app`: the Stationly staging app, launched fresh (`launch()` terminates
///    any running copy first), in quiet mode unless the test says otherwise.
///  - System permission alerts answered "Don't Allow" whenever one blocks an
///    interaction (an interruption monitor).
///  - On failure: a screenshot and the accessibility tree attached to the
///    result bundle, so a red run on someone else's machine can be read
///    without the phone.
///  - `step("…") { }` to name the stages of a test; they become the headings
///    of the report.
///
/// ## What it never does
///  - Touch production: the scheme builds Debug Staging only.
///  - Sign the phone out: only `AccountTests` may, and only when the runner
///    is given `--allow-sign-out`.
class StationlyTestCase: XCTestCase {

    private(set) var app: XCUIApplication!

    /// Override to `false` in a suite that tests the app's own prompts.
    var launchQuiet: Bool { true }

    /// Override to add launch arguments for a whole suite.
    var extraLaunchArguments: [String] { [] }

    /// Relaunch the app before every test instead of reusing the running one.
    ///
    /// Off by default, and the reason is the server, not speed: every launch
    /// makes several `/user/*` calls, and staging allows 60 of those per
    /// account per 15 minutes (`RateLimitMiddleware.strict`). Relaunching for
    /// each of a regression's tests used that up in six minutes, after which the
    /// profile request got 429s and the app (correctly, for a failed request)
    /// showed no supporter badge: a red test caused by the test. Reusing the
    /// app and walking back to home between tests keeps a full regression to
    /// a handful of launches. A test that needs a cold start says so by calling
    /// `launchApp()` itself.
    var relaunchForEachTest: Bool { false }

    /// The app the previous test left running, and the arguments it has.
    private static var running: (app: XCUIApplication, arguments: [String])?

    override func setUpWithError() throws {
        try super.setUpWithError()
        continueAfterFailure = false
        addUIInterruptionMonitor(withDescription: "System permission alert") { alert in
            for name in ["Don’t Allow", "Don't Allow", "Not Now"] where alert.buttons[name].exists {
                alert.buttons[name].tap()
                return true
            }
            return false
        }
        app = reuseOrLaunch()
    }

    /// The running app, walked back to its first screen, or a fresh launch
    /// when there is none, it was started differently, or it cannot get home.
    private func reuseOrLaunch() -> XCUIApplication {
        let wanted = launchArguments()
        if !relaunchForEachTest,
           let running = Self.running,
           running.arguments == wanted,
           running.app.state == .runningForeground {
            let app = running.app
            self.app = app
            if XCTContext.runActivity(named: "Reuse the running app: back to the first screen", block: { _ in
                Navigator.backToFirstScreen(app)
            }) {
                return app
            }
        }
        return launchApp()
    }

    private func launchArguments(quiet: Bool? = nil, extra: [String] = []) -> [String] {
        var args = extraLaunchArguments + extra
        if quiet ?? launchQuiet { args.append("-StationlyUITestQuiet") }
        return args
    }

    /// A station [homeWithRoom] removed, put back in teardown.
    private var freedStation: StationSpec?

    /// Signed-in home with room for one more station: on a full account the
    /// spare station is deleted first and added back when the test ends.
    func homeWithRoom() throws -> HomeScreen {
        let (home, freed) = try StationSetupFlow.makeRoom(on: try signedInHome())
        freedStation = freed
        return home
    }

    /// Put back the station [homeWithRoom] removed. Suites with their own
    /// cleanup call this after it, so the test station is gone first.
    func restoreFreedStation() {
        guard let spec = freedStation else { return }
        freedStation = nil
        let app = launchApp()
        let home = HomeScreen(app: app)
        guard home.root.appears(within: Timeout.launch) else {
            return XCTFail("Could not reach home to put back \(spec); add it by hand")
        }
        if !home.hasStationAnywhere(named: spec.nameContains) { StationSetupFlow.restore(spec, from: home) }
    }

    override func tearDownWithError() throws {
        restoreFreedStation()
        app = nil
        try super.tearDownWithError()
    }

    /// Launch (or relaunch) the app. Kept public so a test can relaunch
    /// mid-way, e.g. to check that something survived a restart.
    @discardableResult
    func launchApp(quiet: Bool? = nil, arguments: [String] = []) -> XCUIApplication {
        let app = XCUIApplication()
        let args = launchArguments(quiet: quiet, extra: arguments)
        app.launchArguments = args
        XCTContext.runActivity(named: "Launch Stationly Staging\(args.isEmpty ? "" : " " + args.joined(separator: " "))") { _ in
            app.launch()
        }
        self.app = app
        Self.running = (app, args)
        return app
    }

    /// A named stage of a test. Shows as a heading in the report and in the
    /// runner's summary of a failure.
    @discardableResult
    func step<T>(_ name: String, _ body: () throws -> T) rethrows -> T {
        try XCTContext.runActivity(named: name) { _ in try body() }
    }

    /// The first screen after launch, as a robot.
    ///
    /// Waits for whichever of home and login arrives first, clearing app
    /// prompts on the way. Fails the test if neither arrives.
    func landing() -> Landing {
        let home = app.element(id: A11yID.Home.screen)
        let login = app.element(id: A11yID.Login.screen)
        let deadline = Date().addingTimeInterval(Timeout.launch)
        while Date() < deadline {
            if home.exists { return .home(HomeScreen(app: app)) }
            if login.exists { return .login(LoginScreen(app: app)) }
            Interruptions.clearAppPrompts(app)
            Interruptions.answerSystemAlert()
            Thread.sleep(forTimeInterval: 0.5)
        }
        XCTFail("Neither home nor login appeared within \(Int(Timeout.launch))s of launch")
        return .neither
    }

    /// Home, signed in. Skips the test (not a failure) when the phone is
    /// signed out and no test account is configured to sign in with.
    func signedInHome() throws -> HomeScreen {
        switch landing() {
        case .home(let home):
            return home.waitUntilShown()
        case .login(let login):
            guard let email = TestConfig.accountEmail, let password = TestConfig.accountPassword else {
                throw XCTSkip("The phone is signed out. Sign in by hand, or set UITEST_EMAIL and UITEST_PASSWORD in uitest.local.")
            }
            return login.signInWithEmail(email, password: password)
        case .neither:
            throw XCTSkip("App did not reach a usable screen")
        }
    }

    // MARK: - Failure diagnostics

    override func record(_ issue: XCTIssue) {
        var issue = issue
        if let app, app.state == .runningForeground {
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "failure-screen"
            shot.lifetime = .keepAlways
            issue.add(shot)
            let tree = XCTAttachment(string: app.debugDescription)
            tree.name = "failure-accessibility-tree"
            tree.lifetime = .keepAlways
            issue.add(tree)
        }
        super.record(issue)
    }
}

/// Where a launch landed.
enum Landing {
    case home(HomeScreen)
    case login(LoginScreen)
    case neither
}
