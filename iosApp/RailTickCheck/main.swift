// Stubs and cases for run.sh. Not part of any Xcode target.
import Foundation

struct BoardTickPolicy { var railStatusMaxAgeMs: Double = 300_000; var railStaleDepartedGraceMs: Double = 120_000 }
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
// Decoding what Kotlin writes (encodeDefaults=true, so nulls are present).
let kotlinJson = #"{"stdMs":1765524120000,"status":"ON_TIME","expectedMs":null,"uncertain":false,"reason":null,"operator":"SWR","operatorCode":"SW","coaches":10,"serviceType":null,"callsAt":["9100WOKING"],"destinations":[],"lineHint":null,"circular":false,"serviceId":"X","newField":1}"#
let decoded = try! JSONDecoder().decode(RailDetail.self, from: Data(kotlinJson.utf8))
check(decoded.coaches, 10, "decodes Kotlin's RailInfo JSON, ignoring unknown keys")
check(decoded.operator, "SWR", "operator survives the backticked name")
print(failures == 0 ? "ALL PASSED" : "\(failures) FAILED"); exit(failures == 0 ? 0 : 1)
