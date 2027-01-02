# Arena Routine Constraints

`ArenaRoutine` automates challenge attacks only. It does not open, replace, or
otherwise manage the Arena defense formation after the one-time season tutorial.

Arena is opened from its Daily sidebar row. The row icon has had three designs:
a blue disc, a grey sword, and since the 28 December 2026 reset a grey cannon.
All three are matched. If none matches, the row's `Arena` title anchors the row
instead; that title scored at least 99 on every saved Arena row and at most 68
elsewhere. Fixtures: `modules/automation/src/test/resources/navigation/sidebar-arena-20261228/`.

Before searching for Challenge, the visit clears season-intro overlays: Skip in
`(537, 44)`–`(715, 140)` (same ROI as Skip Tutorial), the Def. Lineup tutorial
hand in the lower-right ranking chrome, a second Skip on Defensive Formation
Setup, then Save at `(480, 1170)`–`(690, 1260)` and Back. Initialize uses the
same sequence when startup is stuck on Arena. A Bahiti dialogue covering
Challenge (13 December 2026) and the Def. Lineup finger (14 December 2026
initialize-blocked frames) are the failure modes this clears. Fixture:
`modules/tasks/src/test/resources/startup/arena-expedition-def-lineup-hand-20261214.png`.

Attack Quick Deploy is enabled by default for backward compatibility. Profiles
may disable it to keep the saved attack formation when starting a challenge.
This setting has no effect on defense because the routine never enters that
flow.

Quick Deploy, Fight, Pause, and Retreat still use fixed tap points. Those taps
assume the corresponding Arena screen state and are not direct detection of the
individual controls.

Opponent rows have two supported layouts. The server-row layout shows a server
number below the power value and moves both power and score upward; the compact
layout omits that row. Arena detects the score-star position per opponent and
uses layout-specific power geometry. First-run and later challenge lists share
the same row origin at Y 376. A first-run shift to Y 380 clipped the server line
on 30 December 2026 and is not used. The server crop is (145, Y+12) with width
140 and height 30. A 4- or 5-digit profile server rejects a shorter or longer
OCR read such as `#116`, `#574`, or `#45745`. White-threshold OCR still read a
fully visible `# 4574` as `#574`, so the retry uses the raw crop
(140, Y+8) with width 150 and height 36 and does not threshold the text to
white. The compact geometry remains based on live log evidence only.
The server-row geometry has saved-frame OCR coverage using an anonymized
720x1280 real frame. The 30 December 2026 challenge-list fixture keeps opponent stars and
servers after portrait, name, and account-power redaction:
`modules/tasks/src/test/resources/arena/challenge-list-server-rows-20261230.png`.
The 31 December 2026 fixture keeps the cross-server `# 4574` line after
portrait, name, and account-power redaction:
`modules/tasks/src/test/resources/arena/challenge-list-cross-server-20261231.png`.

Alliance OCR may read `[` as `i`, `l`, `f`, or `I` and may lowercase part of a
mixed-case tag. The parser recovers those tags when a closing `]` is still
present, as in `iDCK]Zzze`, `lpnc]PoppySeeds`, and `lItc]Naic`.

Daily challenges remaining is the line `Daily challenges: N` at (214, 940)-(438, 991)
on a 720x1280 challenge list. A clipped digit from that line is not a remaining
count. The battles-done count is the `N/5` line under the bottom-left Daily
Challenges chest, measured at (55, 1060)-(185, 1105). The routine reads that
line before deciding. It taps the chest icon at about (100, 968)-(150, 1024)
only when the read is 5/5. A lower read, or an unreadable line, leaves the chest
alone. Battles counted during the run are not a substitute for that read. The
tap counts as a claim only after the Rewards panel appears. The panel is
dismissed on an empty stretch of the map. A tap that opens a different screen
backs out and leaves the chest for the next run.

After the list check, the routine returns to the city and looks for the chest
bubble left above the Arena building. A missing bubble is ordinary: the chest
is there only after the day's attempts are spent and nobody has collected it.
The same Rewards panel confirms that claim.

The first opponents after the Monday 00:00 UTC arena reset are guards. Their names
contain "guard", including Elite Guard and Veteran Guard, and the compact row has
no server. Alliance and server avoidance do not apply to those guards until one
battle in that week has been completed. After that battle, a missing or matching
server is avoided again. A bracketed player name is not treated as a guard.

Power color is the hard safety signal: green opponents may be eligible and red
or unreadable opponents are skipped. Numeric power OCR only ranks otherwise
eligible opponents from weakest to strongest. A missing or malformed numeric
read therefore falls behind valid values instead of overriding the color
decision.

The Challenge List has a Daily Challenges chest with a 0/5 to 5/5 count below
it. Only a finished count draws its leading digit green, so that color is the
readiness signal; the chest art pulses and is not matched. The routine claims it
from the list when its attempts end and still checks the city chest afterward.

Power below one million is printed in full (`660,265`) instead of with a unit
suffix, and both forms rank together.

Arena runs from the configured activation time through 23:55 UTC. A finished
visit with no remaining attempts schedules tomorrow's activation. Unused
attempts, a failed navigation, a closed challenge list, or an unread attempt
count retry in 30 minutes when that retry still falls before 23:55 UTC. After
that cutoff the next run is tomorrow's activation. A leftover-attempt stop is
not recorded as a completed daily visit.
