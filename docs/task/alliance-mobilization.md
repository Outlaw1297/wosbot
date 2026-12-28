# Alliance Mobilization Constraints

Alliance Mobilization is a monthly Events-strip tab. When the strip walk reports
`TAB_ABSENT`, the routine skips immediately until the next `00:00` UTC day rather
than burning navigation retries or a five-minute soft retry. That skip is an
inactive event, so it is logged without pausing the queue. That keeps the task
from holding the global emulator slot and blocking the rest of a multi-emulator
fleet while the event is simply not present.

The bot knows a task type only when one of the `AM_*` icon templates matches
near the slot's bonus badge. An unrecognized task is refreshed, never
accepted, and the routine saves an `unrecognized-task-type` frame so the
missing icon can be added. The 120% slots are still evaluated after the 200%
slot unless the 200% task was just accepted. A 120% match on the 200% slot is
ignored, because that badge scores about 0.84 against the 120% template.

Current Chief Gear material, Chief Charm material and Fire Crystal Points icons
use the existing Chief Gear Score, Chief Gear Charm and Fire Crystal options.
Expert and pet missions have their own options, off by default.

Points are read as a `+N` label; without the `+` in the OCR glyphs it was read
as a leading `1`, so a 320-point mission passed an 800-point minimum.

A `Mission overdue` slot is left untouched and the other slot is still handled.
How the game clears an overdue mission is unverified. The running timer bar is
searched only in its own band, because the card's lower edge also matches it.

Empty-slot countdowns move with the expert banner and the Refresh Now button, so
they are located by their red digits on the beige slot. A refresh waits 2 or 5
minutes; a slot used up for the day counts down to the daily reset.

After the event, the `Rankings Display` screen has no attempts counter. The
routine waits for that display to end.
