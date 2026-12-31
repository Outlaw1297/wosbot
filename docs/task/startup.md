# Startup blockers

Initialization distinguishes startup blockers before attempting recovery:

- A game that is not listed as installed is rechecked for 30 seconds. If it is
  still missing, an action-required cooldown releases the slot for 15 minutes.

- The English Tips dialog
  `The account has been logged in on another device. Please sign in again on
  this device.` (Contact Us / Reconnect) never taps Reconnect. Frostguard
  stops the game, releases the slot, and reschedules. Config → Instance
  Settings → `Logged-in-elsewhere leave-alone (minutes)` pauses every enabled
  profile on that emulator when set above zero; `0` pauses only the detecting
  profile (its reconnect minutes, else 15). Saved frames use
  `logged-in-elsewhere`. Fixture:
  `modules/tasks/src/test/resources/startup/logged-in-elsewhere-tips-20261213.png`.

- The resource-pack dialog has separate orange `Enter Game` and blue
  `Download Now` actions. Frostguard selects `Download Now` and waits up to ten
  minutes for a home/world postcondition so tasks do not run with missing
  assets.
- The English in-game `Welcome back` modal that can follow launch or resource
  download is dismissed at most once, and only when its title and concrete
  `Confirm` action both match in one fresh frame.
- Closeable promotional overlays are dismissed at most three times per
  initialization, and only when their concrete top-right close control matches
  inside the measured area `(540, 20)`–`(719, 280)`. Offer text, artwork, price, and currency are
  not used as evidence. Frostguard taps the matched control rather than sending
  a generic Back action.
- A story scene (a survivor such as Bill or Sean talking over the city) is
  skipped at most five times per initialization, only when the `Skip` pill
  matches inside `(537, 44)`–`(715, 140)`. The scene hides every home anchor,
  ignores Android Back, and returns on each launch, so an unskipped scene
  blocked three profiles for seven hours on 22 December 2026. The existing
  tutorial Skip template scored 99.3–99.8% on all 50 saved scene frames and at
  most 44% on the other saved startup frames. The Arena of Expedition handler
  runs first and keeps its own Skip step. What follows a tapped Skip has not
  been captured yet, so the tap never counts as startup success. Dialogs left
  to the operator ([event dialogs](event-dialogs.md)) are never skipped.
- A chat-style story scene (survivors exchanging messages in white bubbles) has
  no `Skip`, ignores Android Back, and restarts on each launch. It blocked the
  two profiles sharing an emulator for over three hours on 22 December 2026.
  Frostguard taps the newest bubble, at most twelve times per initialization and
  only while a fresh frame shows the bubble plus one blue name plate. That
  layout matched all 27 scene frames and none of 851 other saved frames; the
  names and text are not used. The scene had four messages and ended on home
  with a pointing hand at the Wish Station, which did not block startup.
- A forced guide (a pointing hand over a home control) leaves home visible but
  swallows every other tap, survives a relaunch, and appears per character. On
  30 December 2026 a hand on a building's hammer bubble blocked all four
  profiles of one login for over two hours. Frostguard follows it only after a
  character check in which all three avatar taps were ignored while home stayed
  visible, because the same hand also marks quests that block nothing. It taps
  under the finger, passes story scenes, and leaves a page without a hand with
  Back: at most twelve taps, three taps on one spot, and three Backs. A finger
  on a yellow (gem or money priced) button ends the attempt without a tap. The
  next avatar tap decides whether the guide is gone; otherwise the usual
  character-check cooldown applies. Hands scored 90.3-99.9% on 50 saved frames
  and at most 87.1% on saved frames without one; the cutoff is 89%. The screens
  after the hammer have not been captured yet, so each tapped step saves a frame
  under activity `startup-guide`.
- An English Trek result overlay is dismissed at most three times only after OCR
  of the lower `(0, 1160)`–`(719, 1279)` band normalizes to ordered whole words
  `tap` then `exit`; `anywhere` is optional. Frostguard taps the lower-centre
  hint area and waits for a fresh home/world frame, so the tap itself never
  records initialization success.
- The mandatory app-update dialog is identified pattern-first from both its
  stable `Update` title and the concrete `Update` action, with the one-action
  pale-blue panel used as supporting layout evidence. Frostguard taps only the
  matched button area, then evaluates fresh frames for up to ten minutes.
- A home/world postcondition or the separate resource-download prompt continues
  automatically without an incident. An unknown follow-up receives no input;
  it yields the profile for fifteen minutes and follows the persistent generic
  failure budget rather than claiming that store authentication is required.
- A post-click Google Play redirect is operator-owned in this scope. Frostguard
  requires foreground package `com.android.vending` after capturing a fresh
  post-click frame, independently of Store language or subpage. It creates one deduplicated
  `ACTION REQUIRED` incident, sends no Store input, stops the blocked game
  process, releases the emulator slot, and retries after one hour. Merely seeing
  the original in-game update dialog is not enough to create an incident.
- A startup screencap that times out after a partial frame is retried up to
  three times, 500 ms apart. Those retry lines do not pause the queue. Only
  exhausting the retries becomes a bounded task-failure reschedule.
- Character verification can lose the home anchors when Welcome back appears
  after they were already seen. That miss is retried, and the wait dismisses a
  verified Welcome back dialog. It does not pause on the first miss.
- An unknown blocker first receives ten passive checks. Each of those checks is
  a retry, so it is logged without pausing the queue. The same pass looks again
  for Welcome back, Getting Popular, unsaved-formation Confirmation (Exit only),
  System UI ANR (Close app then relaunch if needed), the game leaving the screen
  (LDPlayer Search games template, or Whiteout Survival no longer owning the
  foreground window → relaunch it, at most twice; the template misses the MuMu
  launcher), Frontier/Tundra trek hub (top-left Back
  only; never the Frontier tutorial hand), Journey of Light launch promo (title
  + Set Forth; tap the top-right X near y=266 — generic closeable overlays stop
  at y=240), Arena of Expedition season tutorial or leftover ranking (header
  OCR; Skip → Def. Lineup hand → Skip → Save → Back, else top-left Back),
  Exploration (header OCR → top-left Back), a closeable overlay, and the Trek
  exit hint before that retry, because the content-update splash can change into
  one of those screens while the earlier checks are running. If Whiteout Survival
  still owns the Android foreground window, Frostguard first tries Fishing
  Pause then Exit when that cast HUD is present — Android Back only toggles
  Pause on an open minigame — then sends Android Back once and reuses only
  verified startup handlers while requiring a fresh home/world postcondition.
  This covers stacked game-owned event and promotional
  overlays without depending on every rotating close icon. If the game is not
  foreground or home/world remains unavailable after those handlers, no further
  input is sent. The profile-wide cooldown stops only the game,
  releases the slot for fifteen minutes, and never cycles the emulator or
  immediately retries Initialize.

Formation Confirmation, System UI ANR, Android launcher, and trek-hub recovery
are covered by overnight 8 Dec 2026 initialize-blocked fixtures under
`modules/tasks/src/test/resources/startup/`.

The generic `CloseCrossDetector` handles close controls in initialization,
restricted to the measured `(540, 20)`–`(719, 280)` area. A full upper-right
quarter produced a false match on the Welcome back dialog in saved-frame tests,
so initialization uses the detector's custom-area overload. It runs only after reconnect,
resource-download, Welcome-back, and mandatory-update classification,
preserving those higher-priority flows. Its three masked grayscale templates are covered by the
redacted startup frame
`modules/tasks/src/test/resources/startup/closeable-offer-overlay-20260821.png`.
The 10 October 2026 Craftsman's Treasure frame placed its white X around
`(637, 202)`–`(691, 256)`: the previous bounds clipped it, and the original
template did not represent its blue-canopy style. The revised bounded region and
second template are verified against a tightly cropped, reviewed fixture. Its
center must remain at or above y=240, which excludes the lower Welcome back
decoration exposed by the larger rectangle.

The reviewed Default-profile Myriad Bazaar frame from 17 October 2026 contains
no profile identifier and is retained as
`modules/tasks/src/test/resources/startup/myriad-bazaar-overlay-20261017.png`.
Its close control is centred around `(680, 43)`, so the former `y=65` boundary
excluded it. Initialization deliberately treats it as a generic closeable
overlay: in startup, the detected close control is sufficient evidence to tap,
regardless of the event or promotion behind it. The normal startup, post-update,
resource-download, and bounded Back-recovery paths all reuse this handler. The
log records the close score and dismissal count, and the caller waits for a
fresh home/world postcondition before success is possible. Existing offer and
Craftsman's Treasure controls remain covered, and the mandatory update, resource
download, Welcome back, and Android launcher fixtures remain non-closeable
negatives.

The measured mandatory-update title and button templates are
`mandatoryUpdateTitle.png` and `mandatoryUpdateButton.png`, cropped from the
real regression frame
`modules/tasks/src/test/resources/startup/mandatory-update-dialog-20260820.png`.
The current fix deliberately contains no Store-language OCR, Store button
template, localized Store full-frame fixture, or Store-subpage geometry. The
sign-in, app-detail, and Play Pass variants are retained only as external issue
evidence for future Store automation. The existing resource-download fixture
and flow remain separate.

A terminal blocker saves one PNG under `logs/snapshot/initialize/` before the
game process is stopped. The filename is a UTC timestamp and a type such as
`initialize-blocked`, `play-store-redirect`, `resource-download-timeout`, or
`update-follow-up`.
The terminal log line and copied incident diagnostics both carry the
workspace-relative path. The saved frame is the last decision frame, or one
fresh capture marked best-effort when that frame is missing. Passive checks
and startup states that recover do not save a frame, except the tapped steps of a
forced guide. The shared store keeps
the 50 newest captures of each activity, so an Initialize capture is not
deleted when another task such as Bear saves one, and the reverse is also true.
When the global setting `DESKTOP_SNAPSHOT_ENABLED_BOOL` is on, the same event
also saves one desktop image under activity `desktop` and the same type.
The checkbox is off by default. Windows and X11 use `Robot` across every
attached screen. Wayland asks the session-bus screenshot portal with
`interactive` false and does not fall back to `Robot`. macOS uses the `Robot`
path and is not tested. A failed desktop capture does not cancel the emulator
frame or the cooldown.
These PNGs stay on disk unredacted and are never uploaded. Before sharing
one, review it and run the privacy redactor from `tools/privacy-redactor`
when that tool covers the visible text.

`ProfileCooldownException` is reusable by other tasks after their own bounded
recovery is exhausted. A supplied action-required context escalates
immediately; a context-free cooldown contributes to the generic persistent
failure budget. The queue keeps the requested next run, force-stops only the
game process, releases the emulator slot, and reacquires it before resuming. If
slot release fails, it retains lease ownership instead of acquiring a second
slot.
