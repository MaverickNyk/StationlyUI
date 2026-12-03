import XCTest

/// Gets the app back to its first screen (home, or login when signed out)
/// from wherever the previous test left it, without relaunching.
///
/// Tries the way a person would: close a sheet, then press the visible back
/// button, repeatedly. Every screen a test can reach has a tagged back button;
/// a new screen must add its own to `backButtons`, or reuse falls back to a
/// relaunch (correct, just slower and costlier on the rate limit).
enum Navigator {

    private static let backButtons = [
        A11yID.Profile.back,
        A11yID.Selection.back,
        A11yID.StationSettings.back,
        A11yID.HomeSettings.back,
        A11yID.Login.back,
    ]

    /// True once home or login is showing with nothing over it.
    static func backToFirstScreen(_ app: XCUIApplication, maxSteps: Int = 8) -> Bool {
        let home = app.element(id: A11yID.Home.screen)
        let login = app.element(id: A11yID.Login.screen)
        let sheet = app.element(id: A11yID.Support.sheet)
        let dialogCancel = app.element(id: A11yID.Dialog.cancel)

        for _ in 0..<maxSteps {
            if dialogCancel.exists {
                dialogCancel.tapWhenReady()
                continue
            }
            if sheet.exists {
                SupportSheet(app: app).dismiss()
                continue
            }
            Interruptions.clearAppPrompts(app)
            // A pushed screen's back button wins over home being in the tree
            // underneath it (navigation keeps the previous screen composed).
            if let back = backButtons.lazy.map({ app.element(id: $0) }).first(where: { $0.exists && $0.isHittable }) {
                back.tapWhenReady()
                _ = back.waitToDisappear(3)
                continue
            }
            if home.exists || login.exists { return true }
            _ = home.appears(within: 2)
        }
        return home.exists || login.exists
    }
}
