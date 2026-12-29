import Foundation
import XCTest

/// Everything a run can be told from outside, read from the environment.
///
/// The runner (`scripts/ios-uitest.sh`) loads `StationlyUITests/uitest.local`
/// (git-ignored) and the shell environment, and hands each `UITEST_*` value to
/// the test process as `TEST_RUNNER_UITEST_*`, which XCTest strips back to
/// `UITEST_*`. Nothing secret is ever written into a source file.
///
/// A test that needs a value it was not given SKIPS with the reason (via
/// `require`), rather than failing: a missing test account is a fact about
/// the phone, not a bug in the app.
enum TestConfig {

    private static let env = ProcessInfo.processInfo.environment

    static func value(_ key: String) -> String? {
        guard let v = env[key]?.trimmingCharacters(in: .whitespacesAndNewlines), !v.isEmpty else { return nil }
        return v
    }

    static func flag(_ key: String) -> Bool {
        guard let v = value(key)?.lowercased() else { return false }
        return ["1", "true", "yes", "on"].contains(v)
    }

    /// The value, or skip the calling test with a message naming the key.
    static func require(_ key: String, for purpose: String) throws -> String {
        guard let v = value(key) else {
            throw XCTSkip("\(purpose): set \(key) in iosApp/StationlyUITests/uitest.local (see uitest.local.example)")
        }
        return v
    }

    // MARK: - Accounts

    /// A staging account that signs in with email and password. Apple and
    /// Google sign-in run in Apple's and Google's own sheets, which a UI test
    /// cannot drive, so the account suite uses this one.
    static var accountEmail: String? { value("UITEST_EMAIL") }
    static var accountPassword: String? { value("UITEST_PASSWORD") }

    /// The suite that signs the phone out may run. Set by the runner's
    /// `--allow-sign-out`; never on by default, because signing out a phone
    /// whose owner uses Sign in with Apple needs that person to sign back in.
    static var allowSignOut: Bool { flag("UITEST_ALLOW_SIGN_OUT") }

    /// What the signed-in account's supporter state should be: "yes", "no",
    /// or unset (not checked).
    static var expectSupporter: Bool? {
        guard let v = value("UITEST_EXPECT_SUPPORTER")?.lowercased() else { return nil }
        return ["1", "true", "yes"].contains(v)
    }

    // MARK: - The station the setup suite adds and removes

    /// Must NOT already be on the phone's home screen: the suite adds it, then
    /// deletes it, and refuses to touch a station the owner already has.
    static var station: StationSpec {
        StationSpec(
            mode: value("UITEST_STATION_MODE") ?? "Tube",
            query: value("UITEST_STATION_QUERY") ?? "Oxford Circus",
            nameContains: value("UITEST_STATION_NAME") ?? value("UITEST_STATION_QUERY") ?? "Oxford Circus"
        )
    }

    /// The busy National Rail board the rail tours open (`UITEST_RAIL_STATION`,
    /// part of its name): one with several train companies, so Choose has plates.
    static var railStation: String { value("UITEST_RAIL_STATION") ?? "Pancras" }

    // MARK: - Making room on a full account

    /// The most stations an account may have (the app's quota). At this many,
    /// "add a station" shows the limit notice instead of the picker.
    static var stationLimit: Int { value("UITEST_STATION_LIMIT").flatMap(Int.init) ?? 4 }

    /// The owner's station a test may delete to make room, and add back after
    /// (owner, 2026-12-08: "you are free to delete a station and add it back").
    /// Re-added with its first line and every direction, so pick one with
    /// default settings. Only ever this station, never another.
    static var spareStation: StationSpec {
        StationSpec(
            mode: value("UITEST_SPARE_MODE") ?? "DLR",
            query: value("UITEST_SPARE_QUERY") ?? "East India",
            nameContains: value("UITEST_SPARE_NAME") ?? value("UITEST_SPARE_QUERY") ?? "East India"
        )
    }
}

/// A station to add, described the way a person would find it.
struct StationSpec: CustomStringConvertible {
    /// Matched against the mode card's label, ignoring case ("Tube", "Bus").
    let mode: String
    /// Typed into the search field.
    let query: String
    /// Picks the result row, and later finds the card on home.
    let nameContains: String

    var description: String { "\(mode) / \(nameContains)" }
}
