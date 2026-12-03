import XCTest

/// Support: the sheet opens, shows payable tiers at Apple's prices, and closes
/// without paying. Never taps Pay (that opens Apple's payment sheet).
final class SupportTests: StationlyTestCase {

    func testSheetShowsTiersAtStorePrices() throws {
        let sheet = SupportFlow.openSheetFromProfile(from: try signedInHome())
        let tiers = sheet.tierLabels
        step("Tiers are offered") {
            XCTAssertFalse(tiers.isEmpty, "The support sheet shows no tiers")
        }
        step("Prices are the App Store's (I12-14)") {
            // With StoreKit's answer in, a tier reads Apple's price for the
            // buyer's region, e.g. "£3.99", not the server's whole "£4".
            // Whole amounts mean the products never loaded.
            let priced = tiers.filter { $0.range(of: #"\d+[.,]\d{2}"#, options: .regularExpression) != nil }
            XCTAssertEqual(priced.count, tiers.count,
                           "Some tiers show no App Store price (StoreKit products missing?): \(tiers)")
        }
        step("Pay button names an amount") {
            XCTAssertTrue(sheet.payLabel.range(of: #"\d"#, options: .regularExpression) != nil,
                          "Pay button has no amount: '\(sheet.payLabel)'")
        }
        step("Swipe the sheet away") {
            sheet.dismiss()
            XCTAssertFalse(sheet.isShown, "The support sheet did not close")
        }
    }
}
