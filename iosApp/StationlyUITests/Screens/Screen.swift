import XCTest

/// A screen object ("robot"): the one place that knows how a screen is built.
///
/// Tests and flows talk in user terms (`home.openProfile()`); only the robot
/// knows that means tapping `home.profile`. When a screen changes, its robot
/// changes and nothing else does. Every action that leaves the screen returns
/// the robot of the screen it arrives on, already waited for, so a chain
/// reads as the journey:
///
///     home.openProfile().openSupport().tierLabels()
///
/// Rules for robots:
///  - Find elements by `A11yID` (generated from TestTags.kt). Use a label only
///    to pick one instance of a repeated element, or for served copy that has
///    no tag, and say so in a comment.
///  - Never assert app behaviour inside a robot beyond "I am on this screen".
///    Assertions belong to tests, so a robot is reusable by every test.
///  - Every wait has a named `Timeout`.
protocol Screen {
    var app: XCUIApplication { get }
    /// The identifier whose presence means this screen is showing.
    static var rootID: String { get }
}

extension Screen {

    var root: XCUIElement { app.element(id: Self.rootID) }

    var isShown: Bool { root.exists }

    /// Wait for this screen, failing the test if it never comes.
    @discardableResult
    func waitUntilShown(_ timeout: TimeInterval = Timeout.screen,
                        file: StaticString = #filePath, line: UInt = #line) -> Self {
        root.waitToExist(timeout, "\(Self.self) (\(Self.rootID))", file: file, line: line)
        return self
    }
}
