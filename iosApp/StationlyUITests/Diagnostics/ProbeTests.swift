import XCTest

/// Not a test of the app: a look at what the test runner can see.
///
/// Prints the accessibility tree of the screen the app opens on, and the
/// configuration the run received. Run it on a new phone, after a Compose
/// upgrade, or when a robot cannot find something (`scripts/ios-uitest.sh probe`):
/// the identifiers in the tree are the `TestTags` values the app applied.
final class ProbeTests: StationlyTestCase {

    func testDumpLaunchScreen() throws {
        _ = landing()
        // Long enough for the boards' first answer.
        Thread.sleep(forTimeInterval: 8)
        let tree = app.debugDescription
        print("=== PROBE TREE BEGIN ===\n\(tree)\n=== PROBE TREE END ===")
        let attachment = XCTAttachment(string: tree)
        attachment.name = "accessibility-tree"
        attachment.lifetime = .keepAlways
        add(attachment)
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "launch-screen"
        shot.lifetime = .keepAlways
        add(shot)
    }

    func testPrintConfiguration() {
        let keys = ProcessInfo.processInfo.environment.keys.filter { $0.hasPrefix("UITEST_") }.sorted()
        // Names only for secrets.
        let shown = keys.map { key -> String in
            key.contains("PASSWORD") ? "\(key)=•••" : "\(key)=\(TestConfig.value(key) ?? "")"
        }
        print("=== UITEST CONFIG === \(shown.isEmpty ? "(none)" : shown.joined(separator: "  "))")
        print("=== STATION === \(TestConfig.station)")
    }
}
