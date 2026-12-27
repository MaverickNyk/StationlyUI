# National Rail on the iPhone widget

The iPhone widget is Swift, so the shared Kotlin rules are mirrored here as
twins. **Change a rule in the Kotlin and the Swift in the same change.** Shared
rules: `core/src/commonMain/kotlin/util/RAIL_README.md`; surface details:
`docs/NATIONAL_RAIL.md`, "iOS widget".

## How it fits

The app writes each board into the App Group (`Platform.ios.kt`
`buildBoard`), already cut into pages by `RailPages.widgetPages`. The
extension draws from that and refreshes itself over REST (iPhone has no FCM
data pushes into widgets); `widget.nudge` pushes ask it to rebuild sooner
after a departure.

| File | Rail parts | Twin of / why |
|---|---|---|
| `AppGroupStorage.swift` | `RailDetail`, `RailDestination`, `RailStopDetail` (decoding), `RailTick` (rows each minute), `RailQuiet` (long waits, end of service, empty reasons), `RailMarkProvider` (company lettering), `WidgetRailPaused` | Kotlin `RailInfo`, `RailBoard`/`RailFilter`, `RailQuiet`. Every field optional, so an older or newer app can never break a board. Company marks are copied into the App Group by the app (`RailLogoDisk.shareMarks`); before the app has run once a company shows its name. |
| `WidgetRefreshService.swift` | Rail refresh, `regroupRail`, the `rail_off` answer, the NRE credit | The widget's own refresh keeps the app's pages (a train stays on its page, else its company's). A 503 `rail_off` pauses the board rather than failing it. |
| `BoardFallback.swift` | The `railPaused` rung and served quiet words | A rail board never takes the "disrupted" rung: its strip is a message or the credit, not a line status. |
| `WidgetViews.swift` | Drawing rail rows, page bar and dots | Platform and "On time" on every row; dots inside the existing bar. |
| `StationlyWidget.swift` | Timeline building, page turns | A widget can't run a timer, so a turning board gets one timeline entry per turn for a window after each build (Apple meters builds, not entries). An arrow tap holds the page until the next build; VoiceOver holds it still. |
| `WidgetPageIntent.swift` | The arrow buttons' intent | The chosen page rides on the timeline entry, so a tap doesn't throw the timeline away. |

## Decisions (owner)

- Pages turn by themselves by default, as on Android and the screensaver.
- A pause the app wrote (its rail flag is off for this phone or account) is
  lifted only by the app, because the backend's switch can be on while the
  account's flag is off (code review, 2026-12-25).
- iOS shows rail only from build 1.2 (`NATIONALRAIL_MIN_VERSION_IOS`).

## Testing

On the connected iPhone only (never the Simulator): `scripts/ios-dev.sh` to
install, `scripts/ios-uitest.sh --only RailShotsTests/...` for screenshots
(needs the owner's passcode). Rebuild the XCFramework before judging a look;
stale Compose resources are a known trap.
