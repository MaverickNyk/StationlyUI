package com.stationly.app.testing

/**
 * Stable names for the elements the device UI tests drive.
 *
 * ## The contract
 * Each value is applied with `Modifier.testTag(...)`. Compose Multiplatform
 * hands a test tag to iOS as the element's `accessibilityIdentifier`, which is
 * what XCUITest finds it by (`app.buttons["home.add_station"]`). Labels are not
 * used for that: most of them are served copy (SDUI) and change without a
 * release, which would break a test that never changed.
 *
 * ## Single source of truth
 * The Swift side (`iosApp/StationlyUITests/Generated/A11yID.swift`) is
 * GENERATED from this file by `scripts/uitest/gen_a11y_ids.py`, and the runner
 * refuses to start when the two differ. Edit here, then run the generator.
 * Never edit the Swift copy.
 *
 * ## Rules
 *  - Values are `screen.element`, lower snake case, and NEVER change once a
 *    test uses them. Rename the constant if you must, not the value.
 *  - A tag names a ROLE, not an instance. Repeated elements (a station's
 *    settings button on every card, a row in a list) share one tag, and the
 *    test picks the instance by its label (the station name).
 *  - Tags never carry user data, and never change what a user sees or hears:
 *    VoiceOver reads the label, not the identifier.
 *  - Android: harmless. A test tag is invisible there unless
 *    `testTagsAsResourceId` is switched on, which it is not.
 */
object TestTags {

    object Home {
        const val SCREEN = "home.screen"
        const val PROFILE = "home.profile"
        const val ADD_STATION = "home.add_station"
        const val RAIL_BANNER_ADD = "home.rail_banner.add"
        const val RAIL_BANNER_HIDE = "home.rail_banner.hide"
        const val SETTINGS = "home.settings"
        /** The empty state's "add your first station" button. */
        const val EMPTY_ADD = "home.empty.add"
        /** One per station card; the label is "<station> settings". */
        const val STATION_SETTINGS = "home.station.settings"
        /** One per station card; the label is the station name. */
        const val STATION_NAME = "home.station.name"
        /** A collapsed station's "why nothing is departing" row. */
        const val COLLAPSED_MESSAGE = "home.station.collapsed_message"
        /** A National Rail station card. */
        const val RAIL_BOARD = "home.rail.board"
        /** One per rail departure row; tapping opens [RAIL_DETAIL]. */
        const val RAIL_COLLAPSED = "home.rail.collapsed"
        const val RAIL_ROW = "home.rail.row"
        /** A line of the board's own words: why it is empty, a long wait, the end of service. */
        const val RAIL_NOTE = "home.rail.note"
        const val RAIL_SECTION = "home.rail.section"
        const val RAIL_MARQUEE = "home.rail.marquee"
        const val RAIL_HERO = "home.rail.hero"
        const val RAIL_COMPANIES = "home.rail.companies"
        /** The train detail sheet. */
        const val RAIL_DETAIL = "home.rail.detail"
        /** What the status card opens when every station is National Rail. */
        const val RAIL_STATUS = "home.rail.status"
    }

    object Selection {
        const val SCREEN = "selection.screen"
        const val RAIL_BANNER = "selection.rail_banner"
        /** National Rail: the "only TfL trains call here" card on the station step. */
        const val RAIL_TFL_ONLY = "selection.rail.tfl_only"
        /** National Rail step 3, "Where are you going?". */
        const val RAIL_DESTINATION = "selection.rail.destination"
        const val RAIL_ALL = "selection.rail.all"
        const val RAIL_STOP_SEARCH = "selection.rail.stop_search"
        /** "Show {count} more" under the destination suggestions. */
        const val RAIL_MORE = "selection.rail.more"
        /** One per "calling at" choice (chip, chosen, or search result). */
        const val RAIL_STOP = "selection.rail.stop"
        const val BACK = "selection.back"
        /** One per transport mode; the label is the mode's name. */
        const val MODE = "selection.mode"
        const val SEARCH = "selection.search"
        /** A station in the nearby / recent / search list. */
        const val STATION_ROW = "selection.station"
        /** A line on the station's line-and-direction screen. */
        const val LINE_ROW = "selection.line"
        /** A direction card under an expanded line. */
        const val DIRECTION = "selection.direction"
        /** "Set Up My Board": shown once the choice is complete. */
        const val SAVE = "selection.save"
    }

    object StationSettings {
        const val SCREEN = "station_settings.screen"
        const val BACK = "station_settings.back"
        const val DELETE = "station_settings.delete"
        /** The page's last control: "Done", which goes back. */
        const val DONE = "station_settings.done"
        /** National Rail: the "Going to" row, which opens the destination step. */
        const val GOING_TO = "station_settings.going_to"
        /** National Rail: the held board, and the words over it that grow it back. */
        const val PREVIEW = "station_settings.preview"
        /** National Rail: one plate under "Trains to show" ("All" for All trains, else the company code). */
        const val COMPANY_PLATE = "station_settings.company_plate"
        /** "All trains" or "Choose" over the company plates; `.all` / `.choose` on each segment. */
        const val COMPANIES_MODE = "station_settings.companies_mode"
        /** "Show each company in turn" (Pages on or off). */
        const val COMPANY_PAGES = "station_settings.company_pages"
    }

    /** Alert dialogs built from the shared confirm dialog. */
    object Dialog {
        const val CONFIRM = "dialog.confirm"
        const val CANCEL = "dialog.cancel"
    }

    object Profile {
        const val SCREEN = "profile.screen"
        const val BACK = "profile.back"
        const val NAME = "profile.name"
        const val SUPPORTER_PILL = "profile.supporter_pill"
        /** The support card: "Support Stationly" (ask) or "Support again" (supporter). */
        const val SUPPORT_CARD_ASK = "profile.support.ask"
        const val SUPPORT_CARD_SUPPORTER = "profile.support.supporter"
        const val SUPPORT_OPEN = "profile.support.open"
        const val SIGN_OUT = "profile.sign_out"
        const val DELETE_ACCOUNT = "profile.delete_account"
    }

    object Login {
        const val SCREEN = "login.screen"
        const val APPLE = "login.apple"
        const val GOOGLE = "login.google"
        const val OTHER_WAYS = "login.other_ways"
        const val EMAIL = "login.email"
        const val REGISTER = "login.register"
        const val BACK = "auth.back"
        /** Prefix: the form's fields are served; the full tag is `auth.field.<field id>`. */
        const val FIELD_PREFIX = "auth.field."
        const val SUBMIT = "auth.submit"
        const val ERROR = "auth.error"
    }

    object Support {
        const val SHEET = "support.sheet"
        /** One per tier; the label carries the price as shown. */
        const val TIER = "support.tier"
        const val CUSTOM = "support.custom"
        const val PAY = "support.pay"
        const val BANNER = "support.banner"
        const val BANNER_CTA = "support.banner.cta"
        const val BANNER_DISMISS = "support.banner.dismiss"
    }

    object WhatsNew {
        const val SCREEN = "whats_new.screen"
        const val DONE = "whats_new.done"
        const val SUPPORT = "whats_new.support"
    }

    object HomeSettings {
        const val SCREEN = "home_settings.screen"
        const val BACK = "home_settings.back"
        fun boardText(option: String) = "home_settings.board_text.$option"
        const val DONE = "home_settings.done"
    }
}
