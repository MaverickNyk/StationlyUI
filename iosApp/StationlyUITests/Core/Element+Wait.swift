import XCTest

/// Timeouts, named once. Device runs read live data from staging, so the
/// network ones are generous; UI-only ones are short so a broken screen fails
/// fast instead of waiting out a network timeout.
enum Timeout {
    /// A screen we navigated to locally (no network on the critical path).
    static let screen: TimeInterval = 10
    /// Something that waits on the staging server (search, save, profile).
    static let network: TimeInterval = 30
    /// Cold launch to the first usable screen, including session restore.
    static let launch: TimeInterval = 45
    /// An element going away (sheet closing, overlay ending).
    static let disappear: TimeInterval = 15
}

extension XCUIApplication {

    /// Any element by accessibility identifier (a Compose `testTag`). Compose
    /// elements surface under several XCUIElement types (Button, Other,
    /// StaticText, TextField), so tests never guess the type.
    func element(id: String) -> XCUIElement {
        descendants(matching: .any).matching(identifier: id).firstMatch
    }

    /// Every element carrying the identifier: repeated roles such as a list
    /// row or a station card's settings button.
    func elements(id: String) -> XCUIElementQuery {
        descendants(matching: .any).matching(identifier: id)
    }

    /// The first element with the identifier whose label contains `text`,
    /// ignoring case and diacritics.
    func element(id: String, labelContains text: String) -> XCUIElement {
        elements(id: id)
            .matching(NSPredicate(format: "label CONTAINS[cd] %@", text))
            .firstMatch
    }

    /// Any element whose label contains `text` (for served copy we do not tag).
    func anyElement(labelContains text: String) -> XCUIElement {
        descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[cd] %@", text))
            .firstMatch
    }
}

extension XCUIElement {

    /// Wait for the element to exist, failing the test with `message` if not.
    @discardableResult
    func waitToExist(
        _ timeout: TimeInterval = Timeout.screen,
        _ message: @autoclosure () -> String = "",
        file: StaticString = #filePath, line: UInt = #line
    ) -> XCUIElement {
        if !waitForExistence(timeout: timeout) {
            let what = message().isEmpty ? "element \(self)" : message()
            XCTFail("Timed out after \(Int(timeout))s waiting for \(what)", file: file, line: line)
        }
        return self
    }

    /// Whether it appears within `timeout`, without failing.
    func appears(within timeout: TimeInterval) -> Bool {
        waitForExistence(timeout: timeout)
    }

    /// Wait for the element to be gone. Returns whether it went.
    @discardableResult
    func waitToDisappear(_ timeout: TimeInterval = Timeout.disappear) -> Bool {
        let gone = XCTNSPredicateExpectation(predicate: NSPredicate(format: "exists == false"), object: self)
        return XCTWaiter().wait(for: [gone], timeout: timeout) == .completed
    }

    /// Wait until it exists and can be tapped, then tap it.
    ///
    /// Compose elements report `isHittable` reliably once laid out; tapping
    /// the centre coordinate (not `tap()`) avoids XCUITest's scroll-to-visible
    /// attempt, which Compose's scroll containers do not answer and which
    /// otherwise costs a long timeout before failing.
    func tapWhenReady(
        _ timeout: TimeInterval = Timeout.screen,
        file: StaticString = #filePath, line: UInt = #line
    ) {
        waitToExist(timeout, "\(identifier.isEmpty ? label : identifier) to tap", file: file, line: line)
        let hittable = XCTNSPredicateExpectation(predicate: NSPredicate(format: "isHittable == true"), object: self)
        _ = XCTWaiter().wait(for: [hittable], timeout: 3)
        coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)).tap()
    }

    /// Tap the field, clear what is there, type `text`.
    func replaceText(_ text: String, file: StaticString = #filePath, line: UInt = #line) {
        tapWhenReady(file: file, line: line)
        if let current = value as? String, !current.isEmpty, current != placeholderValue {
            typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: current.count))
        }
        typeText(text)
    }

    /// Scroll `container` (default: the app) until this element is on screen
    /// and hittable, up to `maxSwipes`. Returns whether it got there.
    @discardableResult
    func scrollIntoView(in container: XCUIElement, maxSwipes: Int = 8, up: Bool = true) -> Bool {
        var swipes = 0
        while !(exists && isHittable) && swipes < maxSwipes {
            if up { container.swipeUp(velocity: .slow) } else { container.swipeDown(velocity: .slow) }
            swipes += 1
        }
        return exists && isHittable
    }
}
