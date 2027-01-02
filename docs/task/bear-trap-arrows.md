# Bear Trap Arrows

Gives an account's Explosive Arrowheads to the alliance's traps. Off by default,
set per account on the Bear Trap page, and independent of Bear Trap automation.

- Territory is opened from the Alliance hub. If the hub is still showing after
  the Territory tap, that tap is retried once. On 2026-12-31 the hub tile was
  found and the Territory page never opened.
- One window has a tab for each trap. It opens on a trap with room, not on the
  one that was tapped, so the task always selects the tab and checks which one is
  lit.
- The trap chosen for Bear Trap comes first, then the other one.
- Contribute stays blue on a full trap. Only the bar tells: a number such as
  "0/150" means room, an orange bar from end to end means full. When the tab, the
  bar or the arrow count cannot be read, nothing is tapped.
- Contribute opens a second window for the amount. It starts at one arrow, so the
  slider is dragged to its right end before the second Contribute is tapped. The
  green bar up to the right end shows that all are selected. The number next to it
  is read only when the bar ends earlier: its slanted 7 is read as a slash, which
  stopped a donation of 27 on 2026-12-31.
- Contribute is never tapped with zero arrows. What the game offers then is not
  known, and it could be a purchase.
- The count is white, but a red 0 when no arrows are left.
- OCR confuses the count's small digits. On 2026-12-30 it read 34 instead of 54,
  the amount window said 54, and the visit stopped twice without giving any. The
  count is now enlarged four times, and a reading counts only when it has as many
  digits as the white columns show. Otherwise other margins are tried.
- A donation counts only when the arrow count went down. Otherwise the visit stops,
  saves a frame under `logs/snapshot/beartraparrows/`, and tries again in 30
  minutes, then every 6 hours.
- The trap's own window also has Enable, and Dismantle for some ranks. They move
  the Trap Enhancement button, so it is found by its label only.
- Next look: 6 hours later. A trap is empty again after its bear.

Evidence: saved frames from 2026-12-30 (room, partly filled, full, both tabs, the
amount window, no arrows) and one of an account with Dismantle from 2026-12-26.
Live on 2026-12-30: one arrow by hand and then 64 by the task brought a trap from
0/150 to 65/150. The task did not recognize the red zero yet and reported a
problem. After the fix a second visit read it and ended normally.

The digits 2, 3, 4, 5, 6, and 9 of those frames, put together to 52 counts, are
all read. No frame of the misread count was saved, and 0, 1, 7, and 8 have not
been seen in a count.
Counts of one digit are tested on Windows only. Linux installs another Tesseract
that does not read a lone 9 and takes a lone 4 for a 7.

Unverified: a donation larger than the room a trap has left, and one that goes
past a level.
