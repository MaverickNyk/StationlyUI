import XCTest

/// A station closure arriving LIVE, over the WebSocket, with the app open
/// (I12-13: iOS has no FCM, so the socket is how a closure reaches an open app).
///
/// NOT part of `regression`: it needs someone to post a closure while it
/// waits. Run it as `closure`, then within its wait post a test closure for the
/// same station on STAGING (docs/IOS_UI_TESTS.md §10). The test never
/// relaunches, pulls to refresh or leaves the board, so a closure that appears
/// can only have come over the socket; it then waits for the closure to clear,
/// which the next real feed update does by itself (~1 minute).
///
/// Station: `UITEST_CLOSURE_STATION` (part of the card's name), default
/// "Bow Church". Must be on home.
final class LiveClosureTests: StationlyTestCase {

    private var station: String { TestConfig.value("UITEST_CLOSURE_STATION") ?? "Bow Church" }

    /// The board's closure copy, matched loosely: the served title says
    /// "closed" ("Station closed").
    private func closureShown() -> Bool {
        app.anyElement(labelContains: "closed").exists
    }

    func testClosureArrivesAndClearsWithoutReload() throws {
        let home = try signedInHome()
        step("Show \(station)") {
            // Opening its settings and coming back is the robot's way to bring
            // a card on screen wherever it sits in the carousel.
            _ = home.openStationSettings(named: station).back()
            XCTAssertTrue(home.hasStation(named: station))
        }
        try XCTSkipIf(closureShown(), "\(station) already shows a closure; nothing to prove")
        print("=== CLOSURE TEST READY: post the closure for \(station) now ===")

        step("The closure appears, with no reload (socket)") {
            let deadline = Date().addingTimeInterval(150)
            while Date() < deadline && !closureShown() { Thread.sleep(forTimeInterval: 1) }
            let shot = XCTAttachment(screenshot: app.screenshot())
            shot.name = "closure-shown"
            shot.lifetime = .keepAlways
            add(shot)
            XCTAssertTrue(closureShown(), "No closure appeared on \(station) within 150s")
        }
        step("It clears by itself when the feed moves on") {
            let deadline = Date().addingTimeInterval(180)
            while Date() < deadline && closureShown() { Thread.sleep(forTimeInterval: 2) }
            XCTAssertFalse(closureShown(), "The closure on \(station) never cleared")
        }
    }
}
