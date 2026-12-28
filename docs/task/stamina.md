# Stamina HUD

On the supported 720 × 1280 City and World views, the can and current stamina
value share the HUD region `(8,101)` to `(105,126)`. Tapping that region opens
the existing Obtain more dialog; stamina is read from its fraction region, not
from the profile screen.

A HUD tap can miss the can or open a buff tooltip instead. Before OCR, the
visit checks label-white pixels in the fraction box `(324,255)` to `(477,289)`.
When that row is missing, one Android Back dismisses the wrong overlay and the
HUD is tapped again. OCR still uses five attempts on the dialog when it is open.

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
