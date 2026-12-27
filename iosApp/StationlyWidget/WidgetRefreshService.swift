import Foundation
import WidgetKit

/// The widget's own refresh path — the iOS answer to Android's
/// `ACTION_MANUAL_REFRESH` in DepartureWidgetProvider.
///
/// Android re-runs the whole KMP pipeline (DepartureRepository →
/// SyncPredictionsUseCase → SQL → fan-out). This extension is a separate
/// process that can reach neither KMP nor the SQLite file, so it calls the
/// same REST endpoint the app does and maps the payload itself.
///
/// The duplication is deliberately kept to the MINIMUM that can't be avoided:
/// selecting the line/direction, ISO→epoch parsing, destination cleanup, and
/// the sort/cap. Every ETA *label* is still produced by `WidgetData.ticked`
/// at render time from `targetEpochMs`, so the rounding and per-platform bump
/// rules keep living in exactly one place on this side. Anything added here
/// must stay in lockstep with SyncPredictionsUseCase.
///
/// Known, accepted gap vs Android: this writes only the App Group (it can't
/// open the app's SQLite), so the refreshed board reaches the widget but not
/// the app's own store. The app re-syncs on next foreground, and every other
/// path (FCM, app refresh) still writes SQL normally.
enum WidgetRefreshService {

    private static let appGroupID = AppGroupID.value

    /// How long an in-flight refresh may be assumed alive before a new tap is
    /// allowed to start another.
    ///
    /// ## This replaced a 15-second lockout, and the distinction matters
    /// The old rule was a DEBOUNCE: after any refresh, every tap for 15 seconds
    /// was silently dropped. That protects TfL from a drummed button, and it
    /// also refuses the tap a user makes because they genuinely want newer
    /// numbers — the control did nothing and said nothing, which is
    /// indistinguishable from broken. It is also unnecessary: a refresh that has
    /// COMPLETED costs nothing to run again, because the thing worth preventing
    /// was never "two refreshes close together", it was "two refreshes at once".
    ///
    /// So the guard is now on CONCURRENCY, not on time. A tap while a fetch is
    /// running is coalesced into it; a tap after one finishes goes straight
    /// through, however soon it is. The fan-out is what it always was — one
    /// request per unique naptan across every installed widget — so back-to-back
    /// taps cost what back-to-back taps should.
    ///
    /// The ceiling exists only so a refresh killed mid-flight (iOS reclaiming
    /// the extension, which it may do at any moment) cannot leave the button
    /// permanently inert. Slightly above the 10s URLSession timeout, so a
    /// legitimately slow fetch is never mistaken for a dead one.
    private static let inFlightCeiling: TimeInterval = 12
    // Key names live in AppGroupKeys, one place per target. Two of them are
    // worth knowing about here:
    //   - `refreshFailed` is set when a refresh could not complete and cleared
    //     on success. It is the ONLY refresh feedback a widget can show, because
    //     it outlives `perform()` and so survives into the render WidgetKit does
    //     afterwards; the header reads it directly.
    //   - `lastRefreshOk` exists for the on-device trace and deliberately drives
    //     no UI. A success glyph was tried and removed (see RefreshButton):
    //     swapping the arrow on the happy path destroys the button's affordance.

    /// Mirrors `MultiLineBoardProcessor.ROW_RESERVE` — reserves for the tick
    /// layer to shift into the visible rows, not rows to render. A refresh must
    /// leave a block the same depth a push does, or the board would run out of
    /// trains to count down sooner after a tap than after a push. How many of
    /// them are SHOWN is `WidgetData.rowCap`, applied at render.
    private static let perPlatformCap = 10

    /// Shared — see `AppGroupDefaults`. The refresh path reads and writes it a
    /// dozen times per tap (in-flight guard, trace, per-station flags, write-back).
    private static var defaults: UserDefaults? { AppGroupDefaults.shared }

    /// Explicit ephemeral session rather than `URLSession.shared`: the shared
    /// session is documented as unavailable/limited inside app extensions,
    /// and an extension has no cache or cookie store worth keeping anyway.
    /// The timeout is short because the whole call has to finish inside the
    /// brief window the system gives an intent before reclaiming the process.
    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 10
        // Left at the default (true) deliberately: with it off, a momentary
        // radio blip fails the tap instantly with "internet appears to be
        // offline" instead of riding it out. The 10s timeout is the real
        // bound, so waiting costs nothing worse than a slower failure.
        config.waitsForConnectivity = true
        return URLSession(configuration: config)
    }()

    /// Append to the breadcrumb ring from outside this file — the timeline
    /// provider's timings belong beside the refresh's, because a slow tap is the
    /// sum of both and reading them from two places invites comparing runs that
    /// were never the same tap.
    static func note(_ msg: String) { trace(msg) }

    /// Extension-local breadcrumb trail. A widget extension has no attachable
    /// console and no way to surface an error in its own UI, so failures are
    /// otherwise indistinguishable from "the button did nothing". Pull with
    /// `devicectl device copy from --domain-type appGroupDataContainer`.
    private static func trace(_ msg: String) {
        guard let d = defaults else { return }
        var entries = (d.array(forKey: AppGroupKeys.refreshTrace) as? [String]) ?? []
        entries.append("\(Int(Date().timeIntervalSince1970)) \(msg)")
        if entries.count > 20 { entries = Array(entries.suffix(20)) }
        d.set(entries, forKey: AppGroupKeys.refreshTrace)
    }

    /// `coalesced` is a tap absorbed into a refresh already running — not a
    /// failure and not a no-op the user should be told about, since the fetch it
    /// joined is about to update the board anyway.
    enum RefreshOutcome { case refreshed, coalesced, unavailable, failed }

    /// One station to rebuild: where to write it, and which feeds it is made of.
    ///
    /// `stationId` is empty for the legacy flat-key board, which is exactly the
    /// distinction `writeBack` needs and the same one `readWidgetData` already
    /// draws — so an unconfigured widget stays on the path it has always used.
    private struct RefreshTarget {
        let stationId: String
        let feeds: [BoardFeed]
        /// Needed because the group key differs by mode: a pole naptan on bus, the
        /// platform string on rail. Getting this wrong is the collapse-two-poles
        /// bug, re-created inside the refresh path.
        let mode: String
        /// The blocks KMP last built for this station — the source of the header
        /// text and the block ORDER a refresh reuses. See [regroup].
        let groups: [BoardGroup]
        /// National Rail "Trains to show", as the app wrote it; empty for every company.
        var railPicked: [String] = []
        /// For the trace only — an empty id reads as nothing at all in a log line.
        var label: String { stationId.isEmpty ? "legacy" : stationId }
        var isBus: Bool { BoardGroup.isBus(mode: mode) }
        /// A rail board, by its mode or, for one an older build wrote with a
        /// blank mode, by its feeds' line (as `RailMode.isRail` reads it).
        var isRail: Bool { RailTick.isRail(mode: mode) || feeds.contains { RailTick.isRail(line: $0.line) } }
    }

    /// Record a failed attempt against ONE station and re-render so its header
    /// can show the retry glyph.
    ///
    /// Per station rather than global: with several widgets on the screen a
    /// single flag makes every board that refreshed FINE display a failure
    /// warning, which is the opposite of what the glyph is for. The one honest
    /// global reading would be "everything failed", and that is a state the
    /// caller can compose out of the per-station flags anyway.
    ///
    /// Nothing rate-limits the retry: the in-flight guard releases as soon as
    /// the attempt finishes, so a user who sees the retry glyph can act on it
    /// immediately. That is the whole reason the old 15s lockout had to go — a
    /// button that advertises a retry it then silently refuses is worse than one
    /// that never offered.
    private static func markFailed(_ stationId: String) {
        guard let d = defaults else { return }
        d.set(true, forKey: AppGroupKeys.refreshFailed(stationId))
        d.synchronize()
    }

    /// Rebuild EVERY board that has a widget on the home screen, in parallel.
    ///
    /// ## One tap refreshes every widget, not just the tapped one
    /// `reloadTimelines(ofKind:)` is kind-scoped, so a refresh has always
    /// re-rendered every Stationly widget — only one of them got new DATA. That
    /// left the others repainting stale rows, and the lockout that used to sit
    /// below then swallowed the taps that would have fixed them: with three
    /// widgets, two of the three buttons did nothing a user could see.
    ///
    /// So the unit of work is now the whole home screen. [targetStations] asks
    /// WidgetKit which stations are actually installed, which is what keeps this
    /// bounded — it is the number of WIDGETS the user has, not the number of
    /// boards in the app.
    ///
    /// ## Parallel, because the intent's window is the real constraint
    /// An AppIntent gets a short slice before the system reclaims the process,
    /// and serial fetches spent it linearly in the number of naptans. Requests
    /// to one host multiplex over a single connection, so N naptans now cost
    /// roughly ONE round trip regardless of N. That is what makes refreshing
    /// several stations affordable at all; [maxNaptansPerRefresh] still bounds
    /// the fan-out at TfL, which parallelism does nothing about.
    ///
    /// ## Failure is per station
    /// One station timing out must not discard another's good rows. Each target
    /// is written or skipped on its own, and only the ones that failed carry the
    /// retry glyph.
    ///
    /// The in-flight guard is GLOBAL, because the WORK is global: one tap
    /// already refreshes every installed board, so a second widget's button has
    /// nothing left to fetch while the first is still running.
    ///
    /// [configuredStation] is the grouping id of the widget that was tapped. It
    /// is included even if WidgetKit does not list it, so the board under the
    /// user's finger can never be the one board left out.
    /// [forTimeline]: called by a timeline build that fetches for itself
    /// (`StationlyWidget.refreshBounded`). That build draws what this writes, so
    /// it is not a press and asks for no further build: the press's time and a
    /// reload made the build that followed it one second later read as a tap, an
    /// 18-entry timeline that never turned its pages, and it replaced the full
    /// one (owner's widget, 2026-12-23: 08:02:53 quiet, 08:02:54 "tap").
    static func refresh(stationId configuredStation: String = "", forTimeline: Bool = false) async -> RefreshOutcome {
        guard let d = defaults else { return .unavailable }

        // ── A signed-out account fetches nothing ──
        //
        // Enforced here as well as at the timeline, because this is the door
        // every other caller comes through — the refresh BUTTON and the
        // WidgetKit push handler reach it without passing the provider's check.
        // The station ids it would fan out over live in AppIntent
        // configurations that a sign-out cannot touch, so without this a tap on
        // a signed-out widget refills it. See `AppGroupKeys.signedOut`.
        if AppGroupStorage.shared.isSignedOut {
            trace("refresh skipped — signed out")
            return .unavailable
        }

        // Wall-clock budget for the tap, broken into its three parts. A widget
        // has no profiler and no console, so "the refresh feels slow" is
        // otherwise unanswerable — and the parts have very different fixes:
        // `targets` is WidgetKit's `getCurrentConfigurations` plus a JSON decode
        // per board, `fetch` is the network, `write` is encode + cfprefsd.
        let t0 = Date()
        let now = Date().timeIntervalSince1970

        // Concurrency guard, not a time lockout — see [inFlightCeiling]. A tap
        // landing while a fetch runs is absorbed into it; a tap after one
        // finishes proceeds immediately, however soon it comes.
        let startedAt = d.double(forKey: AppGroupKeys.refreshInFlightSince)
        if startedAt > 0, now - startedAt < inFlightCeiling { return .coalesced }

        // Claimed BEFORE the first await: two taps arriving together would
        // otherwise both pass the check above and both fan out. Released on
        // every exit below, including the early ones — a guard that leaks on a
        // failure path is a button that stops working after the first bad day.
        d.set(now, forKey: AppGroupKeys.refreshInFlightSince)
        defer { d.set(0.0, forKey: AppGroupKeys.refreshInFlightSince) }

        let targets = await targetStations(d, tapped: configuredStation)
        let tTargets = Date()

        // ONE call per distinct naptan ACROSS every target — one for a rail
        // station and one per POLE at a bus hub, deduplicated globally so two
        // stations sharing a pole cost one request between them.
        //
        // Derived BEFORE the guard so the guard tests what will actually be
        // fetched. Testing `feeds.first` instead would bail on a board whose
        // first feed happens to carry a blank naptan while the rest are fine.
        var seenNaptans = Set<String>()
        let naptans = targets
            .flatMap { $0.feeds.map(\.station) }
            .filter { !$0.isEmpty && seenNaptans.insert($0).inserted }
            .prefix(maxNaptansPerRefresh)

        guard !naptans.isEmpty,
              let baseUrl = d.string(forKey: AppGroupKeys.apiBaseURL), !baseUrl.isEmpty,
              let apiKey = d.string(forKey: AppGroupKeys.apiKey), !apiKey.isEmpty
        else { return .unavailable }

        // NO in-flight/"loading" state is attempted here. Verified on device:
        // WidgetKit does not rasterise a reload requested from inside
        // `perform()` — the only render happens after perform() returns — so
        // a spinner or dimmed board is unreachable no matter how it's drawn.
        // What IS reachable is the OUTCOME, because it outlives perform();
        // see `markFailed` and the header's warning glyph. The board's own
        // arrival animation is the confirmation the user actually reads — see
        // `BoardWidgetView`, which keys its rows on the data's timestamp.
        trace("refresh targets=\(targets.count) naptans=\(naptans.count)")

        // ── Every naptan at once ──
        //
        // A non-throwing group returning an optional per naptan, rather than a
        // throwing one: a throwing group cancels its siblings on the first
        // error, which would turn one station's timeout into a total failure
        // and undo the per-station isolation below.
        var payloads: [String: Data] = [:]
        // National Rail stations the backend says are switched off (503
        // `rail_off`). Not failures: those boards are written paused below.
        var railOff = Set<String>()
        await withTaskGroup(of: (String, Fetched).self) { group in
            for naptan in naptans {
                group.addTask { (naptan, await fetch(naptan, baseUrl: baseUrl, apiKey: apiKey)) }
            }
            for await (naptan, fetched) in group {
                switch fetched {
                case .ok(let data): payloads[naptan] = data
                case .railOff: railOff.insert(naptan)
                case .failed: break
                }
            }
        }
        let tFetch = Date()

        // ── One board at a time, written independently ──
        var wroteAny = false
        var failedAny = false
        for target in targets {
            // A station's OWN naptans, in feed order. Any one of them missing
            // from the payloads means this board would be written short a
            // platform — a board that has silently lost a stop is worse than a
            // board that is visibly stale, so it is skipped whole and flagged.
            var seen = Set<String>()
            let mine = target.feeds.map(\.station)
                .filter { !$0.isEmpty && seen.insert($0).inserted }

            // National Rail switched off: the board is written paused, as the
            // app writes it (`WidgetBoard.railPaused`), not flagged as failed.
            // A rail station is one naptan, so "all of mine" is that one.
            let rail = target.isRail
            if rail, !mine.isEmpty, mine.allSatisfy(railOff.contains), !target.stationId.isEmpty {
                guard writePaused(d, stationId: target.stationId) else {
                    markFailed(target.stationId)
                    failedAny = true
                    continue
                }
                d.set(false, forKey: AppGroupKeys.refreshFailed(target.stationId))
                trace("wrote \(target.label) paused")
                wroteAny = true
                continue
            }

            // Rows kept WITH the naptan they came from, because on bus that is
            // the group key and it exists nowhere else — merge first and two
            // poles reporting a blank platform are one indistinguishable block.
            var perNaptan: [(naptan: String, rows: [DepartureRow])] = []
            // Each naptan's `coversUntil`, read from the same decode as its rows:
            // a rail board of 40 trains with their stops was decoded twice
            // (PR #126 review).
            var coversByNaptan: [String: Double?] = [:]
            var ok = !mine.isEmpty
            for naptan in mine {
                guard let data = payloads[naptan],
                      let payload = try? JSONDecoder().decode(PredictionsResponse.self, from: data),
                      let mapped = mapPayload(payload, feeds: target.feeds.filter { $0.station == naptan })
                else { ok = false; break }
                perNaptan.append((naptan, mapped))
                coversByNaptan[naptan] = parseTargetEpochMs(payload.coversUntil).map { Double($0) }
            }
            guard ok else {
                trace("skip \(target.label) incomplete")
                markFailed(target.stationId)
                failedAny = true
                continue
            }

            // Re-group on the same keys KMP grouped on, and reuse its headers
            // and its block order. An EMPTY result is a legitimate board (a
            // station after the last train), not a failure — only a missing
            // payload is.
            let groups = target.isRail
                ? regroupRail(perNaptan, reusing: target.groups, picked: target.railPicked)
                : regroup(perNaptan, isBus: target.isBus, reusing: target.groups)
            guard let encodedGroups = try? JSONEncoder().encode(groups),
                  let groupsString = String(data: encodedGroups, encoding: .utf8)
            else {
                markFailed(target.stationId)
                failedAny = true
                continue
            }
            // The flat list is encoded ONLY for the legacy flat keys below. A
            // configured station's board carries `groups` alone — see
            // `WidgetBoard.predictions`, which is @Transient for the same
            // reason: two copies of every departure on the wire, parsed twice
            // per render, for no reader.
            let legacyRows: String? = target.stationId.isEmpty
                ? (try? JSONEncoder().encode(groups.flatMap(\.rows)))
                    .flatMap { String(data: $0, encoding: .utf8) }
                : nil

            // Only the rows and the timestamp change — station/line/mode
            // identity is owned by KMP and must not be rewritten from here.
            if target.stationId.isEmpty {
                // Legacy path: no configured station, so the flat keys ARE the
                // board being shown. They carry no groups and never have —
                // `fallbackGroups` derives them at read time.
                guard let legacyRows else {
                    markFailed(target.stationId)
                    failedAny = true
                    continue
                }
                d.set(legacyRows, forKey: AppGroupKeys.predictions)
                d.set(now, forKey: AppGroupKeys.lastUpdated)
            } else {
                // Reported honestly. This used to trace "wrote …" unconditionally
                // while `writeBack` returned silently on any parse failure — so
                // the trace claimed success for boards that were never written,
                // which is precisely the wrong thing for the one diagnostic a
                // widget extension has.
                // How far ahead the board is complete: the earliest of its
                // naptans', and unknown if any one of them did not say, as the
                // app works it out (`RailStation.of`).
                let covers: Double? = rail ? {
                    let all = mine.map { coversByNaptan[$0] ?? nil }
                    return all.contains(where: { $0 == nil }) ? nil : all.compactMap { $0 }.min()
                }() : nil
                guard writeBack(d, stationId: target.stationId, groups: groupsString, at: now, rail: rail,
                                coversUntilMs: covers) else {
                    trace("skip \(target.label) writeback failed")
                    markFailed(target.stationId)
                    failedAny = true
                    continue
                }
            }
            d.set(false, forKey: AppGroupKeys.refreshFailed(target.stationId))
            trace("wrote \(target.label) groups=\(groups.count) at=\(Int(now))")
            wroteAny = true
        }

        func ms(_ a: Date, _ b: Date) -> Int { Int(b.timeIntervalSince(a) * 1000) }
        trace("timing targets=\(ms(t0, tTargets))ms fetch=\(ms(tTargets, tFetch))ms write=\(ms(tFetch, Date()))ms")

        guard wroteAny else {
            d.synchronize()
            // A build that asked draws the failure itself: another would redo it.
            if !forTimeline { WidgetCenter.shared.reloadTimelines(ofKind: StationlyDepartureBoardWidget.kind) }
            return .failed
        }

        if !forTimeline {
            d.set(d.integer(forKey: AppGroupKeys.reloadSignal) &+ 1, forKey: AppGroupKeys.reloadSignal)
            d.set(now, forKey: AppGroupKeys.lastRefreshOk)
        }

        // MUST flush before asking for a reload. cfprefsd can hold the write in
        // cache, and WidgetKit may regenerate the timeline in a freshly-launched
        // extension process that reads from disk — which silently renders the
        // PREVIOUS board despite the write having "succeeded". KMP's
        // IosWidgetManager.refreshAllBoards ends the same way.
        d.synchronize()

        if !forTimeline { WidgetCenter.shared.reloadTimelines(ofKind: StationlyDepartureBoardWidget.kind) }
        return failedAny ? .failed : .refreshed
    }

    /// National Rail Enquiries' credit: Kotlin's `RailBoard.CREDIT` (the two
    /// change together).
    static let railCredit = "Powered by National Rail Enquiries"

    /// A rail board, paused: no trains, no strip, the paused words. Keeps the
    /// words the app wrote if it already wrote them (they may be served).
    private static func writePaused(_ d: UserDefaults, stationId: String) -> Bool {
        let key = AppGroupKeys.board(stationId)
        guard let raw = d.string(forKey: key),
              let data = raw.data(using: .utf8),
              var object = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any]
        else { return false }
        object["groups"] = [Any]()
        object.removeValue(forKey: "predictions")
        object.removeValue(forKey: "status")
        if object["railPaused"] == nil {
            let words = WidgetRailPaused.compiled
            object["railPaused"] = ["title": words.title, "detail": words.detail, "footer": words.footer]
        }
        guard let out = try? JSONSerialization.data(withJSONObject: object),
              let string = String(data: out, encoding: .utf8) else { return false }
        d.set(string, forKey: key)
        return true
    }

    /// What one fetch came back with.
    enum Fetched {
        case ok(Data)
        /// 503 `rail_off`: National Rail is switched off on the backend.
        case railOff
        case failed
    }

    /// One naptan's payload, or `.failed` if it could not be had.
    ///
    /// Every failure mode collapses to `.failed` on purpose: the caller's job is
    /// to decide which BOARDS are now incomplete, and a 500, a timeout and a
    /// malformed URL are the same fact from that angle. The one 503 that is
    /// not a failure is National Rail switched off, `.railOff`.
    private static func fetch(_ naptan: String, baseUrl: String, apiKey: String) async -> Fetched {
        guard let url = URL(string: "\(baseUrl)/api/v1/stations/predictions/\(naptan)") else {
            return .failed
        }
        var request = URLRequest(url: url)
        request.setValue(apiKey, forHTTPHeaderField: "X-Stationly-Key")
        request.timeoutInterval = 10
        do {
            let (data, response) = try await session.data(for: request)
            guard let http = response as? HTTPURLResponse, http.statusCode == 200 else {
                let code = (response as? HTTPURLResponse)?.statusCode ?? -1
                trace("http \(code) \(naptan)")
                if code == 503, isRailOff(data) { return .railOff }
                return .failed
            }
            return .ok(data)
        } catch {
            trace("threw \(naptan) \(error.localizedDescription)")
            return .failed
        }
    }

    /// Whether a 503 body is the backend's National Rail switch (`code: rail_off`).
    static func isRailOff(_ data: Data) -> Bool {
        guard let object = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] else { return false }
        return (object["code"] as? String) == "rail_off"
    }

    /// Every station with a widget on the home screen, plus the tapped one.
    ///
    /// `currentConfigurations()` is the only way to learn which stations are
    /// actually ON the home screen. Refreshing every station the APP tracks was
    /// the alternative and is strictly worse: someone who keeps eight boards and
    /// pins one widget would spend eight stations' worth of the intent's window,
    /// and seven of those fetches could not change a pixel.
    ///
    /// Falls back to the tapped station alone if WidgetKit declines to answer,
    /// so a refresh never becomes a no-op just because that call failed.
    private static func targetStations(_ d: UserDefaults, tapped: String) async -> [RefreshTarget] {
        // The whole ENTITY, not just the id: `StationResolver` needs the name to
        // recognise a station whose grouping id changed, and to name one that is
        // gone. Passing an id alone would make this path resolve a widget
        // differently from the renderer, which is the one thing it must not do.
        var configured: [StationEntity?] = []
        for info in await installedWidgets() {
            if let station = info.widgetConfigurationIntent(of: SelectStationIntent.self)?
                .station, !station.id.isEmpty {
                configured.append(station)
            }
        }
        // The tapped widget last: it is almost certainly already in the list,
        // and appending rather than prepending keeps WidgetKit's own ordering.
        // Only its id is available here (it arrives from an AppIntent parameter),
        // so it is rebuilt as a bare entity — enough for the exact id match that
        // resolves a live station, and `seen` collapses it into the richer copy
        // above whenever both are present, which is the normal case.
        if !tapped.isEmpty {
            configured.append(StationEntity(id: tapped, name: "", mode: "", lines: []))
        }
        // An unconfigured widget contributes nothing, so a home screen of
        // nothing but legacy widgets still has to reach the legacy board.
        if configured.isEmpty { configured.append(nil) }

        var seen = Set<String>()
        var targets: [RefreshTarget] = []
        for station in configured {
            // Resolved through the same reader the RENDERER uses, so a refresh
            // can never target a board other than the one on screen. `seen` then
            // collapses two widgets deliberately placed on one station into a
            // single fetch.
            let board = AppGroupStorage.shared.readWidgetData(for: station)
            // Nothing to ask the API for: any of the four empty states, or a
            // tracked station whose payload has not been written yet, whose
            // feeds live in that payload. Both must be skipped BEFORE the legacy
            // fallback below — those flat keys belong to whichever board leads
            // the home screen, so using them here would fetch one station and
            // write it under another's key. Same predicate as the timeline
            // provider's staleness guard; see `WidgetData.isFetchable`.
            guard board.isFetchable else { continue }
            guard seen.insert(board.stationId).inserted else { continue }
            // `isFetchable` has already established that an empty `feeds` means
            // the legacy board, so this no longer has to re-test the station id.
            let feeds = board.feeds.isEmpty
                ? (legacyFeed(d).map { [$0] } ?? [])
                : board.feeds
            guard !feeds.isEmpty else { continue }
            // A station closure (I12-13): never fetch a board the notice hides,
            // or this refresh would put a closed board's trains straight back on
            // the widget. All of them hidden is a closed station: nothing to ask.
            let notice = board.activeNotice(at: Date())
            let open = feeds.filter { !(notice?.hides($0) ?? false) }
            guard !open.isEmpty else {
                trace("skip \(board.stationId) closed")
                continue
            }
            // A rail board the app paused (its flag is off for this phone or
            // account): the backend may still answer, and a fetch would put
            // live trains back. Only the app lifts it (code review, 2026-12-25).
            if board.railPaused?.byApp == true {
                trace("skip \(board.stationId) paused by the app")
                continue
            }
            targets.append(RefreshTarget(
                stationId: board.stationId, feeds: open,
                mode: board.mode, groups: board.groups,
                railPicked: board.railPicked
            ))
        }
        return targets
    }

    /// The widgets currently on the home screen.
    ///
    /// The completion-handler form, bridged, rather than the `async`
    /// `currentConfigurations()` — that one is **iOS 18+** and this extension
    /// deploys to 17. An empty array on failure is the right answer: the caller
    /// falls back to refreshing the tapped station alone, so a refusal here
    /// costs the other widgets their update rather than breaking the tap.
    private static func installedWidgets() async -> [WidgetInfo] {
        await withCheckedContinuation { continuation in
            WidgetCenter.shared.getCurrentConfigurations { result in
                continuation.resume(returning: (try? result.get()) ?? [])
            }
        }
    }

    /// Raised from 3 now that the fetches are concurrent: the old cap existed
    /// because serial requests spent the intent's window linearly, and that is
    /// no longer how this behaves. What it still bounds is fan-out at TfL and
    /// peak memory in an extension with a hard ceiling, so it stays — a dozen
    /// covers several stations including bus hubs with lettered poles.
    ///
    /// The cap TRUNCATES rather than failing, and a board whose naptans fall
    /// outside it is skipped whole by the loop above rather than written short.
    private static let maxNaptansPerRefresh = 12

    /// The single (line, direction) the pre-multi-station keys describe.
    ///
    /// Only reachable from a widget with no configured station — one added
    /// before this build, or one whose station has been deleted. Kept because
    /// dropping it would silently turn that widget's refresh button into a
    /// no-op with nothing on screen to explain why.
    private static func legacyFeed(_ d: UserDefaults) -> BoardFeed? {
        guard let station = d.string(forKey: AppGroupKeys.stationId), !station.isEmpty,
              let line = d.string(forKey: AppGroupKeys.lineName), !line.isEmpty
        else { return nil }
        return BoardFeed(station: station, line: line,
                         direction: d.string(forKey: AppGroupKeys.direction) ?? "")
    }

    /// Freshly-fetched rows re-associated with the blocks KMP built.
    ///
    /// ## Why this reuses rather than rebuilds
    /// The extension cannot call `MultiLineBoardProcessor`, so every rule that
    /// makes a board a board — which key to group on, unassigned platforms last,
    /// the user's pin, their chosen sort, the header wording — is unavailable
    /// here. Re-deriving any of it would be a second implementation in a
    /// language that cannot be tested against the first, and it would show as
    /// the board rearranging itself when the user taps refresh.
    ///
    /// So the only thing this decides is which rows belong to which key. The
    /// KEY it groups on is the one fact it genuinely holds — the naptan each
    /// payload came from, and the platform string on each row. Everything else
    /// is looked up in what KMP last wrote.
    ///
    /// A key with no previous block is a platform that has appeared since the
    /// last push (a diverted train, a platform opening for the evening). It is
    /// kept — dropping it would silently lose departures — and appended AFTER
    /// the known blocks, with the backend's own platform label as its header.
    /// That label is backend-owned text, not a header assembled here, so it
    /// cannot disagree with KMP about wording; it is only ever less complete,
    /// and only until the next push replaces it.
    private static func regroup(_ perNaptan: [(naptan: String, rows: [DepartureRow])],
                                isBus: Bool,
                                reusing previous: [BoardGroup]) -> [BoardGroup] {
        var rowsByKey: [String: [DepartureRow]] = [:]
        var arrivalOrder: [String] = []
        for (naptan, rows) in perNaptan {
            for row in rows {
                // The one grouping rule this side gets to state, and it mirrors
                // `MultiLineBoardProcessor.groupKeyFor` exactly: buses by pole,
                // everything else by platform.
                let key = isBus ? naptan : row.platform
                if rowsByKey[key] == nil { rowsByKey[key] = []; arrivalOrder.append(key) }
                rowsByKey[key]?.append(row)
            }
        }
        guard !rowsByKey.isEmpty else { return [] }

        let known = previous.map(\.key)
        let ordered = known.filter { rowsByKey[$0] != nil }
            + arrivalOrder.filter { !known.contains($0) }
        let headers = Dictionary(previous.map { ($0.key, $0) }, uniquingKeysWith: { first, _ in first })

        return ordered.compactMap { key in
            guard let rows = rowsByKey[key] else { return nil }
            // Arrival order within the block, capped at the same reserve depth
            // KMP writes. Null targets sink last rather than posing as 0-min.
            let sorted = rows
                .sorted { ($0.targetEpochMs ?? .greatestFiniteMagnitude)
                        < ($1.targetEpochMs ?? .greatestFiniteMagnitude) }
                .prefix(perPlatformCap)
            let prior = headers[key]
            return BoardGroup(
                key: key,
                header: prior?.header ?? sorted.first?.platform ?? "",
                // The shortening ladder travels with the header, so a refreshed
                // board keeps fitting the same way a pushed one does. A block
                // with no prior has no ladder either — `BoardGroup` falls back
                // to the single full rung, which is the honest answer when the
                // only text available is the backend's raw platform label.
                headerVariants: prior?.headerVariants ?? [],
                label: prior?.label ?? sorted.first?.platform ?? "",
                // Recomputed rather than inherited: a platform genuinely gains
                // and loses lines between fetches, and a stale `true` would put
                // a prefix on every row of what is now a single-line platform.
                mixesLines: BoardGroup.mixesLines(Array(sorted)),
                isBus: isBus,
                rows: Array(sorted)
            )
        }
    }

    /// Patch the refreshed blocks, rows and timestamp into one station's stored
    /// board, leaving every other field exactly as KMP wrote it.
    ///
    /// A read-modify-write of the JSON rather than a rewrite: identity (name,
    /// mode, feeds, line) is the app's to own, and this process cannot
    /// reconstruct it — it has no SQLite and no idea what the user tracks. Any
    /// field it failed to copy back would silently vanish from the board.
    ///
    /// Only `groups` is written. The flat `predictions` array is not part of a
    /// configured station's board any more — see `WidgetBoard.predictions`.
    /// Any stale copy left by an older build is dropped here rather than
    /// updated, so a board cannot carry two descriptions of itself.
    /// Returns whether the board was actually rewritten — every failure here is
    /// silent otherwise, and the caller reports the outcome to the user.
    @discardableResult
    private static func writeBack(_ d: UserDefaults, stationId: String,
                                  groups: String, at now: TimeInterval,
                                  rail: Bool = false, coversUntilMs: Double? = nil) -> Bool {
        let key = AppGroupKeys.board(stationId)
        guard let raw = d.string(forKey: key),
              let data = raw.data(using: .utf8),
              var object = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any],
              let blocks = (try? JSONSerialization.jsonObject(with: Data(groups.utf8))) as? [Any]
        else { return false }
        // Never over a pause the app wrote: only the app lifts it.
        if rail, let paused = object["railPaused"] as? [String: Any], (paused["byApp"] as? Bool) == true {
            return true
        }
        object["groups"] = blocks
        object.removeValue(forKey: "predictions")
        object["lastUpdated"] = Int(now)
        if rail {
            // The backend answered, so National Rail is on: no longer paused.
            // A board the app wrote paused has no strip; it gets the credit
            // back (their licence asks for it beside live data) until the app
            // writes the station's own message.
            object.removeValue(forKey: "railPaused")
            if ((object["status"] as? String) ?? "").isEmpty {
                object["status"] = railCredit
            }
            // From this fetch, never kept from an older one: a board that no
            // longer says how far it goes claims nothing about the night.
            if let coversUntilMs {
                object["railCoversUntilMs"] = Int64(coversUntilMs)
            } else {
                object.removeValue(forKey: "railCoversUntilMs")
            }
        }
        guard let out = try? JSONSerialization.data(withJSONObject: object),
              let string = String(data: out, encoding: .utf8) else { return false }
        d.set(string, forKey: key)
        return true
    }

    // MARK: - Payload mapping (mirror of SyncPredictionsUseCase steps 1-5)

    /// Wire shape of GET /api/v1/stations/predictions/:naptanId — the same
    /// `PredictionsPayload` schema the FCM topic delivers, so one mapper serves both.
    private struct PredictionsResponse: Decodable {
        struct Line: Decodable { let dirs: [String: Direction]? }
        struct Direction: Decodable { let preds: [Pred]? }
        struct Pred: Decodable {
            let displayName: String?
            let platform: String?
            let eta: String?
            let stopLetter: String?
            /// Naptan of the train's destination. Decoded because the board's
            /// filter matches on THIS, never on the display name — the route
            /// sequence says "Hammersmith (Dist&Picc Line)" where a prediction
            /// says "Hammersmith".
            let destId: String?
            /// Which branch the train takes, when TfL labels one. ABSENT for
            /// nearly every service; absent means "cannot narrow, show it".
            let viaKey: String?
            // National Rail (backend CONTRACT §4); absent on every TfL prediction.
            let std: String?
            let status: String?
            let expected: String?
            let uncertain: Bool?
            let reason: String?
            let `operator`: String?
            let operatorCode: String?
            let coaches: Int?
            let serviceType: String?
            let callsAt: [String]?
            let destinations: [RailDestination]?
            let lineHint: String?
            let circular: Bool?
            let serviceId: String?
            /// A train with no end and no calling point of ours but with stops
            /// (a Eurostar) is judged, not let through, by the filter
            /// (`RailFilter.matches`, 2026-12-18); an actual time at one of them
            /// means it has left (`RailTick.hasLeft`).
            let stops: [RailStopDetail]?

            /// The rail detail, or nil for a TfL prediction. Twin of Kotlin `RailInfo.from`.
            var railDetail: RailDetail? {
                guard std != nil || status != nil else { return nil }
                return RailDetail(
                    stdMs: WidgetRefreshService.parseTargetEpochMs(std).map(Double.init),
                    status: status?.uppercased(),
                    expectedMs: WidgetRefreshService.parseTargetEpochMs(expected).map(Double.init),
                    uncertain: uncertain ?? false, reason: reason, operator: `operator`,
                    operatorCode: operatorCode, coaches: coaches.flatMap { $0 > 0 ? $0 : nil },
                    serviceType: serviceType?.lowercased(), callsAt: callsAt ?? [],
                    destinations: (destinations ?? []).filter { !$0.id.isEmpty },
                    lineHint: lineHint, circular: circular ?? false, serviceId: serviceId ?? "",
                    stops: stops)
            }
        }
        let lines: [String: Line]?
        /// National Rail: up to when the board is complete (CONTRACT §4). Absent on TfL.
        let coversUntil: String?
    }


    /// Every tracked (line, direction) at ONE naptan, merged — ungrouped and
    /// unsorted, in payload order.
    ///
    /// Takes a LIST because a widget is configured with a station and a station
    /// can track several lines both ways — the same merge KMP does in
    /// `IosWidgetManager.buildBoard`. Deduplication spans the whole list, so a
    /// train appearing under two of the user's feeds is one row.
    ///
    /// Grouping and ordering deliberately do NOT happen here: they need the
    /// naptan these rows came from (the bus group key) and the blocks KMP
    /// already built, neither of which is in scope. See [regroup].
    private static func mapPayload(_ payload: PredictionsResponse, feeds: [BoardFeed]) -> [DepartureRow]? {
        guard let lines = payload.lines else { return nil }

        var seen = Set<String>()
        var mapped: [DepartureRow] = []
        for feed in feeds {
            // Case-insensitive line then direction lookup, matching the Kotlin
            // fallback chain (the API is not consistent about casing).
            let lineKey = feed.line.lowercased()
            guard let line = lines[lineKey]
                    ?? lines.first(where: { $0.key.lowercased() == lineKey })?.value
            else { continue }

            let dirs = line.dirs ?? [:]
            let dirKey = feed.direction.lowercased()
            let preds = (dirs[feed.direction] ?? dirs[dirKey]
                         ?? dirs.first(where: { $0.key.lowercased() == dirKey })?.value)?.preds ?? []
            // The feed is the ONLY thing that knows which line these belong to —
            // the payload is keyed by line but the rows come out of it flat, and
            // once merged there is nothing left to tell a Circle train from an
            // H&C one at the same platform. Stamping here is what lets a
            // refreshed board keep the prefixes a pushed one shows; without it
            // they would vanish on every refresh tap.
            // Narrow to this board's filter before mapping.
            //
            // FAILS OPEN, exactly as SqlStorage.getPredictions does: if the
            // filter currently matches nothing, show the unfiltered list rather
            // than an empty widget. A widget has no empty state to explain
            // itself with, so a filter matching nothing would read as "no trains
            // at all" — indistinguishable from a genuinely dead line.
            if RailTick.isRail(line: feed.line) {
                // "Calling at", not TfL's destination closure; fails open the same way.
                let allowed = Set(feed.destinationIds)
                let kept = preds.filter {
                    RailTick.admits(destId: $0.destId, rail: $0.railDetail, allowed: allowed,
                                    hasStops: !($0.stops ?? []).isEmpty, endsOnly: feed.railEndsOnly)
                }
                mapRailRows(kept.isEmpty ? preds : kept, into: &mapped, seen: &seen)
                continue
            }
            let kept = preds.filter { feed.admits(destId: $0.destId, viaKey: $0.viaKey) }
            mapRows(kept.isEmpty ? preds : kept,
                    into: &mapped, seen: &seen, lineShort: feed.lineShort)
        }
        return mapped
    }

    private static func mapRows(_ preds: [PredictionsResponse.Pred],
                                into mapped: inout [DepartureRow],
                                seen: inout Set<String>,
                                lineShort: String) {
        for p in preds {
            let target = parseTargetEpochMs(p.eta)
            // "Unknown" is legacy for an unassigned stop; everything else is
            // backend-owned and passed through verbatim (see the platform
            // note in SyncPredictionsUseCase).
            let rawPlatform = p.platform ?? ""
            let platform = rawPlatform.caseInsensitiveCompare("Unknown") == .orderedSame ? "" : rawPlatform
            let destination = formatDestination(p.displayName ?? "")

            // Dedupe on absolute arrival time, not the label — two trains in
            // the same minute bucket are distinct rows.
            //
            // Keyed on the LINE as well, because `seen` is shared across every
            // feed this refresh walks: two routes calling at one pole can share
            // a destination, and a key blind to the route silently dropped one
            // of them. The KMP-side dedupe in `SyncPredictionsUseCase` needs no
            // such term — it runs per feed, so a collision there is genuinely
            // TfL returning the same service twice.
            let key = "\(lineShort)_\(destination)_\(platform)_\(target.map(String.init) ?? (p.eta ?? ""))"
            if seen.contains(key) { continue }
            seen.insert(key)

            mapped.append(DepartureRow(
                destination: destination,
                platform: platform,
                // Placeholder only: `ticked(at:)` overwrites this from
                // targetEpochMs before anything renders.
                eta: "",
                isDue: false,
                stopLetter: p.stopLetter,
                targetEpochMs: target.map(Double.init),
                lineShort: lineShort
            ))
        }
    }

    /// Rail rows: the full destination (no TfL 25-character trim; "Portsmouth
    /// Harbour & Southampton Central" is one train), deduped on Darwin's
    /// service id so two trains to Reading in the same minute stay two rows.
    private static func mapRailRows(_ preds: [PredictionsResponse.Pred],
                                    into mapped: inout [DepartureRow],
                                    seen: inout Set<String>) {
        for p in preds {
            let detail = p.railDetail
            let target = parseTargetEpochMs(p.eta)
            let destination = (p.displayName ?? "").trimmingCharacters(in: .whitespaces)
            let platform = (p.platform ?? "").trimmingCharacters(in: .whitespaces)
            let key = detail?.serviceId.flatMap { $0.isEmpty ? nil : "rail_\($0)" }
                ?? "rail_\(destination)_\(platform)_\(target.map(String.init) ?? (p.eta ?? ""))"
            if !seen.insert(key).inserted { continue }
            mapped.append(DepartureRow(
                destination: destination, platform: platform, eta: "", isDue: false, stopLetter: nil,
                targetEpochMs: target.map(Double.init), lineShort: "", rail: detail))
        }
    }

    /// A rail board is a block a page (Kotlin `RailPages.widgetPages`): one a
    /// company, busiest first, or one a direction where one company runs. A
    /// refresh keeps KMP's pages, headers and order, and puts each fresh train
    /// on the page it was on, else its company's page, else the page of a train
    /// to the same place. A train none of those place waits for the app's next
    /// write: most likely it is a company the station is not showing. With no
    /// pages yet (the board was empty or paused), one "Departures" block.
    private static func regroupRail(_ perNaptan: [(naptan: String, rows: [DepartureRow])],
                                    reusing previous: [BoardGroup],
                                    picked: [String] = []) -> [BoardGroup] {
        func company(_ row: DepartureRow) -> String {
            (row.rail?.operatorCode ?? "").trimmingCharacters(in: .whitespaces).uppercased()
        }
        // "Trains to show", matched as Kotlin's `RailOperators.picked` matches
        // it. A train of any other company stays off, even on an empty board
        // with no pages to go by (code review, 2026-12-22).
        let wanted = Set(picked.map { $0.trimmingCharacters(in: .whitespaces).uppercased() })
        let rows = perNaptan.flatMap(\.rows).filter { wanted.isEmpty || wanted.contains(company($0)) }
        // No train: the empty "Departures" block KMP writes, not no groups, which
        // the reader takes for an old board (code review, 2026-12-27).
        guard !rows.isEmpty else {
            return [BoardGroup(key: "all", header: "Departures", headerVariants: [], label: "",
                               mixesLines: false, isBus: false, rows: [])]
        }
        // Trains past the cap: no page can then say its last train is the last.
        let cut = rows.count > RailTick.rowCap
        let sorted = Array(rows.sorted {
            ($0.rail?.stdMs ?? $0.targetEpochMs ?? .greatestFiniteMagnitude)
                < ($1.rail?.stdMs ?? $1.targetEpochMs ?? .greatestFiniteMagnitude)
        }.prefix(RailTick.rowCap))

        func one(_ prior: BoardGroup?) -> [BoardGroup] {
            [BoardGroup(
                key: prior?.key ?? "all", header: prior?.header ?? "Departures",
                headerVariants: prior?.headerVariants ?? [], label: prior?.label ?? "",
                mixesLines: false, isBus: false, rows: sorted)]
        }
        // Only the empty board's "Departures" block: nothing to place by.
        let pages = previous.filter { !($0.key == "all" && $0.rows.isEmpty) }
        guard !pages.isEmpty else { return one(previous.first) }

        let catchAll = pages.firstIndex { $0.key == "all" }
        var byService: [String: Int] = [:]
        var byPlace: [String: Int] = [:]
        var byCompany: [String: Int] = [:]
        for (i, page) in pages.enumerated() {
            if page.key.hasPrefix("co:") { byCompany[String(page.key.dropFirst(3)).uppercased()] = i }
            for row in page.rows {
                if let id = row.rail?.serviceId, !id.isEmpty, byService[id] == nil { byService[id] = i }
                if byPlace[row.destination] == nil { byPlace[row.destination] = i }
            }
        }
        var buckets = Array(repeating: [DepartureRow](), count: pages.count)
        for row in sorted {
            let id = row.rail?.serviceId ?? ""
            let code = company(row)
            // On company pages a train goes on its own company's page or none:
            // by its destination, a Southern train to Brighton landed under the
            // Thameslink mark. A company with no page yet waits for the app.
            let place = byCompany.isEmpty ? byPlace[row.destination] : nil
            guard let i = (id.isEmpty ? nil : byService[id]) ?? byCompany[code] ?? place ?? catchAll,
                  buckets[i].count < perPage else { continue }
            buckets[i].append(row)
        }
        let groups = pages.enumerated().compactMap { i, page -> BoardGroup? in
            buckets[i].isEmpty ? nil : BoardGroup(
                key: page.key, header: page.header, headerVariants: page.headerVariants,
                label: page.label, mixesLines: false, isBus: false, rows: buckets[i],
                // Still every train of the page only while the page is not full:
                // a full one may have been cut, and then its last is not the last.
                railComplete: page.railComplete && buckets[i].count < perPage && !cut)
        }
        // Trains, but none placed: better one list than an empty board.
        return groups.isEmpty ? one(nil) : groups
    }

    /// The most trains a page holds: Kotlin's `RailPages.MOST_TRAINS`.
    private static let perPage = 12

    private static let isoFormatter: ISO8601DateFormatter = {
        let f = ISO8601DateFormatter()
        // TfL timestamps carry fractional seconds; without this option the
        // parse returns nil and every row silently loses its target.
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return f
    }()

    private static let isoFormatterNoFraction = ISO8601DateFormatter()

    static func parseTargetEpochMs(_ iso: String?) -> Int64? {
        guard let iso, !iso.isEmpty else { return nil }
        let date = isoFormatter.date(from: iso) ?? isoFormatterNoFraction.date(from: iso)
        guard let date else { return nil }
        return Int64(date.timeIntervalSince1970 * 1000)
    }

    /// Mirror of StationlyFormatters.formatDestination.
    static func formatDestination(_ name: String) -> String {
        let clean = name
            .replacingOccurrences(of: " Underground Station", with: "")
            .replacingOccurrences(of: " DLR Station", with: "")
            .replacingOccurrences(of: " Rail Station", with: "")
            .trimmingCharacters(in: .whitespaces)
        return clean.count > 25 ? String(clean.prefix(22)) + "..." : clean
    }
}
