import XCTest

/// Home: the boards, and the top bar (profile, add station, settings).
struct HomeScreen: Screen {
    let app: XCUIApplication
    static let rootID = A11yID.Home.screen

    // MARK: Reading

    /// Names of the station cards that exist right now. Home is a sideways
    /// carousel and Compose only composes the card on screen and its
    /// neighbours, so this is NOT every station: use `allStationNames` for that.
    var stationNames: [String] {
        app.elements(id: A11yID.Home.stationName).allElementsBoundByIndex.map(\.label)
    }

    /// Every station on home: swipes through the carousel to the end, then
    /// back to where it started. Slower (a second or so per card); use it when
    /// "is it anywhere" matters, e.g. before adding a station that must be new.
    var allStationNames: [String] {
        var seen: [String] = []
        func collect() -> Bool {
            let before = seen.count
            for name in stationNames where !seen.contains(name) { seen.append(name) }
            return seen.count > before
        }
        _ = collect()
        if isList {
            // List: down the page to its end, then back to the top.
            var pages = 0
            while pages < Self.maxListScrolls {
                scrollList(down: true)
                pages += 1
                if !collect() { break }
            }
            for _ in 0..<(pages + 1) { scrollList(down: false) }
            return seen
        }
        var swipes = 0
        while swipes < Self.maxCarouselSwipes {
            swipeCarousel(towardsEnd: true)
            swipes += 1
            if !collect() { break }
        }
        for _ in 0..<swipes { swipeCarousel(towardsEnd: false) }
        return seen
    }

    /// Home in List shows more than one card at a time; in Carousel, one.
    var isList: Bool {
        app.elements(id: A11yID.Home.stationName).allElementsBoundByIndex.filter { $0.isHittable }.count > 1
    }

    /// Whether a station's card exists right now (no swiping).
    func hasStation(named name: String) -> Bool {
        app.element(id: A11yID.Home.stationSettings, labelContains: name).exists
    }

    /// Whether the station is anywhere on home (swipes the carousel).
    func hasStationAnywhere(named name: String) -> Bool {
        hasStation(named: name)
            || allStationNames.contains { $0.localizedCaseInsensitiveContains(name) }
    }

    private static let maxCarouselSwipes = 15
    private static let maxListScrolls = 8

    /// Half a screen of the List, dragged at the page's left edge: outside
    /// every card, so no board takes the drag for its own rows.
    private func scrollList(down: Bool) {
        let from = app.coordinate(withNormalizedOffset: CGVector(dx: 0.02, dy: down ? 0.78 : 0.3))
        let to = app.coordinate(withNormalizedOffset: CGVector(dx: 0.02, dy: down ? 0.3 : 0.78))
        from.press(forDuration: 0.05, thenDragTo: to)
        Thread.sleep(forTimeInterval: 0.6)
    }

    /// One page of the carousel. The swipe starts on a card's name, which is
    /// inside the pager and outside any board's own scrolling.
    private func swipeCarousel(towardsEnd: Bool) {
        let anchor = app.elements(id: A11yID.Home.stationName).allElementsBoundByIndex
            .first { $0.isHittable } ?? root
        if towardsEnd { anchor.swipeLeft() } else { anchor.swipeRight() }
        Thread.sleep(forTimeInterval: 0.4)
    }

    /// Wait until a station's card appears, e.g. after saving it.
    @discardableResult
    func waitForStation(named name: String, timeout: TimeInterval = Timeout.network) -> Bool {
        app.element(id: A11yID.Home.stationSettings, labelContains: name).appears(within: timeout)
    }

    /// Wait until a station's card has gone, e.g. after deleting it.
    @discardableResult
    func waitForStationGone(named name: String, timeout: TimeInterval = Timeout.network) -> Bool {
        app.element(id: A11yID.Home.stationSettings, labelContains: name).waitToDisappear(timeout)
    }

    /// No stations: the empty state is showing.
    var isEmpty: Bool { app.element(id: A11yID.Home.emptyAdd).exists }

    /// The supporter mark on the avatar. The avatar button's label is the
    /// mark's description ("Supporter") when it is showing; it is the
    /// served badge label, so this matches the word, not the whole label.
    var showsSupporterBadge: Bool {
        app.element(id: A11yID.Home.profile).label.localizedCaseInsensitiveContains("supporter")
    }

    // MARK: Leaving

    func openProfile() -> ProfileScreen {
        app.element(id: A11yID.Home.profile).tapWhenReady()
        return ProfileScreen(app: app).waitUntilShown()
    }

    func tapAddStation() -> SelectionScreen {
        let add = isEmpty ? app.element(id: A11yID.Home.emptyAdd) : app.element(id: A11yID.Home.addStation)
        add.tapWhenReady()
        return SelectionScreen(app: app).waitUntilShown()
    }

    func openSettings() -> HomeSettingsScreen {
        app.element(id: A11yID.Home.settings).tapWhenReady()
        return HomeSettingsScreen(app: app).waitUntilShown()
    }

    /// The settings of one station, found by (part of) its name.
    func openStationSettings(named name: String,
                             file: StaticString = #filePath, line: UInt = #line) -> StationSettingsScreen {
        // Label "<station> settings" picks the instance; the id is the role.
        let button = app.element(id: A11yID.Home.stationSettings, labelContains: name)
        // A card further along the carousel is not composed until it is near:
        // swipe towards it until its settings button can be tapped.
        // Towards the end first, then all the way back: home may open on any
        // card (it remembers the last one viewed).
        // In List, down the page and back up instead.
        var swipes = 0
        if !(button.exists && button.isHittable) && isList {
            while !(button.exists && button.isHittable) && swipes < Self.maxListScrolls {
                scrollList(down: true)
                swipes += 1
            }
            swipes = 0
            while !(button.exists && button.isHittable) && swipes < Self.maxListScrolls * 2 {
                scrollList(down: false)
                swipes += 1
            }
        }
        swipes = 0
        while !(button.exists && button.isHittable) && swipes < Self.maxCarouselSwipes {
            swipeCarousel(towardsEnd: true)
            swipes += 1
        }
        swipes = 0
        while !(button.exists && button.isHittable) && swipes < Self.maxCarouselSwipes * 2 {
            swipeCarousel(towardsEnd: false)
            swipes += 1
        }
        button.tapWhenReady(file: file, line: line)
        return StationSettingsScreen(app: app).waitUntilShown()
    }
}
