# City Upgrade

Building requirement dialogs have different vertical sizes. Fire Crystal
buildings can show additional prerequisite rows, which moves the final blue
`Upgrade` action below the position used by younger cities.

City Upgrade therefore detects the fixed `Upgrade` label inside the right-hand
bottom action region and taps the detected match. The adjacent premium `Finish`
action is outside that region. After the tap, the routine requires the Upgrade
dialog evidence to disappear and the Home anchor to return before requesting
alliance help or processing a second construction queue. A missing button or an
unproven Home transition is a bounded unresolved attempt and uses the recovery
policy below.

Saved-frame coverage uses
`modules/tasks/src/test/resources/city/fire-crystal-building-upgrade-ready-20260821.png`.
The frame preserves the lower Fire Crystal action position without account
identifiers.

The City building-queue menu shows `Idle` in gray text. A white-letter OCR
preset reads that label as empty, and a warning at that point pauses the
queue before the intended reread. Prioritise Furnace recognizes the `Idle`
status template inside the queue row before OCR, using the same row bounds as
City Upgrade: queue 1 is `(95, 370)-(358, 407)`. An unreadable row is checked
again before it is reported as unknown. The 10 November 2026 frame shows
queue 1 `Idle` and queue 2 `Barricade Upgrading` with `2d 02:33:01`.
City Upgrade, Prioritise Furnace, and Training keep that `Nd` prefix. A
digits-only read of `1d 10:23:23` becomes `d102323` and is rejected. The
15 December 2026 fixture
`modules/tasks/src/test/resources/city/building-queue-day-timer-20261215.png`
shows queue 1 `17:52:44` and queue 2 `1d 10:23:23`. Miker2k authored that
day-count fix on `fix/upgrade-queue-day-timer`; it was merged into
`nightly-dev` with the training camp trees on 16 December 2026.
The menu handle closes a menu that is already open. A later visit then reads
the city instead of the busy timers and reports the queue unknown. When the
building-queue header is already on screen, that handle is not tapped.
Selected city buildings without the menu can still hold about 2000 navy
pixels in the header box, so the open threshold stays at 2400 navy pixels
(open fixture ~2716). When every queue stays UNKNOWN after that check, the
visit taps the handle once, rereads, and if still unreadable schedules a
five-minute retry with a `queues-unreadable` snapshot instead of a one-hour
busy fallback.
City Upgrade Furnace and Prioritise Furnace are chosen ahead of every other
due task except Initialize and Skip Tutorial. An older Beast Hunting, Arena,
or Bear Trap visit does not run while an upgrade is already due. The furnace
check needs that turn before other tasks move the city. The furnace is the
building in the middle of the city and is selected there. Survivor Status has
no Go shortcut, and that menu is not opened. The opened furnace panel shows
an orange `Upgrade` button around (595, 704). That entry is tapped from the
furnace title and button templates. The next screen puts the blue `Upgrade`
confirmation at the bottom right, measured at (538, 1196) inside
`(461, 1171)-(581, 1211)`. That label scores 79.8, so the search accepts 75
inside the right-hand button and does not tap Finish. A grey Upgrade
button is not tapped. From that dialog the visit presses Back twice, leaving
the requirements screen and the furnace panel, then continues with the
left-sidebar building upgrades. A blue Upgrade button is tapped, and that
started furnace upgrade is the whole visit.

When Prioritise Furnace is selected, the construction queues are read first.
The furnace is checked only while a queue is idle. If that upgrade is not
started, including when the furnace is not on screen, the same free queue is
used for the left-sidebar building upgrades. It does not stop for a missing
furnace. A furnace upgrade that does start is the visit. When every queue is
busy, the visit waits for the shortest busy queue and does not open the
furnace or the other buildings.

The Furnace detail panel is a separate entry screen: the September 2026 frame
shows an orange `Upgrade` button around (595, 704), while the generic building
arrow template scores only 54.56% on that frame. Require both its `Furnace`
title and orange button in their shared regions before tapping the detected
entry. This is not the final confirmation. The furnace dial and On/Off controls
must never be fallback tap targets. Unknown layouts are unsupported and stop
conservatively after two attempts. A busy furnace already under construction
opens a taller detail panel whose `Furnace` title sits near y=510 with Finish
and Construction Speedup instead of orange Upgrade. That layout is recognized
as busy, closed with Back, and never tapped; the visit then continues to
left-sidebar building upgrades from a recovered Home anchor.

Tapping an idle construction queue can leave the city on the recommended
building instead of opening its panel. The 9 November 2026 frame shows a white
hammer bubble centered near (358, 573), with the guide hand above it. That
bubble is tapped once before the attempt is treated as unrecognized. The search
stays inside the city view, so the right-side event icons and the bottom bar
are not tap targets.

A selected idle building shows Zzz and the Details, Upgrade, and Train hexes.
War Academy can show a fourth idle hex (Fire Crystal / Flame Tech); that flatter
row is not treated as busy Finish/Speedup. When the guide hand merges blue fills
so geometry fails, radial OCR containing `Upgrade` (and not Finish/Speedup) taps
the middle-hex estimate near `(360, 860)`.
On the 9 November 2026 Infantry Camp frame the guide hand covers the Upgrade
arrow, so that arrow template scores 70.0 at the bottom bar and is not the
button. The three blue hexes are still present around y=853. The middle hex is
tapped at its row height, about (359, 853), including while the hand covers it.
That tap opens the upgrade panel. The blue Upgrade confirmation stays in the
right-hand action region. The yellow Finish gem button is outside that region.
When the hand removes the middle fill, the tap is the midpoint of Details and
Train. The vehicle icon can widen Train to about 138px; that hex still counts.
A busy building shows a countdown such as 14:55:25 and, once the building is
selected while troops are training, four hexes: Details, Finish, Speedup, and
Train. Finish and Speedup sit lower than the outer pair. That row is not an
upgrade. None of those hexes is tapped. The same countdown over the building
with no menu is the active building before that menu opens. On the full
720x1280 frame those digits sit around (300, 640)-(450, 700). The visit waits
for the countdown when it can be read, otherwise five minutes. Construction is
not started. A busy camp is reserved only when the upgrade hex is absent and
the building shows a full training clock.

Each handled construction queue, including a production blocker left on a
Speedup panel, returns to confirmed Home before the next queue. Two unresolved
attempts stop this execution instead of trying another queue. Ordinary failures
retain evidence and attempt bounded recovery to either Home or World; successful
recovery still propagates the original failure for the scheduler's retry and
incident tracking. Failed recovery preserves the original as a suppressed cause
and uses the existing navigation-error routing. Stop, preemption, reconnect,
profile cooldown and ADB failures bypass recovery.

Attempt diagnostics distinguish control recognition, resource replenishment,
confirmation and Home transition failures. Captures precede recovery under
`logs/snapshot/cityupgrade` and the existing 50-capture quota.

Obtain more with a grey `Replenish All` means owned items cannot cover the
shortfall. City Upgrade and Prioritise Furnace park for six hours instead of
retrying or tapping gem `Buy & Use`. The blue Replenish All template stays the
enabled tap target; grey fill is classified from button-region color counts.
Saved-frame coverage uses
`obtain-more-replenish-disabled-20261207.png` (grey) and
`obtain-more-replenish-enabled-20260717.png` (blue).
Logs identify decision frames versus best-effort later captures; capture/write
failures do not replace ordinary task failures. Recovery failure gets its own
capture. Runtime captures stay local and need redaction before sharing.

Saved-frame coverage also uses `furnace-detail-upgrade-20260927.png` and
`furnace-detail-upgrade-guidance-overlay-20260927.png`. Both account headers are
irreversibly removed; the second frame preserves the game's tutorial hand over
the orange button. The Furnace title and bounded button region gate a 70% button
template match to tolerate that overlay. Generic blue-arrow detection remains
available when the orange entry is absent, even if the Furnace title matches. No
saved low-level Furnace frame is available yet, so that layout's compatibility
is not established.
Tests cover the observed entry, missing identity/control negatives,
separation from final Fire Crystal confirmation, and failure recovery sequencing.
Live account-log confirmation of the new Furnace entry and next-task handoff
remains outstanding.

The construction guide can open a training camp that is already training. On
`lancer-camp-training-busy-20260928.png` the name reader returns `LancerCamp`
from `(260, 510)-(510, 575)` and the white march-timer reader returns `07:41:01`
from `(300, 640)-(470, 700)`. The upgrade template scores 70.0 at the bottom
edge, below 90, and the Train and Speedup templates stay below 90 under the
tutorial hand. A positive needs all three: a title containing `camp`, a full `HH:MM:SS`
clock, and the upgrade control already absent. `LancerCamp`, `Infantry Camp`,
and `Marksman Camp` reserve that camp. `Camp` or `Campo` alone reserves all
three. Two of the three stay an unknown short retry. The training countdown plus
the existing two-second settle is one candidate for the next visit. A busy
construction slot is the other, using the existing half-time rule past 30
minutes. The visit takes the earlier candidate. The named camp stays reserved
until the full countdown. Finish, Speedup, and Train are not tapped. The upgrade
threshold stays at 90.
The portrait and the lower chat strip are removed from the fixture. Live
confirmation of this handoff remains outstanding.
