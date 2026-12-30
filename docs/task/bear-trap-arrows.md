# Bear Trap Arrows

Gives an account's Explosive Arrowheads to the alliance's traps. Off by default,
set per account on the Bear Trap page, and independent of Bear Trap automation.

- One window has a tab for each trap. It opens on a trap with room, not on the
  one that was tapped, so the task always selects the tab and checks which one is
  lit.
- The trap chosen for Bear Trap comes first, then the other one.
- Contribute stays blue on a full trap. Only the bar tells: a number such as
  "0/150" means room, an orange bar from end to end means full. When the tab, the
  bar or the arrow count cannot be read, nothing is tapped.
- Contribute opens a second window for the amount. It starts at one arrow, so the
  slider is dragged to its right end and the number next to it is read before the
  second Contribute is tapped.
- Contribute is never tapped with zero arrows. What the game offers then is not
  known, and it could be a purchase.
- The count is white, but a red 0 when no arrows are left.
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

Unverified: a donation larger than the room a trap has left, and one that goes
past a level.
