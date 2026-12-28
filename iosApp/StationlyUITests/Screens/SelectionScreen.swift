import XCTest

/// Adding a station: mode → station → lines and directions → "Set Up My Board".
///
/// One Compose screen with three steps. Each step is recognised by the
/// elements it shows (mode cards, the search field, line rows), not by a
/// title, because the titles are served copy.
struct SelectionScreen: Screen {
    let app: XCUIApplication
    static let rootID = A11yID.Selection.screen

    // MARK: Step 1: mode

    /// Pick a transport mode by (part of) its card's label: "Tube", "Bus".
    @discardableResult
    func chooseMode(_ mode: String,
                    file: StaticString = #filePath, line: UInt = #line) -> SelectionScreen {
        let card = app.element(id: A11yID.Selection.mode, labelContains: mode)
        card.waitToExist(Timeout.network, "mode card '\(mode)'", file: file, line: line)
        card.tapWhenReady(file: file, line: line)
        app.element(id: A11yID.Selection.search)
            .waitToExist(Timeout.screen, "station search after choosing \(mode)", file: file, line: line)
        return self
    }

    var modeLabels: [String] {
        app.elements(id: A11yID.Selection.mode).allElementsBoundByIndex.map(\.label)
    }

    // MARK: Step 2: station

    /// Type into the station search. The screen debounces (300 ms) and then
    /// asks the server, so callers wait on a result, not on this.
    @discardableResult
    func search(_ query: String) -> SelectionScreen {
        app.element(id: A11yID.Selection.search).replaceText(query)
        return self
    }

    /// Tap the first result whose label contains `name`.
    @discardableResult
    func chooseStation(containing name: String,
                       file: StaticString = #filePath, line: UInt = #line) -> SelectionScreen {
        let row = app.element(id: A11yID.Selection.stationRow, labelContains: name)
        row.waitToExist(Timeout.network, "a station result containing '\(name)'", file: file, line: line)
        // The keyboard covers the lower rows; the row tap dismisses it.
        row.tapWhenReady(file: file, line: line)
        app.elements(id: A11yID.Selection.lineRow).firstMatch
            .waitToExist(Timeout.network, "the line list for '\(name)'", file: file, line: line)
        return self
    }

    var stationResults: [String] {
        app.elements(id: A11yID.Selection.stationRow).allElementsBoundByIndex.map(\.label)
    }

    // MARK: Step 3: lines and directions

    var lineLabels: [String] {
        app.elements(id: A11yID.Selection.lineRow).allElementsBoundByIndex.map(\.label)
    }

    /// Tick a line, by label or (default) the first one.
    @discardableResult
    func chooseLine(_ label: String? = nil,
                    file: StaticString = #filePath, line: UInt = #line) -> SelectionScreen {
        let row = label.map { app.element(id: A11yID.Selection.lineRow, labelContains: $0) }
            ?? app.elements(id: A11yID.Selection.lineRow).firstMatch
        row.tapWhenReady(Timeout.network, file: file, line: line)
        app.elements(id: A11yID.Selection.direction).firstMatch
            .waitToExist(Timeout.network, "direction cards", file: file, line: line)
        return self
    }

    /// Pick a direction card under the expanded line (default: the first).
    @discardableResult
    func chooseDirection(index: Int = 0,
                         file: StaticString = #filePath, line: UInt = #line) -> SelectionScreen {
        let cards = app.elements(id: A11yID.Selection.direction)
        cards.element(boundBy: index).tapWhenReady(file: file, line: line)
        return self
    }

    /// Tick every direction card under the expanded line.
    @discardableResult
    func chooseEveryDirection(file: StaticString = #filePath, line: UInt = #line) -> SelectionScreen {
        let cards = app.elements(id: A11yID.Selection.direction)
        cards.firstMatch.waitToExist(Timeout.network, "direction cards", file: file, line: line)
        // Tap only the unticked ones. A terminus has one direction and the app
        // ticks it by itself (Bank DLR), so tapping every card unticked it and
        // the save button never came.
        for i in 0..<cards.count {
            let card = cards.element(boundBy: i)
            if !card.isSelected { card.tapWhenReady(file: file, line: line) }
        }
        return self
    }

    var directionLabels: [String] {
        app.elements(id: A11yID.Selection.direction).allElementsBoundByIndex.map(\.label)
    }

    /// The save button appears once every ticked line has a direction.
    var canSave: Bool { app.element(id: A11yID.Selection.save).exists }

    /// "Set Up My Board". Arrives back on home once saved.
    func save(file: StaticString = #filePath, line: UInt = #line) -> HomeScreen {
        app.element(id: A11yID.Selection.save).tapWhenReady(Timeout.screen, file: file, line: line)
        return HomeScreen(app: app).waitUntilShown(Timeout.network, file: file, line: line)
    }

    // MARK: Leaving without saving

    /// One step back. From the first step this leaves the screen.
    @discardableResult
    func back() -> SelectionScreen {
        app.element(id: A11yID.Selection.back).tapWhenReady()
        return self
    }

    /// Back out step by step until home shows.
    func backToHome(file: StaticString = #filePath, line: UInt = #line) -> HomeScreen {
        let home = HomeScreen(app: app)
        for _ in 0..<4 where !home.isShown {
            if app.element(id: A11yID.Selection.back).exists { back() }
            _ = home.root.appears(within: 2)
        }
        return home.waitUntilShown(file: file, line: line)
    }
}
