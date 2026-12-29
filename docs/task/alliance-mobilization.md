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

## Shared Tasks (R4 And R5)

"Alliance Mobilization Refresh" is a separate task because it does not depend on
the character's own attempts. It is off by default and does nothing until task
groups are selected. Evidence comes from live frames of 2026-12-26.

- The board holds 15 shared tasks in three columns and scrolls below the two
  personal cards. A task that a member accepted shows a name instead of points,
  so it is never opened. A rejected slot shows a countdown.
- Only the popup titled "Open Mission" is shared; personal tasks say "Exclusive
  Mission". Below R4 the popup has Accept but no "Refresh mission", and Accept
  then sits in the middle, so buttons are matched and never tapped by position.
- The description decides the group. Icons are used only to skip a task whose
  description was already read and kept.
- Rejecting is free and does not use attempts or vouchers. The confirmation must
  contain "Reject this mission" and "30mins" and must not mention gems. It is read
  in full colour, because isolating the text colour hides the highlighted words.
- A replacement appears after 30 minutes, so the board is read every 31 minutes
  while the event runs. The replacement can be another unwanted task.

The board is also left alone while the final rankings are shown; the next visit
follows their countdown.

The wording of chief charm, fire crystal and pet tasks has not been seen; their
groups use the expected words. An unknown description stays on the board, with
an `unknown-task` frame in `sharedmissionrefresh`.

The strip walk missed the tab once while the event was running (2026-12-26), so
this task looks again after five minutes and rests until the daily reset only
after three misses in a row. Each miss keeps a `tab-not-found` frame. A search
that stopped early is not a miss: it is retried and never rests until the reset.
