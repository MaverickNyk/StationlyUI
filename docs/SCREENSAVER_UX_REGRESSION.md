# Screensaver UX regression (2026-12-05)

The whole screensaver, end to end, after the designer work on `dev_dream_designer`
(flag `dream.designer`). Run on the connected Pixel Fold (inner and outer
screens) through the app and the system Screen saver page's preview (eye)
button. No simulators; no system settings changed (font size, display size and
rotation are covered by `DreamScreenSweepTest` and the designer's turn button).

Each row: what is checked, how, and the result. ✅ verified on the phone,
🧪 covered by a unit test, 🔧 fixed in this pass, ⏳ needs the owner (fold/rotate/lock by hand).

## A. Entry
| # | Check | How | Result |
|---|---|---|---|
| A1 | System Screen saver page shows Stationly Staging with Customize | DREAM_SETTINGS || ✅ |
| A2 | Customize opens the designer on the layouts step | tap || ✅ (also opened directly: `am start -n com.stationly.mobile/.dream.DreamSettingsActivity`) |
| A3 | Back from the first step leaves the designer, nothing saved | back || ✅ |

## B. Layouts step
| # | Check | How | Result |
|---|---|---|---|
| B1 | Each layout card is a real still picture of the screensaver, quick to appear | swipe all || ✅ folded, all 7 cards |
| B2 | Cards for this screen only; tight ones say so | swipe | |
| B3 | Design yours card: tap anywhere opens the shape step | tap || 🔧✅ tap anywhere opens Shape it |
| B4 | Design yours, once yours: the drawing matches what the screensaver lays out | compare || 🔧✅ drawn by `DreamFit.layoutFor`, the screensaver's own geometry |
| B5 | Turn button flips the preview sideways and back | tap || ✅ |
| B6 | Next takes the centred layout even mid-swipe | tap | |

## C. Shape step (Design yours)
| # | Check | How | Result |
|---|---|---|---|
| C1 | Row choices change the drawing at once | tap || ✅ |
| C2 | A choice not allowed buzzes and explains why, then fades | tap disabled || 🔧✅ buzz + fading reason (stations, or too many across/stacked for this screen) |
| C3 | Add row / remove row | tap || ✅ Add a row appears when allowed |

## D. Spaces step
| # | Check | How | Result |
|---|---|---|---|
| D1 | Space chips select spaces; tapping a space in the preview does too | tap | |
| D2 | Board / Clock choice per space | tap | |
| D3 | Station carousel: Smithwood Close is one station (both directions) | look || 🔧✅ one Smithwood Close (39 · 639); short names on chips and cards |
| D4 | Old setups: the saved station is marked chosen | look || 🔧 picker maps old stop codes |
| D5 | A station used elsewhere says so | look | |

## E. Style step
| # | Check | How | Result |
|---|---|---|---|
| E1 | Theme, clock style, distance change the preview | tap || ✅ |
| E2 | Copy follows the voice rules (no dashes) | read || ✅ |

## F. Done
| # | Check | How | Result |
|---|---|---|---|
| F1 | Nothing saved before Done; leaving early keeps the old screensaver | back out, preview || ✅ backed out: saved setup unchanged (prefs checked) |
| F2 | Done: big "Your screensaver is set", check draws, success haptic, closes on its own; tap closes sooner | tap || 🔧✅ big confirmation, check draws, SUCCESS haptic, closes itself |
| F3 | The saved design is what the screensaver shows | eye preview | |

## G. The screensaver
| # | Check | How | Result |
|---|---|---|---|
| G1 | Starts with no jump: fades in once at its settled size | burst capture | |
| G2 | Board size never changes while running | captures over a minute | |
| G3 | Boards side by side the same height; stacked share by need | look | |
| G4 | Empty lines spread between platforms | look | |
| G5 | Page turns roll slowly, line by line; time-only changes flip only the time | burst capture | |
| G6 | Page dots at the right of the station row | look || 🔧 dots on the station row |
| G7 | A station with no trains shows its message, never blank | look || 🔧✅ Peckham Rye message shown in 5 lines |
| G8 | Stale data shows "N min ago" in red, only when stale | code + test | |
| G9 | Every layout on the inner screen, portrait | eye preview per layout | |
| G10 | Folded (outer screen) | ⏳ owner folds || ✅ folded: Peckham Rye + King's Cross, no crash |
| G11 | Sideways | ⏳ owner turns | |

## H. Sizes and fonts
| # | Check | How | Result |
|---|---|---|---|
| H1 | Every layout, every screen (small phone to tablet, both ways), fonts 0.85 to 2.0: on screen, nothing overlaps, rows match | `DreamScreenSweepTest` | 🧪 |
| H2 | Any phone: a board shows a name and two trains at least | `DreamScreenSweepTest` | 🧪 |

## Fixes in this pass
- Design yours drawing used the bare grid (spaces filling the screen); now `DreamFit.layoutFor` places spaces exactly as the screensaver does (edges, gaps, lines by need, packed and centred).
- Names in the drawing broke inside words ("Peckha m Rye"); now measured with the app's font, never broken, ellipsis as a last resort.
- Layout subtitle counted the layout's starting spaces ("5 stations"), not yours ("4 stations, clock").
- Three across a folded phone allowed; now `DreamFit.mostSideBySide` (and `mostStacked` sideways) limits the shape step, with the reason shown.
- Design yours on a wide screen: rows become columns (clock left, the four as a square right, like Clock and four); the shape step edits columns when the preview is sideways.
- Pencil badge covered a space's name: removed from your drawing.
- Done: full-screen "Your screensaver is set" with a drawn check and a success haptic; closes on its own, tap to close sooner.
- Station names: short ("Peckham Rye") on chips and cards, as the boards show them.
- Tapping the layout in focus did nothing (only Design yours responded); now any centred card is taken, as Next.
- The ring around a tapped space sat off the board: it was drawn round the row, not the board (centred in its row). `onPlaced` now reports each board's real bounds.
- Boards showed half the lines they had room for (a platform name with no train under it, Four sideways): the app's body style has a fixed 24 sp line height, so every small line was twice its text. Board lines are now as tall as their text, and the layout shares lines out from each board's measured line and strip sizes, not estimates.

## Waiting on the owner
- G9/G11 on the inner screen, upright and sideways (unfold, turn by hand); fonts and display size are covered by `DreamScreenSweepTest` rather than changing system settings.


## Stations a user has, 0 to 4 (2026-12-07)

A board space with no station left used to draw a clock, so one station on "Four" was
one board and three clocks. `DreamSetupEdits.fitToStations` now steps the drawn layout
down (the saved setup is untouched, so adding a station brings the full layout back):

| Stations | No clock in the layout | Clock in the layout |
|---|---|---|
| 0 | the clock, alone | the clock, alone |
| 1 | One board | Clock and board |
| 2 | Two side by side (Two stacked kept) | clock over two (clock left, two stacked, on its side) |
| 3 | Three in a row (One big, two small kept) | Clock and three (Clock, one big and two small kept) |
| Design yours | drops its last boards and any row left empty | same |

Tests: `DreamStationCountTest` (every layout and several custom shapes, 0 to 6 stations:
never more boards than stations, never more clocks than before, rows match spaces).

## One Stationly mark (2026-12-07)

The mark is off every board's station line and drawn once, at the bottom in the middle,
at half strength (`DreamMark`, `WithDreamMark`), sized from the screen's short side
(14 to 26 dp). Layouts get the screen less its strip, in the screensaver, the previews
and `DreamFit.layoutFor` alike. The old screensaver (flag off) is unchanged.

## Line gap (2026-12-07)

Earl's Court on Clock and board showed a gap above the status line: the board planned a
line more than fitted, so the last platform's name was dropped with no train under it.
The board now plans no more lines than it measured it can show (`fitCap`).


## Code review fixes (2026-12-07)

- Designer off is exactly the old screensaver again: steps only when set to STEP, with
  its chevrons, 8 s dwell (`DREAM_PAGE_DWELL_LEGACY_MS`), the Platforms choice back on
  the old settings screen, the old clock glow. Hub grouping (one Smithwood Close) stays
  for everyone: it is a fix the owner asked for.
- A split-flap line cut short mid-roll is put back on its settled face (it could stay
  blank or half turned).
- A board whose first read had no trains takes its size again, once, when trains show.
- Choices on the old settings screen forget any designer setup, so they still win when
  the flag comes back on. Every write goes through the `write()` funnel.
- The settings screen waits for the cached config before drawing (no flash of the old
  screen); DreamHost reload restarts when the flag flips.
- One success haptic on Done (as the check finishes drawing).
- Burn-in period floor is 60 s (the shift moves on the minute tick).
- Stale comments (naptan grouping, chevrons) corrected.
