import XCTest

/// The whole "add a station" and "remove a station" journeys, as one call each.
///
/// Flows sit above robots: a robot knows one screen, a flow knows a journey
/// across several. Suites call flows for the parts of a journey they are not
/// testing, and robots directly for the part they are. Any suite (or a future
/// one) can say `StationSetupFlow.add(spec, from: home)` to get a station on
/// the board without repeating the six steps.
enum StationSetupFlow {

    /// Home → mode → search → station → first line → first direction → save.
    /// Returns home with the new card on it (waited for).
    @discardableResult
    static func add(_ spec: StationSpec, from home: HomeScreen,
                    line: String? = nil, directionIndex: Int = 0,
                    file: StaticString = #filePath, lineNumber: UInt = #line) -> HomeScreen {
        XCTContext.runActivity(named: "Add station \(spec)") { _ in
            let selection = home.tapAddStation()
                .chooseMode(spec.mode, file: file, line: lineNumber)
                .search(spec.query)
                .chooseStation(containing: spec.nameContains, file: file, line: lineNumber)
                .chooseLine(line, file: file, line: lineNumber)
                .chooseDirection(index: directionIndex, file: file, line: lineNumber)
            let back = selection.save(file: file, line: lineNumber)
            XCTAssertTrue(back.waitForStation(named: spec.nameContains),
                          "\(spec.nameContains) never appeared on home after saving", file: file, line: lineNumber)
            return back
        }
    }

    /// The station's card → settings → Delete → confirm. Returns home with the
    /// card gone (waited for).
    @discardableResult
    static func remove(named name: String, from home: HomeScreen,
                       file: StaticString = #filePath, line: UInt = #line) -> HomeScreen {
        XCTContext.runActivity(named: "Delete station \(name)") { _ in
            let back = home.openStationSettings(named: name, file: file, line: line)
                .deleteStation(file: file, line: line)
            XCTAssertTrue(back.waitForStationGone(named: name),
                          "\(name) was still on home after deleting it", file: file, line: line)
            return back
        }
    }

    /// Delete the station if a previous, interrupted run left it behind. Only
    /// ever called for the configured test station, never for anything else.
    static func removeLeftover(named name: String, from home: HomeScreen) -> HomeScreen {
        guard home.hasStationAnywhere(named: name) else { return home }
        return remove(named: name, from: home)
    }
}
