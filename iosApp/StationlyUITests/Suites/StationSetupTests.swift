import XCTest

/// Station setup: the add-a-station journey end to end, and deleting it.
///
/// Changes the signed-in account, briefly: the test station is added (which
/// syncs to the account and to the owner's other devices) and then deleted.
/// It refuses to run with a station the phone already has, so it can never
/// delete one of the owner's own. Which station: `UITEST_STATION_*`
/// (default Tube / Oxford Circus). On a full account the spare station
/// (`UITEST_SPARE_*`) is deleted first and put back after.
final class StationSetupTests: StationlyTestCase {

    private var spec: StationSpec { TestConfig.station }

    /// This test put the station on the account, so cleanup may remove it.
    private var addedHere = false

    func testAddStationThenDeleteIt() throws {
        var home = try homeWithRoom()
        try XCTSkipIf(step("Check \(spec.nameContains) is not already on home") {
            home.hasStationAnywhere(named: spec.nameContains)
        },
                      "\(spec.nameContains) is already on this phone's home. The suite will not touch a station it did not add; set UITEST_STATION_QUERY to another.")

        step("Add \(spec)") {
            addedHere = true
            home = StationSetupFlow.add(spec, from: home)
        }
        step("The new card is on home") {
            XCTAssertTrue(home.hasStation(named: spec.nameContains))
        }
        step("Still there after a relaunch (saved, not just shown)") {
            launchApp()
            home = HomeScreen(app: app).waitUntilShown(Timeout.launch)
            XCTAssertTrue(home.waitForStation(named: spec.nameContains),
                          "\(spec.nameContains) did not survive a relaunch")
        }
        step("Delete it") {
            home = StationSetupFlow.remove(named: spec.nameContains, from: home)
            addedHere = false
        }
        step("Gone after a relaunch") {
            launchApp()
            home = HomeScreen(app: app).waitUntilShown(Timeout.launch)
            // Give a late sync a moment to (wrongly) bring it back.
            Thread.sleep(forTimeInterval: 3)
            XCTAssertFalse(home.hasStation(named: spec.nameContains),
                           "\(spec.nameContains) came back after it was deleted")
        }
    }

    func testBackingOutOfSetupChangesNothing() throws {
        var home = try homeWithRoom()
        let before = home.stationNames
        step("Go as far as the line list, then back out") {
            let selection = home.tapAddStation()
                .chooseMode(spec.mode)
                .search(spec.query)
            if !home.hasStation(named: spec.nameContains) {
                selection.chooseStation(containing: spec.nameContains)
            }
            home = selection.backToHome()
        }
        step("Home is as it was") {
            XCTAssertEqual(home.stationNames, before)
        }
    }

    func testSearchFindsTheStation() throws {
        let home = try homeWithRoom()
        let selection = home.tapAddStation().chooseMode(spec.mode).search(spec.query)
        step("A result names \(spec.nameContains)") {
            let row = app.element(id: A11yID.Selection.stationRow, labelContains: spec.nameContains)
            XCTAssertTrue(row.appears(within: Timeout.network),
                          "No result for '\(spec.query)'. Results: \(selection.stationResults)")
        }
        _ = selection.backToHome()
    }

    override func tearDownWithError() throws {
        // A failure half way leaves the test station on the owner's account.
        // Clean up on a fresh launch, but ONLY a station this test added:
        // `addedHere` is set after the precondition proved it was not there.
        if addedHere {
            let app = launchApp()
            let home = HomeScreen(app: app)
            if home.root.appears(within: Timeout.launch) {
                _ = StationSetupFlow.removeLeftover(named: spec.nameContains, from: home)
            }
            addedHere = false
        }
        try super.tearDownWithError()
    }
}
