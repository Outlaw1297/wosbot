# Labyrinth Constraints

The Daily sidebar opens The Labyrinth overview, not the stage. The dungeon that
can be entered carries a saturated purple nameplate. Locked dungeons say
"Opens in" in grey, and OCR of those map labels is not usable. Six areas rotate
through the week: Land of Heroes on Monday and Tuesday, Cave of Monsters and
Charm Mine on Wednesday and Thursday, Research Center and Gear Forge on Friday
and Saturday, and Gaia Heart on Sunday. Every purple nameplate is challenged.
A grey Opens-in label is left alone.

Raid on the stage opens a rewards dialog. Claim on that dialog returns to the
stage, where the blue Challenge button is shown. Searching for Challenge on the
overview is not a missing-button failure. After the nameplate tap, the stage
is polled for 8 seconds before a missing Quick Challenge, Raid, or Challenge
is treated as unfinished and retried in one hour. The 9 November 2026 run
tapped the purple plate at (461, 341) and searched again about 1.5 seconds
later, while the overview was still on screen.

Normal Challenge opens Squad Config. Equalize lives under Edit Formation, not
on Squad Config itself. Quick Deploy (bottom-left) fills squads automatically,
so the visit taps that instead of opening Edit Formation. The template is tried
first; the fixed ROI `(40, 1180)`–`(340, 1260)` is the fallback. A weekly Quick
Deploy explanation can cover the control first: the 9 November 2026 frame
matches the label at (513, 792) with an empty checkbox near (191, 712). That
box is checked, then the dialog's Quick Deploy is tapped.

After Deploy, the visit waits for that button to leave. A still-visible Deploy
page gets one retry; if it remains, the area is not counted completed and a
`labyrinth/deploy-unchanged` snapshot is kept. Android Back does not leave the
Land of Heroes deploy page.

Deploy-absent alone is not success: the formation editor also hides Deploy.
8 Dec Summer/Pam initialize blockers showed unsaved-formation Confirmation after
a false complete and a blind Back. Detect Confirmation title + orange Exit,
tap Exit (never Save and Exit), and do not count the area completed. Prefer
stage challenge chrome or a careful result-skip leave; dismiss Confirmation
again before yielding to TaskQueue home search. A
`labyrinth/deploy-formation-stuck` snapshot is kept when leave evidence fails.

A Land of Heroes Deploy page with an empty hero `+` slot does not accept Deploy.
Dec 7 Lana/Mallory initialize blockers stayed on that incomplete lineup after a
false completion. Detect the empty slot before tapping Deploy, keep a
`labyrinth/deploy-incomplete-heroes` snapshot, and do not count the area
completed. Filling the third hero is out of scope for the overnight gate.
