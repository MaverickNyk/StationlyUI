import Foundation
import UIKit
import os

/// The two failures in this file that a user could hit and nobody would see.
///
/// `os_log`, NOT `print`: print goes to stdout, which is unattached in a widget
/// extension on a real device, so the two calls this replaced could never have
/// been read by anyone. Both are hard faults on a path with a silent fallback
/// (`.empty`), which is exactly the shape that gets misreported as "the widget
/// is just blank".
private let storageLog = Logger(subsystem: "com.stationly.mobile.StationlyWidget", category: "appgroup")

// MARK: - ModeIconProvider

/// Reads the per-mode roundel icons + tint map that KMP's ModeIconStore
/// downloads from the backend `/modes` endpoint into the App Group container —
/// the iOS analog of Android's ModeIconCache (same file layout:
/// `mode_icons/<mode>.png`, `mode_icons/tints.json`).
///
/// Fall-back chain at render time (same as Android):
///   1. cached PNG          → real backend roundel
///   2. tints.json colour   → drawn roundel tinted per backend
///   3. nil                 → caller's hardcoded mode colour
enum ModeIconProvider {
    private static let appGroupID = AppGroupID.value

    private static var iconsDir: URL? {
        FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: appGroupID)?
            .appendingPathComponent("mode_icons", isDirectory: true)
    }

    /// Lowercase, a-z/0-9/- only — must match KMP ModeIconStore.safeName.
    private static func safeName(_ mode: String) -> String {
        mode.lowercased().replacingOccurrences(
            of: "[^a-z0-9-]", with: "_", options: .regularExpression)
    }

    static func icon(_ mode: String) -> UIImage? {
        guard !mode.isEmpty, let dir = iconsDir else { return nil }
        let url = dir.appendingPathComponent("\(safeName(mode)).png")
        guard let raw = UIImage(contentsOfFile: url.path) else { return nil }
        return rerendered(raw)
    }

    /// Re-encode the backend PNG into a fresh, small, standard-format bitmap.
    /// The raw file is whatever the backend served — odd colour spaces, huge
    /// dimensions or subtly corrupt data still open as a UIImage but get
    /// embedded into EVERY timeline entry's view archive, where they can make
    /// chronod reject the whole collection (WidgetArchiver ArchivingError
    /// Code=2 → widget stuck on redacted placeholder). A 48pt re-render is
    /// visually identical at roundel sizes and guaranteed archive-safe.
    ///
    /// The canvas keeps the source's aspect ratio (longest side 48pt) — an
    /// earlier fixed 48×48 square stretched the wider-than-tall TfL roundel
    /// into a visibly squashed blob next to the station name. Android never
    /// had the problem because its ImageView uses fitCenter.
    private static func rerendered(_ image: UIImage) -> UIImage {
        let maxSide: CGFloat = 48
        let w = max(image.size.width, 1), h = max(image.size.height, 1)
        let scale = maxSide / max(w, h)
        let size = CGSize(width: w * scale, height: h * scale)
        let format = UIGraphicsImageRendererFormat()
        format.opaque = false
        format.scale = 3
        return UIGraphicsImageRenderer(size: size, format: format).image { _ in
            image.draw(in: CGRect(origin: .zero, size: size))
        }
    }

    static func tint(_ mode: String) -> UIColor? {
        guard !mode.isEmpty, let dir = iconsDir,
              let data = try? Data(contentsOf: dir.appendingPathComponent("tints.json")),
              let map = try? JSONSerialization.jsonObject(with: data) as? [String: String],
              let hex = map[mode.lowercased()] else { return nil }
        return UIColor(hex: hex)
    }
}

// MARK: - RailMarkProvider

/// Each train company's name in its own lettering, in one colour: the marks the
/// app's board draws on its company tabs and the Android widget draws in its
/// page bar (owner, 2026-12-22: the same company style on every surface).
///
/// Copied into the App Group by KMP `RailLogoDisk.shareMarks` (`rail_marks/`),
/// and only for marks that read at a heading's size (`RailLogoArt.onBoard`).
/// Any other company, and any company before the app has run once, keeps its
/// name in words.
enum RailMarkProvider {
    /// The widest a mark is drawn in a page header. Android `WidgetRail.MARK_MAX_DP`.
    static let mostWidth: CGFloat = 110

    struct Mark {
        let image: UIImage
        /// How much of the picture's height its letters take (`RailLogoArt.letters`).
        let letters: CGFloat
        /// Its height where words of [size] stand, so its letters come out the
        /// height of their capitals: Kotlin `RailLogoArt.heightFor`.
        func height(for size: CGFloat) -> CGFloat {
            min(size * 0.8 / min(max(letters, 0.3), 1), size * 1.3)
        }
        /// Its width at [height(for:)], never wider than [RailMarkProvider.mostWidth]:
        /// the mark's own width, so what follows it (the page dots) sits beside
        /// its letters, not across an empty box.
        func width(for size: CGFloat) -> CGFloat {
            let h = height(for: size)
            guard image.size.height > 0 else { return RailMarkProvider.mostWidth }
            return min(image.size.width / image.size.height * h, RailMarkProvider.mostWidth)
        }
    }

    private final class Box { let mark: Mark?; init(_ m: Mark?) { mark = m } }
    /// Each code and size's mark, and a code with none (no lettering, or the
    /// app has not shared it yet) as an empty box: every entry's view asks, and
    /// a miss read and parsed marks.json each time (PR #126 review). Emptied
    /// when the list changes, below.
    private static let cache: NSCache<NSString, Box> = {
        let c = NSCache<NSString, Box>()
        c.countLimit = 64
        return c
    }()
    /// marks.json as last read, and its date, so the list is parsed once a change.
    private static var list: [String: [String: Any]] = [:]
    private static var listDate: Date?
    private static let lock = NSLock()

    /// The list the app shared, read again only when its file is newer. Nil with no App Group.
    private static func currentList(in dir: URL) -> [String: [String: Any]] {
        let url = dir.appendingPathComponent("marks.json")
        let date = (try? FileManager.default.attributesOfItem(atPath: url.path)[.modificationDate]) as? Date
        lock.lock(); defer { lock.unlock() }
        if date == listDate { return list }
        listDate = date
        cache.removeAllObjects()
        list = (try? Data(contentsOf: url))
            .flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: [String: Any]] } ?? [:]
        return list
    }

    private static var dir: URL? {
        FileManager.default.containerURL(forSecurityApplicationGroupIdentifier: AppGroupID.value)?
            .appendingPathComponent("rail_marks", isDirectory: true)
    }

    /// The company a page is for, from its key ("co:TL", `RailPages.companyOf`);
    /// nil for a direction's page.
    static func company(ofPageKey key: String?) -> String? {
        guard let key, key.hasPrefix("co:") else { return nil }
        let code = String(key.dropFirst(3)).uppercased()
        return code.isEmpty ? nil : code
    }

    /// [code]'s mark for words of [size], re-drawn at the size it is shown: a
    /// widget embeds every picture in every entry's archive, so it should carry
    /// no more pixels than it draws (see `ModeIconProvider.rerendered`).
    static func mark(_ code: String, size: CGFloat) -> Mark? {
        // A served code becomes a file name: plain letters and digits only.
        guard !code.isEmpty, code.count <= 6, code.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber) }),
              let dir else { return nil }
        let list = currentList(in: dir)
        let key = "\(code)@\(size)" as NSString
        if let held = cache.object(forKey: key) { return held.mark }
        guard let entry = list[code],
              let raw = UIImage(contentsOfFile: dir.appendingPathComponent("\(code).png").path),
              raw.size.width > 0, raw.size.height > 0
        else {
            cache.setObject(Box(nil), forKey: key)
            return nil
        }
        let letters = CGFloat((entry["letters"] as? NSNumber)?.doubleValue ?? 1)
        let probe = Mark(image: raw, letters: letters)
        let h = probe.height(for: size)
        let w = min(h * raw.size.width / raw.size.height, mostWidth)
        let drawn = CGSize(width: w, height: w * raw.size.height / raw.size.width)
        let format = UIGraphicsImageRendererFormat()
        format.opaque = false
        format.scale = 3
        let image = UIGraphicsImageRenderer(size: drawn, format: format).image { _ in
            raw.draw(in: CGRect(origin: .zero, size: drawn))
        }
        let mark = Mark(image: image, letters: letters)
        cache.setObject(Box(mark), forKey: key)
        return mark
    }
}

extension UIColor {
    /// "#RRGGBB" / "RRGGBB" parser for the tints.json values.
    convenience init?(hex: String) {
        var s = hex.trimmingCharacters(in: .whitespaces)
        if s.hasPrefix("#") { s.removeFirst() }
        guard s.count == 6, let v = UInt64(s, radix: 16) else { return nil }
        self.init(
            red:   CGFloat((v >> 16) & 0xFF) / 255.0,
            green: CGFloat((v >> 8)  & 0xFF) / 255.0,
            blue:  CGFloat(v         & 0xFF) / 255.0,
            alpha: 1.0)
    }
}

// MARK: - DepartureRow
// Mirrors the JSON schema written by KMP AppGroupKeys / Platform.ios.kt:
// [{"destination":"Ealing Broadway","platform":"1","eta":"3 min","isDue":false,"stopLetter":null}]

struct DepartureRow: Codable, Identifiable {
    let id: UUID
    let destination: String
    let platform: String
    let eta: String
    let isDue: Bool
    let stopLetter: String?
    /// Absolute arrival time (epoch ms) — present in the KMP JSON
    /// (PredictionDisplay.targetEpochMs, encodeDefaults=true). Lets the
    /// timeline re-derive the eta label per minute entry instead of blitting
    /// the receipt-time string. Nil for defensive-fallback rows; those render
    /// their stored eta unchanged, same as Android.
    let targetEpochMs: Double?
    /// Which line this train is on, in short display form ("Cir.", "H&C") — or
    /// the bus route number ("39"), which is its own short form. Resolved by
    /// KMP; mirrors `PredictionDisplay.lineShort`.
    ///
    /// Stamped on every row of every board, rail and bus alike. Empty only on
    /// rows written before it existed, which the renderer treats as "no prefix".
    /// Whether it is DRAWN is `BoardGroup.showsLinePrefix`, not this — a prefix
    /// on every row of a single-line rail platform would be the same word
    /// repeated, while a bus row without its number is a bare place name.
    let lineShort: String

    /// Set by the tick when it relabels a row it is HOLDING after departure.
    ///
    /// Local-only and not part of the wire format: it is a conclusion the tick
    /// reaches, not something KMP sends. Mirrors the `departed` flag Kotlin's
    /// `MultiLineBoardProcessor.rowsFrom` stamps on its own rows for the same
    /// renderer, and it replaced a comparison against a hardcoded "Gone" — once
    /// the label became something the backend can change, a view testing for the
    /// literal would silently stop dimming retained rows the day it did.
    let departed: Bool

    /// National Rail detail; nil on every TfL row. Mirrors Kotlin `RailInfo`
    /// (`PredictionDisplay.rail`). See `RailTick` for how a rail row is read.
    let rail: RailDetail?

    /// What a rail row's status column says at the tick's instant ("On time",
    /// "Exp 07:58", "Cancelled", or "" when the data is too old to claim one).
    /// Local-only, like `departed`: a conclusion of `RailTick`, never wire data.
    let railLabel: String

    /// A National Rail board's own words among its trains, not a train ("No
    /// trains until 05:05"; `RailQuiet.lines`). Local-only, like `departed`,
    /// which dims the end of service. Kotlin's note is a `Row.Departure` with
    /// no train, drawn centred; so is this.
    let isNote: Bool

    /// One of those words, as a row.
    static func note(_ text: String, dim: Bool) -> DepartureRow {
        DepartureRow(destination: text, platform: "", eta: "", isDue: false, stopLetter: nil,
                     departed: dim, isNote: true)
    }

    // Memberwise init (used for previews / placeholders)
    init(destination: String, platform: String, eta: String, isDue: Bool, stopLetter: String?,
         targetEpochMs: Double? = nil, lineShort: String = "", departed: Bool = false,
         rail: RailDetail? = nil, railLabel: String = "", isNote: Bool = false) {
        self.id            = UUID()
        self.destination   = destination
        self.platform      = platform
        self.eta           = eta
        self.isDue         = isDue
        self.stopLetter    = stopLetter
        self.targetEpochMs = targetEpochMs
        self.lineShort     = lineShort
        self.departed      = departed
        self.rail          = rail
        self.railLabel     = railLabel
        self.isNote        = isNote
    }

    // Only JSON-encode the fields that actually appear in the KMP output.
    // `id` is synthesised locally and is not part of the wire format.
    private enum CodingKeys: String, CodingKey {
        case destination, platform, eta, isDue, stopLetter, targetEpochMs, lineShort, rail
    }

    init(from decoder: Decoder) throws {
        let container      = try decoder.container(keyedBy: CodingKeys.self)
        self.id            = UUID()
        self.destination   = try container.decode(String.self, forKey: .destination)
        self.platform      = try container.decode(String.self, forKey: .platform)
        self.eta           = try container.decode(String.self, forKey: .eta)
        self.isDue         = try container.decode(Bool.self,   forKey: .isDue)
        self.stopLetter    = try container.decodeIfPresent(String.self, forKey: .stopLetter)
        self.targetEpochMs = try container.decodeIfPresent(Double.self, forKey: .targetEpochMs)
        // Absent on a board written by an older build, which is a normal state
        // for the window between installing this one and the next push.
        self.lineShort     = try container.decodeIfPresent(String.self, forKey: .lineShort) ?? ""
        // A decoded row has not been ticked yet, so it cannot be holding a
        // departure — the tick is what decides that, and it runs after this.
        self.departed      = false
        // Null or absent on every TfL row; a rail object this build cannot
        // read is a plain row, never a failed board.
        self.rail          = (try? container.decodeIfPresent(RailDetail.self, forKey: .rail)) ?? nil
        self.railLabel     = ""
        self.isNote        = false
    }

    /// True when this row is a retained already-departed train, so the view
    /// can dim it.
    ///
    /// The "is it departed" decision stays in exactly ONE place — `ticked`,
    /// where the grace period and the retention rules are — and this is how it
    /// travels to the renderer. A view that re-derived it from `targetEpochMs`,
    /// or matched the label text, would be a second copy of that decision and
    /// would drift the first time either moved.
    var hasDeparted: Bool { departed }

    /// Copy with a re-derived label (id intentionally regenerated — it's
    /// local-only ForEach identity, not wire data).
    func relabelled(eta: String, isDue: Bool, departed: Bool = false) -> DepartureRow {
        DepartureRow(destination: destination, platform: platform, eta: eta,
                     isDue: isDue, stopLetter: stopLetter, targetEpochMs: targetEpochMs,
                     lineShort: lineShort, departed: departed, rail: rail, railLabel: railLabel)
    }

    /// Copy relabelled by `RailTick`: the clock time in the time column, the
    /// status beside it.
    func railRelabelled(clock: String, label: String) -> DepartureRow {
        DepartureRow(destination: destination, platform: platform, eta: clock,
                     isDue: false, stopLetter: stopLetter, targetEpochMs: targetEpochMs,
                     lineShort: lineShort, departed: false, rail: rail, railLabel: label)
    }
}

// MARK: - National Rail

/// One station a splitting train ends at. Mirrors Kotlin `RailDestination`.
struct RailDestination: Codable, Equatable {
    let id: String
    let name: String
}

/// The National Rail detail of a departure. Mirrors Kotlin `RailInfo` field for
/// field (the app writes it with encodeDefaults, so every key is present; every
/// one is still optional here so an older or newer app can never fail a board).
struct RailDetail: Codable, Equatable {
    var stdMs: Double?
    var status: String?
    var expectedMs: Double?
    var uncertain: Bool?
    var reason: String?
    var `operator`: String?
    var operatorCode: String?
    var coaches: Int?
    var serviceType: String?
    var callsAt: [String]?
    var destinations: [RailDestination]?
    var lineHint: String?
    var circular: Bool?
    var serviceId: String?
    /// The later stops, as KMP writes them (`RailInfo.stops`). Only whether one
    /// has an actual time is read here: see [RailTick.hasLeft].
    var stops: [RailStopDetail]?

    var departsMs: Double? { expectedMs ?? stdMs }
    var isCancelled: Bool { status?.uppercased() == "CANCELLED" }
    var isBus: Bool { serviceType?.lowercased() == "bus" }
}

/// A later stop, as much of Kotlin `RailStop` as the widget reads.
struct RailStopDetail: Codable, Equatable {
    /// Our station id ("9100…") when the backend knew the stop: for the filter.
    var id: String?
    var at: String?
    var et: String?
    var cancelled: Bool?

    var isCancelled: Bool { cancelled == true || et?.lowercased() == "cancelled" }
}

/// Swift twin of Kotlin `RailBoard` + `RailFilter` (core/util/RailBoard.kt).
/// Change a rule in one, change it in the other, in the same change.
enum RailTick {
    static let modeId = "national-rail"
    /// Kotlin `BoardPolicy.railRowCap`'s compiled value (40); only the refresh
    /// path uses it (KMP caps what it writes with the served one). Was 20 after
    /// Kotlin went to 40, which cut later company pages (code review, 2026-12-27).
    static let rowCap = 40

    static func isRail(mode: String? = nil, line: String? = nil) -> Bool {
        mode?.lowercased() == modeId || line?.lowercased() == modeId
    }

    /// Rows at `nowMs`: scheduled order; while the data is fresh the feed
    /// decides what has gone, once it is stale the clock does; a stale row
    /// claims no status except "Cancelled".
    static func tick(_ rows: [DepartureRow], nowMs: Double, syncedAtMs: Double?,
                     policy: BoardTickPolicy, walkMin: Int = 0) -> [DepartureRow] {
        let stale = syncedAtMs.map { nowMs - $0 > policy.railStatusMaxAgeMs } ?? true
        // The feed decides what has gone only while it is talking; after that
        // the clock does (Kotlin `RailBoard.rows`, the same four rules).
        let feedDecides = syncedAtMs.map { nowMs - $0 <= policy.railFeedTrustMs } ?? false
        return rows
            // Reached a later stop: gone, whatever the row still says (Darwin
            // can miss a departure report, Farringdon 2026-12-21).
            .filter { row in !(row.rail.map(hasLeft) ?? false) }
            .filter { row in
                if feedDecides { return true }
                let rail = row.rail
                // "Delayed" with no new time: the clock knows nothing about it either.
                if !stale, rail?.status?.uppercased() == "DELAYED" { return true }
                return (rail?.departsMs ?? row.targetEpochMs ?? .greatestFiniteMagnitude)
                    + policy.railStaleDepartedGraceMs >= nowMs
            }
            .sorted { a, b in
                let x = a.rail?.stdMs ?? a.targetEpochMs ?? .greatestFiniteMagnitude
                let y = b.rail?.stdMs ?? b.targetEpochMs ?? .greatestFiniteMagnitude
                if x != y { return x < y }
                let s = a.rail?.serviceId ?? "", t = b.rail?.serviceId ?? ""
                // Then the destination, as Kotlin `RailBoard.rows`, so the widget
                // and the app order a tie the same way (PR #126 review).
                return s != t ? s < t : a.destination < b.destination
            }
            .filter { row in reachable(row, nowMs: nowMs, walkMin: walkMin) }
            .map { row in
                let rail = row.rail
                let clockTime = (rail?.stdMs ?? row.targetEpochMs).map(clock) ?? row.eta
                return row.railRelabelled(clock: clockTime, label: label(rail, stale: stale, nowMs: nowMs))
            }
    }

    /// True when the train has reached a later stop: an actual time on any of
    /// them (Kotlin `RailBoard.hasLeft`).
    static func hasLeft(_ rail: RailDetail) -> Bool {
        !rail.isCancelled && (rail.stops ?? []).contains { stop in
            !(stop.at ?? "").trimmingCharacters(in: .whitespaces).isEmpty && !stop.isCancelled
        }
    }

    /// Kotlin `RailBoard.MAX_WALK_MIN`: the most a stored walk time may mean.
    static let maxWalkMin = 30

    /// Catchable by someone [walkMin] minutes away (Kotlin `RailBoard.reachable`).
    /// A train "Delayed" with no new time is kept: it may well still be there.
    static func reachable(_ row: DepartureRow, nowMs: Double, walkMin: Int) -> Bool {
        guard walkMin > 0 else { return true }
        if row.rail?.status?.uppercased() == "DELAYED" { return true }
        let there = nowMs + Double(min(walkMin, maxWalkMin)) * 60_000
        return (row.rail?.departsMs ?? row.targetEpochMs ?? .greatestFiniteMagnitude) >= there
    }

    /// Kotlin `RailBoard.DUE_AFTER_MS`: "On time" a minute past its time is "Due".
    static let dueAfterMs: Double = 60_000

    static func label(_ rail: RailDetail?, stale: Bool, nowMs: Double = 0) -> String {
        guard let rail else { return "" }
        switch rail.status?.uppercased() {
        case "CANCELLED": return "Cancelled"
        case _ where stale: return ""
        case "ON_TIME":
            // A promise about the future: still listed a minute after its
            // time with nothing said against it, it is "Due".
            return (rail.departsMs ?? .greatestFiniteMagnitude) + dueAfterMs <= nowMs ? "Due" : "On time"
        case "EXPECTED": return rail.expectedMs.map { "Exp \(clock($0))" } ?? ""
        case "DELAYED": return "Delayed"
        default: return ""
        }
    }

    /// "Plat 3", "Bus", "Ferry", or "" until announced (Kotlin `RailOneLine.platform`).
    static func platform(_ row: DepartureRow) -> String {
        guard let rail = row.rail else { return "" }
        if rail.isBus { return "Bus" }
        if rail.serviceType?.lowercased() == "ferry" { return "Ferry" }
        let number = row.platform.trimmingCharacters(in: .whitespaces)
        if rail.isCancelled || number.isEmpty { return "" }
        return "Plat \(number)"
    }

    /// Running late, and the data fresh enough to say so (a stale row's label
    /// is "", except "Cancelled"). Kotlin `RailOneLine.isLate`.
    static func isLate(_ row: DepartureRow) -> Bool {
        let status = row.rail?.status?.uppercased()
        return !row.railLabel.isEmpty && (status == "EXPECTED" || status == "DELAYED")
    }

    /// The one thing a one-line row has room for on its right: that the train
    /// is not on time, else where it leaves from, else that it is on time.
    /// [short] is the small family's: "07:58" for "Exp 07:58", "Canc.", and
    /// nothing for a train on time. Kotlin `RailOneLine.note`; ticked rows only
    /// (it reads the label `tick` wrote).
    static func note(_ row: DepartureRow, short: Bool = false) -> String {
        guard let rail = row.rail else { return "" }
        if rail.isCancelled { return short ? "Canc." : "Cancelled" }
        if isLate(row) {
            if short, rail.status?.uppercased() == "EXPECTED", let expected = rail.expectedMs { return clock(expected) }
            return row.railLabel
        }
        let where_ = platform(row)
        if !where_.isEmpty { return where_ }
        if short, rail.status?.uppercased() == "ON_TIME" { return "" }
        return row.railLabel
    }

    /// The rail filter (backend CONTRACT §5), as Kotlin `RailFilter.matches`:
    /// "calling at" takes any end or any later stop, "terminating at"
    /// ([endsOnly], `FilterMode.DESTINATIONS`) an end only. Fails open only
    /// with nothing to judge by: no end, no calling point and no stops. A
    /// Eurostar has stops and none of ours, so "Calling at Brighton" hides it
    /// (St Pancras, 2026-12-18).
    static func admits(destId: String?, rail: RailDetail?, allowed: Set<String>, hasStops: Bool = false,
                       endsOnly: Bool = false) -> Bool {
        if allowed.isEmpty { return true }
        var ends = Set(rail?.destinations?.map(\.id) ?? [])
        if let destId, !destId.isEmpty { ends.insert(destId) }
        // A stop's own id counts too, as in Kotlin (code review, 2026-12-27).
        let stopIds = (rail?.stops ?? []).compactMap(\.id).filter { !$0.isEmpty }
        let calls = rail?.callsAt ?? []
        if ends.isEmpty && calls.isEmpty && !hasStops { return true }
        if !ends.isDisjoint(with: allowed) { return true }
        return !endsOnly && (calls.contains(where: allowed.contains) || stopIds.contains(where: allowed.contains))
    }

    private static let formatter: DateFormatter = {
        let f = DateFormatter()
        f.locale = Locale(identifier: "en_GB_POSIX")
        f.timeZone = TimeZone(identifier: "Europe/London") ?? .current
        f.dateFormat = "HH:mm"
        return f
    }()

    /// UK wall-clock "HH:mm".
    static func clock(_ epochMs: Double) -> String {
        formatter.string(from: Date(timeIntervalSince1970: epochMs / 1000.0))
    }
}

/// What a National Rail board says when there is little on it: a long wait in
/// words above the train that ends it ("No trains until 04:52"), the end of
/// service under the last train, and an empty board's reason. Kotlin
/// `RailQuiet`, rule for rule, so this widget says what the Android widget and
/// the home board say (owner, 2026-12-17: at 01:10 "04:52 Brighton, On time"
/// read like a train to run for). Pure; the words are served (`board.rail.*`,
/// handed over in the widget table), these are the compiled ones.
struct RailQuiet {
    let nowMs: Double
    var coversUntilMs: Double? = nil
    var words: [String: String] = [:]

    static let wait = "No trains until {time}"
    static let night = "No more trains tonight"
    static let none = "No trains in the next {hours} hours"
    static let noneHour = "No trains in the next hour"
    static let next = "The next one will show here"

    /// Longer than an hourly service ever leaves you.
    private static let longWaitMs: Double = 60 * 60_000
    /// No board lists trains further ahead; anything more is a clock that is wrong.
    private static let maxWaitMs: Double = 24 * 60 * 60_000
    /// This long with nothing, into the small hours, is the end of service.
    private static let silenceMs: Double = 2 * 60 * 60_000
    /// The railway's day ends at 3 am by the clock: the 00:15 is one of tonight's trains.
    private static let dayEndsHour = 3

    private static let london: Calendar = {
        var c = Calendar(identifier: .gregorian)
        c.timeZone = TimeZone(identifier: "Europe/London") ?? .current
        return c
    }()

    /// A line of a page: a train, or the board's own words among them.
    enum Line {
        case train(DepartureRow)
        /// [dim] for the end of service, in the dim of a line with nothing to catch.
        case note(String, dim: Bool)
    }

    /// [trains] with the words among them (Kotlin `RailPages.lines`). [whole]
    /// is every train the page has: the end of service is said only under the
    /// true last one.
    func lines(_ trains: [DepartureRow], whole: Bool) -> [Line] {
        let waits = self.waits(trains)
        var out: [Line] = []
        for (i, train) in trains.enumerated() {
            if let words = waits[i] { out.append(.note(words, dim: false)) }
            out.append(.train(train))
        }
        if whole, let words = closing(trains) { out.append(.note(words, dim: true)) }
        return out
    }

    /// The trains on [rows], by index, that end a long wait, with the words to
    /// put above each: the next to run when over an hour away, and the first
    /// of the morning under the last of the night. Not every gap in the day.
    func waits(_ rows: [DepartureRow]) -> [Int: String] {
        var out: [Int: String] = [:]
        var last: Double? = nil
        for (i, row) in rows.enumerated() {
            guard let at = Self.scheduledMs(row) else { continue }
            let gap = at - (last ?? nowMs)
            // Over a day is not a wait but a wrong clock or another day's board.
            let long = gap > Self.longWaitMs && gap <= Self.maxWaitMs
            if long && (last.map { dayOf($0) != dayOf(at) } ?? true) {
                out[i] = word("board.rail.wait", Self.wait).replacingOccurrences(of: "{time}", with: RailTick.clock(at))
            }
            last = at
        }
        return out
    }

    /// "No more trains tonight", under the last of [rows] once service is over
    /// for the night; nil by day, while more may follow, and on an empty list.
    func closing(_ rows: [DepartureRow]) -> String? {
        guard !rows.isEmpty else { return nil }
        let last = rows.last(where: { !($0.rail?.isCancelled ?? false) }).flatMap(Self.scheduledMs) ?? nowMs
        return overFrom(max(last, nowMs)) ? word("board.rail.night", Self.night) : nil
    }

    /// The message of a board with no train at all; nil when the hours ahead
    /// are not known, or under an hour of them is.
    func empty() -> (title: String, detail: String)? {
        guard let until = coversUntilMs else { return nil }
        let minutes = Int((until - nowMs) / 60_000)
        // Ten minutes' grace: "in the next 4 hours" should not turn to 3
        // between one read and the next.
        let hours = (minutes + 10) / 60
        guard hours >= 1 else { return nil }
        let title: String
        if overFrom(nowMs) { title = word("board.rail.night", Self.night) }
        else if hours == 1 { title = word("board.rail.none_hour", Self.noneHour) }
        else { title = word("board.rail.none", Self.none).replacingOccurrences(of: "{hours}", with: "\(hours)") }
        return (title, word("board.rail.next", Self.next))
    }

    /// When [row] is due to leave, or nil for one cancelled or with no time.
    private static func scheduledMs(_ row: DepartureRow) -> Double? {
        guard let rail = row.rail, !rail.isCancelled else { return nil }
        return rail.stdMs ?? row.targetEpochMs
    }

    /// Nothing runs from [from] until well into the small hours.
    private func overFrom(_ from: Double) -> Bool {
        guard let until = coversUntilMs, until - from >= Self.silenceMs else { return false }
        let cal = Self.london
        guard let day = cal.date(from: dayOf(from)),
              let next = cal.date(byAdding: .day, value: 1, to: day),
              let oneAm = cal.date(bySettingHour: 1, minute: 0, second: 0, of: next) else { return false }
        return until > oneAm.timeIntervalSince1970 * 1000
    }

    /// The railway's day of [ms], read on the London clock first, so the
    /// nights the clocks change still end at 3 (Kotlin `RailQuiet.dayOf`, code
    /// review 2026-12-25: three hours of real time before put 03:30 BST in the
    /// day before).
    private func dayOf(_ ms: Double) -> DateComponents {
        let cal = Self.london
        let at = Date(timeIntervalSince1970: ms / 1000)
        let day = cal.component(.hour, from: at) < Self.dayEndsHour ? (cal.date(byAdding: .day, value: -1, to: at) ?? at) : at
        return cal.dateComponents([.year, .month, .day], from: day)
    }

    private func word(_ key: String, _ fallback: String) -> String {
        guard let served = words[key], !served.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else { return fallback }
        return served
    }
}

// MARK: - BoardFeed

/// One (line, direction) the configured station tracks, plus the naptan it is
/// fetched from — mirrors `WidgetFeed` in `core/iosMain/platform/WidgetAppGroup.kt`.
///
/// Only the refresh path uses it: the predictions endpoint answers per naptan
/// with every line calling there, so rebuilding THIS board means keeping these
/// pairs and dropping the rest.
struct BoardFeed: Codable, Hashable {
    let station: String
    let line: String
    let direction: String
    /// [line] in short display form, resolved by KMP — the extension has no
    /// line vocabulary of its own and deliberately keeps none. This is what
    /// lets a refresh re-label the rows it rebuilds, so prefixes written by a
    /// push survive a refresh tap instead of disappearing.
    var lineShort: String = ""
    /// The board's RESOLVED allow-list: naptan ids a departure's `destId` must
    /// be one of. Empty means no filter.
    ///
    /// Carried from KMP rather than re-derived, because resolving a filter needs
    /// route data the extension has no way to fetch. Without it this refresh
    /// rebuilt rows straight from the payload and showed every departure in the
    /// direction, so a board narrowed in the app sat beside an unfiltered widget
    /// of the same board.
    var destinationIds: [String] = []
    /// Branch tokens a departure's own `viaKey` must be one of, alongside
    /// [destinationIds]. Empty means "do not narrow by branch".
    var viaKeys: [String] = []
    /// A National Rail board set to "Terminating at": only a train that ENDS at
    /// one of [destinationIds], never one that only calls there (Kotlin
    /// `WidgetFeed.railEndsOnly`, `RailFilter.matches`). False ("calling at"),
    /// and on boards from older builds.
    var railEndsOnly: Bool = false

    private enum CodingKeys: String, CodingKey {
        case station, line, direction, lineShort, destinationIds, viaKeys, railEndsOnly
    }

    init(
        station: String,
        line: String,
        direction: String,
        lineShort: String = "",
        destinationIds: [String] = [],
        viaKeys: [String] = [],
        railEndsOnly: Bool = false
    ) {
        self.station = station
        self.line = line
        self.direction = direction
        self.lineShort = lineShort
        self.destinationIds = destinationIds
        self.viaKeys = viaKeys
        self.railEndsOnly = railEndsOnly
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.station = try c.decode(String.self, forKey: .station)
        self.line = try c.decode(String.self, forKey: .line)
        self.direction = try c.decode(String.self, forKey: .direction)
        self.lineShort = try c.decodeIfPresent(String.self, forKey: .lineShort) ?? ""
        // Absent on any board written before the widget could filter. Empty
        // means no filter, so an old payload keeps its old behaviour.
        self.destinationIds = try c.decodeIfPresent([String].self, forKey: .destinationIds) ?? []
        self.viaKeys = try c.decodeIfPresent([String].self, forKey: .viaKeys) ?? []
        self.railEndsOnly = (try? c.decodeIfPresent(Bool.self, forKey: .railEndsOnly)) ?? false
    }

    /// The single filter check, mirroring `SqlStorage.matchesFilter` in KMP.
    ///
    /// Kept identical on purpose, including every fail-open branch: the widget
    /// and the board it mirrors must never disagree about which trains belong,
    /// and the cost of disagreeing downward — hiding a train the user needed —
    /// is a missed journey.
    func admits(destId: String?, viaKey: String?) -> Bool {
        if destinationIds.isEmpty { return true }
        guard let destId, !destId.isEmpty else { return true }
        if !destinationIds.contains(destId) { return false }
        if viaKeys.isEmpty { return true }
        guard let viaKey else { return true }
        return viaKeys.contains(viaKey)
    }
}

// MARK: - BoardGroup

/// One block of the board — a platform on rail, a pole on bus — mirroring
/// `WidgetGroup` in `core/iosMain/platform/WidgetAppGroup.kt`.
///
/// ## The extension no longer decides what a group is
/// It used to group the flat departures list by `platform` itself, which is
/// wrong for buses and cannot be made right on this side of the wire: TfL
/// letters stops only at multi-stop interchanges, so at an ordinary hub every
/// pole reports `platform = ""` and they all collapse into one block with both
/// directions interleaved. The pole a departure was FETCHED from is the bus
/// group key, and that association exists only in the app, before the merge.
///
/// So KMP sends the blocks, and this renders them. That also brings the header
/// text ("Northern Platform 1 Westbound" rather than a locally-assembled
/// "Platform 1 (Westbound)") and every ordering rule the extension had no way to
/// apply — unassigned platforms last, the user's pin, their chosen sort.
struct BoardGroup: Codable, Identifiable {
    /// Platform string on rail, pole naptan on bus. Stable identity, and what a
    /// refresh re-associates its freshly-fetched rows against.
    let key: String
    /// KMP's own header text, rendered verbatim.
    let header: String
    /// [header] and its shorter forms, widest first — see `headerLadder`.
    let headerVariants: [String]
    /// The backend's platform label ("Platform 8", "Stop C", "").
    let label: String
    /// Whether rows here should carry their line prefix — decided by KMP from
    /// every departure the block HAS, not the handful that fit on screen.
    let mixesLines: Bool
    /// Whether this block is a bus pole, which decides the SHAPE of a row's
    /// prefix: a bare "39" rather than rail's bracketed "(Cir.)". Mirror of
    /// `MultiLineBoardProcessor.Group.isBus`.
    let isBus: Bool
    let rows: [DepartureRow]
    /// National Rail: [rows] are every train this page has, so its last may be
    /// the last of the night (Kotlin `WidgetGroup.railComplete`). False when
    /// unknown, which claims nothing.
    let railComplete: Bool

    /// Identity for `ForEach`. The key is unique within a board by construction
    /// (it is what the block was grouped BY), so it is stable across the
    /// per-minute entries in a way a row's regenerated UUID is not.
    var id: String { key }

    /// Whether rows here name their own line — rail only when the block mixes
    /// lines, bus always. Mirror of `MultiLineBoardProcessor.Group.showsLinePrefix`,
    /// and the one thing the row renderer should ask.
    var showsLinePrefix: Bool { isBus || mixesLines }

    /// `rows` is `predictions` on the wire — the Kotlin field name. Renamed here
    /// because a block's contents read as rows at every use site in the views.
    private enum CodingKeys: String, CodingKey {
        case key, header, headerVariants, label, mixesLines, isBus, railComplete
        case rows = "predictions"
    }

    init(key: String, header: String, headerVariants: [String] = [],
         label: String, mixesLines: Bool, isBus: Bool = false, rows: [DepartureRow],
         railComplete: Bool = false) {
        self.key = key
        self.header = header
        // The full header is always the widest rung, so a group given no ladder
        // (an older payload, or a block a refresh invented) still has one — of
        // exactly one rung, which behaves as the old unconditional render did.
        self.headerVariants = headerVariants.isEmpty ? [header] : headerVariants
        self.label = label
        self.mixesLines = mixesLines
        self.isBus = isBus
        self.rows = rows
        self.railComplete = railComplete
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        let header = try c.decode(String.self, forKey: .header)
        let variants = try c.decodeIfPresent([String].self, forKey: .headerVariants) ?? []
        self.key = try c.decode(String.self, forKey: .key)
        self.header = header
        self.headerVariants = variants.isEmpty ? [header] : variants
        self.label = try c.decodeIfPresent(String.self, forKey: .label) ?? ""
        self.mixesLines = try c.decodeIfPresent(Bool.self, forKey: .mixesLines) ?? false
        // Absent on a board written before bus rows carried their route, which
        // is the same state as "not a bus block" as far as the renderer goes.
        self.isBus = try c.decodeIfPresent(Bool.self, forKey: .isBus) ?? false
        self.rows = try c.decodeIfPresent([DepartureRow].self, forKey: .rows) ?? []
        self.railComplete = (try? c.decodeIfPresent(Bool.self, forKey: .railComplete)) ?? false
    }

    func with(rows: [DepartureRow]) -> BoardGroup {
        BoardGroup(key: key, header: header, headerVariants: headerVariants,
                   label: label, mixesLines: mixesLines, isBus: isBus, rows: rows,
                   railComplete: railComplete)
    }

    // MARK: Block rules the extension has to restate
    //
    // KMP owns both of these — `MultiLineBoardProcessor.isBus` and
    // `Group.mixesLines` — and every group that arrives over the wire already
    // carries the answers. They exist here only for the two paths that must
    // build a block WITHOUT KMP: the legacy flat keys, and the extension's own
    // REST refresh. Both had their own copy until they were pulled together
    // here; two copies of a rule KMP already owns is one more than the one
    // that should not exist at all.

    /// Whether a station groups by POLE rather than by platform.
    /// Mirror of `MultiLineBoardProcessor.isBus`.
    static func isBus(mode: String) -> Bool {
        mode.trimmingCharacters(in: .whitespaces).lowercased() == "bus"
    }

    /// Whether a block carries more than one line — a plain fact about its
    /// contents. Mirror of `MultiLineBoardProcessor.Group.mixesLines`.
    ///
    /// Whether a row DRAWS its line is `showsLinePrefix`, which is not the same
    /// question: a bus pole draws the route number whatever it holds.
    ///
    static func mixesLines(_ rows: [DepartureRow]) -> Bool {
        var seen = Set<String>()
        for row in rows where !row.lineShort.isEmpty {
            seen.insert(row.lineShort)
            if seen.count > 1 { return true }
        }
        return false
    }
}

extension BoardFeed {
    /// This feed's key in `WidgetNotice.hidden`: `WidgetNoticeBuilder.feedKey` in
    /// Kotlin. Includes the stop: poles of one card can share a line and direction.
    var noticeKey: String { "\(station)|\(line)|\(direction)" }
}

// MARK: - WidgetNotice

/// A station closure as the app sends it. Mirrors `WidgetNotice` in
/// `core/commonMain/.../util/WidgetNoticeBuilder.kt`; both sides change together.
/// Every decision (which boards it hides, which words fit) is made there, by the
/// same rules as the Android widget. This side only draws.
struct WidgetNotice: Codable, Equatable {
    /// "Station closed", "Exit only", "Closes 23:35".
    let title: String
    /// The status strip: bold part, then the rest.
    let strip: String
    let stripText: String
    /// Every board here is hidden: the message replaces the departures.
    let closed: Bool
    /// The lines under the title, for the small widget and for medium/large.
    let rowsNarrow: [String]
    let rowsWide: [String]
    /// Feeds the notice hides, as "station|line|direction" (see `BoardFeed.noticeKey`).
    let hidden: [String]
    /// Epoch seconds. Past it, ignore the notice until the app writes again.
    let validUntil: Int

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? ""
        strip = try c.decodeIfPresent(String.self, forKey: .strip) ?? ""
        stripText = try c.decodeIfPresent(String.self, forKey: .stripText) ?? ""
        closed = try c.decodeIfPresent(Bool.self, forKey: .closed) ?? false
        rowsNarrow = try c.decodeIfPresent([String].self, forKey: .rowsNarrow) ?? []
        rowsWide = try c.decodeIfPresent([String].self, forKey: .rowsWide) ?? []
        hidden = try c.decodeIfPresent([String].self, forKey: .hidden) ?? []
        validUntil = try c.decodeIfPresent(Int.self, forKey: .validUntil) ?? 0
    }

    /// Whether this notice hides [feed]: its trains must stay off the widget,
    /// including after the extension's own refresh.
    func hides(_ feed: BoardFeed) -> Bool { hidden.contains(feed.noticeKey) }
}

/// A National Rail board while the backend's switch is off
/// (`nationalRail.enabled`): its words, drawn in place of the trains, with
/// "Paused" where the "ago" timer goes. Decided by the app in shared Kotlin
/// (`WidgetRailPaused` in WidgetAppGroup.kt); set by this extension's own
/// refresh when the backend answers `rail_off`, cleared when a fetch works.
/// A pause the app wrote ([byApp]: its rail flag is off for this phone or
/// account) is lifted only by the app: the backend's own switch can be on
/// while the app's is off (code review, 2026-12-25).
struct WidgetRailPaused: Codable, Equatable {
    let title: String
    let detail: String
    let footer: String
    /// Written by the app, not by this extension. Absent from older builds.
    var byApp: Bool = false

    /// The words when the extension learns of it itself (Kotlin's
    /// `RailStation.PAUSED_*`; the two change together).
    static let compiled = WidgetRailPaused(title: "Live train times paused", detail: "Your station is saved", footer: "Paused")

    init(title: String, detail: String, footer: String) {
        self.title = title
        self.detail = detail
        self.footer = footer
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? Self.compiled.title
        detail = try c.decodeIfPresent(String.self, forKey: .detail) ?? Self.compiled.detail
        footer = try c.decodeIfPresent(String.self, forKey: .footer) ?? Self.compiled.footer
        byApp = (try? c.decodeIfPresent(Bool.self, forKey: .byApp)) ?? false
    }
}

// MARK: - WidgetData

struct WidgetData {
    let stationName: String
    /// National Rail: [stationName] and its shorter forms, longest first, from
    /// KMP `RailOneLine.placeVariants`. The header says the longest that fits;
    /// empty means the name alone (TfL, and boards written before the field).
    var stationNameVariants: [String] = []
    /// National Rail "Trains to show": the picked company codes, empty for
    /// every company. Read by the refresh, never drawn (`regroupRail`).
    var railPicked: [String] = []
    /// National Rail "Time to get here", in minutes, 0 for none: a train leaving
    /// sooner than that is not on the board (Kotlin `RailBoard.reachable`).
    var railWalkMin: Int = 0
    /// National Rail: epoch ms up to which the backend says the board is
    /// complete (CONTRACT §4 `coversUntil`), or nil where it gave none. Lets the
    /// board say "No more trains tonight" ([RailQuiet]).
    var railCoversUntilMs: Double? = nil
    /// National Rail: the served words for its silences (`board.rail.*`), from
    /// the widget table, set per timeline build. Never stored on the board.
    var railWords: [String: String] = [:]
    /// CANONICAL line id ("hammersmith-city") — an identity, never shown. The
    /// legacy refresh path keys the predictions payload on it.
    let lineName: String
    /// [lineName] as a person reads it, resolved by KMP. Only the fallback
    /// header uses it; a board with real groups renders KMP's header text.
    let lineDisplay: String
    let direction: String
    let mode: String
    /// The board as blocks — the unit the views render and page between.
    let groups: [BoardGroup]
    let status: String
    let lastUpdated: Date
    let isEmpty: Bool
    /// The GROUPING id of the station on screen, or "" for a board read from
    /// the legacy single-station keys.
    ///
    /// Carried on the data rather than looked up in the views because every
    /// interactive control on this widget now has to name its station: paging
    /// and refresh are per-station once two widgets can show two different
    /// boards, and a control that acted on "the widget" would move the wrong
    /// one.
    var stationId: String = ""
    /// The naptan the extension's own refresh calls, and which (line,
    /// direction) pairs to keep out of the reply. Empty on the legacy path,
    /// where `WidgetRefreshService` falls back to the flat keys.
    var feeds: [BoardFeed] = []
    /// How many departures this station shows under each header — the user's
    /// own setting, mirroring `WidgetBoard.rowCap` in
    /// `core/iosMain/platform/WidgetAppGroup.kt`.
    ///
    /// The extension cannot read the preference itself (it lives in the app's
    /// NSUserDefaults suite, not the App Group), which is why this board used to
    /// show three rows whatever the home screen was showing. `group.rows` is
    /// RESERVES, so this is applied at render — always clamped by what the
    /// family can physically draw, since a medium widget has room for three rows
    /// however high the setting goes. See `BoardMetrics.rows(for:)`.
    var rowCap: Int = 3

    /// A station closure, decided by the app in shared Kotlin (I12-13). Read it
    /// through `activeNotice(at:)`, never raw: past its `validUntil` the app has
    /// to decide again, and until it does the board is drawn as if there were none.
    var notice: WidgetNotice? = nil

    /// National Rail switched off: the words to draw instead of the trains.
    var railPaused: WidgetRailPaused? = nil

    /// [notice], if it still holds at [date].
    func activeNotice(at date: Date) -> WidgetNotice? {
        guard let notice, date.timeIntervalSince1970 < TimeInterval(notice.validUntil) else { return nil }
        return notice
    }

    /// Why this board has nothing to draw. Set ONLY by the factories below, so
    /// the four states cannot overlap or need a precedence rule between them.
    ///
    /// This was three parallel flags (`isSignedOut`, `removedStationName`,
    /// `needsStation`) plus a computed property that ordered them. Nothing ever
    /// read the flags directly — every consumer went through [emptyReason] — so
    /// they bought nothing but the ability to set two at once and the question of
    /// which would win. One value cannot disagree with itself.
    ///
    /// Private because it is only half the answer: an empty board with no reason
    /// recorded still means something (see [emptyReason]), and a caller reading
    /// this raw would miss it.
    private var reason: EmptyReason? = nil

    /// Why this board has nothing to draw, or nil when it has something.
    ///
    /// Everything user-visible about an empty board comes through here: the
    /// empty view's three copy variants and the trace's [stateName] are each a
    /// total switch over it, so a state added later cannot silently inherit
    /// another one's wording.
    ///
    /// The `?? .noStations` is load-bearing. `WidgetData.empty` is constructed in
    /// several places that pre-date these states and records no reason, and "the
    /// user tracks no stations" is exactly what a bare empty board has always
    /// meant. Without the default those boards would report no reason at all and
    /// render nothing under the roundel.
    var emptyReason: EmptyReason? {
        guard isEmpty else { return nil }
        return reason ?? .noStations
    }

    /// The four ways a board can have nothing to show. Mutually exclusive by
    /// construction — only `StationResolver` builds them, in one ordered ladder.
    enum EmptyReason: Equatable {
        /// The account signed out. The directory is wiped, but every widget's
        /// configuration survives, so signing back in restores all of them.
        case signedOut
        /// The user tracks no stations: a fresh install, or the last board
        /// deleted. Indistinguishable from each other here by design — see
        /// `StationResolver` rung 2.
        case noStations
        /// Nothing has ever said which station this widget is for.
        case needsStation
        /// The station it was configured for is no longer tracked.
        case removed(station: String)

        /// The key this state's copy is published under — see Kotlin
        /// `WidgetStateCopy`. A raw string rather than a synthesised one because
        /// it crosses a process boundary into a table written by a different
        /// language: a rename on either side has to be a deliberate edit in both,
        /// not something a Swift refactor can do on its own.
        var stateName: String {
            switch self {
            case .signedOut:    return "SIGNED_OUT"
            case .noStations:   return "NO_STATIONS"
            case .needsStation: return "NEEDS_STATION"
            case .removed:      return "REMOVED"
            }
        }
    }

    /// Which state this board is in, as one word, for the on-device trace.
    ///
    /// Lives here rather than on `StationResolver` because every input is a
    /// property of this type: the resolver decides which board to build, and
    /// this describes the board that came out. Reading it off the data means the
    /// trace cannot claim a rung the renderer did not take.
    ///
    /// An extension has no attachable console (`os_log` is write-only on the
    /// test device), so "which state is this widget actually in" is otherwise
    /// unanswerable without pulling the App Group and inferring it.
    var stateName: String {
        switch emptyReason {
        case .signedOut:    return "signedOut"
        case .noStations:   return "none"
        case .needsStation: return "unset"
        case .removed:      return "removed"
        case nil:
            // `waiting` is told from a genuinely quiet station by the TIMESTAMP,
            // not by the row count: `StationResolver.waiting(at:)` dates its
            // board to the epoch because no fetch has produced one, where a
            // station whose last train has gone carries the time of the fetch
            // that said so.
            if groups.isEmpty { return hasTimestamp ? "quiet" : "waiting" }
            return "live"
        }
    }

    /// Whether the extension's own REST refresh could do anything for this board.
    ///
    /// Two boards are fetchable: one carrying its own [feeds], and the legacy
    /// single-station board, which has no station id and is served by the flat
    /// `widget_api_*` keys.
    ///
    /// ⚠️ **A tracked station whose payload has not been written yet is NOT.**
    /// Its feeds live in that payload — the naptan to call and the (line,
    /// direction) pairs to keep — so there is literally nothing to ask the API
    /// for. It is also dated to the epoch, which makes it permanently "stale", so
    /// without this check the timeline path started a task group, a timeout timer
    /// and a WidgetKit enumeration on EVERY build to produce zero targets.
    ///
    /// Used by the provider's staleness guard and by
    /// `WidgetRefreshService.targetStations`, which must agree or one of them
    /// fetches something the other will not render.
    var isFetchable: Bool {
        guard !isEmpty else { return false }
        return !feeds.isEmpty || stationId.isEmpty
    }

    // A `departures` property that flattened every block used to live here, and
    // it is deliberately gone: the render path only ever asked it three
    // questions — is it empty, give me the first few, how many — and answering
    // any of them by materialising the whole board is work paid on a process
    // iOS cold-launched to service one tap.
    //
    // Two of the three callers have since gone as well:
    //
    // - `firstDepartures(_:)` went with the small family's old layout, which
    //   showed the first three rows of whatever block happened to come first —
    //   precisely the behaviour that hid every other platform from it. It pages
    //   blocks like the medium board now, so nothing wants a flat prefix.
    // - `departureCount` existed for one `os_log` line in the timeline provider
    //   that has been folded into the trace. It walked every row of every block
    //   to produce a number nobody read, on the path it was measuring.

    /// Whether the board has any row at all, without building the list.
    ///
    /// Short-circuits on the first non-empty block — one comparison in the
    /// common case, against a full flatMap before.
    var hasDepartures: Bool { groups.contains { !$0.rows.isEmpty } }

    // MARK: Sections (how a tall canvas divides its blocks)

    /// The board split into at most [count] stacked sections, each of which
    /// pages through the blocks it was given.
    ///
    /// ## The problem this exists for
    /// The large board used to render blocks top-down against a whole-board row
    /// budget: the first platform took what it wanted, the next took the
    /// remainder, and a third platform got nothing and was simply not drawn. A
    /// user tracking three platforms at one station could not reach the third on
    /// the biggest widget iOS offers — and there was no arrow to say so, because
    /// paging was a medium-only feature.
    ///
    /// Sections turn the canvas into two boards. Two platforms fill them one
    /// each, exactly as before. Three or more start sharing: the sections page,
    /// and every platform is reachable.
    ///
    /// ## Related blocks travel together
    /// A split purely by count would put the Piccadilly westbound above and the
    /// Piccadilly eastbound below — two halves of one journey decision, on
    /// opposite ends of the widget, each paging past the other line's platforms
    /// to be compared. So blocks are collected into RUNS of related ones first
    /// (see [affinity]) and the split falls on a run boundary: at a station
    /// tracking the Piccadilly and the Victoria both ways, the top half pages
    /// the Piccadilly's two platforms and the bottom half the Victoria's.
    ///
    /// This is the one place a renderer reorders KMP's blocks, and it is
    /// deliberate: within a run the board's order is untouched (unassigned last,
    /// the pin, the soonest train), and runs appear in the order their first
    /// member did — so whatever KMP put at the top of the board still leads the
    /// top section. It is also a pure function of the block list, so every entry
    /// of a timeline sections identically and no page moves under an arrow.
    ///
    /// ## It always returns [count] sections, even empty ones
    /// A station with one platform gets a section holding it and a section
    /// holding nothing, and the renderer draws the empty one's cells anyway. The
    /// board's cell count is what fixes its cell HEIGHTS — see
    /// `BoardWidgetView.platformSections` — so a section that disappeared when a
    /// platform went quiet would resize every other row on the widget.
    func sections(_ count: Int) -> [[BoardGroup]] {
        guard count > 1 else { return [groups] }
        // Padded to [count] on every path below, so the caller can rely on the
        // shape rather than checking it. The split itself is binary — an upper
        // half and a lower half — and a third section would need a different
        // rule than "the most balanced boundary", not just another loop.
        func padded(_ split: [[BoardGroup]]) -> [[BoardGroup]] {
            split + Array(repeating: [], count: max(0, count - split.count))
        }
        guard groups.count > 1 else { return padded([groups]) }

        let isBus = BoardGroup.isBus(mode: mode)
        var order: [String] = []
        var byAffinity: [String: [BoardGroup]] = [:]
        for group in groups {
            let key = affinity(group, isBus: isBus)
            if byAffinity[key] == nil { order.append(key); byAffinity[key] = [] }
            byAffinity[key]?.append(group)
        }
        let runs = order.compactMap { byAffinity[$0] }

        // One run means every block is the same thing to a passenger — three
        // platforms of one line, or a board with no line vocabulary to judge by.
        // There is no boundary worth respecting, so it splits on count, and the
        // ODD block goes up: with three platforms that is what puts the pager on
        // the top section, where the eye lands first.
        guard runs.count > 1 else {
            let cut = (groups.count + 1) / 2
            return padded([Array(groups.prefix(cut)), Array(groups.dropFirst(cut))])
        }

        // The boundary that leaves the two halves closest in size. Balance is
        // the point — a section holding four platforms next to one holding one
        // wastes the space the large family exists to give.
        var bestCut = 1
        var bestDiff = Int.max
        var taken = 0
        for cut in 1..<runs.count {
            taken += runs[cut - 1].count
            let diff = abs(taken - (groups.count - taken))
            // `<=`, so a tie hands the extra run UPWARDS for the same reason the
            // single-run split does.
            if diff <= bestDiff { bestDiff = diff; bestCut = cut }
        }
        return padded([runs.prefix(bestCut).flatMap { $0 },
                       runs.dropFirst(bestCut).flatMap { $0 }])
    }

    /// What makes two blocks "the same thing" for [sections].
    ///
    /// **Rail: the line.** Two platforms of the Piccadilly are one line's two
    /// directions, and that is the pairing a passenger holds in their head. The
    /// lines are read off the rows because that is where they are — `lineShort`
    /// is resolved by KMP on every row of every rail board (`mixesLines` only
    /// decides whether it is DRAWN). A block with several lines is its own kind:
    /// a shared Circle/District platform pairs with another shared one, not with
    /// a Circle-only platform.
    ///
    /// **Bus: the routes calling at the pole.** A bus block IS a pole, so pole
    /// identity groups nothing — every block would be its own run. What makes
    /// two poles one thing is the routes they serve: route 39 northbound and
    /// route 39 southbound are two naptans on opposite sides of the same road,
    /// and that association lives in [feeds], where `station` is the pole (the
    /// bus block key, see `MultiLineBoardProcessor.groupKeyFor`) and `line` is
    /// the route.
    ///
    /// Both fall back to the block's own key, which yields one run per block and
    /// therefore the plain balanced split — the right answer when there is
    /// nothing to reason from (a legacy board with no feeds, rows written before
    /// `lineShort` existed).
    private func affinity(_ group: BoardGroup, isBus: Bool) -> String {
        if isBus {
            let routes = Set(feeds.lazy.filter { $0.station == group.key && !$0.line.isEmpty }
                                       .map { $0.line })
            return routes.isEmpty ? "pole:\(group.key)"
                                  : "route:\(routes.sorted().joined(separator: ","))"
        }
        let lines = Set(group.rows.lazy.map { $0.lineShort }.filter { !$0.isEmpty })
        return lines.isEmpty ? "block:\(group.key)"
                             : "line:\(lines.sorted().joined(separator: ","))"
    }

    /// True once the App Group has a real `widget_last_updated` timestamp — lets
    /// the footer show a live ticking "ago" only when there's genuine data age
    /// (avoids a decades-long count from the epoch-0 sentinel).
    var hasTimestamp: Bool { lastUpdated.timeIntervalSince1970 > 0 }

    /// How old this payload is at a given entry's date. Negative clock skew is
    /// clamped away — a future timestamp means the clocks disagree, not that the
    /// data is fresher than fresh.
    func ageMs(at date: Date) -> Double {
        guard hasTimestamp else { return .greatestFiniteMagnitude }
        return max(0, date.timeIntervalSince(lastUpdated) * 1000)
    }

    // MARK: Fallback grouping (no groups on the wire)

    /// Blocks derived locally from a flat departures list.
    ///
    /// The ONLY caller is a board that arrived without groups: the legacy
    /// single-station keys, and the window between installing a build that sends
    /// them and the first push that does. It groups by `platform`, which is the
    /// rule this file exists to stop relying on — correct for rail, and on bus it
    /// collapses unlettered poles exactly as described in `BoardGroup`.
    ///
    /// That is acceptable HERE and nowhere else, because the legacy keys describe
    /// a single (line, direction) board, which is one pole by definition — there
    /// is nothing to collapse. Any board that can have two poles has groups.
    static func fallbackGroups(_ rows: [DepartureRow],
                               lineDisplay: String,
                               mode: String) -> [BoardGroup] {
        var order: [String] = []
        var map: [String: [DepartureRow]] = [:]
        for row in rows {
            let key = (row.platform.isEmpty || row.platform.lowercased() == "unknown")
                ? "" : row.platform
            if map[key] == nil { map[key] = []; order.append(key) }
            map[key]?.append(row)
        }
        let isBus = BoardGroup.isBus(mode: mode)
        return order.map { key in
            let rows = map[key] ?? []
            // No ladder: this header was assembled here and the rules for
            // shortening it live in KMP. One rung renders it as-is.
            return BoardGroup(
                key: key,
                header: fallbackHeader(platform: key, lineDisplay: lineDisplay),
                label: key,
                mixesLines: BoardGroup.mixesLines(rows),
                isBus: isBus,
                rows: rows
            )
        }
    }

    /// "Piccadilly: Platform 1" — the header for a locally-derived block.
    ///
    /// A deliberately poorer string than KMP's, and it should stay that way
    /// rather than growing toward parity: matching `headerFor` here would mean a
    /// second implementation of the board's header rules in a language that
    /// cannot be tested against the first. Boards with real groups never reach
    /// it.
    ///
    /// Android parity note (`StationlyFormatters.platformHeaderText` +
    /// `formatLinePrefix`): no travel-direction suffix is appended. A past
    /// iOS-only session added " (Eastbound)"/" (Inbound)" that Android never
    /// shows; removed. A backend platform string that already carries one
    /// ("Platform 2 (Westbound)") passes through untouched — that is
    /// backend-owned content, not client-invented text.
    private static func fallbackHeader(platform: String, lineDisplay: String) -> String {
        let rawPlat = platform.trimmingCharacters(in: .whitespaces)
        let line = lineDisplay.trimmingCharacters(in: .whitespaces)

        var plat = ""
        if !rawPlat.isEmpty && rawPlat.lowercased() != "unknown" {
            let lower = rawPlat.lowercased()
            plat = (lower.hasPrefix("platform") || lower.hasPrefix("stop")) ? rawPlat : "Platform \(rawPlat)"
        }

        switch (line.isEmpty, plat.isEmpty) {
        case (false, false): return "\(line): \(plat)"
        case (false, true):  return line
        case (true, false):  return plat
        default:             return ""
        }
    }

    /// Convenience init for the paths that only have a flat list — the legacy
    /// keys, previews, placeholders. Derives blocks via [fallbackGroups].
    init(stationName: String, lineName: String, lineDisplay: String = "",
         direction: String, mode: String, departures: [DepartureRow],
         status: String, lastUpdated: Date, isEmpty: Bool,
         stationId: String = "", feeds: [BoardFeed] = [], rowCap: Int = 3) {
        // The pre-`lineDisplay` fallback: capitalising a canonical id is what
        // rendered "Hammersmith-City", so it is last resort only — KMP writes
        // both keys on every board write, making this a window of one push.
        let display = lineDisplay.isEmpty ? lineName.capitalized : lineDisplay
        self.init(
            stationName: stationName, lineName: lineName, lineDisplay: display,
            direction: direction, mode: mode,
            groups: Self.fallbackGroups(departures, lineDisplay: display, mode: mode),
            status: status, lastUpdated: lastUpdated, isEmpty: isEmpty,
            stationId: stationId, feeds: feeds, rowCap: rowCap
        )
    }

    init(stationName: String, lineName: String, lineDisplay: String,
         direction: String, mode: String, groups: [BoardGroup],
         status: String, lastUpdated: Date, isEmpty: Bool,
         stationId: String = "", feeds: [BoardFeed] = [], rowCap: Int = 3) {
        self.stationName = stationName
        self.lineName = lineName
        self.lineDisplay = lineDisplay
        self.direction = direction
        self.mode = mode
        self.groups = groups
        self.status = status
        self.lastUpdated = lastUpdated
        self.isEmpty = isEmpty
        self.stationId = stationId
        self.feeds = feeds
        self.rowCap = rowCap
    }

    // Used for Xcode Previews and widget placeholder state
    static var placeholder: WidgetData {
        WidgetData(
            stationName: "Arsenal",
            lineName: "piccadilly",
            lineDisplay: "Piccadilly",
            direction: "Eastbound",
            mode: "tube",
            departures: [
                DepartureRow(destination: "Cockfosters",  platform: "1", eta: "2 min", isDue: false, stopLetter: nil),
                DepartureRow(destination: "Heathrow T5",  platform: "2", eta: "5 min", isDue: false, stopLetter: nil),
                DepartureRow(destination: "Cockfosters",  platform: "1", eta: "8 min", isDue: false, stopLetter: nil),
                DepartureRow(destination: "Heathrow T123",platform: "2", eta: "12 min",isDue: false, stopLetter: nil),
            ],
            status: "Good Service",
            lastUpdated: Date(),
            isEmpty: false
        )
    }

    // Shown when no station has been selected in the main app yet
    static var empty: WidgetData {
        WidgetData(
            stationName: "No station set",
            lineName: "",
            direction: "",
            mode: "",
            departures: [],
            status: "",
            lastUpdated: Date(),
            isEmpty: true
        )
    }

    /// A board with nothing on it and a recorded reason why.
    ///
    /// The three states below were three copies of this, differing in one
    /// assignment each.
    ///
    /// ## `lastUpdated` is NOW, and that is load-bearing for all of them
    /// The timeline provider fetches whatever it holds once that is older than
    /// `staleAfterSeconds`, so an empty board dated to the epoch would send
    /// every single build down the path these states exist to stop. Belt and
    /// braces — `isFetchable` rejects them first — but a board that describes
    /// itself honestly cannot be misread by a future caller that forgets to.
    private static func empty(_ reason: EmptyReason) -> WidgetData {
        var data = WidgetData(
            stationName: "",
            lineName: "",
            direction: "",
            mode: "",
            departures: [],
            status: "",
            lastUpdated: Date(),
            isEmpty: true
        )
        data.reason = reason
        return data
    }

    /// Shown when the account signed out — see `AppGroupKeys.signedOut`.
    static var signedOut: WidgetData { empty(.signedOut) }

    /// Shown when the user tracks no stations at all.
    ///
    /// Named for the state rather than matching `EmptyReason.noStations`, so
    /// that a bare `.noStations` in a `WidgetData` position cannot be read as
    /// the enum case. The type already had one static/case name collision
    /// (`needsStation`) and it was not worth a second.
    ///
    /// `WidgetData.empty` reports the same reason by default — this is for the
    /// callers that mean it deliberately rather than by omission.
    static var noStationsTracked: WidgetData { empty(.noStations) }

    /// Shown when nothing has said which station this widget is for.
    ///
    /// The widget has no configuration, and this extension has no way to invent
    /// one: a timeline provider is handed no widget identity, so it cannot know
    /// which widget is asking or what it showed last. Every previous attempt to
    /// answer anyway became a substitution bug — see `StationResolver` rung 3.
    static var needsStation: WidgetData { empty(.needsStation) }

    /// Shown when the configured station is no longer one the user tracks.
    static func removed(station name: String) -> WidgetData {
        empty(.removed(station: name))
    }

    // MARK: Tick layer (Android consistency contract)
    //
    // Swift mirror of android ui/util/PredictionTicker.tickPredictions +
    // core StationlyFormatters.formatMinutesRemaining. The Android widget
    // NEVER blits the stored eta string — it was current at write time and is
    // stale a minute later. Each timeline entry re-derives every row against
    // that entry's wall-clock date, so the pre-rendered per-minute entries
    // count down ("5 min" → "4 min"), shed departed trains, and shift the
    // queue — with zero WidgetKit refresh-budget cost and no network.
    // The grace period, the retention gate and the "Gone" label are no longer
    // constants here: they are `BoardPolicy` in `core/config`, resolved by the
    // app from the SDUI home-config map and republished into the App Group with
    // the fallback copy table. This target reads them off `BoardTickPolicy` and
    // decides nothing.
    //
    // What is still hardcoded, and must stay so, is the arithmetic underneath
    // them: "Due" below 60s and floor rounding above it. That is the definition
    // of a minute rather than a judgement about one — see `minutes(_:nowMs:)`.

    /// The board re-derived for the given instant: ETAs counted down, departed
    /// trains shed, the queue shifted.
    ///
    /// Block order and identity are untouched — they are KMP's, and a board that
    /// re-ordered itself between timeline entries would move pages under the
    /// user's arrows. Blocks left with no rows at all ARE dropped: an empty page
    /// is nothing to arrow to, and a board whose blocks all empty renders the
    /// "No departures" row, exactly as before.
    ///
    /// `keepAtLeast` is the row slots the caller can display, and it only takes
    /// effect once the payload is at least [retentionMinAgeMs] old — see there.
    /// Pass 0 to never retain.
    func ticked(at date: Date,
                keepAtLeast minRows: Int = 0,
                policy: BoardTickPolicy = .compiled) -> WidgetData {
        guard !groups.isEmpty else { return self }
        let nowMs = date.timeIntervalSince1970 * 1000.0

        // National Rail boards have their own rules (scheduled order, the feed
        // decides when a train has gone, stale status withdrawn). See RailTick.
        if RailTick.isRail(mode: mode, line: lineName) {
            let syncedMs = lastUpdated.timeIntervalSince1970 * 1000.0
            // Paused: no trains, whatever an older write left behind.
            // Its words among the trains, on this entry's clock (Kotlin
            // `RailPages.lines`): a long wait above the train that ends it, the
            // end of service under the last of a page that holds them all.
            let quiet = RailQuiet(nowMs: nowMs, coversUntilMs: railCoversUntilMs, words: railWords)
            let railGroups = railPaused != nil ? [] : groups.compactMap { group -> BoardGroup? in
                let rows = RailTick.tick(group.rows, nowMs: nowMs, syncedAtMs: syncedMs, policy: policy,
                                         walkMin: railWalkMin)
                guard !rows.isEmpty else { return nil }
                return group.with(rows: quiet.lines(rows, whole: group.railComplete).map { line in
                    switch line {
                    case .train(let row): return row
                    case .note(let text, let dim): return DepartureRow.note(text, dim: dim)
                    }
                })
            }
            var out = WidgetData(
                stationName: stationName, lineName: lineName, lineDisplay: lineDisplay,
                direction: direction, mode: mode, groups: railGroups, status: status,
                lastUpdated: lastUpdated, isEmpty: isEmpty,
                stationId: stationId, feeds: feeds, rowCap: rowCap
            )
            out.notice = notice
            out.railPaused = railPaused
            out.stationNameVariants = stationNameVariants
            out.railPicked = railPicked
            out.railWalkMin = railWalkMin
            out.railCoversUntilMs = railCoversUntilMs
            out.railWords = railWords
            return out
        }

        // Decided once for the whole board, because it is a property of the
        // PAYLOAD rather than of any block: every block here was written by the
        // same fetch and is therefore exactly as old as every other.
        let retain = minRows > 0 && ageMs(at: date) >= policy.retentionMinAgeMs

        // Retention is then a per-BLOCK question: a busy Platform 1 with six
        // upcoming trains says nothing about whether a quiet Platform 2 should
        // hold its last departures. Deciding it globally let one crowded
        // platform suppress "Gone" rows on every other one.
        let tickedGroups = groups.compactMap { group -> BoardGroup? in
            let rows = Self.tickGroup(group.rows, nowMs: nowMs,
                                      keepAtLeast: retain ? minRows : 0, policy: policy)
            return rows.isEmpty ? nil : group.with(rows: rows)
        }

        // stationId/feeds carried through: every timeline entry is a ticked
        // copy, so dropping them here would leave the rendered board with no
        // idea which station it is — and its paging and refresh buttons acting
        // on whatever the legacy keys happened to hold.
        //
        // `reason` is not listed because it cannot reach here: every board that
        // records one has no groups, so the guard above returns `self` with it
        // intact. An empty state that ever gains blocks must carry it here too.
        //
        // `notice` and `railPaused` ARE carried: every entry is a ticked copy,
        // and dropping them here lost a part-closed station's strip (and a
        // paused rail board's words) from the first entry on (2026-12-20).
        var out = WidgetData(
            stationName: stationName, lineName: lineName, lineDisplay: lineDisplay,
            direction: direction, mode: mode, groups: tickedGroups, status: status,
            lastUpdated: lastUpdated, isEmpty: isEmpty,
            stationId: stationId, feeds: feeds, rowCap: rowCap
        )
        out.notice = notice
        out.railPaused = railPaused
        out.stationNameVariants = stationNameVariants
        out.railPicked = railPicked
        out.railWalkMin = railWalkMin
        out.railCoversUntilMs = railCoversUntilMs
        out.railWords = railWords
        return out
    }

    /// One block's rows at `nowMs`, with its own shortfall backfilled.
    private static func tickGroup(_ rows: [DepartureRow],
                                  nowMs: Double,
                                  keepAtLeast minRows: Int,
                                  policy: BoardTickPolicy) -> [DepartureRow] {
        let cutoff = nowMs - policy.departedGraceMs

        // Split departed from live. Null-target rows can't be judged, so they
        // count as live and pass through untouched.
        var live: [DepartureRow] = []
        var departed: [DepartureRow] = []
        for row in rows {
            guard let target = row.targetEpochMs else { live.append(row); continue }
            if target >= cutoff { live.append(row) } else { departed.append(row) }
        }

        // Back-fill ONLY this block's shortfall. Where its live rows already
        // fill the slots, departed rows stay dropped — retaining them would
        // push genuine upcoming trains out of view, since their earlier
        // targets sort them to the top.
        let shortfall = max(0, minRows - live.count)
        let retained: [DepartureRow] = shortfall > 0
            ? Array(departed
                .sorted { ($0.targetEpochMs ?? 0) < ($1.targetEpochMs ?? 0) }
                .suffix(shortfall))      // keep the most recent departures
            : []

        // bumpGroup applies the monotonic label bump — two trains in one block
        // can't share a label ("Due, Due" → "Due, 1 min").
        return bumpGroup(retained + live, nowMs: nowMs, policy: policy)
    }

    private static func bumpGroup(_ group: [DepartureRow],
                                  nowMs: Double,
                                  policy: BoardTickPolicy) -> [DepartureRow] {
        let cutoff = nowMs - policy.departedGraceMs
        func isDeparted(_ row: DepartureRow) -> Bool {
            guard let t = row.targetEpochMs else { return false }
            return t < cutoff
        }

        // Retained departed rows are labelled, never ticked: counting them
        // down past zero ("Due" forever, or a negative minute) is exactly the
        // confusion this feature exists to remove. They also sit OUT of the
        // monotonic bump below, so they can't shift a real train's label.
        //
        // "Gone" over "Departed" on purpose: this column is monospaced and the
        // widest label sets the destination's truncation point, so 4 chars
        // keeps long station names intact where 8 would clip them. It also
        // matches the rhythm of "Due" — both are states, not durations.
        let departedRows = group.filter(isDeparted).map {
            $0.relabelled(eta: policy.departedLabel, isDue: false, departed: true)
        }
        let group = group.filter { !isDeparted($0) }

        if group.count <= 1 {
            // Single row still re-derives against current now — through the SAME
            // labelling as a bumped one (a one-row block has nothing to collide
            // with, so the bump is a no-op). This used to be a parallel branch
            // flagging `isDue: secs < 30`, which labelled a lone 45-second train
            // "Due" while reporting isDue = false — and this view tints from the
            // flag, so that train rendered amber where the identical train on a
            // busier platform rendered red. Mirrors Kotlin `BoardTicker.label`.
            return departedRows + group.map { row in
                guard let minutes = Self.minutes(row, nowMs: nowMs) else { return row }
                return row.relabelled(eta: Self.label(minutes), isDue: minutes == 0)
            }
        }
        let withTarget = group.filter { $0.targetEpochMs != nil }
            .sorted { $0.targetEpochMs! < $1.targetEpochMs! }
        let withoutTarget = group.filter { $0.targetEpochMs == nil }
        var prevMin = -1   // "Due" == 0; -1 means nothing taken yet
        let bumped = withTarget.map { row -> DepartureRow in
            let effective = max(Self.minutes(row, nowMs: nowMs) ?? 0, prevMin + 1)
            prevMin = effective
            return row.relabelled(eta: Self.label(effective), isDue: effective == 0)
        }
        // Departed first (chronological), null-target rows pin to the end.
        return departedRows + bumped + withoutTarget
    }

    /// Whole minutes until this row arrives, or nil when it has no target.
    /// FLOOR rounding, matching Kotlin's `Long` division and the platform signs.
    private static func minutes(_ row: DepartureRow, nowMs: Double) -> Int? {
        guard let target = row.targetEpochMs else { return nil }
        let secs = (target - nowMs) / 1000.0
        return secs < 60 ? 0 : Int(secs / 60)
    }

    /// The board's word for a whole-minute countdown; zero is "Due".
    /// `isDue` means exactly "this row reads Due" — see Kotlin `BoardTicker.label`.
    private static func label(_ minutes: Int) -> String {
        // Hours once it is hours, as core's StationlyFormatters.formatMinutes: "2h 40m", not "160 min".
        if minutes == 0 { return "Due" }
        if minutes < 60 { return "\(minutes) min" }
        return minutes % 60 == 0 ? "\(minutes / 60)h" : "\(minutes / 60)h \(minutes % 60)m"
    }
}

// MARK: - AppGroupStorage

/// Reads departure data from the App Group NSUserDefaults container that is
/// shared between the main app (written by KMP Platform.ios.kt) and this
/// widget extension.
class AppGroupStorage {
    static let shared = AppGroupStorage()
    private init() {}

    private let appGroupID = AppGroupID.value

    /// Shared — see `AppGroupDefaults`. Read on every timeline build and every
    /// render, in a process launched fresh for each.
    private var defaults: UserDefaults? { AppGroupDefaults.shared }

    /// Whether the account signed out — see `AppGroupKeys.signedOut`.
    ///
    /// Checked before rendering AND before fetching. Both matter: the render is
    /// what a signed-out user must not see, and the fetch is what would put it
    /// back. Absent means signed in, which is the right default — a widget on a
    /// device that has never signed out has no flag to read.
    var isSignedOut: Bool { defaults?.bool(forKey: AppGroupKeys.signedOut) ?? false }

    // MARK: - Multi-station

    /// Every station the user tracks, in the app's own order — the list the
    /// widget's configuration picker offers.
    ///
    /// Written by KMP on every board change (`AppGroupKeys.WIDGET_STATIONS`).
    /// Empty is a legitimate answer, not an error: a signed-out user, or one
    /// who has not added a board yet, genuinely has nothing to pick from.
    func readStations() -> [StationEntity] {
        guard let raw = defaults?.string(forKey: AppGroupKeys.stations),
              let data = raw.data(using: .utf8),
              let refs = try? JSONDecoder().decode([StationRef].self, from: data)
        else { return [] }
        return refs.map { StationEntity(id: $0.id, name: $0.name, mode: $0.mode, lines: $0.lines) }
    }

    /// The published "nothing to show, and here is why" table.
    ///
    /// Falls back to the baked-in defaults when the app has not written it yet —
    /// a fresh install whose first board write has not run, or a widget added
    /// before the app was ever opened. See `BoardFallbackTable.fallbackDefaults`.
    ///
    /// Read ONCE per timeline build, never per entry: the table changes only
    /// when the backend copy does, while the row selected from it changes every
    /// minute. Reading it per entry would put a `UserDefaults` lookup and a JSON
    /// decode inside WidgetKit's archiving pass ~20 times per widget to produce
    /// the identical table every time.
    func readFallbackTable() -> BoardFallbackTable {
        guard let raw = defaults?.string(forKey: AppGroupKeys.boardFallback),
              let data = raw.data(using: .utf8),
              let table = try? JSONDecoder().decode(BoardFallbackTable.self, from: data)
        else { return BoardFallbackTable() }
        return table
    }

    // MARK: - Widget placement

    /// One placed widget, as the extension itself sees it.
    ///
    /// `at` is what makes removal detectable at all: a widget that is gone stops
    /// refreshing, so its stamp stops moving. See `readPlacements`.
    struct WidgetPlacementStamp: Codable {
        let station: String
        let family: String
        let at: TimeInterval
    }

    /// Record that a widget showing [station] at [family] was just asked for a
    /// timeline.
    ///
    /// Called from the timeline provider, which is the one place that knows both
    /// halves. A read-modify-write on a single small array: WidgetKit builds one
    /// extension process and serialises timeline requests within it, so there is
    /// no cross-process race to lose here, and the worst case if one were lost
    /// is a stamp that refreshes on the next build a few minutes later.
    func notePlacement(station: String, family: String) {
        guard !station.isEmpty else { return }
        let now = Date().timeIntervalSince1970
        var stamps = readPlacementStamps()
        if let index = stamps.firstIndex(where: { $0.station == station && $0.family == family }) {
            stamps[index] = WidgetPlacementStamp(station: station, family: family, at: now)
        } else {
            stamps.append(WidgetPlacementStamp(station: station, family: family, at: now))
        }
        // Bounded so a user who has churned through many stations over months
        // cannot grow this without limit. Oldest first out; the app trims it
        // further against the real count on every foreground.
        if stamps.count > Self.maxPlacementStamps {
            stamps = Array(stamps.sorted { $0.at > $1.at }.prefix(Self.maxPlacementStamps))
        }
        writePlacementStamps(stamps)
    }

    /// Both directions of the stamp list, private because the pair is only ever
    /// a read-modify-write of the whole array and [notePlacement] is the one
    /// operation anybody wants. The encode half used to be written out twice —
    /// once inline above and once in a `writePlacementStamps` that no longer had
    /// any caller at all.
    ///
    /// The app reads the same key through its own decoder in `HomeStateProbe`;
    /// it is a separate target and cannot see these.
    private func readPlacementStamps() -> [WidgetPlacementStamp] {
        guard let raw = defaults?.string(forKey: AppGroupKeys.placements),
              let data = raw.data(using: .utf8),
              let stamps = try? JSONDecoder().decode([WidgetPlacementStamp].self, from: data)
        else { return [] }
        return stamps
    }

    private func writePlacementStamps(_ stamps: [WidgetPlacementStamp]) {
        guard let defaults else { return }
        guard let encoded = try? JSONEncoder().encode(stamps),
              let raw = String(data: encoded, encoding: .utf8) else { return }
        defaults.set(raw, forKey: AppGroupKeys.placements)
    }

    private static let maxPlacementStamps = 24

    // MARK: - Which station a widget shows

    /// The board a widget should render for its configured station.
    ///
    /// The decision itself lives in `StationResolver` — this is the seam the
    /// rest of the extension goes through. Kept as a method on the storage type
    /// so every existing call site reads the same way it always has, and so
    /// `WidgetRefreshService` and the timeline provider cannot end up resolving
    /// the same widget differently.
    func readWidgetData(for configured: StationEntity?) -> WidgetData {
        StationResolver.board(for: configured)
    }

    /// One station's board, or nil when it has not been written yet.
    ///
    /// The "not yet" case is a real one and is NOT an error: the directory and
    /// the per-station boards are separate `NSUserDefaults` writes, so a
    /// timeline build landing between them sees a station it has no payload for.
    /// It renders that station empty — never a different station's departures.
    func board(for station: StationEntity) -> WidgetData? {
        guard let stored = storedBoard(station.id) else { return nil }
        return widgetData(from: stored)
    }

    /// One station's stored board, or nil if it is not there to be read.
    private func storedBoard(_ stationId: String?) -> StoredBoard? {
        guard let stationId, !stationId.isEmpty,
              let raw = defaults?.string(forKey: AppGroupKeys.board(stationId)),
              let data = raw.data(using: .utf8),
              let board = try? JSONDecoder().decode(StoredBoard.self, from: data),
              !board.stationName.isEmpty
        else { return nil }
        return board
    }

    private func widgetData(from board: StoredBoard) -> WidgetData {
        let lineDisplay = board.lineDisplay?.isEmpty == false
            ? board.lineDisplay! : board.lineName.capitalized
        let lastUpdated = board.lastUpdated > 0
            ? Date(timeIntervalSince1970: TimeInterval(board.lastUpdated))
            : Date(timeIntervalSince1970: 0)

        // A board written by a build older than `groups` still has to render, so
        // its flat predictions are grouped locally — see `fallbackGroups` for
        // why that is safe only as a fallback. The window is one push long.
        guard !board.groups.isEmpty else {
            var legacy = WidgetData(
                stationName: board.stationName, lineName: board.lineName,
                lineDisplay: lineDisplay, direction: board.direction, mode: board.mode,
                departures: board.predictions, status: board.status ?? "",
                lastUpdated: lastUpdated, isEmpty: false,
                stationId: board.id, feeds: board.feeds, rowCap: board.rowCap
            )
            legacy.notice = board.notice
            legacy.railPaused = board.railPaused
            // A rail board's own fields too: an empty board written with no
            // groups lost "No more trains tonight" and its short names here
            // (code review, 2026-12-27).
            legacy.stationNameVariants = board.stationNameVariants
            legacy.railPicked = board.railPicked
            legacy.railWalkMin = board.railWalkMin
            legacy.railCoversUntilMs = board.railCoversUntilMs
            return legacy
        }

        var data = WidgetData(
            stationName: board.stationName,
            lineName: board.lineName,
            lineDisplay: lineDisplay,
            direction: board.direction,
            mode: board.mode,
            groups: board.groups,
            status: board.status ?? "",
            lastUpdated: lastUpdated,
            isEmpty: false,
            stationId: board.id,
            feeds: board.feeds,
            rowCap: board.rowCap
        )
        data.notice = board.notice
        data.railPaused = board.railPaused
        data.stationNameVariants = board.stationNameVariants
        data.railPicked = board.railPicked
        data.railWalkMin = board.railWalkMin
        data.railCoversUntilMs = board.railCoversUntilMs
        return data
    }

    /// Mirrors `core/iosMain/platform/WidgetAppGroup.kt`. Both sides change together.
    private struct StationRef: Decodable {
        let id: String
        let name: String
        let mode: String
        let lines: [String]
    }

    private struct StoredBoard: Decodable {
        let id: String
        let stationId: String
        let stationName: String
        /// Absent on a board written before it was sent, and empty for TfL.
        let stationNameVariants: [String]
        let railPicked: [String]
        /// Absent on a board written before it was sent: no walk time.
        let railWalkMin: Int
        let railCoversUntilMs: Double?
        let lineName: String
        /// Optional: absent on a board written before the key existed.
        let lineDisplay: String?
        let direction: String
        let mode: String
        let status: String?
        let lastUpdated: Int
        let feeds: [BoardFeed]
        /// The station's `rowsPerPlatform` setting — see `WidgetData.rowCap`.
        /// Absent on a board written before it was sent, which decodes to the
        /// depth that build hardcoded.
        let rowCap: Int
        /// The board as blocks. Empty on a pre-`groups` payload, which
        /// `readWidgetData` handles by grouping `predictions` locally.
        let groups: [BoardGroup]
        let predictions: [DepartureRow]
        /// A station closure (I12-13). Absent on older boards and when none applies.
        /// `try?`, so a malformed notice can never cost the whole board.
        let notice: WidgetNotice?
        /// National Rail switched off. Absent everywhere else; `try?` as above.
        let railPaused: WidgetRailPaused?

        init(from decoder: Decoder) throws {
            let c = try decoder.container(keyedBy: CodingKeys.self)
            self.id = try c.decode(String.self, forKey: .id)
            self.stationId = try c.decode(String.self, forKey: .stationId)
            self.stationName = try c.decode(String.self, forKey: .stationName)
            self.lineName = try c.decode(String.self, forKey: .lineName)
            self.lineDisplay = try c.decodeIfPresent(String.self, forKey: .lineDisplay)
            self.direction = try c.decode(String.self, forKey: .direction)
            self.mode = try c.decode(String.self, forKey: .mode)
            self.status = try c.decodeIfPresent(String.self, forKey: .status)
            self.lastUpdated = try c.decodeIfPresent(Int.self, forKey: .lastUpdated) ?? 0
            self.feeds = try c.decodeIfPresent([BoardFeed].self, forKey: .feeds) ?? []
            // Normalised on the way IN, so no renderer has to defend against a
            // zero or negative depth arriving from a build that wrote one. A
            // board must always be able to draw at least one row.
            self.rowCap = max(1, try c.decodeIfPresent(Int.self, forKey: .rowCap) ?? 3)
            self.groups = try c.decodeIfPresent([BoardGroup].self, forKey: .groups) ?? []
            self.predictions = try c.decodeIfPresent([DepartureRow].self, forKey: .predictions) ?? []
            self.notice = (try? c.decodeIfPresent(WidgetNotice.self, forKey: .notice)) ?? nil
            self.railPaused = (try? c.decodeIfPresent(WidgetRailPaused.self, forKey: .railPaused)) ?? nil
            self.stationNameVariants = (try? c.decodeIfPresent([String].self, forKey: .stationNameVariants)) ?? []
            self.railPicked = (try? c.decodeIfPresent([String].self, forKey: .railPicked)) ?? []
            self.railWalkMin = max(0, (try? c.decodeIfPresent(Int.self, forKey: .railWalkMin)) ?? 0)
            self.railCoversUntilMs = (try? c.decodeIfPresent(Double.self, forKey: .railCoversUntilMs)) ?? nil
        }

        private enum CodingKeys: String, CodingKey {
            case id, stationId, stationName, stationNameVariants, railPicked, railWalkMin, railCoversUntilMs, lineName, lineDisplay, direction, mode
            case status, lastUpdated, feeds, rowCap, groups, predictions, notice, railPaused
        }
    }

    // MARK: - Legacy single-station keys

    /// The pre-multi-station board, written by KMP for whichever station leads
    /// the home screen.
    ///
    /// Renamed from `readWidgetData()` so it can no longer be reached by
    /// accident: it used to be the fall-through for *any* configuration that
    /// could not be honoured, which meant a widget whose station was deleted
    /// silently jumped to the primary board through a path that can be
    /// arbitrarily stale. It now has exactly one caller — a widget with no
    /// configuration at all, on a device with no directory — which is the case
    /// these keys were written for.
    func legacyBoard() -> WidgetData {
        guard let defaults = defaults else {
            storageLog.error("cannot open App Group suite \(self.appGroupID, privacy: .public)")
            return .empty
        }

        let stationName = defaults.string(forKey: AppGroupKeys.stationName) ?? ""
        let lineName    = defaults.string(forKey: AppGroupKeys.lineName)    ?? ""
        let lineDisplay = defaults.string(forKey: AppGroupKeys.lineDisplay) ?? ""
        let direction   = defaults.string(forKey: AppGroupKeys.direction)    ?? ""
        let mode        = defaults.string(forKey: AppGroupKeys.mode)         ?? ""
        let status      = defaults.string(forKey: AppGroupKeys.status)       ?? ""
        let tsRaw       = defaults.double(forKey: AppGroupKeys.lastUpdated)
        let lastUpdated = tsRaw > 0 ? Date(timeIntervalSince1970: tsRaw) : Date(timeIntervalSince1970: 0)

        guard !stationName.isEmpty else { return .empty }

        let predictionsJson = defaults.string(forKey: AppGroupKeys.predictions) ?? "[]"
        let departures: [DepartureRow]
        do {
            departures = try JSONDecoder().decode([DepartureRow].self, from: Data(predictionsJson.utf8))
        } catch {
            storageLog.error("legacy predictions failed to decode: \(error.localizedDescription, privacy: .public)")
            departures = []
        }

        return WidgetData(
            stationName: stationName,
            lineName: lineName,
            lineDisplay: lineDisplay,
            direction: direction,
            mode: mode,
            departures: departures,
            status: status,
            lastUpdated: lastUpdated,
            isEmpty: false
        )
    }
}
