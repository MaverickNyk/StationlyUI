import XCTest

/// Not a test of the app: screenshots of the National Rail surfaces, for a
/// person to look at (`scripts/ios-uitest.sh railshots`).
///
/// Every station card on home, the train view of the first train, then the
/// home screen with its widgets. Needs the phone signed in to an account with
/// rail stations. Every screenshot is kept in the result bundle; the runner's
/// `--export-shots` (or `xcresulttool export attachments`) writes them out.
final class RailShotsTests: StationlyTestCase {

    /// Maintenance, not a check: puts the owner's stations back after a run
    /// that could not. Removes `UITEST_FIX_REMOVE` if it is on home and adds
    /// the spare (`UITEST_SPARE_*`) if it is missing. Skips unless
    /// `UITEST_FIX_REMOVE` is set, so no suite ever runs it by accident.
    func testPutBackStations() throws {
        guard let gone = ProcessInfo.processInfo.environment["UITEST_FIX_REMOVE"], !gone.isEmpty else {
            throw XCTSkip("Maintenance only: set UITEST_FIX_REMOVE to the station to take off")
        }
        var home = try signedInHome()
        if home.hasStationAnywhere(named: gone) {
            home = StationSetupFlow.remove(named: gone, from: home)
        }
        let spare = TestConfig.spareStation
        if !home.hasStationAnywhere(named: spare.nameContains) {
            home = StationSetupFlow.restore(spare, from: home)
        }
        XCTAssertTrue(home.hasStationAnywhere(named: spare.nameContains), "\(spare.nameContains) is not on home")
        XCTAssertFalse(home.hasStationAnywhere(named: gone), "\(gone) is still on home")
    }

    /// The National Rail banner on home, end to end, photographed at every step
    /// (owner, 2026-12-26: "test the whole banner flow, it seems flakey").
    /// Needs staging serving it tucked with `snooze_days` 0, so a hide only
    /// lasts the visit. Leaves the phone as one that has never seen it.
    func testRailBannerFlow() throws {
        let fresh = ["-StationlyUITestRailBannerFresh"]
        // 1. Every fresh open shows it, from the first moment home is there.
        var shown = 0
        for i in 1...5 {
            let app = launchApp(arguments: fresh)
            guard HomeScreen(app: app).root.appears(within: Timeout.launch) else { return XCTFail("home did not open, launch \(i)") }
            let peek = app.element(id: A11yID.Home.railBannerAdd)
            let there = peek.waitForExistence(timeout: 3)
            if there { shown += 1 }
            keep(app.screenshot(), "flow-1-launch-\(i)\(there ? "" : "-MISSING")")
            app.terminate()
        }
        XCTAssertEqual(shown, 5, "the banner on every fresh open")

        // 2. Tucked; a tap opens it in place, with its close. Or, on a phone that
        // allows location near stations, the nearby look: its stations and Hide at once.
        let app = launchApp(arguments: fresh)
        XCTAssertTrue(HomeScreen(app: app).root.appears(within: Timeout.launch))
        let peek = app.element(id: A11yID.Home.railBannerAdd)
        XCTAssertTrue(peek.waitForExistence(timeout: 3), "the banner on a fresh open")
        Thread.sleep(forTimeInterval: 1)
        let nearbyHide = app.element(id: A11yID.Home.railBannerHide)
        if nearbyHide.exists && nearbyHide.isHittable {
            keep(app.screenshot(), "flow-2-nearby")
            // A station opens the train station flow, or the station limit's notice.
            peek.tap()
            Thread.sleep(forTimeInterval: 1.5)
            keep(app.screenshot(), "flow-3-nearby-station")
            let gotIt = app.buttons["Got it"]
            if gotIt.exists { gotIt.tap() } else { _ = Navigator.backToFirstScreen(app) }
            Thread.sleep(forTimeInterval: 1)
            XCTAssertTrue(nearbyHide.waitForExistence(timeout: 3), "the nearby look still there after the station")
            nearbyHide.tap()
            Thread.sleep(forTimeInterval: 1)
            keep(app.screenshot(), "flow-6-hidden")
            XCTAssertFalse(peek.exists && peek.isHittable, "gone for the rest of the visit")
            app.terminate()
            return
        }
        keep(app.screenshot(), "flow-2-tucked")
        peek.tap()
        Thread.sleep(forTimeInterval: 0.8)
        keep(app.screenshot(), "flow-3-opened")
        let close = app.element(id: A11yID.Home.railBannerHide)
        XCTAssertTrue(close.waitForExistence(timeout: 2) && close.isHittable, "the open card's close")

        // 3. Its heading tucks it back; the close goes with it.
        peek.tap()
        Thread.sleep(forTimeInterval: 0.8)
        keep(app.screenshot(), "flow-4-tucked-again")
        XCTAssertFalse(close.exists && close.isHittable, "no close while tucked")

        // 4. Opened again, the close hides it, in one movement.
        peek.tap()
        Thread.sleep(forTimeInterval: 0.8)
        XCTAssertTrue(close.waitForExistence(timeout: 2))
        close.tap()
        Thread.sleep(forTimeInterval: 0.15)
        keep(app.screenshot(), "flow-5-hiding")
        Thread.sleep(forTimeInterval: 0.8)
        keep(app.screenshot(), "flow-6-hidden")
        XCTAssertFalse(peek.exists, "gone for the rest of the visit")

        // 5. The next open: back as the line under the Stationly name.
        app.terminate()
        let again = launchApp()
        XCTAssertTrue(HomeScreen(app: again).root.appears(within: Timeout.launch))
        let caption = again.element(id: A11yID.Home.railBannerAdd)
        XCTAssertTrue(caption.waitForExistence(timeout: 3), "back on the next open, as the caption")
        Thread.sleep(forTimeInterval: 1)
        keep(again.screenshot(), "flow-7-caption")
        XCTAssertTrue(caption.label.localizedCaseInsensitiveContains("National Rail"), "the caption reads: \(caption.label)")

        // 6. Tapped, it opens the train station flow (or the station limit's notice).
        caption.tap()
        Thread.sleep(forTimeInterval: 1.5)
        keep(again.screenshot(), "flow-8-caption-tapped")
        _ = Navigator.backToFirstScreen(again)
        Thread.sleep(forTimeInterval: 1)
        keep(again.screenshot(), "flow-9-back-home")

        // 7. Held, it offers the close; hidden, it is gone for the visit.
        let held = again.element(id: A11yID.Home.railBannerAdd)
        if held.waitForExistence(timeout: 3) {
            held.press(forDuration: 0.8)
            Thread.sleep(forTimeInterval: 0.6)
            keep(again.screenshot(), "flow-10-caption-menu")
            let hide = again.descendants(matching: .any)
                .matching(NSPredicate(format: "label BEGINSWITH[c] 'Hide for' OR label CONTAINS[c] 'show again'")).firstMatch
            if hide.waitForExistence(timeout: 2) {
                hide.tap()
                Thread.sleep(forTimeInterval: 0.8)
                keep(again.screenshot(), "flow-11-caption-hidden")
                XCTAssertFalse(held.exists, "the caption hidden for the visit")
            } else {
                XCTFail("no close in the caption's menu")
            }
        } else {
            keep(again.screenshot(), "flow-10-no-caption")
        }

        // 8. Left as a phone that has never seen it: tucked again.
        again.terminate()
        let last = launchApp(arguments: fresh)
        XCTAssertTrue(HomeScreen(app: last).root.appears(within: Timeout.launch))
        XCTAssertTrue(last.element(id: A11yID.Home.railBannerAdd).waitForExistence(timeout: 3), "tucked again after a fresh start")
        Thread.sleep(forTimeInterval: 1)
        keep(last.screenshot(), "flow-12-fresh-again")
    }

    func testRailSurfaces() throws {
        _ = try signedInHome()
        // Long enough for the boards' first answers.
        Thread.sleep(forTimeInterval: 8)

        // ── Every card ──
        var seen = Set<String>()
        for page in 1...8 {
            let name = visibleStationName() ?? "card-\(page)"
            if seen.contains(name) { break }
            seen.insert(name)
            keep(app.screenshot(), "home-\(page)-\(slug(name))")
            swipeCarousel()
        }
        // Back to the first card.
        for _ in 0..<seen.count { swipeCarousel(towardsEnd: false) }

        // ── A train view ──
        let row = app.elements(id: A11yID.Home.railRow).allElementsBoundByIndex.first { $0.isHittable }
        if let row {
            row.tap()
            let sheet = app.element(id: A11yID.Home.railDetail)
            _ = sheet.waitForExistence(timeout: 5)
            Thread.sleep(forTimeInterval: 1)
            keep(app.screenshot(), "train-view")
            let more = app.staticTexts.matching(NSPredicate(format: "label ENDSWITH 'more stops'")).firstMatch
            if more.exists && more.isHittable {
                more.tap()
                Thread.sleep(forTimeInterval: 1)
                keep(app.screenshot(), "train-view-stops")
            }
            let done = app.buttons["Done"].firstMatch
            if done.exists { done.tap() } else { app.swipeDown() }
            Thread.sleep(forTimeInterval: 1)
        } else {
            print("=== RAILSHOTS === no rail row on screen")
        }

        // ── The home screen, with its widgets ──
        goToWidgetPage()
        keep(XCUIScreen.main.screenshot(), "springboard")
        app.activate()
    }

    /// The home screen's widgets over half a minute: a busy station's pages
    /// should turn by themselves every 8 s, each company in its own lettering.
    /// Opens the app first, which hands the lettering to the widget
    /// (`RailLogoDisk.shareMarks`). Never presses an arrow (that would hold
    /// the pages still for 30 s). Run alone:
    /// `scripts/ios-uitest.sh --no-build --only RailShotsTests/testWidgetTurns`.
    func testWidgetTurns() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 8)
        goToWidgetPage()
        for i in 0..<4 {
            keep(XCUIScreen.main.screenshot(), "widget-turn-\(i)")
            Thread.sleep(forTimeInterval: 9)
        }
    }

    /// Recorded Paddington boards on staging (Syncer source `fixture`, the
    /// night of 2026-12-24, when nothing runs): Paddington takes the spare's
    /// place, the St Pancras widget is pointed at it, and the widget is
    /// photographed turning, with its page dots. `testPaddingtonWidgetPutBack`
    /// undoes all of it.
    func testPaddingtonWidgetDots() throws {
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        if !home.hasStationAnywhere(named: "Paddington") {
            if home.hasStationAnywhere(named: "Bank DLR") {
                home = StationSetupFlow.remove(named: "Bank DLR", from: home)
                Thread.sleep(forTimeInterval: 2)
            }
            app.element(id: A11yID.Home.addStation).tapWhenReady()
            let selection = SelectionScreen(app: app)
            selection.chooseMode("National Rail").search("Paddington")
            let station = app.element(id: A11yID.Selection.stationRow, labelContains: "Paddington")
            station.waitToExist(Timeout.network, "Paddington in the rail results")
            station.tapWhenReady()
            let all = app.element(id: A11yID.Selection.railAll)
            all.waitToExist(Timeout.network, "the All departures option")
            all.tapWhenReady()
            home = selection.save()
            XCTAssertTrue(home.waitForStation(named: "Paddington"), "Paddington on home")
        }
        // Long enough for the recorded board to arrive and the widget to copy it.
        Thread.sleep(forTimeInterval: 25)
        showCard("Paddington")
        Thread.sleep(forTimeInterval: 3)
        keep(app.screenshot(), "pad-home")

        // "London": the widget shows St Pancras or, after a first run, Paddington.
        goToWidgetPage(showing: "London")
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let widget = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[c] %@ OR label CONTAINS[c] %@", "Pancras", "Paddington")).firstMatch
        XCTAssertTrue(widget.waitForExistence(timeout: 8), "the Stationly widget")
        if !widget.label.localizedCaseInsensitiveContains("Paddington") {
            pointWidget(widget, at: "Paddington", in: springboard)
        }
        Thread.sleep(forTimeInterval: 6)
        for i in 0..<4 {
            keep(XCUIScreen.main.screenshot(), "pad-widget-\(i)")
            Thread.sleep(forTimeInterval: 9)
        }
    }

    /// Undoes `testPaddingtonWidgetDots`: the widget back on St Pancras,
    /// Paddington deleted, Bank DLR (Eastbound) back.
    func testPaddingtonWidgetPutBack() throws {
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        goToWidgetPage(showing: "Paddington")
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let widget = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[c] %@", "Paddington")).firstMatch
        if widget.waitForExistence(timeout: 6) {
            pointWidget(widget, at: "Pancras", in: springboard)
        }
        app.activate()
        Thread.sleep(forTimeInterval: 3)
        home = HomeScreen(app: app)
        if home.hasStationAnywhere(named: "Paddington") {
            home = StationSetupFlow.remove(named: "Paddington", from: home)
            Thread.sleep(forTimeInterval: 2)
        }
        // While a slot is free: the TfL "Which departures?" sheet's search,
        // checked softly so Bank always goes back, and judged after.
        var sheetProblems: [String] = []
        if !home.hasStationAnywhere(named: "Bank DLR") {
            sheetProblems = filterSheetLiftCheck()
            home = HomeScreen(app: app)
            home = Self.putBankBack(from: home, app: app)
            XCTAssertTrue(home.waitForStation(named: "Bank DLR"), "Bank is back on home")
        }
        keep(app.screenshot(), "pad-putback-home")
        XCTAssertTrue(sheetProblems.isEmpty, "filter sheet: \(sheetProblems.joined(separator: "; "))")
        goToWidgetPage()
        keep(XCUIScreen.main.screenshot(), "pad-putback-widget")
    }

    /// Earl's Court, District, Westbound, its "All trains" filter, "Going
    /// through", then "Rich" in the map's search: the field must rise and the
    /// ringed Richmond must sit above the keyboard (the search-keyboard rule).
    /// Saves nothing. Returns what was wrong, empty when all was right.
    private func filterSheetLiftCheck() -> [String] {
        var problems: [String] = []
        let home = HomeScreen(app: app)
        let selection = home.tapAddStation().chooseMode("Tube").search("Earls")
        let row = app.element(id: A11yID.Selection.stationRow, labelContains: "Earl")
        guard row.waitForExistence(timeout: Timeout.network) else {
            keep(app.screenshot(), "sheet-00-no-earls")
            problems.append("\"Earls\" did not find Earl's Court")
            backToHome()
            return problems
        }
        row.tapWhenReady()
        _ = selection.chooseLine("District")
        let cards = app.elements(id: A11yID.Selection.direction).allElementsBoundByIndex
        if let west = cards.first(where: { $0.label.localizedCaseInsensitiveContains("Westbound") }) { west.tapWhenReady() }
        Thread.sleep(forTimeInterval: 1.5)
        let allTrains = app.descendants(matching: .any).matching(NSPredicate(format: "label ==[c] %@", "All trains")).firstMatch
        guard allTrains.waitForExistence(timeout: 5) else {
            keep(app.screenshot(), "sheet-01-no-filter")
            problems.append("no All trains filter on the Westbound card")
            backToHome()
            return problems
        }
        allTrains.tap()
        Thread.sleep(forTimeInterval: 1.5)
        app.descendants(matching: .any).matching(NSPredicate(format: "label BEGINSWITH[c] %@", "Going through")).firstMatch.tapWhenReady()
        Thread.sleep(forTimeInterval: 1.2)
        app.descendants(matching: .any).matching(NSPredicate(format: "label ==[c] %@", "Find a station")).firstMatch.tapWhenReady()
        Thread.sleep(forTimeInterval: 1.2)
        app.typeText("Rich")
        Thread.sleep(forTimeInterval: 2.5)
        keep(app.screenshot(), "sheet-02-rich")
        let screenH = app.frame.height
        let field = app.textFields.firstMatch
        let keyboard = app.keyboards.firstMatch
        let richmond = app.staticTexts.matching(NSPredicate(format: "label ==[c] %@", "Richmond")).firstMatch
        if field.exists, field.frame.minY > screenH * 0.45 { problems.append("the field stayed low (top at \(Int(field.frame.minY)) of \(Int(screenH)))") }
        if !richmond.exists { problems.append("Richmond not on the map") }
        else if keyboard.exists, richmond.frame.maxY > keyboard.frame.minY { problems.append("Richmond under the keyboard") }
        if !app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH[c] %@", "Found Richmond")).firstMatch.exists {
            problems.append("no \"Found Richmond\" line")
        }
        // Out, saving nothing: the sheet first, then the setup screens.
        app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.04)).tap()
        Thread.sleep(forTimeInterval: 1.2)
        backToHome()
        return problems
    }

    /// Back out of setup to home, whatever step it is on.
    private func backToHome() {
        for _ in 0..<6 {
            if app.element(id: A11yID.Home.addStation).exists && !app.element(id: A11yID.Selection.screen).exists { return }
            let back = app.element(id: A11yID.Selection.back)
            if back.exists { back.tap() } else { app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.04)).tap() }
            Thread.sleep(forTimeInterval: 1.2)
        }
    }

    /// Adds a National Rail station with all its trains, from home.
    private func addRailStation(_ name: String) {
        _ = Navigator.backToFirstScreen(app)
        app.element(id: A11yID.Home.addStation).tapWhenReady()
        let selection = SelectionScreen(app: app)
        selection.chooseMode("National Rail").search(name)
        let station = app.element(id: A11yID.Selection.stationRow, labelContains: name)
        station.waitToExist(Timeout.network, "\(name) in the rail results")
        station.tapWhenReady()
        let all = app.element(id: A11yID.Selection.railAll)
        all.waitToExist(Timeout.network, "the All departures option")
        all.tapWhenReady()
        let back = selection.save()
        XCTAssertTrue(back.waitForStation(named: name), "\(name) back on home")
    }

    /// Edit Widget, the station row, then the station named: Apple's own sheet.
    /// Photographs each step and prints the sheet when a step is not found.
    private func pointWidget(_ widget: XCUIElement, at station: String, in springboard: XCUIApplication) {
        widget.press(forDuration: 1.3)
        Thread.sleep(forTimeInterval: 1.5)
        let edit = springboard.buttons.matching(NSPredicate(format: "label BEGINSWITH[c] %@", "Edit Widget")).firstMatch
        guard edit.waitForExistence(timeout: 4) else {
            keep(springboard.screenshot(), "point-00-no-menu"); print(springboard.debugDescription); return
        }
        edit.tap()
        Thread.sleep(forTimeInterval: 2.5)
        keep(springboard.screenshot(), "point-01-sheet")
        // The station row shows the current station's name as its value.
        let row = springboard.descendants(matching: .any).matching(NSPredicate(
            format: "(elementType == %d OR elementType == %d OR elementType == %d) AND (label CONTAINS[c] %@ OR label CONTAINS[c] %@ OR value CONTAINS[c] %@ OR value CONTAINS[c] %@)",
            XCUIElement.ElementType.button.rawValue, XCUIElement.ElementType.cell.rawValue, XCUIElement.ElementType.staticText.rawValue,
            "Pancras", "Paddington", "Pancras", "Paddington")).firstMatch
            .exists ? springboard.descendants(matching: .any).matching(NSPredicate(
            format: "(elementType == %d OR elementType == %d OR elementType == %d) AND (label CONTAINS[c] %@ OR label CONTAINS[c] %@ OR value CONTAINS[c] %@ OR value CONTAINS[c] %@)",
            XCUIElement.ElementType.button.rawValue, XCUIElement.ElementType.cell.rawValue, XCUIElement.ElementType.staticText.rawValue,
            "Pancras", "Paddington", "Pancras", "Paddington")).firstMatch : springboard.cells.containing(.staticText, identifier: "Station").buttons.firstMatch
        guard row.waitForExistence(timeout: 4) else {
            print("=== POINT === sheet:\n\(springboard.debugDescription)")
            XCUIDevice.shared.press(.home); return
        }
        row.tap()
        Thread.sleep(forTimeInterval: 2.5)
        keep(springboard.screenshot(), "point-02-list")
        let option = springboard.descendants(matching: .any).matching(NSPredicate(
            format: "label CONTAINS[c] %@ AND NOT (label CONTAINS[c] %@)", station, "Edit")).allElementsBoundByIndex
            .first { $0.isHittable }
        guard let option else {
            print("=== POINT === list:\n\(springboard.debugDescription)")
            XCUIDevice.shared.press(.home); return
        }
        option.tap()
        Thread.sleep(forTimeInterval: 2)
        keep(springboard.screenshot(), "point-03-picked")
        // Out: tapping above the sheet closes it, as Home does.
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 2)
    }

    /// Points the staging widgets that ask for a station (theirs was deleted)
    /// at stations on the boards: the small one at the first name, the medium
    /// one at the second. Set UITEST_WIDGET_STATIONS="Milton Keynes,Newcastle".
    func testPointWidgetsAtBoards() throws {
        _ = try signedInHome()
        let names = (TestConfig.value("UITEST_WIDGET_STATIONS") ?? "Milton Keynes,Newcastle")
            .split(separator: ",").map { $0.trimmingCharacters(in: .whitespaces) }
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 1.5)
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 2)
        let asking = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[c] %@", "Choose a station"))
        for _ in 0..<4 {
            if asking.firstMatch.exists { break }
            springboard.swipeLeft()
            Thread.sleep(forTimeInterval: 1.5)
        }
        let widgets = asking.allElementsBoundByIndex.filter { $0.isHittable }
            .sorted { $0.frame.width < $1.frame.width }
        print("=== POINT === widgets asking: \(widgets.count) \(widgets.map { $0.frame })")
        keep(springboard.screenshot(), "point-before")
        // Looked up again each time: the list changes as each widget is set.
        for name in names {
            guard let widget = asking.allElementsBoundByIndex.filter({ $0.isHittable })
                .sorted(by: { $0.frame.width < $1.frame.width }).first else { break }
            pointWidget(widget, at: name, in: springboard)
            for _ in 0..<4 {
                if asking.firstMatch.exists { break }
                springboard.swipeLeft()
                Thread.sleep(forTimeInterval: 1.5)
            }
        }
        Thread.sleep(forTimeInterval: 6)
        keep(springboard.screenshot(), "point-after")
    }

    /// The board text setting reaching every board (owner, 2026-12-27): Dot
    /// matrix chosen in Home settings, then the settings, the home boards and
    /// the widget photographed; Classic put back at the end, as the phone had.
    func testBoardTextEverywhere() throws {
        let home = try signedInHome()
        Thread.sleep(forTimeInterval: 2)
        func choose(_ wire: String) {
            _ = home.openSettings()
            XCTAssertTrue(app.element(id: A11yID.HomeSettings.screen).waitForExistence(timeout: 10), "Settings opened")
            Thread.sleep(forTimeInterval: 2)
            let option = app.element(id: "home_settings.board_text.\(wire)")
            for _ in 0..<8 where !option.isHittable { app.swipeUp(); Thread.sleep(forTimeInterval: 0.8) }
            XCTAssertTrue(option.isHittable, "\(wire) option on screen")
            option.tap()
            Thread.sleep(forTimeInterval: 1.5)
            keep(app.screenshot(), "board-text-\(wire)-settings")
            app.element(id: A11yID.HomeSettings.back).tapWhenReady()
            Thread.sleep(forTimeInterval: 3)
        }
        // Every home screen page, whatever stations its widgets show.
        func homePages(_ wire: String) {
            let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
            XCUIDevice.shared.press(.home)
            Thread.sleep(forTimeInterval: 1.5)
            XCUIDevice.shared.press(.home)
            Thread.sleep(forTimeInterval: 5)
            for i in 0..<3 {
                keep(XCUIScreen.main.screenshot(), "board-text-\(wire)-springboard-\(i)")
                springboard.swipeLeft()
                Thread.sleep(forTimeInterval: 2)
            }
            app.activate()
            Thread.sleep(forTimeInterval: 3)
        }
        choose("dots")
        keep(app.screenshot(), "board-text-dots-home")
        homePages("dots")
        choose("classic")
        homePages("classic")
    }

    /// The app's Settings (the gear on home), top to bottom, a screenshot a
    /// screen: board text, layout, widgets and the rest, in the phone's theme.
    func testHomeSettingsTour() throws {
        let home = try signedInHome()
        Thread.sleep(forTimeInterval: 2)
        _ = home.openSettings()
        let screen = app.element(id: A11yID.HomeSettings.screen)
        XCTAssertTrue(screen.waitForExistence(timeout: 10), "Settings opened")
        // The push animation is longer than it looks: at 1.5 s the first shot
        // caught the screen mid-slide (2026-12-22).
        Thread.sleep(forTimeInterval: 3)
        for i in 0..<5 {
            keep(app.screenshot(), "home-settings-\(i)")
            app.swipeUp()
            Thread.sleep(forTimeInterval: 1)
        }
        app.element(id: A11yID.HomeSettings.back).tapWhenReady()
    }

    /// How long the widget takes to show the next page after a tap on its
    /// arrow, three times. Turning pages are timeline entries; an hour of them
    /// once made the arrows slow, so this keeps an eye on it. Prints the times.
    func testWidgetArrowSpeed() throws {
        try arrowSpeed(waitFirst: 0)
    }

    /// The same after the board has sat for over two minutes, the age at which
    /// a timeline build would fetch; an arrow press's own build must not.
    func testWidgetArrowSpeedStale() throws {
        try arrowSpeed(waitFirst: 135)
    }

    private func arrowSpeed(waitFirst: TimeInterval) throws {
        _ = try signedInHome()
        goToWidgetPage()
        if waitFirst > 0 { Thread.sleep(forTimeInterval: waitFirst) }
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let next = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label == 'Next page'")).firstMatch
        guard next.waitForExistence(timeout: 5) else {
            keep(springboard.screenshot(), "speed-00-no-arrow")
            return
        }
        let counter = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label MATCHES '^[0-9]+/[0-9]+$'")).firstMatch
        for i in 0..<3 {
            let before = counter.exists ? counter.label : ""
            let start = Date()
            next.tap()
            var after = before
            while Date().timeIntervalSince(start) < 6 {
                after = counter.exists ? counter.label : ""
                if after != before && !after.isEmpty { break }
                Thread.sleep(forTimeInterval: 0.05)
            }
            let ms = Int(Date().timeIntervalSince(start) * 1000)
            print("=== SPEED === tap \(i + 1): \(before) -> \(after) in \(ms) ms")
            Thread.sleep(forTimeInterval: 1.5)
        }
        keep(springboard.screenshot(), "speed-01-after")
    }

    /// The same timing with "Turn pages by themselves" off, to tell what the
    /// turning entries cost; the switch is put back on afterwards, even if a
    /// step fails (teardown).
    func testWidgetArrowSpeedWithoutTurning() throws {
        _ = try signedInHome()
        goToWidgetPage()
        addTeardownBlock { [self] in
            goToWidgetPage()
            setTurnPages(true)
        }
        setTurnPages(false)
        Thread.sleep(forTimeInterval: 4)
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let next = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label == 'Next page'")).firstMatch
        let counter = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label MATCHES '^[0-9]+/[0-9]+$'")).firstMatch
        if next.waitForExistence(timeout: 5) {
            for i in 0..<3 {
                let before = counter.exists ? counter.label : ""
                let start = Date()
                next.tap()
                var after = before
                while Date().timeIntervalSince(start) < 6 {
                    after = counter.exists ? counter.label : ""
                    if after != before && !after.isEmpty { break }
                    Thread.sleep(forTimeInterval: 0.05)
                }
                print("=== SPEED OFF === tap \(i + 1): \(before) -> \(after) in \(Int(Date().timeIntervalSince(start) * 1000)) ms")
                Thread.sleep(forTimeInterval: 1.5)
            }
        }
        setTurnPages(true)
        keep(springboard.screenshot(), "speed-off-restored")
    }

    /// Opens Edit Widget on the St Pancras widget and sets its "Turn pages by
    /// themselves" switch to [on], touching nothing else, then goes Home.
    private func setTurnPages(_ on: Bool) {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let widget = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[c] %@", "Pancras")).firstMatch
        guard widget.waitForExistence(timeout: 5) else { return }
        widget.press(forDuration: 1.2)
        let edit = springboard.buttons.matching(NSPredicate(format: "label BEGINSWITH[c] %@", "Edit Widget")).firstMatch
        guard edit.waitForExistence(timeout: 3) else { XCUIDevice.shared.press(.home); return }
        edit.tap()
        let toggle = springboard.switches.matching(NSPredicate(format: "label CONTAINS[c] %@", "Turn pages")).firstMatch
        if toggle.waitForExistence(timeout: 4) {
            let isOn = (toggle.value as? String) == "1"
            // The switch itself sits at the row's right end; a plain tap lands
            // on the label and changes nothing.
            if isOn != on {
                toggle.coordinate(withNormalizedOffset: CGVector(dx: 0.93, dy: 0.5)).tap()
                Thread.sleep(forTimeInterval: 1)
            }
            print("=== SPEED === turn pages now \((toggle.value as? String) ?? "?")")
        }
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 1.5)
        goToWidgetPage()
    }

    /// What VoiceOver reads on the rail cards: each station's name, and the
    /// first trains of each board, printed for the run's log. Looks only.
    func testRailSpoken() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 6)
        for name in app.elements(id: A11yID.Home.stationName).allElementsBoundByIndex.prefix(4) {
            print("=== SPOKEN === station: \(name.label)")
        }
        for row in app.elements(id: A11yID.Home.railRow).allElementsBoundByIndex.prefix(8) {
            print("=== SPOKEN === row: \(row.label)")
        }
        let settings = app.elements(id: A11yID.Home.stationSettings).allElementsBoundByIndex.prefix(3)
        for button in settings { print("=== SPOKEN === settings button: \(button.label)") }
        // The widget's arrows, on the home screen page that has it.
        goToWidgetPage()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let arrows = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label BEGINSWITH 'Next ' OR label BEGINSWITH 'Previous '"))
        for arrow in arrows.allElementsBoundByIndex.prefix(4) { print("=== SPOKEN === widget arrow: \(arrow.label)") }
        let widget = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[c] %@", "Pancras")).firstMatch
        if widget.exists { print("=== SPOKEN === widget: \(widget.label)") }
    }

    /// Apple's Edit Widget sheet for the St Pancras widget: the station and the
    /// "Turn pages by themselves" switch. Looks only: nothing is changed, and it
    /// taps nothing but an "Edit Widget" item (never Remove), then goes Home.
    func testWidgetEditSheet() throws {
        _ = try signedInHome()
        goToWidgetPage()
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let widget = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[c] %@", "Pancras")).firstMatch
        guard widget.waitForExistence(timeout: 5) else {
            keep(springboard.screenshot(), "edit-00-no-widget")
            return
        }
        widget.press(forDuration: 1.2)
        Thread.sleep(forTimeInterval: 1.5)
        keep(springboard.screenshot(), "edit-01-menu")
        let edit = springboard.buttons.matching(NSPredicate(format: "label BEGINSWITH[c] %@", "Edit Widget")).firstMatch
        if edit.waitForExistence(timeout: 3) {
            edit.tap()
            Thread.sleep(forTimeInterval: 2.5)
            keep(springboard.screenshot(), "edit-02-sheet")
        } else {
            print("=== RAILSHOTS === no Edit Widget item")
        }
        // Out, changing nothing: Home closes the sheet or the menu.
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 1.5)
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 1.5)
        keep(springboard.screenshot(), "edit-03-after")
    }

    /// Every rail screen again in the app's Dark theme, then back to System
    /// (the phone's own setting, which is what this iPhone uses).
    func testRailDarkTour() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 2)
        setAppTheme("Dark")
        Thread.sleep(forTimeInterval: 4)
        keep(app.screenshot(), "dark-01-home")

        // The train view.
        if let row = app.elements(id: A11yID.Home.railRow).allElementsBoundByIndex.first(where: { $0.isHittable }) {
            row.tap()
            _ = app.element(id: A11yID.Home.railDetail).waitForExistence(timeout: 5)
            Thread.sleep(forTimeInterval: 1.5)
            keep(app.screenshot(), "dark-02-train")
            let done = app.buttons["Done"].firstMatch
            if done.exists { done.tap() } else { app.swipeDown() }
            Thread.sleep(forTimeInterval: 1.2)
        }

        // The station's settings, top to bottom.
        // Home may be in Carousel and on any card: swipe to St Pancras first.
        if HomeScreen(app: app).hasStationAnywhere(named: "Pancras") {
            _ = HomeScreen(app: app).openStationSettings(named: "Pancras")
            if app.element(id: A11yID.StationSettings.screen).appears(within: 8) {
                Thread.sleep(forTimeInterval: 2.5)
                for i in 0..<3 {
                    keep(app.screenshot(), "dark-1\(i)-station-settings")
                    app.swipeUp()
                    Thread.sleep(forTimeInterval: 1)
                }
                app.element(id: A11yID.StationSettings.back).tapWhenReady()
                Thread.sleep(forTimeInterval: 1.5)
            }
        }

        // The add-a-station flow: modes (with the banner) and nearby trains.
        app.element(id: A11yID.Home.addStation).tapWhenReady()
        if app.element(id: A11yID.Selection.screen).appears(within: 15) {
            Thread.sleep(forTimeInterval: 2)
            keep(app.screenshot(), "dark-20-modes")
            if app.element(id: A11yID.Selection.mode, labelContains: "National Rail").appears(within: Timeout.network) {
                _ = SelectionScreen(app: app).chooseMode("National Rail")
                Thread.sleep(forTimeInterval: 6)
                keep(app.screenshot(), "dark-21-nearby")
            }
            // Out of the flow without adding anything.
            for _ in 0..<3 where !app.element(id: A11yID.Home.addStation).exists {
                let back = app.element(id: A11yID.Selection.back)
                if back.exists { back.tap() } else { app.swipeRight() }
                Thread.sleep(forTimeInterval: 1.2)
            }
        }

        setAppTheme("System")
        keep(app.screenshot(), "dark-99-restored")
    }

    /// Only puts the app's theme back to System, for when a dark tour stopped half way.
    func testRestoreSystemTheme() throws {
        _ = try signedInHome()
        setAppTheme("System")
    }

    /// Opens Settings, picks `option` under Appearance, and comes back home.
    private func setAppTheme(_ option: String) {
        app.element(id: A11yID.Home.settings).tapWhenReady()
        XCTAssertTrue(app.element(id: A11yID.HomeSettings.screen).waitForExistence(timeout: 10), "Settings opened")
        Thread.sleep(forTimeInterval: 2)
        let choice = app.descendants(matching: .any)
            .matching(NSPredicate(format: "label ==[c] %@", option)).firstMatch
        for _ in 0..<6 where !(choice.exists && choice.isHittable) {
            app.swipeUp()
            Thread.sleep(forTimeInterval: 0.8)
        }
        XCTAssertTrue(choice.exists, "Appearance option \(option) found")
        choice.tap()
        Thread.sleep(forTimeInterval: 1.5)
        app.element(id: A11yID.HomeSettings.back).tapWhenReady()
        Thread.sleep(forTimeInterval: 1.5)
    }

    /// The home screen page with Stationly's widget on it: the first page,
    /// then each page to its right until one shows a station the widget
    /// names. Pressing Home once leaves the springboard wherever it was last
    /// (App Library, 2026-12-22); twice brings it to the first page.
    /// Every home screen page, a picture each, and what Springboard says is
    /// on it: for finding a widget that a tour could not.
    /// `scripts/ios-uitest.sh --only RailShotsTests/testHomePages`.
    func testHomePages() throws {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 1.5)
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 2)
        for page in 0..<4 {
            keep(XCUIScreen.main.screenshot(), "home-page-\(page)")
            let widgets = springboard.descendants(matching: .any)
                .matching(NSPredicate(format: "elementType == %d", XCUIElement.ElementType.other.rawValue))
                .allElementsBoundByIndex
                .map { $0.label }
                .filter { !$0.isEmpty && ($0.localizedCaseInsensitiveContains("stationly") || $0.localizedCaseInsensitiveContains("plat") || $0.localizedCaseInsensitiveContains("pancras") || $0.localizedCaseInsensitiveContains("bicester") || $0.localizedCaseInsensitiveContains("drayton")) }
            print("=== RAILSHOTS === page \(page): \(widgets.prefix(8))")
            springboard.swipeLeft()
            Thread.sleep(forTimeInterval: 1.5)
        }
    }

    private func goToWidgetPage(showing station: String = TestConfig.railStation) {
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 1.5)
        XCUIDevice.shared.press(.home)
        Thread.sleep(forTimeInterval: 2)
        let named = springboard.descendants(matching: .any)
            .matching(NSPredicate(format: "label CONTAINS[c] %@", station)).firstMatch
        for i in 0..<5 {
            if named.exists { break }
            keep(XCUIScreen.main.screenshot(), "home-page-\(i)")
            springboard.swipeLeft()
            Thread.sleep(forTimeInterval: 1.5)
        }
        if !named.exists {
            let labels = springboard.descendants(matching: .any)
                .matching(NSPredicate(format: "label CONTAINS[c] 'departures' OR label CONTAINS[c] 'Stationly' OR label CONTAINS[c] 'Next '"))
                .allElementsBoundByIndex.prefix(8).map { $0.label.prefix(120) }
            print("=== WIDGET === labels: \(labels)")
        }
        // Not found means the screenshots would show some other page and prove
        // nothing (2026-12-27: it ran on into the App Library and passed).
        XCTAssertTrue(named.exists, "a home screen page with a widget showing \(station)")
        Thread.sleep(forTimeInterval: 1.5)
    }

    /// Opens "add a station", checks the National Rail tile is offered, and
    /// adds London St Pancras International (all departures) when the account
    /// has room and does not have it yet. Never removes a station. Run alone:
    /// `scripts/ios-uitest.sh --only RailShotsTests/testAddRailStation`.
    func testAddRailStation() throws {
        let home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        if home.hasStationAnywhere(named: "Pancras") {
            keep(app.screenshot(), "already-has-st-pancras")
            return
        }

        app.element(id: A11yID.Home.addStation).tapWhenReady()
        let picker = app.element(id: A11yID.Selection.screen)
        let limit = app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] 'limit'")).firstMatch
        let deadline = Date().addingTimeInterval(15)
        while Date() < deadline, !picker.exists, !limit.exists { Thread.sleep(forTimeInterval: 0.5) }
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "add-opened")
        if limit.exists, !picker.exists {
            print("=== RAILSHOTS === station limit reached; nothing added")
            return
        }

        let selection = SelectionScreen(app: app)
        let railTile = app.element(id: A11yID.Selection.mode, labelContains: "National Rail")
        guard railTile.appears(within: Timeout.network) else {
            keep(app.screenshot(), "modes-no-rail")
            XCTFail("No National Rail tile. Modes: \(selection.modeLabels)")
            return
        }
        print("=== RAILSHOTS === modes: \(selection.modeLabels)")
        keep(app.screenshot(), "modes")

        selection.chooseMode("National Rail").search("St Pancras")
        let station = app.element(id: A11yID.Selection.stationRow, labelContains: "Pancras")
        station.waitToExist(Timeout.network, "St Pancras in the rail results")
        Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "rail-search")
        station.tapWhenReady()

        let all = app.element(id: A11yID.Selection.railAll)
        all.waitToExist(Timeout.network, "the All departures option")
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "rail-destination")
        all.tapWhenReady()

        let back = selection.save()
        XCTAssertTrue(back.waitForStation(named: "Pancras"), "St Pancras never appeared on home")
        Thread.sleep(forTimeInterval: 8)
        keep(app.screenshot(), "home-with-st-pancras")
    }

    /// A station with no trains now (Pilning: Saturdays only), for a person
    /// to look at: the "Where are you going?" step, the empty board on home,
    /// the card shut. Deletes the station again, so the account is left as it
    /// was. `scripts/ios-uitest.sh --only RailShotsTests/testQuietRailStation`.
    func testQuietRailStation() throws {
        let name = "Pilning"
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        if !home.hasStationAnywhere(named: name) {
            app.element(id: A11yID.Home.addStation).tapWhenReady()
            let picker = app.element(id: A11yID.Selection.screen)
            let limit = app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] 'limit'")).firstMatch
            let deadline = Date().addingTimeInterval(15)
            while Date() < deadline, !picker.exists, !limit.exists { Thread.sleep(forTimeInterval: 0.5) }
            if limit.exists, !picker.exists {
                keep(app.screenshot(), "quiet-limit")
                throw XCTSkip("Station limit reached; nothing added")
            }
            let selection = SelectionScreen(app: app)
            selection.chooseMode("National Rail").search(name)
            let station = app.element(id: A11yID.Selection.stationRow, labelContains: name)
            station.waitToExist(Timeout.network, "\(name) in the rail results")
            Thread.sleep(forTimeInterval: 1)
            station.tapWhenReady()
            Thread.sleep(forTimeInterval: 5)
            keep(app.screenshot(), "quiet-destination")
            let all = app.element(id: A11yID.Selection.railAll)
            all.waitToExist(Timeout.network, "the All departures option")
            all.tapWhenReady()
            home = selection.save()
            XCTAssertTrue(home.waitForStation(named: name), "\(name) never appeared on home")
        }
        showCard(name)
        Thread.sleep(forTimeInterval: 8)
        keep(app.screenshot(), "quiet-home")
        if let shown = visibleStationName() { print("=== RAILSHOTS === card up: \(shown)") }
        StationSetupFlow.remove(named: name, from: HomeScreen(app: app))
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "quiet-after-delete")
    }

    /// A board with direction headings ("To Moorgate"), for a person to look
    /// at: adds Drayton Park, which has trains both ways until after midnight,
    /// takes pictures, and deletes it again.
    /// `scripts/ios-uitest.sh --only RailShotsTests/testRailHeadings`.
    func testRailHeadings() throws {
        let name = "Drayton Park"
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        if !home.hasStationAnywhere(named: name) {
            app.element(id: A11yID.Home.addStation).tapWhenReady()
            let picker = app.element(id: A11yID.Selection.screen)
            let limit = app.staticTexts.matching(NSPredicate(format: "label CONTAINS[c] 'limit'")).firstMatch
            let deadline = Date().addingTimeInterval(15)
            while Date() < deadline, !picker.exists, !limit.exists { Thread.sleep(forTimeInterval: 0.5) }
            if limit.exists, !picker.exists {
                keep(app.screenshot(), "headings-limit")
                throw XCTSkip("Station limit reached; nothing added")
            }
            let selection = SelectionScreen(app: app)
            selection.chooseMode("National Rail").search(name)
            let station = app.element(id: A11yID.Selection.stationRow, labelContains: name)
            station.waitToExist(Timeout.network, "\(name) in the rail results")
            Thread.sleep(forTimeInterval: 1)
            station.tapWhenReady()
            Thread.sleep(forTimeInterval: 5)
            let all = app.element(id: A11yID.Selection.railAll)
            all.waitToExist(Timeout.network, "the All departures option")
            all.tapWhenReady()
            home = selection.save()
            XCTAssertTrue(home.waitForStation(named: name), "\(name) never appeared on home")
        }
        showCard(name)
        Thread.sleep(forTimeInterval: 10)
        keep(app.screenshot(), "headings-home")
        let headings = app.descendants(matching: .any).matching(identifier: A11yID.Home.railSection)
        print("=== RAILSHOTS === headings: \(headings.allElementsBoundByIndex.map { $0.label })")
        StationSetupFlow.remove(named: name, from: HomeScreen(app: app))
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "headings-after-delete")
    }

    /// The rail surfaces in one pass, for a person to look at: the board and
    /// each company tab, a train view, the station's settings, the
    /// screensaver. Needs a rail station on home (`testAddRailStation`).
    /// `scripts/ios-uitest.sh --only RailShotsTests/testRailTour`.
    func testRailTour() throws {
        let home = try signedInHome()
        Thread.sleep(forTimeInterval: 6)
        keep(app.screenshot(), "tour-01-home")

        // ── Each company's plate ── on St Pancras, which may not be the card
        // in view. Whichever companies run now: by evening it has no Eurostar,
        // and a hard-coded list kept swiping for one (2026-12-22). Then All.
        showCard("Pancras")
        var n = 2
        var tapped = Set<String>()
        for _ in 0..<5 {
            for plate in hittablePlates() {
                let name = plateName(plate.label)
                guard !tapped.contains(name), !name.hasPrefix("All") else { continue }
                tapped.insert(name)
                plate.tap()
                Thread.sleep(forTimeInterval: 1.5)
                print("=== RAILSHOTS === tab \(plate.label) selected=\(plate.isSelected)")
                keep(app.screenshot(), String(format: "tour-%02d-tab-%@", n, slug(name)))
                n += 1
            }
            if swipePlates(towardsEnd: true, on: "Pancras") != true { break }
        }
        // All is the first plate: back along the row until it can be tapped.
        // A swipe that seems to change nothing is tried again (the row glides
        // back to the lit plate); only leaving the card stops it.
        for _ in 0..<6 {
            if let all = hittablePlates().first(where: { plateName($0.label).hasPrefix("All") }) {
                all.tap()
                Thread.sleep(forTimeInterval: 1.5)
                print("=== RAILSHOTS === tab \(all.label) selected=\(all.isSelected)")
                keep(app.screenshot(), String(format: "tour-%02d-tab-all", n))
                break
            }
            if swipePlates(towardsEnd: false, on: "Pancras") == nil { break }
        }

        // ── A train view ──
        if let row = app.elements(id: A11yID.Home.railRow).allElementsBoundByIndex.first(where: { $0.isHittable }) {
            row.tap()
            _ = app.element(id: A11yID.Home.railDetail).waitForExistence(timeout: 5)
            Thread.sleep(forTimeInterval: 1.5)
            keep(app.screenshot(), "tour-10-train")
            let more = app.staticTexts.matching(NSPredicate(format: "label ENDSWITH 'more stops'")).firstMatch
            if more.exists && more.isHittable {
                more.tap()
                Thread.sleep(forTimeInterval: 1.2)
                keep(app.screenshot(), "tour-11-train-stops")
            }
            let done = app.buttons["Done"].firstMatch
            if done.exists { done.tap() } else { app.swipeDown() }
            Thread.sleep(forTimeInterval: 1.2)
        }

        // ── The station's settings ──
        // Home may be in Carousel and on any card: swipe to St Pancras first.
        if HomeScreen(app: app).hasStationAnywhere(named: "Pancras") {
            _ = HomeScreen(app: app).openStationSettings(named: "Pancras")
            if app.element(id: A11yID.StationSettings.screen).appears(within: 8) {
                Thread.sleep(forTimeInterval: 2)
                keep(app.screenshot(), "tour-20-settings")
                for i in 1...3 {
                    app.swipeUp()
                    Thread.sleep(forTimeInterval: 1)
                    keep(app.screenshot(), "tour-2\(i)-settings")
                }
                StationSettingsScreen(app: app).back()
                Thread.sleep(forTimeInterval: 1.5)
            }
        }

        // ── The screensaver ──
        _ = home.waitUntilShown()
        app.element(id: A11yID.Home.settings).tapWhenReady()
        if app.element(id: A11yID.HomeSettings.screen).appears(within: 8) {
            let row = app.staticTexts["Screensaver"].firstMatch
            if row.appears(within: 5) {
                row.tap()
                Thread.sleep(forTimeInterval: 2)
                keep(app.screenshot(), "tour-30-dream-settings")
                let start = app.staticTexts["Start screensaver"].firstMatch
                if start.appears(within: 5) {
                    start.tap()
                    Thread.sleep(forTimeInterval: 8)
                    keep(app.screenshot(), "tour-31-dream")
                    Thread.sleep(forTimeInterval: 20)
                    keep(app.screenshot(), "tour-32-dream-later")
                    app.tap()
                    let done = app.staticTexts["Done"].firstMatch
                    if done.appears(within: 3) { done.tap() }
                    Thread.sleep(forTimeInterval: 1.5)
                }
            }
        }
    }

    /// The add-a-station steps for National Rail, for a person to look at:
    /// the mode step with its banner, nearby stations, a search, and the
    /// destination step. Saves nothing: it backs out to home at the end.
    /// `scripts/ios-uitest.sh --only RailShotsTests/testRailPickerTour`.
    func testRailPickerTour() throws {
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        // A full account opens the limit notice, not the picker: make room with
        // the spare rail board and put it back at the end (2026-12-27).
        let spare = TestConfig.value("UITEST_RAIL_SPARE") ?? "Lidlington"
        var removed = false
        if home.allStationNames.count >= TestConfig.stationLimit, home.hasStationAnywhere(named: spare) {
            home = StationSetupFlow.remove(named: spare, from: home)
            removed = true
            Thread.sleep(forTimeInterval: 2)
        }
        defer { if removed { addRailStation(spare) } }
        app.element(id: A11yID.Home.addStation).tapWhenReady()
        let picker = app.element(id: A11yID.Selection.screen)
        guard picker.appears(within: 15) else {
            keep(app.screenshot(), "picker-not-opened")
            XCTFail("the station picker opened")
            return
        }
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "picker-01-modes")

        let railTile = app.element(id: A11yID.Selection.mode, labelContains: "National Rail")
        guard railTile.appears(within: Timeout.network) else {
            keep(app.screenshot(), "picker-no-rail-tile")
            return
        }
        let selection = SelectionScreen(app: app)
        _ = selection.chooseMode("National Rail")
        // Nearby needs a location fix; give it a moment.
        Thread.sleep(forTimeInterval: 6)
        keep(app.screenshot(), "picker-02-nearby")

        _ = selection.search("Leeds")
        Thread.sleep(forTimeInterval: 3)
        keep(app.screenshot(), "picker-03-search")
        for row in app.elements(id: A11yID.Selection.stationRow).allElementsBoundByIndex.prefix(6) {
            print("=== RAILSHOTS === row label: \(row.label) | type \(row.elementType.rawValue)")
        }
        let station = app.element(id: A11yID.Selection.stationRow, labelContains: "Leeds")
        if station.appears(within: Timeout.network) {
            station.tapWhenReady()
            _ = app.element(id: A11yID.Selection.railAll).appears(within: Timeout.network)
            Thread.sleep(forTimeInterval: 3)
            keep(app.screenshot(), "picker-04-destination")
        }
        _ = Navigator.backToFirstScreen(app)
        Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "picker-05-back-home")
    }

    /// Home back to List: the owner's layout on this phone, which
    /// `testRailCollapsedTour` once restored to Carousel (2026-12-23).
    func testRestoreListLayout() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 2)
        setLayout("List")
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "layout-list-restored")
    }

    /// Closed rail cards, for a person to look at. Only a list closes cards, so
    /// this switches to List, closes each rail card, takes pictures, then opens
    /// them and puts back the layout it found (it once assumed Carousel and left
    /// the owner's List on Carousel, 2026-12-23).
    /// `scripts/ios-uitest.sh --only RailShotsTests/testRailCollapsedTour`.
    func testRailCollapsedTour() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        let before = currentLayout()
        XCTAssertNotNil(before, "the Settings tiles say which layout is chosen")
        print("RAILSHOTS layout before: \(before ?? "unknown")")
        setLayout("List")
        Thread.sleep(forTimeInterval: 4)
        keep(app.screenshot(), "collapsed-00-list-open")

        let names = ["Bicester", "Pancras"]
        for name in names { toggleCard(name) }
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "collapsed-01-closed")
        app.swipeUp()
        Thread.sleep(forTimeInterval: 1.5)
        keep(app.screenshot(), "collapsed-02-closed-lower")
        app.swipeDown()
        Thread.sleep(forTimeInterval: 1)

        // Put everything back as it was.
        for name in names { toggleCard(name) }
        Thread.sleep(forTimeInterval: 1)
        if let before, before != "List" { setLayout(before) }
        Thread.sleep(forTimeInterval: 3)
        keep(app.screenshot(), "collapsed-03-restored")
    }

    /// "Time to get here" at St Pancras: set to 10 min, then the settings,
    /// the card on home and the widget, then back to Off and the same again.
    /// Trains leaving in under 10 min should be gone from all three, and
    /// back once it is Off. Run alone:
    /// `scripts/ios-uitest.sh --no-build --only RailShotsTests/testRailWalkTime`.
    func testRailWalkTime() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 6)
        keep(app.screenshot(), "walk-00-home-before")
        XCTAssertTrue(setWalkTime(stop: 2, expect: "10 min to get here", shot: "walk-01-settings-10"), "set to 10 min")
        showCard("Pancras")
        keep(app.screenshot(), "walk-02-home-10")
        goToWidgetPage()
        Thread.sleep(forTimeInterval: 3)
        keep(XCUIScreen.main.screenshot(), "walk-03-widget-10")
        app.activate()
        Thread.sleep(forTimeInterval: 3)
        XCTAssertTrue(setWalkTime(stop: 0, expect: "Time to get here", shot: "walk-04-settings-off"), "back to Off")
        showCard("Pancras")
        keep(app.screenshot(), "walk-05-home-off")
        goToWidgetPage()
        Thread.sleep(forTimeInterval: 3)
        keep(XCUIScreen.main.screenshot(), "walk-06-widget-off")
        app.activate()
    }

    /// Why a tap on "Off" at the walk slider's left end did not register
    /// (2026-12-22): a tap on the stop, a tap 20 pt further in, then a drag
    /// from the thumb, printing the value after each. Leaves it Off.
    func testWalkSliderOffTaps() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        _ = HomeScreen(app: app).openStationSettings(named: "Pancras")
        XCTAssertTrue(app.element(id: A11yID.StationSettings.screen).appears(within: 8))
        Thread.sleep(forTimeInterval: 2.5)
        let slider = app.otherElements.matching(NSPredicate(format: "label == 'Time to get here'")).firstMatch
        for _ in 0..<8 where !(slider.exists && slider.isHittable && slider.frame.minY > 300) {
            app.swipeUp()
            Thread.sleep(forTimeInterval: 0.8)
        }
        XCTAssertTrue(slider.exists && slider.isHittable, "slider found")
        let f = slider.frame
        print("=== RAILSHOTS === slider frame \(f) value \(slider.value as? String ?? "-")")
        func at(_ dx: CGFloat) -> XCUICoordinate {
            slider.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: dx, dy: 0))
        }
        func value() -> String { slider.value as? String ?? "-" }
        at(13).tap()
        Thread.sleep(forTimeInterval: 1.5)
        print("=== RAILSHOTS === after tap on the Off stop (x \(f.minX + 13)): \(value())")
        if value() != "Off" {
            at(33).tap()
            Thread.sleep(forTimeInterval: 1.5)
            print("=== RAILSHOTS === after tap 20 pt further in (x \(f.minX + 33)): \(value())")
        }
        if value() != "Off" {
            let stop = CGFloat(Int(value().split(separator: " ").first ?? "0") ?? 0) / 5
            at(13 + stop / 6 * (f.width - 26)).press(forDuration: 0.1, thenDragTo: at(4))
            Thread.sleep(forTimeInterval: 1.5)
            print("=== RAILSHOTS === after a drag from the thumb: \(value())")
        }
        keep(app.screenshot(), "walk-off-taps")
        XCTAssertEqual(value(), "Off")
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
        Thread.sleep(forTimeInterval: 1.5)
    }

    /// Bicester Village's settings top to bottom: its board splits by
    /// direction, so it shows "Up to N trains each way" beside "Time to get
    /// here" (two sliders, one with numbers, one with "Off"). Changes nothing.
    func testBicesterSettings() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 4)
        _ = HomeScreen(app: app).openStationSettings(named: "Bicester")
        XCTAssertTrue(app.element(id: A11yID.StationSettings.screen).appears(within: 8))
        Thread.sleep(forTimeInterval: 3)
        for i in 0..<4 {
            keep(app.screenshot(), "bicester-settings-\(i)")
            app.swipeUp()
            Thread.sleep(forTimeInterval: 1.5)
        }
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
        Thread.sleep(forTimeInterval: 1.5)
    }

    /// St Pancras's settings after the 2026-12-24 polish: the held board at
    /// rest, shrunk once the settings scroll, whole again back at the top; the
    /// company plates under Choose, one lit and put back (the owner's choice
    /// ends as it started); "Done" pinned and in reach throughout, which goes
    /// home.
    /// "Where are you going?" reads what trains from here do in general, not
    /// the board of the moment: from St Pancras, Bicester North (no train goes
    /// there) is greyed out and says why; Luton can be picked. Nothing is saved.
    func testReachGreysOutUnreachable() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 4)
        _ = HomeScreen(app: app).openStationSettings(named: "Pancras")
        XCTAssertTrue(app.element(id: A11yID.StationSettings.screen).appears(within: 8))
        Thread.sleep(forTimeInterval: 2)
        let going = app.element(id: A11yID.StationSettings.goingTo)
        if !going.appears(within: 4) { going.scrollIntoView(in: app, maxSwipes: 3) }
        Thread.sleep(forTimeInterval: 1)
        going.tap()
        XCTAssertTrue(app.element(id: A11yID.Selection.railDestination).appears(within: 10), "the destination step")
        Thread.sleep(forTimeInterval: 5)
        keep(app.screenshot(), "reach-01-step")

        let search = app.element(id: A11yID.Selection.railStopSearch)
        XCTAssertTrue(search.appears(within: 5), "the search")
        let lowAt = search.frame.minY
        search.tap()
        Thread.sleep(forTimeInterval: 1.2)
        keep(app.screenshot(), "reach-01b-focused")
        // In use, the search rises to the top: the keyboard must not hide its results.
        XCTAssertLessThan(search.frame.minY, lowAt, "the search moved up")
        XCTAssertLessThan(search.frame.minY, app.frame.height * 0.3, "the search near the top: \(search.frame.minY)")
        XCTAssertFalse(app.element(id: A11yID.Selection.save).isHittable, "Set Up My Board steps aside while typing")
        search.typeText("Bicester North")
        Thread.sleep(forTimeInterval: 3.5)
        let rows = app.descendants(matching: .any)
        let bicester = rows.matching(NSPredicate(format: "identifier == %@ AND label CONTAINS[c] %@", A11yID.Selection.railStop, "Bicester North")).firstMatch
        XCTAssertTrue(bicester.waitForExistence(timeout: 8), "Bicester North found")
        XCTAssertTrue(bicester.isHittable, "the result shows above the keyboard")
        keep(app.screenshot(), "reach-02-bicester")
        XCTAssertTrue(bicester.label.contains("No direct trains"), "it says why: \(bicester.label)")
        bicester.tap()
        Thread.sleep(forTimeInterval: 1.2)
        XCTAssertFalse(bicester.isSelected, "a tap does not pick it")

        search.tap()
        search.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 16))
        search.typeText("Luton")
        Thread.sleep(forTimeInterval: 3.5)
        let luton = rows.matching(NSPredicate(format: "identifier == %@ AND label BEGINSWITH[c] %@", A11yID.Selection.railStop, "Luton")).firstMatch
        XCTAssertTrue(luton.waitForExistence(timeout: 8), "Luton found")
        XCTAssertTrue(luton.isHittable, "Luton shows above the keyboard")
        XCTAssertFalse(luton.label.contains("No direct"), "St Pancras trains go there")
        keep(app.screenshot(), "reach-03-luton")
        // Clearing ends the search: the heading and "All departures" come back.
        let clear = app.buttons.matching(NSPredicate(format: "label == %@", "Clear")).firstMatch
        if clear.exists { clear.tap() } else {
            search.tap(); search.typeText(String(repeating: XCUIKeyboardKey.delete.rawValue, count: 8))
            app.element(id: A11yID.Selection.railDestination).swipeDown()
        }
        Thread.sleep(forTimeInterval: 1.2)
        keep(app.screenshot(), "reach-04-cleared")

        // Out without saving.
        for _ in 0..<4 {
            if app.element(id: A11yID.StationSettings.screen).exists || HomeScreen(app: app).root.exists { break }
            let back = app.element(id: A11yID.Selection.back)
            if back.exists { back.tap() } else { app.swipeRight() }
            Thread.sleep(forTimeInterval: 1.5)
        }
        let done = app.element(id: A11yID.StationSettings.done)
        if done.exists { done.tap() }
        XCTAssertTrue(HomeScreen(app: app).root.appears(within: 10), "home again, nothing saved")
    }

    /// Puts St Pancras's operators back to All trains, for a tour that stopped
    /// part way through with a plate picked.
    func testPutBackAllTrains() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 4)
        _ = HomeScreen(app: app).openStationSettings(named: "Pancras")
        XCTAssertTrue(app.element(id: A11yID.StationSettings.screen).appears(within: 8))
        Thread.sleep(forTimeInterval: 3)
        let all = app.element(id: "\(A11yID.StationSettings.companiesMode).all")
        if !all.appears(within: 3) { all.scrollIntoView(in: app, maxSwipes: 4) }
        Thread.sleep(forTimeInterval: 1.2)
        if !all.isSelected { all.tap(); Thread.sleep(forTimeInterval: 1.5) }
        XCTAssertTrue(all.isSelected, "All trains again")
        keep(app.screenshot(), "putback-all")
        app.element(id: A11yID.StationSettings.done).tap()
        XCTAssertTrue(HomeScreen(app: app).root.appears(within: 8), "Done went home")
    }

    func testStationSettingsPolish() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 4)
        // Home may be in Carousel and on any card: swipe to the busy rail board first.
        _ = HomeScreen(app: app).openStationSettings(named: TestConfig.railStation)
        XCTAssertTrue(app.element(id: A11yID.StationSettings.screen).appears(within: 8))
        Thread.sleep(forTimeInterval: 3)
        keep(app.screenshot(), "polish-01-rest")
        // Done is under the page, in reach before any scrolling.
        let done = app.element(id: A11yID.StationSettings.done)
        XCTAssertTrue(done.appears(within: 3), "Done under the page")
        XCTAssertTrue(done.isHittable, "Done in reach at the top")
        let board = app.element(id: A11yID.StationSettings.preview)
        XCTAssertTrue(board.appears(within: 3), "the held board")
        let whole = board.frame.height

        // A short drag: the board takes it first and shrinks, whole.
        let middle = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.74))
        middle.press(forDuration: 0.05, thenDragTo: app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.5)))
        Thread.sleep(forTimeInterval: 1.2)
        keep(app.screenshot(), "polish-02-shrunk")
        XCTAssertLessThan(board.frame.height, whole * 0.8, "the board shrank")

        // Companies: Choose brings the plates; one lit and put back; then as it was found.
        let all = app.element(id: "\(A11yID.StationSettings.companiesMode).all")
        let choose = app.element(id: "\(A11yID.StationSettings.companiesMode).choose")
        if all.appears(within: 3) {
            let wasAll = all.isSelected
            if wasAll { choose.tap(); Thread.sleep(forTimeInterval: 1.2) }
            keep(app.screenshot(), "polish-03-choose")
            let plate = app.element(id: "\(A11yID.StationSettings.companyPlate).TL")
            if plate.appears(within: 3) {
                let before = plate.isSelected
                plate.tap()
                Thread.sleep(forTimeInterval: 1.5)
                keep(app.screenshot(), "polish-04-plate")
                XCTAssertNotEqual(plate.isSelected, before, "the plate changed")
                plate.tap()
                Thread.sleep(forTimeInterval: 1.5)
                XCTAssertEqual(plate.isSelected, before, "and is back as it was")
            }
            // "Show each company in turn" is there only with two companies on
            // the board: light a second plate where one is picked, then put
            // it back. The row says which way it is set in its own words.
            var second: XCUIElement? = nil
            if !all.isSelected {
                for code in ["TL", "EM", "SE", "ES", "GN", "SN"] {
                    let other = app.element(id: "\(A11yID.StationSettings.companyPlate).\(code)")
                    if other.exists && !other.isSelected {
                        other.tap(); second = other
                        Thread.sleep(forTimeInterval: 1.5)
                        break
                    }
                }
            }
            let turn = app.element(id: A11yID.StationSettings.companyPages)
            if turn.scrollIntoView(in: app, maxSwipes: 4) {
                // Let the page stop gliding: a tap on a moving page only stops it,
                // and the deceleration after the swipes lasts past 1.5 s (2026-12-27).
                Thread.sleep(forTimeInterval: 3.5)
                let wasOn = turn.label.contains("10 seconds")
                keep(app.screenshot(), "polish-05a-turn")
                turn.tap()
                Thread.sleep(forTimeInterval: 1.2)
                keep(app.screenshot(), "polish-05b-turned")
                let movedByRow = turn.label.contains("10 seconds") != wasOn
                XCTAssertTrue(movedByRow, "the switch moved")
                if movedByRow {
                    turn.tap()
                    Thread.sleep(forTimeInterval: 1.2)
                }
                XCTAssertEqual(turn.label.contains("10 seconds"), wasOn, "and is back as it was")
                for _ in 0..<4 { app.swipeDown(); Thread.sleep(forTimeInterval: 0.5) }
                Thread.sleep(forTimeInterval: 1)
            }
            if let second {
                second.scrollIntoView(in: app, maxSwipes: 4, up: false)
                // The board grows back as the page reaches the top: let it
                // settle, or the tap lands where the plate was.
                Thread.sleep(forTimeInterval: 1.5)
                second.tap()
                Thread.sleep(forTimeInterval: 1.5)
                if second.isSelected { second.tap(); Thread.sleep(forTimeInterval: 1.5) }
                XCTAssertFalse(second.isSelected, "the second company put back")
            }
            if wasAll { all.tap(); Thread.sleep(forTimeInterval: 1.2) }
            XCTAssertEqual(all.isSelected, wasAll, "companies as they were found")
            keep(app.screenshot(), "polish-05-all")
        }

        // Down the page, Done in reach the whole way.
        app.swipeUp(); Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "polish-06-board-group")
        for _ in 0..<4 { app.swipeUp(); Thread.sleep(forTimeInterval: 0.6) }
        Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "polish-07-end")
        XCTAssertTrue(done.isHittable, "Done in reach at the end")

        // Back up to the top: the whole board again, with nothing to press.
        for _ in 0..<6 { app.swipeDown(); Thread.sleep(forTimeInterval: 0.6) }
        Thread.sleep(forTimeInterval: 1.5)
        keep(app.screenshot(), "polish-08-top")
        XCTAssertGreaterThan(board.frame.height, whole * 0.9, "the whole board back at the top")

        done.tap()
        Thread.sleep(forTimeInterval: 0.2)
        keep(app.screenshot(), "polish-09-saved")
        XCTAssertTrue(HomeScreen(app: app).root.appears(within: 8), "Done went home")
        keep(app.screenshot(), "polish-10-home")
    }

    /// A TfL station's settings with Done held under the page (2026-12-24):
    /// one already on this phone (UITEST_TFL_STATION, Bank by default), read
    /// at the top and the end, then left by Done. Changes nothing.
    func testTflSettingsPinnedDone() throws {
        let home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        let name = ProcessInfo.processInfo.environment["UITEST_TFL_STATION"] ?? "Bank"
        try XCTSkipUnless(home.hasStationAnywhere(named: name), "\(name) is not on this phone")
        _ = home.openStationSettings(named: name)
        Thread.sleep(forTimeInterval: 2.5)
        keep(app.screenshot(), "tfl-01-top")
        let done = app.element(id: A11yID.StationSettings.done)
        XCTAssertTrue(done.appears(within: 3) && done.isHittable, "Done in reach at the top")
        app.swipeUp(); Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "tfl-02-middle")
        for _ in 0..<6 { app.swipeUp(); Thread.sleep(forTimeInterval: 0.6) }
        Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "tfl-03-end")
        XCTAssertTrue(done.isHittable, "Done in reach at the end")
        done.tap()
        XCTAssertTrue(HomeScreen(app: app).root.appears(within: 8), "Done went home")
        Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "tfl-04-home")
    }

    /// With the owner's leave (2026-12-24: "you can delete any station"),
    /// frees a slot on the full account to see the add-station steps, then
    /// puts the station back as it was. Bank DLR Station (DLR, Eastbound only)
    /// is taken off and photographed before and after; between, the mode step
    /// at rest and scrolled (its heading's hairline), and a whole add and
    /// delete of the suite's test station (Oxford Circus). Bank comes back
    /// even if a step fails.
    func testRoomForTheAddSteps() throws {
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        let bank = "Bank DLR"
        try XCTSkipUnless(home.hasStationAnywhere(named: bank), "Bank DLR Station is not on this phone")
        _ = home.openStationSettings(named: bank)
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "room-00-bank-before")
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
        home = HomeScreen(app: app).waitUntilShown()

        home = StationSetupFlow.remove(named: bank, from: home)
        addTeardownBlock { [self] in
            // Only if Bank is not on home again: a run that stopped part way.
            let app = self.launchApp()
            let left = HomeScreen(app: app)
            if left.root.appears(within: Timeout.launch), !left.hasStationAnywhere(named: bank) {
                _ = Self.putBankBack(from: left, app: app)
            }
        }

        // The mode step, at rest and with the tiles scrolled under its heading.
        app.element(id: A11yID.Home.addStation).tapWhenReady()
        XCTAssertTrue(app.element(id: A11yID.Selection.screen).appears(within: 8), "the add-station steps")
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "room-01-mode")
        app.swipeUp(); Thread.sleep(forTimeInterval: 1.2)
        keep(app.screenshot(), "room-02-mode-down")
        home = SelectionScreen(app: app).backToHome()

        // A whole add and delete of the test station, now there is room.
        let spec = TestConfig.station
        if !home.hasStationAnywhere(named: spec.nameContains) {
            home = StationSetupFlow.add(spec, from: home)
            Thread.sleep(forTimeInterval: 2)
            keep(app.screenshot(), "room-03-added")
            home = StationSetupFlow.remove(named: spec.nameContains, from: home)
            keep(app.screenshot(), "room-04-deleted")
        }

        home = Self.putBankBack(from: home, app: app)
        XCTAssertTrue(home.waitForStation(named: bank), "Bank is back on home")
        _ = home.openStationSettings(named: bank)
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "room-05-bank-after")
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
    }

    /// Puts Bank DLR Station back (DLR, Eastbound only) if it is not on this
    /// phone, and photographs its settings to compare with before.
    /// Frees a slot by deleting the spare rail board (`UITEST_RAIL_SPARE`,
    /// default Lidlington), so the add-a-station suites can run (2026-12-27).
    func testRemoveRailSpare() throws {
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        let spare = TestConfig.value("UITEST_RAIL_SPARE") ?? "Lidlington"
        try XCTSkipUnless(home.hasStationAnywhere(named: spare), "\(spare) is not on this phone")
        home = StationSetupFlow.remove(named: spare, from: home)
        XCTAssertFalse(home.hasStationAnywhere(named: spare), "\(spare) is gone")
        print("=== BOARDS: \(home.allStationNames)")
    }

    /// Adds the rail board named by `UITEST_RAIL_SPARE` (default Lidlington),
    /// all trains, putting back what testRemoveRailSpare took (2026-12-27).
    func testAddRailSpare() throws {
        let home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        let spare = TestConfig.value("UITEST_RAIL_SPARE") ?? "Lidlington"
        try XCTSkipIf(home.hasStationAnywhere(named: spare), "\(spare) is already on this phone")
        addRailStation(spare)
        XCTAssertTrue(HomeScreen(app: app).waitForStation(named: spare), "\(spare) is on home")
        print("=== BOARDS: \(HomeScreen(app: app).allStationNames)")
    }

    func testPutBankBack() throws {
        var home = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        let bank = "Bank DLR"
        try XCTSkipIf(home.hasStationAnywhere(named: bank), "Bank DLR Station is already on this phone")
        home = Self.putBankBack(from: home, app: app)
        XCTAssertTrue(home.waitForStation(named: bank), "Bank is back on home")
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "bank-back-home")
        _ = home.openStationSettings(named: bank)
        Thread.sleep(forTimeInterval: 2)
        keep(app.screenshot(), "bank-back-0")
        app.swipeUp(); Thread.sleep(forTimeInterval: 1)
        keep(app.screenshot(), "bank-back-1")
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
    }

    /// Bank DLR Station as the owner had it: DLR, Eastbound (to Lewisham and
    /// Woolwich Arsenal) only.
    @discardableResult
    private static func putBankBack(from home: HomeScreen, app: XCUIApplication) -> HomeScreen {
        XCTContext.runActivity(named: "Put Bank DLR Station back, Eastbound only") { _ in
            let selection = home.tapAddStation()
                .chooseMode("DLR")
                .search("Bank")
                .chooseStation(containing: "Bank")
                .chooseLine(nil)
            // Bank's DLR has one direction, and the app ticks a lone direction
            // itself: a tap then would take it off again. Only when Save is not
            // already offered is the Eastbound card tapped.
            Thread.sleep(forTimeInterval: 1.5)
            if !selection.canSave {
                let cards = app.elements(id: A11yID.Selection.direction).allElementsBoundByIndex
                let east = cards.first { $0.label.localizedCaseInsensitiveContains("Eastbound") }
                    ?? cards.first { $0.label.localizedCaseInsensitiveContains("Lewisham") }
                if let east { east.tapWhenReady() } else { selection.chooseDirection(index: 0) }
                Thread.sleep(forTimeInterval: 1)
            }
            return selection.save()
        }
    }

    /// Every page a person reaches from home, photographed top to bottom, for
    /// the 2026-12-24 viewability pass. Opens and looks; changes nothing.
    func testAppPagesTour() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 4)
        keep(app.screenshot(), "pages-01-home")
        app.swipeUp(); Thread.sleep(forTimeInterval: 1.2)
        keep(app.screenshot(), "pages-02-home-down")
        app.swipeDown(); app.swipeDown(); Thread.sleep(forTimeInterval: 1)

        // A train's details.
        let row = app.descendants(matching: .any).matching(identifier: A11yID.Home.railRow).firstMatch
        if row.appears(within: 4), row.isHittable {
            row.tap()
            Thread.sleep(forTimeInterval: 1.8)
            keep(app.screenshot(), "pages-03-train")
            app.swipeUp(); Thread.sleep(forTimeInterval: 1)
            keep(app.screenshot(), "pages-03-train-down")
            app.swipeDown(velocity: .fast); app.swipeDown(velocity: .fast)
            Thread.sleep(forTimeInterval: 1.5)
        }

        // Home settings.
        app.element(id: A11yID.Home.settings).tapWhenReady()
        if app.element(id: A11yID.HomeSettings.screen).appears(within: 8) {
            Thread.sleep(forTimeInterval: 1.5)
            for i in 0..<4 { keep(app.screenshot(), "pages-04-home-settings-\(i)"); app.swipeUp(); Thread.sleep(forTimeInterval: 1) }
            app.element(id: A11yID.HomeSettings.back).tapWhenReady()
            Thread.sleep(forTimeInterval: 1.5)
        }

        // Profile, and the support sheet from it.
        app.element(id: A11yID.Home.profile).tapWhenReady()
        if app.element(id: A11yID.Profile.screen).appears(within: 8) {
            Thread.sleep(forTimeInterval: 1.5)
            for i in 0..<3 { keep(app.screenshot(), "pages-05-profile-\(i)"); app.swipeUp(); Thread.sleep(forTimeInterval: 1) }
            app.element(id: A11yID.Profile.back).tapWhenReady()
            Thread.sleep(forTimeInterval: 1.5)
        }

        // A TfL station's settings, where there is one.
        let buttons = app.descendants(matching: .any).matching(identifier: A11yID.Home.stationSettings).allElementsBoundByIndex
        if let tfl = buttons.first(where: { !$0.label.contains("Pancras") && !$0.label.contains("Bicester") && $0.isHittable }) {
            tfl.tap()
            if app.element(id: A11yID.StationSettings.screen).appears(within: 8) {
                Thread.sleep(forTimeInterval: 2)
                for i in 0..<5 { keep(app.screenshot(), "pages-06-tfl-settings-\(i)"); app.swipeUp(); Thread.sleep(forTimeInterval: 0.8) }
                app.element(id: A11yID.StationSettings.back).tapWhenReady()
                Thread.sleep(forTimeInterval: 1.5)
            }
        }

        // Adding a station: the first step, then back without saving.
        app.element(id: A11yID.Home.addStation).tapWhenReady()
        if app.element(id: A11yID.Selection.screen).appears(within: 8) {
            Thread.sleep(forTimeInterval: 2)
            keep(app.screenshot(), "pages-07-add")
            app.swipeUp(); Thread.sleep(forTimeInterval: 1)
            keep(app.screenshot(), "pages-07-add-down")
            app.element(id: A11yID.Selection.back).tapWhenReady()
            Thread.sleep(forTimeInterval: 1.5)
        } else {
            keep(app.screenshot(), "pages-07-add-refused")
        }
        keep(app.screenshot(), "pages-08-home")
    }

    /// Only puts St Pancras's "Time to get here" back to Off, for when the tour stopped half way.
    func testRailWalkTimeOff() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 3)
        XCTAssertTrue(setWalkTime(stop: 0, expect: "Time to get here", shot: "walk-off"), "back to Off")
    }

    /// Opens St Pancras's settings, taps the walk slider at [stop] (0 is Off,
    /// each stop five minutes), checks the heading reads [expect], and comes
    /// back home. The slider's stops sit half a thumb (13 pt) inside its ends.
    private func setWalkTime(stop: Int, expect: String, shot: String) -> Bool {
        guard HomeScreen(app: app).hasStationAnywhere(named: "Pancras") else { return false }
        _ = HomeScreen(app: app).openStationSettings(named: "Pancras")
        guard app.element(id: A11yID.StationSettings.screen).appears(within: 8) else { return false }
        Thread.sleep(forTimeInterval: 2.5)
        // The heading is a StaticText with the same words while Off; the
        // slider is the Other element, its value the stop ("Off", "10 minutes").
        let slider = app.otherElements.matching(NSPredicate(format: "label == 'Time to get here'")).firstMatch
        for _ in 0..<8 where !(slider.exists && slider.isHittable && slider.frame.minY > 300) {
            app.swipeUp()
            Thread.sleep(forTimeInterval: 0.8)
        }
        guard slider.exists, slider.isHittable else { return false }
        // Let the swipe's glide finish: a touch on a page still moving only
        // stops it, and never reaches the slider (2026-12-22).
        Thread.sleep(forTimeInterval: 1.5)
        let f = slider.frame
        let x = 13 + CGFloat(stop) / 6 * (f.width - 26)
        slider.coordinate(withNormalizedOffset: CGVector(dx: 0, dy: 0.5)).withOffset(CGVector(dx: x, dy: 0)).tap()
        Thread.sleep(forTimeInterval: 2)
        let ok = app.staticTexts[expect].firstMatch.exists
        print("=== RAILSHOTS === walk slider value: \(slider.value as? String ?? "-")")
        keep(app.screenshot(), shot)
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
        Thread.sleep(forTimeInterval: 2)
        return ok
    }

    /// Swipes the carousel until the card named [name] is the one in view.
    private func showCard(_ name: String) {
        for _ in 0..<6 where !(visibleStationName()?.contains(name) ?? false) { swipeCarousel() }
        Thread.sleep(forTimeInterval: 2)
    }

    private func setLayout(_ label: String) {
        app.element(id: A11yID.Home.settings).tapWhenReady()
        guard app.element(id: A11yID.HomeSettings.screen).appears(within: 8) else { return }
        let option = layoutTile(label)
        if option.appears(within: 5) { option.tap() }
        Thread.sleep(forTimeInterval: 1)
        _ = Navigator.backToFirstScreen(app)
    }

    /// Which home layout is chosen now, read off the Settings tiles, which say
    /// which one is selected; nil when it cannot tell. Device-only, so a tour
    /// that changes it puts back what it found, not what it expects.
    private func currentLayout() -> String? {
        app.element(id: A11yID.Home.settings).tapWhenReady()
        guard app.element(id: A11yID.HomeSettings.screen).appears(within: 8) else { return nil }
        Thread.sleep(forTimeInterval: 1)
        let chosen = ["List", "Carousel"].first { layoutTile($0).appears(within: 3) && layoutTile($0).isSelected }
        _ = Navigator.backToFirstScreen(app)
        return chosen
    }

    /// A layout tile by its word, whatever element type it is exposed as.
    private func layoutTile(_ label: String) -> XCUIElement {
        app.descendants(matching: .any).matching(NSPredicate(format: "label == %@", label)).firstMatch
    }

    /// Taps a card's name, which opens or closes it in the list.
    private func toggleCard(_ name: String) {
        let header = app.element(id: A11yID.Home.stationName, labelContains: name)
        if header.appears(within: 5), header.isHittable { header.tap(); Thread.sleep(forTimeInterval: 1.2) }
    }


    /// The company plates that can be tapped now ("Thameslink, 29 trains").
    /// Searched on the whole screen: on iOS the plates row does not expose
    /// its plates as children.
    private func hittablePlates() -> [XCUIElement] {
        guard app.element(id: A11yID.Home.railCompanies).exists else { return [] }
        return app.descendants(matching: .any)
            .matching(NSPredicate(format: "label MATCHES %@", ".+, [0-9]+ trains?"))
            .allElementsBoundByIndex.filter { $0.isHittable }
    }

    /// "East Midlands Railway, 7 trains" -> "East Midlands Railway".
    private func plateName(_ label: String) -> String {
        guard let cut = label.range(of: ", ", options: .backwards) else { return label }
        return String(label[..<cut.lowerBound])
    }

    /// Swipes the plates row one way: true if other plates came into reach,
    /// false if none did, nil if the swipe went past the row's end into the
    /// carousel (it then goes back to [station]) or there is no row.
    private func swipePlates(towardsEnd: Bool, on station: String) -> Bool? {
        let row = app.element(id: A11yID.Home.railCompanies)
        guard row.exists else { return nil }
        let before = hittablePlates().map(\.label)
        if towardsEnd { row.swipeLeft() } else { row.swipeRight() }
        Thread.sleep(forTimeInterval: 1.2)
        if !(visibleStationName()?.contains(station) ?? false) {
            swipeCarousel(towardsEnd: !towardsEnd)
            Thread.sleep(forTimeInterval: 1.5)
            return nil
        }
        return hittablePlates().map(\.label) != before
    }

    // MARK: - Smoothness

    // Dropped frames while the app moves, measured by the system
    // (XCTHitchMetric, iOS 26). "Hitch Time Ratio" is how long the screen held
    // a late frame, in ms for each second of movement: under 5 reads as smooth,
    // 5 to 10 as noticeable, over 10 as stutter (Apple's bands in the Animation
    // Hitches instrument). One measure per test: XCTest allows no more. Each
    // swipe pair runs three times. Layout is the owner's: read, and put back.

    /// The hitch metric where the phone has it (iOS 26), else plain time, so the target still builds for older phones.
    private func smoothMetrics() -> [XCTMetric] {
        if #available(iOS 26.0, *) { return [XCTHitchMetric(application: app)] }
        return [XCTClockMetric()]
    }

    private func smoothOptions() -> XCTMeasureOptions {
        let o = XCTMeasureOptions()
        o.iterationCount = 3
        return o
    }

    /// Home in the List layout, flicked down and back up.
    func testSmoothHomeList() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 5)
        let before = currentLayout()
        if before != "List" { setLayout("List") }
        Thread.sleep(forTimeInterval: 3)
        let screen = app.element(id: A11yID.Home.screen)
        measure(metrics: smoothMetrics(), options: smoothOptions()) {
            screen.swipeUp(velocity: .fast)
            Thread.sleep(forTimeInterval: 0.6)
            screen.swipeDown(velocity: .fast)
            Thread.sleep(forTimeInterval: 0.6)
        }
        if let before, before != "List" { setLayout(before) }
    }

    /// The carousel, a page one way and back.
    func testSmoothCarousel() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 5)
        let before = currentLayout()
        if before != "Carousel" { setLayout("Carousel") }
        Thread.sleep(forTimeInterval: 3)
        measure(metrics: smoothMetrics(), options: smoothOptions()) {
            swipeCarousel(towardsEnd: true)
            swipeCarousel(towardsEnd: false)
        }
        if let before, before != "Carousel" { setLayout(before) }
    }

    /// A rail board's own rows, scrolled down and back, on St Pancras (the
    /// busiest board on the phone), in the carousel where the board fills the page.
    func testSmoothRailBoard() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 5)
        let before = currentLayout()
        if before != "Carousel" { setLayout("Carousel") }
        Thread.sleep(forTimeInterval: 3)
        showCard("Pancras")
        let board = app.elements(id: A11yID.Home.railBoard).allElementsBoundByIndex.first { $0.isHittable }
            ?? app.element(id: A11yID.Home.screen)
        measure(metrics: smoothMetrics(), options: smoothOptions()) {
            board.swipeUp(velocity: .fast)
            Thread.sleep(forTimeInterval: 0.6)
            board.swipeDown(velocity: .fast)
            Thread.sleep(forTimeInterval: 0.6)
        }
        if let before, before != "Carousel" { setLayout(before) }
    }

    /// Opening Bicester Village's settings and coming back: a whole new screen
    /// composed at once, the heaviest moment here. Also the check that the
    /// metric sees Compose's frames at all: if this reads 0 too, the zeros
    /// above say nothing.
    func testSmoothOpenSettings() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 4)
        let settings = app.element(id: A11yID.Home.stationSettings, labelContains: "Bicester")
        XCTAssertTrue(settings.appears(within: 8), "Bicester's settings button")
        measure(metrics: smoothMetrics(), options: smoothOptions()) {
            settings.tap()
            _ = app.element(id: A11yID.StationSettings.screen).appears(within: 8)
            Thread.sleep(forTimeInterval: 1.5)
            app.element(id: A11yID.StationSettings.back).tapWhenReady()
            _ = settings.appears(within: 8)
            Thread.sleep(forTimeInterval: 1.5)
        }
    }

    /// Bicester Village's settings, with the live board held above them, scrolled down and back.
    func testSmoothStationSettings() throws {
        _ = try signedInHome()
        Thread.sleep(forTimeInterval: 4)
        let settings = app.element(id: A11yID.Home.stationSettings, labelContains: "Bicester")
        XCTAssertTrue(settings.appears(within: 8), "Bicester's settings button")
        settings.tap()
        XCTAssertTrue(app.element(id: A11yID.StationSettings.screen).appears(within: 8))
        Thread.sleep(forTimeInterval: 3)
        let screen = app.element(id: A11yID.StationSettings.screen)
        measure(metrics: smoothMetrics(), options: smoothOptions()) {
            screen.swipeUp(velocity: .fast)
            Thread.sleep(forTimeInterval: 0.6)
            screen.swipeDown(velocity: .fast)
            Thread.sleep(forTimeInterval: 0.6)
        }
        app.element(id: A11yID.StationSettings.back).tapWhenReady()
        Thread.sleep(forTimeInterval: 1.5)
    }

    // MARK: - Helpers

    private func keep(_ screenshot: XCUIScreenshot, _ name: String) {
        let attachment = XCTAttachment(screenshot: screenshot)
        attachment.name = name
        attachment.lifetime = .keepAlways
        add(attachment)
        print("=== RAILSHOTS === \(name)")
    }

    private func visibleStationName() -> String? {
        app.elements(id: A11yID.Home.stationName).allElementsBoundByIndex.first { $0.isHittable }?.label
    }

    /// One page of the carousel, swiped on a card's name (outside any board's own scrolling).
    private func swipeCarousel(towardsEnd: Bool = true) {
        let anchor = app.elements(id: A11yID.Home.stationName).allElementsBoundByIndex.first { $0.isHittable }
            ?? app.element(id: A11yID.Home.screen)
        if towardsEnd { anchor.swipeLeft() } else { anchor.swipeRight() }
        Thread.sleep(forTimeInterval: 1.2)
    }

    private func slug(_ s: String) -> String {
        String(s.lowercased().map { $0.isLetter || $0.isNumber ? $0 : "-" }.prefix(32))
    }
}
