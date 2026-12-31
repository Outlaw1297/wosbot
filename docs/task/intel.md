# Intel Routine Constraints

The Daily sidebar is only an availability gate for Intel. After every sidebar
scroll, navigation waits two seconds for inertial movement and content loading.
The routine then locates the stable Lighthouse Intel icon in the left row-icon
column and searches only that detected row for the fixed green `Intel Gain`
label and its green pixels, without OCR. Dynamic row heights therefore do not
change the identity or availability check. The routine closes the sidebar,
switches to Wilderness, and opens Intel through the shared
`NavigationHelper.openIntelFromWilderness()` operation. That operation detects
the shortcut in the supported Pets and non-Pets positions and requires an
`INTEL_SCREEN_1` or `INTEL_SCREEN_2` match before reporting success.
Mission completion returns through that same Wilderness shortcut; it must not
route through City or the Lighthouse.

The green `Intel Gain` label describes new missions, not an Intel cycle that is
already in progress. After the routine deploys a Beast and schedules its return
ETA, a follow-up run keeps the cycle active and re-enters through Wilderness even
when Daily is no longer green. The cycle ends only after the Intel cooldown is
read successfully. When Daily is not green and no cycle is active, schedule the
next 00:00, 08:00, or 16:00 UTC Intel refresh instead of polling every ten minutes.

`Hide after mission completion` may remove completed rows and shift every row
below them. Navigation must not change that account preference. A missing
Lighthouse Intel icon after the bounded icon scan is treated as unavailable,
because the completed Intel row may have been hidden; it is not a reason to tap
an assumed coordinate.

The modern Intel map exposes dual bottom controls. `Execute All` on the left
shows the stamina it will spend. Its fill is blue while missions can be
dispatched and grey when none remain. The stamina number changes, so the
button is recognized by that fill rather than by a text template. `Claim All`
on the right is green while completed missions can be collected. Grey
`Claim All (0)` stays on the screen and is not a claim. One visit repeats blue
`Execute All`, a five-second settle, and green `Claim All` until `Execute All`
stays grey and `Claim All` has nothing left. Execute All spends a variable
amount, so a visit that dispatches returns to City and rereads the stamina HUD
before the next task uses the stored count. The Agnes bubble belongs to the
separate Expert Agnes task and is not claimed here. An unreadable button color
retries shortly and does not record the Intel cycle as finished. A partial
blue sample, or a sample that shows neither a full blue fill nor a full grey
fill, is unreadable. The visit rereads that sample and does not tap it, and it
does not treat the missing fill as a grey Execute All. The cooldown is recorded
only after a full grey Execute All fill shows that the missions are gone.
Execute All tapped with too little stamina for its total opens another screen
over the map, and the covered button then reads neither blue nor grey. On
2026-12-24 a one-minute retry repeated this 44 times on two accounts; one of
them dispatched only after stamina had regenerated from 62 to 83. After its own
tap the visit saves an
`intel/execute-all-covered` frame, closes the screen with Back, and reads the
button again: grey continues the visit, still blue waits 60 minutes, unread
waits 10. Saved frames show the `Obtain more` Chief Stamina dialog as the covering
screen, but the routine does not identify it, so neither wait is reported as a
stamina timer.
`Execute All` needs no free marches, so a visit that uses it leaves auto-join
and gathering alone. Only when a mission has to be sent one by one does the
visit turn auto-join off, and recall gathering when configured, once and just
before the first such mission. Auto-join disable leaves Intel through Back, so
the button color is read again after Intel is open. Markers still on that map mean the visit is not
finished: a blue Execute All is tapped, and a missing or non-blue Execute All
is processed one marker at a time for accounts that do not have the button.
Green Claim All is collected before that manual path. Completed pins still
match mission templates; tapping them only opens Rewards and never shows View.
When Claim All is still green after its tap, it is tapped once more before
completed markers are collected individually. Only a Claim All that remains
green after that fallback is a warning.

Accounts without `Execute All` (seen at furnace 16 on 2026-12-29) show one wide
`Claim All (n)` in the middle instead. It counts as active only when most of its
own area is green, because that area overlaps both buttons of the dual layout.
How it looks with nothing to claim has not been captured.

Hero's Journey polls for the shared Exploration victory or defeat templates
after Fight. Live logs show the result settling several seconds after Fight,
so the routine waits four seconds before polling once per second (bounded at
45 seconds). Defeat dismisses with "Tap anywhere to exit" and continues the
Intel visit — it is not a five-minute victory-timeout retry. Victory still
uses the continue ROI then returns through Wilderness.

After two Survivor deployments, wait 20 seconds before taking a fresh marker
snapshot. Never retain and tap the marker coordinates detected before that
cooldown because the Intel map may change while the task waits.

Intel Beast deployment follows these constraints:

- attempt deployment without a March Queue pre-scan;
- after Attack, settle about 1.5 seconds then poll the Deploy template for
  several seconds before recording a miss. If Attack is still showing, tap it
  once more. Keep a `intel/deploy-missing-after-attack` snapshot on a final miss;
- hold queued injections while a Beast is being deployed. Since 2026-12-20,
  7 of 75 such deployments that ran an Alliance Help injection missed Deploy;
- a Deploy miss without a full-queue signal usually follows an own Beast march
  (32 of 34 misses since 2026-12-20). Wait for that march under the in-visit
  bound, otherwise try the Beast once more per visit from the Intel map;
- a full queue shows either the shared March Queue full popup or no popup at
  all. A Deploy miss with Wilderness `Marching N/N` saturated is a full queue,
  not an unknown miss. Read `MARCH_PANEL_COUNT_ROW`
  `(40,222)`–`(270,254)` with white single-line OCR, then the legacy
  `(15,300)`–`(300,370)` box; only a read containing the word `Marching` counts.
  The panel is translucent, so `MARCHES_AREA_HEADER` and the collapse-caret
  templates score about 30% there and are not used. On 293 saved misses from
  13–17 December 2026 the band read 282 full queues and 11 with a free slot;
  before it, no logged miss produced a `Marching` read (213 of about 250 were
  empty), so every full queue was an unknown miss retried in 5 minutes;
- on either full-queue signal, hold Beasts and continue Survivor and Journey
  missions in the same run. The blocked Beast marker may be tried again;
- when a Beast march from this visit is due back within 90 seconds, hold until
  that return plus 5 seconds and wait in the same visit, at most three times.
  On 2026-12-28 and 2026-12-29, 193 of 268 full queues had such a march out,
  usually due back within a minute. Leaving then re-enabled auto-join;
- otherwise read the March Queue and hold Beasts until the earliest
  possible release: a returning march's countdown, or a gathering march's work
  countdown as a lower bound. Clamp to 1–60 minutes; any slot without such a
  countdown, an idle slot, or an unreadable queue falls back to 5 minutes.
  When only held Beasts remain, the next run is scheduled at that release,
  no sooner than a minute. Fixtures in
  `modules/tasks/src/test/resources/intel/`: `march-panel-full-6of6-20261216.png`,
  `march-panel-full-2of2-20261216.png`, `march-panel-free-slot-5of6-20261215.png`,
  and `deploy-missing-marching-full-20261214.png`;
- treat the shared deployment signals for no troops, red stamina cost, a full
  March Queue, same-target rejection, or missing deploy confirmation as a
  failed attempt without deducting stamina;
- accept a read travel time only when it is greater than zero and below five
  minutes;
- reserve the Intel march until `travel time * 2` has elapsed;
- refresh elapsed Intel ETAs again after Survivor/Journey processing and settle
  waits, before deciding that only occupied march-bound missions remain;
- when a flag formation is configured, allow only one Intel Beast march at a
  time and retry at its calculated return time.

Two complete Intel scans without progress stop the current run and schedule a
later retry. This bound prevents a visible but unsupported or untappable marker
from creating a hot loop.

Manual marker processing remembers each tapped pin for the visit. After a
successful deploy, or when View never appears, that pin is not selected again.
`locateAll` prefers an untried hit over the same strongest grayscale match, so
an in-progress Beast that still sits on the map cannot burn the visit in a View
miss loop. View itself is polled for several seconds after the marker tap; the
first miss in a visit keeps one diagnostic snapshot under `logs/snapshot/intel/`.
A completed-mission Rewards overlay (`Tap anywhere to exit` in the lower band)
can cover View after the marker tap. That hint is dismissed once during the
View poll before the miss is recorded.

Intel marker era is detected automatically and is not a profile setting. Each
run starts with normal Beast, Survivor, and Journey marker patterns, then tries
their Fire Crystal variants. After the first Fire Crystal marker match, every
category searches Fire Crystal variants first for the rest of that run while
retaining normal patterns as fallback.

Saved-frame coverage includes the Daily green availability label, the
Wilderness Intel shortcut, and the Hero's Journey victory screen. Full-queue
and no-troops deployment states reuse `DeploymentHelper`; forcing those states
on a live account remains optional because it can interfere with unrelated
marches.

A leading colon from the "Refreshes In:" label is dropped before the cooldown is parsed. An interrupted Daily sidebar scan for Lighthouse Intel is retried once. When Attack is missing and the View button is still shown, View is tapped once more. A Journey battle that still shows its Auto control at the result deadline gets up to 45 more seconds.
