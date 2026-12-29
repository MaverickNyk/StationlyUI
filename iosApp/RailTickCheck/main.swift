// Stubs and cases for run.sh. Not part of any Xcode target.
import Foundation

struct BoardTickPolicy { var railStatusMaxAgeMs: Double = 300_000; var railStaleDepartedGraceMs: Double = 120_000; var railFeedTrustMs: Double = 150_000 }
struct DepartureRow {
    let destination: String; let platform: String; let eta: String; let targetEpochMs: Double?
    let rail: RailDetail?; let railLabel: String
    func railRelabelled(clock: String, label: String) -> DepartureRow {
        DepartureRow(destination: destination, platform: platform, eta: clock, targetEpochMs: targetEpochMs, rail: rail, railLabel: label)
    }
}
var failures = 0
func check<T: Equatable>(_ a: T, _ b: T, _ what: String) {
    if a == b { print("  ok  \(what)") } else { failures += 1; print("FAIL  \(what): \(a) != \(b)") }
}
func ms(_ iso: String) -> Double { ISO8601DateFormatter().date(from: iso)!.timeIntervalSince1970 * 1000 }
func at(_ hhmm: String) -> Double { ms("2026-12-12T\(hhmm):00Z") }
func row(_ dest: String, _ r: RailDetail) -> DepartureRow {
    DepartureRow(destination: dest, platform: "", eta: "", targetEpochMs: r.departsMs, rail: r, railLabel: "")
}
let now = at("07:31")
let board = [
    row("Bristol", RailDetail(stdMs: at("07:57"), status: "DELAYED", serviceId: "4")),
    row("Portsmouth", RailDetail(stdMs: at("07:42"), status: "ON_TIME", serviceId: "1")),
    row("Guildford", RailDetail(stdMs: at("07:50"), status: "EXPECTED", expectedMs: at("07:58"), serviceId: "2")),
    row("Basingstoke", RailDetail(stdMs: at("07:53"), status: "CANCELLED", serviceId: "3")),
    row("Woking", RailDetail(stdMs: at("08:05"), status: "ON_TIME", serviceType: "bus", serviceId: "5")),
]
let p = BoardTickPolicy()
let fresh = RailTick.tick(board, nowMs: now, syncedAtMs: now - 20_000, policy: p)
check(fresh.map(\.eta), ["07:42", "07:50", "07:53", "07:57", "08:05"], "fresh: scheduled order, UK clock (GMT)")
check(fresh.map(\.railLabel), ["On time", "Exp 07:58", "Cancelled", "Delayed", "On time"], "fresh: station-display labels")
let stale = RailTick.tick(board, nowMs: now, syncedAtMs: now - 6 * 60_000, policy: p)
check(stale.map(\.railLabel), ["", "", "Cancelled", "", ""], "stale: every status withdrawn but cancelled")
// The widget's own age (Kotlin BoardPolicy.railWidgetStatusMaxAgeMs, 15 min):
// its data is minutes old between updates, so a status stands through a gap.
var widget = p; widget.railStatusMaxAgeMs = 900_000
check(RailTick.tick(board, nowMs: now, syncedAtMs: now - 8 * 60_000, policy: widget).map(\.railLabel),
      ["On time", "Exp 07:58", "Cancelled", "Delayed", "On time"], "widget: 8 minutes old, every status stands")
check(RailTick.tick(board, nowMs: now, syncedAtMs: now - 16 * 60_000, policy: widget).map(\.railLabel),
      ["", "", "Cancelled", "", ""], "widget: 16 minutes old, withdrawn but cancelled")
let late = [row("Guildford", RailDetail(stdMs: at("07:20"), status: "DELAYED", serviceId: "L"))]
check(RailTick.tick(late, nowMs: now, syncedAtMs: now - 10_000, policy: p).count, 1, "late train stays while fresh")
check(RailTick.tick(late, nowMs: now, syncedAtMs: now - 600_000, policy: p).count, 0, "late train goes by the clock once stale")
check(RailTick.tick(late, nowMs: now, syncedAtMs: nil, policy: p).count, 0, "never synced counts as stale")
check(RailTick.clock(ms("2026-07-01T07:15:00Z")), "08:15", "BST")
let toPortsmouth = RailDetail(callsAt: ["9100WOKING", "9100GUILDFD", "9100PHBR"])
check(RailTick.admits(destId: "9100PHBR", rail: toPortsmouth, allowed: ["9100WOKING"]), true, "calling at Woking")
check(RailTick.admits(destId: "9100PHBR", rail: toPortsmouth, allowed: ["9100RDNG4AB"]), false, "not calling at Reading")
check(RailTick.admits(destId: "", rail: RailDetail(), allowed: ["9100WOKING"]), true, "fails open with nothing to judge")
let split = RailDetail(destinations: [RailDestination(id: "9100PHBR", name: "P"), RailDestination(id: "9100SOTON", name: "S")])
check(RailTick.admits(destId: "9100PHBR", rail: split, allowed: ["9100SOTON"]), true, "each end of a split counts")
// "Terminating at" (FilterMode.DESTINATIONS): an end only, never a stop on the way.
check(RailTick.admits(destId: "9100PHBR", rail: toPortsmouth, allowed: ["9100WOKING"], endsOnly: true), false, "terminating at Woking: it only calls there")
check(RailTick.admits(destId: "9100PHBR", rail: toPortsmouth, allowed: ["9100PHBR"], endsOnly: true), true, "terminating at Portsmouth Harbour")
check(RailTick.admits(destId: "9100PHBR", rail: split, allowed: ["9100SOTON"], endsOnly: true), true, "each end of a split is an end")
// Decoding what Kotlin writes (encodeDefaults=true, so nulls are present).
let kotlinJson = #"{"stdMs":1765524120000,"status":"ON_TIME","expectedMs":null,"uncertain":false,"reason":null,"operator":"SWR","operatorCode":"SW","coaches":10,"serviceType":null,"callsAt":["9100WOKING"],"destinations":[],"lineHint":null,"circular":false,"serviceId":"X","newField":1}"#
let decoded = try! JSONDecoder().decode(RailDetail.self, from: Data(kotlinJson.utf8))
check(decoded.coaches, 10, "decodes Kotlin's RailInfo JSON, ignoring unknown keys")
check(decoded.operator, "SWR", "operator survives the backticked name")
// The one-line note (Kotlin RailOneLine.note / platform / isLate), on ticked rows.
func ticked(_ r: RailDetail, platform: String = "", syncedAgoMs: Double = 20_000) -> DepartureRow {
    let raw = DepartureRow(destination: "Brighton", platform: platform, eta: "", targetEpochMs: r.departsMs, rail: r, railLabel: "")
    return RailTick.tick([raw], nowMs: now, syncedAtMs: now - syncedAgoMs, policy: p)[0]
}
let onTimePlat = ticked(RailDetail(stdMs: at("07:42"), status: "ON_TIME", serviceId: "n1"), platform: "3")
check(RailTick.note(onTimePlat), "Plat 3", "on time with a platform: the platform")
check(RailTick.note(onTimePlat, short: true), "Plat 3", "small family: the platform too")
let onTimeNone = ticked(RailDetail(stdMs: at("07:42"), status: "ON_TIME", serviceId: "n2"))
check(RailTick.note(onTimeNone), "On time", "on time, no platform yet: on time")
check(RailTick.note(onTimeNone, short: true), "", "small family: nothing, the destination gets the room")
let expected = ticked(RailDetail(stdMs: at("07:50"), status: "EXPECTED", expectedMs: at("07:58"), serviceId: "n3"), platform: "4")
check(RailTick.isLate(expected), true, "expected late is late")
check(RailTick.note(expected), "Exp 07:58", "late beats the platform")
check(RailTick.note(expected, short: true), "07:58", "small family: the expected time alone")
let delayed = ticked(RailDetail(stdMs: at("07:50"), status: "DELAYED", serviceId: "n4"))
check(RailTick.note(delayed, short: true), "Delayed", "delayed")
let cancelled = ticked(RailDetail(stdMs: at("07:53"), status: "CANCELLED", serviceId: "n5"), platform: "2")
check(RailTick.note(cancelled), "Cancelled", "cancelled")
check(RailTick.note(cancelled, short: true), "Canc.", "small family: Canc.")
check(RailTick.platform(cancelled), "", "a cancelled train has no platform")
let bus = ticked(RailDetail(stdMs: at("08:05"), status: "ON_TIME", serviceType: "bus", serviceId: "n6"), platform: "")
check(RailTick.note(bus), "Bus", "a replacement bus says Bus")
let staleLate = ticked(RailDetail(stdMs: at("07:50"), status: "EXPECTED", expectedMs: at("07:58"), serviceId: "n7"), platform: "2", syncedAgoMs: 6 * 60_000)
check(RailTick.isLate(staleLate), false, "stale: not claimed late")
check(RailTick.note(staleLate), "Plat 2", "stale: the platform only")
// The code review's rules (2026-12-22), Kotlin RailBoard's.
check(ticked(RailDetail(stdMs: at("07:30"), status: "ON_TIME", serviceId: "d1")).railLabel, "Due", "on time a minute past its time: Due")
check(ticked(RailDetail(stdMs: at("07:31"), status: "ON_TIME", serviceId: "d2")).railLabel, "On time", "on time at its minute: On time")
let gone = [row("Reading", RailDetail(stdMs: at("07:28"), status: "ON_TIME", serviceId: "g1"))]
check(RailTick.tick(gone, nowMs: now, syncedAtMs: now - 20_000, policy: p).count, 1, "the feed decides while it is talking")
check(RailTick.tick(gone, nowMs: now, syncedAtMs: now - 200_000, policy: p).count, 0, "past the trust window the clock does, before statuses go stale")
let left = [row("Woking", RailDetail(stdMs: at("07:30"), status: "ON_TIME", serviceId: "h1", stops: [RailStopDetail(at: "07:33")]))]
check(RailTick.tick(left, nowMs: now, syncedAtMs: now - 20_000, policy: p).count, 0, "an actual time at a later stop: gone, whatever the row says")
let cancelledLong = [row("Basingstoke", RailDetail(stdMs: at("07:20"), status: "CANCELLED", serviceId: "c1"))]
check(RailTick.tick(cancelledLong, nowMs: now, syncedAtMs: now - 20_000, policy: p).count, 1, "cancelled, feed talking: kept while listed")
check(RailTick.tick(cancelledLong, nowMs: now, syncedAtMs: now - 600_000, policy: p).count, 0, "cancelled, stale: goes with the clock like the rest")
let walk = [
    row("Soon", RailDetail(stdMs: at("07:35"), status: "ON_TIME", serviceId: "w1")),
    row("Catchable", RailDetail(stdMs: at("07:45"), status: "ON_TIME", serviceId: "w2")),
    row("Held", RailDetail(stdMs: at("07:33"), status: "DELAYED", serviceId: "w3")),
]
check(RailTick.tick(walk, nowMs: now, syncedAtMs: now - 20_000, policy: p, walkMin: 10).map(\.destination), ["Held", "Catchable"], "ten minutes away: too soon is hidden, delayed is kept")
check(RailTick.tick(walk, nowMs: now, syncedAtMs: now - 20_000, policy: p, walkMin: 45).map(\.destination), ["Held"], "a walk time over 30 minutes counts as 30")
check(RailTick.tick(walk, nowMs: now, syncedAtMs: now - 20_000, policy: p).count, 3, "no walk time: every train")
// RailQuiet: Kotlin RailQuietTest, case for case (London, December: GMT).
func lon(_ s: String) -> Double { ms("2026-12-\(s.prefix(2))T\(s.suffix(5)):00Z") }
func qrow(_ t: String, _ status: String = "ON_TIME") -> DepartureRow {
    row("Oxford", RailDetail(stdMs: lon(t), status: status, serviceId: t))
}
func quiet(_ now: String, _ covers: String? = nil, _ words: [String: String] = [:]) -> RailQuiet {
    RailQuiet(nowMs: lon(now), coversUntilMs: covers.map(lon), words: words)
}
check(quiet("17 01:26").waits([qrow("17 04:56"), qrow("17 05:11"), qrow("17 05:17")]), [0: "No trains until 04:56"], "quiet: only the morning's trains")
check(quiet("16 14:00").waits([qrow("16 15:00"), qrow("16 16:00")]), [:], "quiet: an hourly train is not a long wait")
check(quiet("16 14:00").waits([qrow("16 15:01")]).count, 1, "quiet: just over an hour is")
check(quiet("17 01:00").waits([qrow("17 01:05"), qrow("17 04:50"), qrow("17 05:20")]), [1: "No trains until 04:50"], "quiet: the gap between night and morning")
check(quiet("16 14:00").waits([qrow("16 14:10"), qrow("16 16:40"), qrow("16 19:15")]), [:], "quiet: gaps in the day are only gaps")
check(Array(quiet("17 00:50").waits([qrow("17 02:00", "CANCELLED"), qrow("17 05:12")]).keys), [1], "quiet: a cancelled train does not end a wait")
check(quiet("17 00:50").waits([qrow("17 02:00", "CANCELLED")]), [:], "quiet: nothing but a cancelled train")
check(quiet("17 00:50").waits([qrow("17 00:10", "EXPECTED")]), [:], "quiet: a late train still to leave is what runs next")
let night = [qrow("16 23:41"), qrow("17 00:15")]
check(quiet("16 23:10", "17 03:09").closing(night), "No more trains tonight", "quiet: the last train of the night")
check(quiet("16 23:10", "17 01:10").closing(night), nil, "quiet: only two hours known, one may follow")
check(quiet("16 23:10").closing(night), nil, "quiet: a list cut short claims nothing")
check(quiet("17 00:20", "17 04:19").closing([qrow("17 00:31")]), "No more trains tonight", "quiet: after midnight is still tonight")
check(quiet("16 14:00", "16 17:59").closing([qrow("16 14:10")]), nil, "quiet: a quiet branch line by day")
check(quiet("17 03:30", "17 07:29").closing([qrow("17 03:50")]), nil, "quiet: the new day has begun")
let lastCancelled = [qrow("16 23:41"), qrow("17 00:15", "CANCELLED")]
check(quiet("16 23:10", "17 03:09").closing(lastCancelled), "No more trains tonight", "quiet: a cancelled last train")
check(quiet("16 23:10", "17 03:09").closing(Array(lastCancelled.dropFirst())), "No more trains tonight", "quiet: nothing left running")
check(quiet("16 23:10", "17 03:09").closing([]), nil, "quiet: an empty board has its own words")
check(quiet("17 01:26", "17 05:25").empty()?.title, "No more trains tonight", "quiet: empty in the night")
check(quiet("17 01:26", "17 05:25").empty()?.detail, "The next one will show here", "quiet: and what happens next")
check(quiet("16 11:00", "16 14:53").empty()?.title, "No trains in the next 4 hours", "quiet: empty for four hours")
check(quiet("16 11:00", "16 13:00").empty()?.title, "No trains in the next 2 hours", "quiet: empty for two")
check(quiet("16 13:50", "16 14:53").empty()?.title, "No trains in the next hour", "quiet: what was known runs out")
check(quiet("16 14:20", "16 14:53").empty()?.title, nil, "quiet: under an hour known")
check(quiet("16 15:00", "16 14:53").empty()?.title, nil, "quiet: past what was known")
check(quiet("17 01:26").empty()?.title, nil, "quiet: never told")
let served = quiet("17 01:26", "17 05:25", ["board.rail.night": "Service is over", "board.rail.wait": "First train {time}", "board.rail.next": " \n"])
check(served.empty()?.title, "Service is over", "quiet: the served words")
check(served.empty()?.detail, "The next one will show here", "quiet: a blank one is no words at all")
check(served.waits([qrow("17 04:56")]), [0: "First train 04:56"], "quiet: a served wait")
// 28 March 2027: 01:00 GMT becomes 02:00 BST, so 03:30 is 02:30 UTC. The
// 03:30 is the morning's first train (Kotlin RailQuietTest, the clocks).
let forward = RailQuiet(nowMs: ms("2027-03-28T00:30:00Z"))
let lastBefore = row("Oxford", RailDetail(stdMs: ms("2027-03-28T00:40:00Z"), status: "ON_TIME", serviceId: "n1"))
let firstAfter = row("Oxford", RailDetail(stdMs: ms("2027-03-28T02:30:00Z"), status: "ON_TIME", serviceId: "m1"))
check(forward.waits([lastBefore, firstAfter]).keys.sorted(), [1], "quiet: the night the clocks go forward ends at three by the clock")
let wrongClock = RailQuiet(nowMs: lon("17 13:28") - 7 * 365 * 24 * 3_600_000)
check(wrongClock.waits([qrow("21 13:20"), qrow("21 13:50")]), [:], "quiet: a wrong clock is not a wait of years")
// RailQuiet.lines: the words among the trains (Kotlin RailPages.lines).
func said(_ lines: [RailQuiet.Line]) -> [String] {
    lines.map { line -> String in
        switch line {
        case .train(let r): return RailTick.clock(r.rail?.stdMs ?? 0)
        case .note(let text, let dim): return dim ? "(\(text))" : text
        }
    }
}
check(said(quiet("16 23:10", "17 03:09").lines(night, whole: true)), ["23:41", "00:15", "(No more trains tonight)"], "lines: the end of service under the last, dim")
check(said(quiet("16 23:10", "17 03:09").lines(night, whole: false)), ["23:41", "00:15"], "lines: a page that was cut claims nothing")
check(said(quiet("16 23:10").lines(night, whole: true)), ["23:41", "00:15"], "lines: no notes where nothing is known")
check(said(quiet("17 01:26").lines([qrow("17 04:56"), qrow("17 05:11")], whole: true)), ["No trains until 04:56", "04:56", "05:11"], "lines: the wait above the train that ends it")
check(said(quiet("17 01:00", "17 05:00").lines([qrow("17 01:05"), qrow("17 04:50")], whole: true)), ["01:05", "No trains until 04:50", "04:50"], "lines: the gap between the last and the first")
print(failures == 0 ? "ALL PASSED" : "\(failures) FAILED"); exit(failures == 0 ? 0 : 1)
