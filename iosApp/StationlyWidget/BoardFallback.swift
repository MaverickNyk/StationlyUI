import Foundation

// ─────────────────────────────────────────────────────────────────────────────
// MARK: - Why a board has nothing on it
//
// The widget's half of `core/util/BoardFallback.kt`, and the split is the same
// one `headerVariants` uses:
//
//     KMP decides the WORDS. This decides WHICH ONE.
//
// ## Why the choice has to happen here
// WidgetKit builds an hour of entries in one pass, and the correct message
// MOVES inside that hour. A board becomes "Live updates paused" six minutes
// after its payload lands, and "Service ended for tonight" at midnight — both
// on entries archived long before either moment. A finished string resolved by
// the app would be frozen onto every one of them.
//
// So the app publishes the table (`AppGroupKeys.boardFallback`) and this reads
// the render clock. Nothing here invents a sentence; the strings below are the
// last-resort copy for a device whose app has not written the table yet, and
// they are transcribed from `BoardFallbackDefaults` rather than written fresh.
//
// ## What this replaced
// One hardcoded line — "No departures right now" — for every situation the app
// distinguishes. So at 02:00 the home board said "Service ended for tonight ·
// Back in the morning" and the widget for the same station, in the same second,
// said the trains merely happened not to be running.
// ─────────────────────────────────────────────────────────────────────────────

/// The situations an empty board can be in. Mirrors `BoardFallbackKind`.
///
/// Raw values are the Kotlin enum's `name`, because that is what crosses the App
/// Group. Deliberately not ordinals: a kind inserted in the middle would
/// silently re-map every message on a device whose widget had not been rebuilt.
enum BoardFallbackKind: String {
    case offline      = "OFFLINE"
    case signalLost   = "SIGNAL_LOST"
    case disrupted    = "DISRUPTED"
    case lateNight    = "LATE_NIGHT"
    case earlyMorning = "EARLY_MORNING"
    case noUpcoming   = "NO_UPCOMING"
    case connecting   = "CONNECTING"
    /// National Rail switched off from the backend (`nationalRail.enabled`).
    /// The widget's own: its words travel on the board (`WidgetRailPaused`),
    /// not in the published table.
    case railPaused   = "RAIL_PAUSED"
}

/// One resolved message: a title, and the detail under it.
struct BoardFallbackCopy: Decodable, Equatable {
    let title: String
    var detail: [String] = []

    /// The detail as one line, which is what a departure cell can hold.
    ///
    /// The FIRST line, not all of them joined. Only DISRUPTED has more than one
    /// ("No departures expected here" / "We'll update as things change"), where
    /// the home board draws two rows and a widget has one cell. Joining them
    /// produced a 58-character string in a cell that holds about 55 at full
    /// size, so it shrank and then truncated — losing the tail of the second
    /// half while making the first half harder to read, which is the worst of
    /// both. The first line is the substantive one in the only case where there
    /// is a choice.
    var detailLine: String { detail.first ?? "" }
}

/// Roundel tints per transport mode, as the app resolved them.
///
/// Transcribed defaults, reached only on a device whose app has not published a
/// table yet. Mirrors Kotlin `LinePalette.DEFAULT_MODES`.
struct ModePalette: Equatable {
    var colors: [String: String] = [
        "tube": "#DC241F", "underground": "#DC241F", "bus": "#DC241F",
        "dlr": "#00A4A7", "overground": "#EE7C0E",
        "elizabeth": "#6950A1", "elizabeth-line": "#6950A1", "tram": "#84B817",
    ]
    var fallback: String = "#DC241F"

    static let compiled = ModePalette()

    /// The hex for a mode, never nil — an unmapped mode gets the fallback.
    ///
    /// Deliberately returns a STRING, not a `Color`. This file is the widget's
    /// mirror of `core/util/BoardFallback.kt` and imports Foundation only; the
    /// colour parse lives with the rest of the palette in `WidgetTheme`, which
    /// is the file that already owns SwiftUI types.
    func hex(for mode: String) -> String {
        colors[mode.lowercased()] ?? fallback
    }
}

/// How the board counts down, as the app resolved it.
///
/// Split out of the table so the tick layer takes what it uses and nothing else:
/// `ticked(at:)` runs per timeline entry and has no business holding a copy
/// dictionary. Mirrors Kotlin `BoardPolicy` — change one, change both.
struct BoardTickPolicy: Equatable {
    var departedGraceMs: Double = 30_000
    var retentionMinAgeMs: Double = 60_000
    var departedLabel: String = "Gone"
    /// National Rail: payload age past which a row claims no status. The widget's
    /// age, Kotlin `BoardPolicy.railWidgetStatusMaxAgeMs` (25 minutes since
    /// 2026-12-26: the Syncer sends an unchanged rail board to phones only every
    /// 15), written by the app under this name.
    var railStatusMaxAgeMs: Double = 1_500_000
    /// National Rail: grace a train keeps past its time once the data is stale.
    var railStaleDepartedGraceMs: Double = 120_000
    /// National Rail: how long after a sync the feed alone decides that a train
    /// has gone; after it the clock does. Kotlin `BoardPolicy.railFeedTrustMs`.
    var railFeedTrustMs: Double = 150_000

    /// What ships in the binary, and what an unpublished table falls back to.
    static let compiled = BoardTickPolicy()
}

/// The two boundaries of the "ago" chronometer's colour ladder.
///
/// `freshMs` is deliberately the same number as `BoardTickPolicy.retentionMinAgeMs`:
/// the timer going grey and the rows going "Gone" are one statement about one
/// payload. Kotlin's `BoardPolicyStore.resolve` is what keeps the pair together
/// when only one of them is served.
struct StaleLadder: Equatable {
    var freshMs: Double = 60_000
    var staleMs: Double = 180_000
    /// National Rail's own, longer ladder (Kotlin `BoardPolicy.railFreshMs`,
    /// `railStaleMs`): its boards are checked every 2 to 10 minutes and reach
    /// phones unchanged only every 15, so TfL's pair would show them red.
    var railFreshMs: Double = 900_000
    var railStaleMs: Double = 2_400_000

    /// The pair for a board: rail's own for a National Rail board.
    func bounds(rail: Bool) -> (fresh: Double, stale: Double) {
        rail ? (railFreshMs, railStaleMs) : (freshMs, staleMs)
    }

    static let compiled = StaleLadder()
}

/// The published table: every message, and the thresholds that select between
/// them.
struct BoardFallbackTable: Decodable {
    var copy: [String: BoardFallbackCopy] = [:]
    var signalLostMin: Int = 6
    /// Minutes past LOCAL midnight. See the note on the Kotlin type for why
    /// these cross as integers rather than as "HH:mm".
    var lateNightStartMin: Int = 0
    var lateNightEndMin: Int = 270
    var earlyMorningEndMin: Int = 360

    // ── Board policy ───────────────────────────────────────────────────────
    //
    // The tick rules, riding along with the copy because they come from the same
    // home-config map, are published by the same function and are read at the
    // same moment — once per timeline build. Kotlin's `WidgetFallbackTable`
    // carries the matching fields; `BoardPolicy` in `core/config` is where each
    // one is argued.
    //
    // Defaulted like everything else here, so an extension running against a
    // table published before these existed keeps the compiled values rather than
    // decoding to zeros — a `departedGraceMs` of 0 would shed every train the
    // instant it was due.
    var departedGraceMs: Double = 30_000
    var retentionMinAgeMs: Double = 60_000
    var departedLabel: String = "Gone"
    var freshMs: Double = 60_000
    var staleMs: Double = 180_000
    // Optional, unlike the fields above. The synthesised decoder does not use
    // property defaults: a missing non-optional key fails the WHOLE table (it
    // then falls back to `BoardFallbackTable()`), and a table published by an
    // app build from before National Rail lacks these two keys.
    var railStatusMaxAgeMs: Double?
    var railStaleDepartedGraceMs: Double?
    var railFeedTrustMs: Double?
    /// National Rail's "ago" ladder (Kotlin `BoardPolicy.railFreshMs`). Optional:
    /// tables from builds before 2026-12-26 lack them.
    var railFreshMs: Double?
    var railStaleMs: Double?
    /// How long a widget that turns its own pages shows each one, from Kotlin
    /// `BoardPolicy.widgetTurnMs` (served `board.widget.turnMs`). Optional for
    /// the same reason as the two above: older tables lack it.
    var widgetTurnMs: Double?
    /// National Rail: the words for a board's silences, by served key
    /// (`board.rail.wait` and the rest; Kotlin `RailQuiet.KEYS`). Optional, as
    /// above: a table from an app build before them has none, and the
    /// extension then uses `RailQuiet`'s own.
    var railCopy: [String: String]?

    /// [widgetTurnMs] in seconds, held to what the app itself allows (4 to 60).
    var turnSeconds: TimeInterval {
        min(max((widgetTurnMs ?? 8_000) / 1000, 4), 60)
    }

    /// What a widget says when it has no board to draw for a CONFIGURATION
    /// reason, keyed by `WidgetData.EmptyReason`'s state name.
    ///
    /// Separate from `copy` above, which covers a board that exists and is empty.
    /// These four cover a widget with no board at all. They ride the same table
    /// — one publish, one decode, one read per timeline build — but stay a
    /// separate map so a board state can never answer for a configuration one.
    var configCopy: [String: BoardFallbackCopy] = [:]

    /// Roundel tint per transport mode, as `#RRGGBB`, from Kotlin `LinePalette`.
    ///
    /// The widget draws the same roundel as the board's station strip, so it has
    /// to be the same table. `WidgetTheme.modeColor` used to hold its own copy of
    /// these five values — the fourth in the app.
    var modeColors: [String: String] = [:]
    /// Tint for a mode nobody has mapped. TfL corporate red.
    var modeColorDefault: String = "#DC241F"

    /// The mode palette, or the compiled one when no table has been published.
    var palette: ModePalette {
        ModePalette(colors: modeColors, fallback: modeColorDefault)
    }

    /// The copy for one configuration state, falling through to the compiled
    /// words when the app has not published a table yet.
    func config(for state: String) -> BoardFallbackCopy {
        configCopy[state] ?? Self.configDefaults[state]
            ?? BoardFallbackCopy(title: "", detail: [])
    }

    /// Transcribed from Kotlin `WidgetStateCopy`, which is also where the wording
    /// rules behind them are argued. Reached only on a device whose app has never
    /// written the table — a fresh install, or a widget added before the app was
    /// first opened, which is precisely when `needsStation` is most likely.
    static let configDefaults: [String: BoardFallbackCopy] = [
        "SIGNED_OUT":    BoardFallbackCopy(title: "Signed out",      detail: ["Open Stationly to sign in"]),
        "NO_STATIONS":   BoardFallbackCopy(title: "No stations yet", detail: ["Open Stationly to add one"]),
        "NEEDS_STATION": BoardFallbackCopy(title: "Choose a station",
                                           detail: ["Touch and hold, then tap Edit Widget"]),
        "REMOVED":       BoardFallbackCopy(title: "Station removed",
                                           detail: ["Not in your stations. Touch and hold, then tap Edit Widget"]),
    ]

    /// The tick rules alone, for the layer that only needs those.
    var tickPolicy: BoardTickPolicy {
        BoardTickPolicy(departedGraceMs: departedGraceMs,
                        retentionMinAgeMs: retentionMinAgeMs,
                        departedLabel: departedLabel,
                        railStatusMaxAgeMs: railStatusMaxAgeMs ?? BoardTickPolicy.compiled.railStatusMaxAgeMs,
                        railStaleDepartedGraceMs: railStaleDepartedGraceMs
                            ?? BoardTickPolicy.compiled.railStaleDepartedGraceMs,
                        railFeedTrustMs: railFeedTrustMs ?? BoardTickPolicy.compiled.railFeedTrustMs)
    }

    /// The freshness ladder alone, for the "ago" chronometer.
    var staleLadder: StaleLadder {
        StaleLadder(freshMs: freshMs, staleMs: staleMs,
                    railFreshMs: railFreshMs ?? StaleLadder.compiled.railFreshMs,
                    railStaleMs: railStaleMs ?? StaleLadder.compiled.railStaleMs)
    }

    // ── Last resort ──
    //
    // Reached on a device whose app has not written the table yet: a fresh
    // install whose first board write has not run, or a widget added before the
    // app was ever opened. Transcribed from `BoardFallbackDefaults`, and the
    // ONLY copy in this target — everything else renders what it is handed.
    //
    // They are the strings the app itself would show in the same state, so the
    // worst case is that the two surfaces agree on slightly older wording, not
    // that they disagree.
    static let fallbackDefaults: [BoardFallbackKind: BoardFallbackCopy] = [
        .offline:      BoardFallbackCopy(title: "Offline", detail: ["Catching up when you're back"]),
        .signalLost:   BoardFallbackCopy(title: "Live updates paused", detail: ["Last refresh {age} ago"]),
        .disrupted:    BoardFallbackCopy(title: "Service disrupted", detail: ["No departures expected here"]),
        .lateNight:    BoardFallbackCopy(title: "Service ended for tonight", detail: ["Back in the morning"]),
        .earlyMorning: BoardFallbackCopy(title: "Service starting soon", detail: ["First departures incoming"]),
        .noUpcoming:   BoardFallbackCopy(title: "Nothing departing right now", detail: ["Watching for the next one"]),
        .connecting:   BoardFallbackCopy(title: "Connecting", detail: ["Live data starting up"]),
        .railPaused:   BoardFallbackCopy(title: WidgetRailPaused.compiled.title, detail: [WidgetRailPaused.compiled.detail]),
    ]

    func copy(for kind: BoardFallbackKind) -> BoardFallbackCopy {
        copy[kind.rawValue] ?? Self.fallbackDefaults[kind]
            ?? BoardFallbackCopy(title: "", detail: [])
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// MARK: - Choosing the row
// ─────────────────────────────────────────────────────────────────────────────

/// What an empty board should say, and how stale its "ago" timer should look.
struct BoardFallbackResult: Equatable {
    let kind: BoardFallbackKind
    let title: String
    let detail: String

    /// The chronometer's boundaries, carried from the published table.
    ///
    /// Here rather than read from the table at the view, because the view has
    /// the result and not the table — and because this type already answers
    /// `freshnessMatters`, which is the same question one level up.
    let staleLadder: StaleLadder

    /// Whether the freshness colour ladder applies to the "ago" timer.
    ///
    /// False while the network is CLOSED, and that is the whole point of
    /// carrying it: after the last train nothing fetches, by design, so the
    /// timer legitimately climbs into hours and its red says "something is
    /// wrong" about a board that is behaving exactly as intended. The reading
    /// stays — it is true and it costs nothing — but it stops raising an alarm
    /// nobody can act on. See `LiveAgo.staleColor`.
    var freshnessMatters: Bool { kind != .lateNight && kind != .earlyMorning && kind != .railPaused }

    /// Nothing is being updated, so the footer says so in place of the
    /// "ago" timer (Android: the chronometer stopped on "Paused").
    var footerWord: String? = nil
}

/// Resolves the message for one board, across a whole timeline.
///
/// ## A value, built once per timeline, asked once per entry
/// A batch is up to ~20 entries built from ONE payload, and almost everything
/// this needs is a property of that payload rather than of the entry: the
/// status string, whether a sync has ever landed, and when. Only the clock and
/// the row count move. Built as a free function it re-split the status string
/// and re-read the table for every entry, inside the archiving pass that stands
/// between a tap and the pixels.
///
/// So the invariants are taken apart once here, and [result(hasDepartures:at:)]
/// is the only thing that runs per entry.
struct BoardFallbackResolver {
    private let table: BoardFallbackTable
    /// The payload's line status, split ONCE. `ticked(at:)` re-derives rows and
    /// leaves this untouched, so it is the same string for every entry.
    private let status: StatusParts
    private let lastUpdated: Date
    private let hasTimestamp: Bool
    /// National Rail: the strip carries a station message or the credit, not
    /// a line status, so it never makes the board "disrupted".
    private let isRail: Bool
    private let railPaused: WidgetRailPaused?
    /// Up to when a rail board is complete, for its own empty message.
    private let railCoversUntilMs: Double?

    init(_ data: WidgetData, table: BoardFallbackTable) {
        self.table = table
        self.status = StatusParts(data.status)
        self.lastUpdated = data.lastUpdated
        self.hasTimestamp = data.hasTimestamp
        self.isRail = RailTick.isRail(mode: data.mode, line: data.lineName)
        self.railPaused = data.railPaused
        self.railCoversUntilMs = data.railCoversUntilMs
    }

    /// The message for a board with no departures, or nil if it has some.
    ///
    /// Order mirrors `computeBoardFallbackState`, including the 2026-08-17 fix
    /// that moved SIGNAL_LOST BELOW the closed-network windows — see that
    /// function for the reasoning, which came off this widget.
    ///
    /// - Parameters:
    ///   - hasDepartures: of the TICKED board for this entry, not the payload.
    ///     A board with trains at 08:00 has none by 08:40, and both are entries
    ///     in the same batch.
    ///   - date: THIS entry's date, never `Date()`. A widget body is evaluated
    ///     while WidgetKit archives the whole timeline, so `Date()` returns the
    ///     build time for every entry at once and each one would be told the
    ///     payload is seconds old — including the entry that appears forty
    ///     minutes later. This function's entire job is to answer questions
    ///     about time, so being handed the wrong one is not survivable.
    func result(hasDepartures: Bool, at date: Date) -> BoardFallbackResult? {
        // National Rail switched off. First, and whatever the rows: the app
        // writes a paused board with none, and a board that still had some
        // would be showing trains nobody is updating.
        if let railPaused {
            return BoardFallbackResult(kind: .railPaused,
                                       title: railPaused.title,
                                       detail: railPaused.detail,
                                       staleLadder: table.staleLadder,
                                       footerWord: railPaused.footer)
        }
        guard !hasDepartures else { return nil }

        // CONNECTING — the widget's own rung, and it has no equivalent in the
        // Compose path.
        //
        // `StationResolver.waiting` dates a board to the epoch when the app has
        // never written one for that station. Kotlin treats `lastUpdatedMs == 0`
        // as "cannot say how old" and falls through; here it is a state in its
        // own right, because a widget can be placed on a station the app has
        // not got to yet and "Connecting" is exactly what is happening. Ahead of
        // everything else: nothing below can be true of a board that has never
        // been fetched, and each would be a claim about a station nobody has
        // asked about yet.
        guard hasTimestamp else { return copy(.connecting) }

        // A National Rail board's own reason, before the general ones, as the
        // app and the Android widget say it (`RailCopy.empty`): "No trains in
        // the next 4 hours", or "No more trains tonight". Only for as far
        // ahead as the board was read; past that the rungs below speak.
        if isRail, let quiet = RailQuiet(nowMs: date.timeIntervalSince1970 * 1000,
                                         coversUntilMs: railCoversUntilMs,
                                         words: table.railCopy ?? [:]).empty() {
            return BoardFallbackResult(kind: .noUpcoming, title: quiet.title, detail: quiet.detail,
                                       staleLadder: table.staleLadder)
        }

        // OFFLINE is deliberately NOT detected.
        //
        // It needs reachability, which an extension cannot get cheaply, and the
        // one signal available (`lastRefreshFailed`) only moves when the user
        // taps refresh — so a board could sit offline all morning and never
        // reach it. SIGNAL_LOST says the same thing the user can act on
        // ("this is old") without claiming a cause we cannot verify. The copy
        // is still published so the day reachability exists, nothing else has
        // to change.

        // DISRUPTED — a non-good-service status is almost certainly WHY there
        // is nothing here, and it outranks the time windows because an all-day
        // closure is more specific than "ended for tonight".
        //
        // ## ⚠️ The title is the TABLE's, not the live severity
        // `resolveBoardFallbackCopy` titles this with the severity, and that is
        // right for the home board. Here it printed the severity TWICE: the
        // status strip sits directly beneath this cell and always renders on an
        // empty board (`cells < maxRows` is what puts it there), so a delayed
        // line read
        //
        //     Severe Delays
        //     No departures expected here
        //     Severe Delays : signal failure at Euston
        //
        // Two adjacent cells saying the same two words, on a panel with three
        // lines to spend. The generic title plus the strip's specific one is
        // strictly more information in the same space, and it is what
        // `BoardMessageCell` already documents: *"the reason, when there is one,
        // is in the status strip directly beneath."*
        if !isRail, status.isDisrupted { return copy(.disrupted) }

        // The closed-network windows, ahead of staleness. This is the ordering
        // fix: after the last train nothing fetches because there is nothing to
        // fetch, so a five-hour-old sync is correct behaviour and must not be
        // reported as "Live updates paused".
        let minute = Self.londonMinutes(at: date)
        if Self.inWindow(minute, table.lateNightStartMin, table.lateNightEndMin) {
            return copy(.lateNight)
        }
        if Self.inWindow(minute, table.lateNightEndMin, table.earlyMorningEndMin) {
            return copy(.earlyMorning)
        }

        // SIGNAL_LOST — we can say how old this is, and it is old.
        let ageMin = Int(max(0, date.timeIntervalSince(lastUpdated)) / 60)
        if ageMin >= table.signalLostMin {
            // `{age}` is substituted, never formatted from scratch: the sentence
            // is the app's and only the number is ours. It moves per entry,
            // which is exactly why the publisher leaves the placeholder in
            // (`substituteAge = false`) rather than resolving it app-side.
            return copy(.signalLost) {
                $0.replacingOccurrences(of: "{age}", with: Self.formatAge(ageMin))
            }
        }

        return copy(.noUpcoming)
    }

    /// The published message for a kind, with an optional transform on the
    /// detail — the one hook any rung needs, and only SIGNAL_LOST uses it.
    private func copy(
        _ kind: BoardFallbackKind,
        detail transform: (String) -> String = { $0 }
    ) -> BoardFallbackResult {
        let stored = table.copy(for: kind)
        return BoardFallbackResult(kind: kind,
                                   title: stored.title,
                                   detail: transform(stored.detailLine),
                                   staleLadder: table.staleLadder)
    }

    // MARK: - Time

    /// Minutes past midnight in Europe/London, which is the only zone TfL runs
    /// on. Not the device's zone: a user reading this board in New York is
    /// still asking whether the Northern line is running, and it is 05:00 in
    /// London or it is not.
    ///
    /// The calendar is built once — `Calendar.current` and a `TimeZone` lookup
    /// are not free, and this runs per entry, per widget, inside WidgetKit's
    /// archiving pass.
    private static let london: Calendar = {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "Europe/London") ?? .gmt
        return cal
    }()

    private static func londonMinutes(at date: Date) -> Int {
        let parts = london.dateComponents([.hour, .minute], from: date)
        return (parts.hour ?? 0) * 60 + (parts.minute ?? 0)
    }

    /// Half-open [start, end), wrapping over midnight.
    ///
    /// Written to mirror `inTimeWindow` in core statement for statement, so the
    /// two can be checked against each other by eye:
    ///
    /// ```kotlin
    /// if (start <= endExclusive) now >= start && now < endExclusive
    /// else now >= start || now < endExclusive
    /// ```
    ///
    /// It was three branches with the degenerate `start == end` split out
    /// first — same answer (a zero-width window matches nothing either way),
    /// but a different shape, and a reader comparing the two files had to prove
    /// that rather than see it.
    ///
    /// The wrap is not theoretical: the late-night window is 00:00 to 04:30
    /// today, but an SDUI config that moves its start to 23:30 has to keep
    /// working.
    private static func inWindow(_ minute: Int, _ start: Int, _ endExclusive: Int) -> Bool {
        start <= endExclusive
            ? minute >= start && minute < endExclusive
            : minute >= start || minute < endExclusive
    }

    /// Mirrors `formatAge` in core: "just now", "45 min", "2h", "2h 15m".
    private static func formatAge(_ minutes: Int) -> String {
        if minutes < 1 { return "just now" }
        if minutes < 60 { return "\(minutes) min" }
        let h = minutes / 60, m = minutes % 60
        return m == 0 ? "\(h)h" : "\(h)h \(m)m"
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// MARK: - The status string, split once
// ─────────────────────────────────────────────────────────────────────────────

/// "Severity : reason", taken apart.
///
/// Extracted from `DotMatrixStatusStrip`, which was the only reader until the
/// fallback resolver needed the same split to tell a disrupted line from a
/// healthy one. Two implementations of "where does the colon go" is one more
/// than a board should have.
struct StatusParts {
    let severity: String
    let reason: String

    /// Whether the board has a status at all.
    ///
    /// ⚠️ Load-bearing, and it is the reason the strip stopped printing "Good
    /// Service" over a blank status. That default was a claim about the line
    /// nobody had checked — the same defect as the old "No departures right
    /// now" one cell above it, arriving through the one place that looked like
    /// a formatting nicety.
    let isKnown: Bool

    var isDisrupted: Bool {
        guard isKnown, !severity.isEmpty else { return false }
        return !severity.lowercased().hasPrefix("good service")
    }

    init(_ raw: String) {
        let trimmed = raw.trimmingCharacters(in: .whitespaces)
        isKnown = !trimmed.isEmpty
        guard let split = trimmed.range(of: ":") else {
            severity = trimmed
            reason = ""
            return
        }
        severity = String(trimmed[..<split.lowerBound]).trimmingCharacters(in: .whitespaces)
        reason = String(trimmed[split.upperBound...]).trimmingCharacters(in: .whitespaces)
    }
}
