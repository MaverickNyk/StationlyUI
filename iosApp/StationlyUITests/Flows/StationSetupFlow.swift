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
                    line: String? = nil, directionIndex: Int = 0, allDirections: Bool = false,
                    file: StaticString = #filePath, lineNumber: UInt = #line) -> HomeScreen {
        XCTContext.runActivity(named: "Add station \(spec)") { _ in
            let selection = home.tapAddStation()
                .chooseMode(spec.mode, file: file, line: lineNumber)
                .search(spec.query)
                .chooseStation(containing: spec.nameContains, file: file, line: lineNumber)
                .chooseLine(line, file: file, line: lineNumber)
            if allDirections { selection.chooseEveryDirection() }
            else { selection.chooseDirection(index: directionIndex, file: file, line: lineNumber) }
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

    /// On a full account, delete the configured spare station so "add a
    /// station" opens the picker. Returns home and the station it removed (nil
    /// when there was room already). Skips the test when the account is full and
    /// the spare is not on it: no other station is ever removed.
    static func makeRoom(on home: HomeScreen) throws -> (HomeScreen, StationSpec?) {
        let names = home.allStationNames
        guard names.count >= TestConfig.stationLimit else { return (home, nil) }
        let spare = TestConfig.spareStation
        guard names.contains(where: { $0.localizedCaseInsensitiveContains(spare.nameContains) }) else {
            throw XCTSkip("The account is full (\(names.count) stations) and the spare station '\(spare.nameContains)' is not on it. Set UITEST_SPARE_* to one of: \(names)")
        }
        return XCTContext.runActivity(named: "Make room: delete the spare station \(spare)") { _ in
            (remove(named: spare.nameContains, from: home), spare)
        }
    }

    /// Add back a station [makeRoom] removed: first line, every direction.
    @discardableResult
    static func restore(_ spec: StationSpec, from home: HomeScreen) -> HomeScreen {
        XCTContext.runActivity(named: "Put back \(spec)") { _ in
            add(spec, from: home, allDirections: true)
        }
    }

    /// Delete the station if a previous, interrupted run left it behind. Only
    /// ever called for the configured test station, never for anything else.
    static func removeLeftover(named name: String, from home: HomeScreen) -> HomeScreen {
        guard home.hasStationAnywhere(named: name) else { return home }
        return remove(named: name, from: home)
    }
}
