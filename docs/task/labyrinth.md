# Labyrinth Constraints

The Daily sidebar opens The Labyrinth overview, not the stage. The dungeon that
can be entered carries a saturated purple nameplate. Locked dungeons say
"Opens in" in grey, and OCR of those map labels is not usable. Six areas rotate
through the week: Land of Heroes on Monday and Tuesday, Cave of Monsters and
Charm Mine on Wednesday and Thursday, Research Center and Gear Forge on Friday
and Saturday, and Gaia Heart on Sunday. Every purple nameplate is challenged.
A grey Opens-in label is left alone. Gaia Heart's plate sits lowest, about
(206,1031)-(401,1099), just above the reward row, so the map search reaches
y=1105.

Raid on the stage opens a rewards dialog. Claim on that dialog returns to the
stage, where the blue Challenge button is shown. Searching for Challenge on the
overview is not a missing-button failure. After the nameplate tap, the stage
is polled for 8 seconds before a missing Quick Challenge, Raid, or Challenge
is treated as unfinished and retried in one hour. The 9 November 2026 run
tapped the purple plate at (461, 341) and searched again about 1.5 seconds
later, while the overview was still on screen. On 28 December 2026 the first
tap was ignored 13 times out of 81, and waiting never opened the stage. If the
same nameplate is still shown two seconds into the wait, it is tapped once
more. When no stage control appears,
a `labyrinth/stage-controls-missing` snapshot is kept before leaving the stage.
A challenge that started and failed is not repeated in the same visit.

Normal Challenge opens one of two pages. Multi-squad Land of Heroes and Gaia
Heart use Squad Config, whose bottom-left Quick Deploy fills the squads. The
single formation page has Withdraw All, Equalize, and Balance there, so only a
detected Quick Deploy or Equalize is tapped. Neither starts the battle; Deploy
does. A weekly Quick Deploy explanation can cover the page: the 9 November 2026
frame matches the label at (513, 792) with an empty checkbox near (191, 712).
That box is checked, then the dialog's Quick Deploy is tapped.

A squad below capacity can raise a Confirmation after Deploy, even after Quick
Deploy filled the squads. The 28 December 2026 frames show "Some of your squads
still have available capacity ... Continue anyway?" with one centered blue
Continue. That prompt is accepted and Continue is tapped. A troop or squad
prompt with Cancel and a blue confirm is also accepted. Any other Confirmation
is kept as `labyrinth/deploy-confirmation-unknown` and dismissed. A
Confirmation still open after the confirm tap is kept as
`labyrinth/deploy-confirmation-unchanged` and the area is not counted.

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
When Deploy reappears after the skip taps, `labyrinth/deploy-reopened` keeps the
frame from before those taps.

A Land of Heroes Deploy page with an empty hero `+` slot does not accept Deploy.
Dec 7 Lana/Mallory initialize blockers stayed on that incomplete lineup after a
false completion. Detect the empty slot before tapping Deploy, keep a
`labyrinth/deploy-incomplete-heroes` snapshot, and do not count the area
completed. Filling the third hero is out of scope for the overnight gate.
