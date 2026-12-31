# Stamina HUD

On the supported 720 × 1280 City and World views, the can and current stamina
value share the HUD region `(8,101)` to `(105,126)`. Tapping that region opens
the existing Obtain more dialog; stamina is read from its fraction region, not
from the profile screen.

A HUD tap can miss the can or open a buff tooltip instead. Before OCR, the
visit checks label-white pixels in the fraction box `(324,255)` to `(477,289)`.
When that row is missing and something covers the map, one Android Back
dismisses the wrong overlay and the HUD is tapped again. OCR still uses five
attempts on the dialog when it is open.

Just after a character switch the game can ignore the HUD tap and stay on the
uncovered City or World screen, recognized by the bottom-right City/World
toggle. Back there opens Quit game, so Frostguard waits 1.5 seconds and taps
again, up to three times. On 2026-12-28 and 2026-12-29 all 45 failures followed
a character switch, and 44 ended on that uncovered screen. If the dialog never
opens, OCR is skipped and no Back is sent. A dialog that closes during the read
is reopened the same way.

The Welcome back dialog often appears just after a character switch, and its
title fills the fraction box with label-white pixels. Frostguard confirms that
dialog, using the same title and Confirm evidence as startup, before the HUD
tap, after opening the dialog, and once more if OCR fails. After a late
dismissal the HUD is tapped again unless Obtain more is already showing.

Over-cap values such as `2,765/200` can read a 7 as a slash. When the whole
fraction does not parse, Frostguard finds the slash where it reaches below the
digits and reads each side as digits. That fallback is accepted only when the
right side is exactly `200` and two independent reads of the left side agree. A one-digit value can come back empty there, so
the whole-fraction read stays primary.

After five rejected OCR attempts, Frostguard captures the current dialog frame
as `logs/snapshot/stamina/<utc>-ocr-failed.png` before one Android Back returns
to City or World. The global diagnostic-snapshot setting still controls this:
when it is off, the warning records `snapshot=disabled` and no frame is kept.
The snapshot store validates PNG conversion, retains the newest 50 stamina
captures, and captures the desktop only when its separate global setting is on.
Saved-frame coverage uses `obtain-more-130-of-200.png` for an open dialog.

The deployment cost on the Deploy button is read from its isolated white
glyphs. That mask often returns nothing for a one-digit cost such as 9, so a
second pass reads the outlined digits without isolation, starting right of the
stamina icon. The second pass counts only when two slightly different crops
agree. Otherwise the action's maximum cost is assumed and a
`deployment/stamina-cost-unreadable` frame is kept.

## Across restarts

The last read stamina of each account, with later spending and gains, is saved
in `cache/account-status.properties` of the workspace. On start it is restored
with one point per five minutes closed, up to 200. A restored value counts as
outdated, so the next task that spends stamina reads it again; it is used only
if that read fails. Values never read from the game are not saved.
