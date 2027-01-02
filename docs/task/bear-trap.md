# Bear Trap

Unless accounts take turns, the active trap keeps the current character on the
emulator until the window ends.

The two UTC start times are operator schedules, not runtime progress. Bulk task
edit and task templates may copy both `BEAR_TRAP_SCHEDULE_DATETIME_STRING` and
`BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING`, together with each timer's
protection mode.

Rally joining runs when Join Rally is enabled. Another enabled profile on the
same emulator turns joining off unless this profile is the priority joiner.
When more than one profile on that emulator is marked, the higher profile
priority joins, and the lower account id breaks a tie. Calling an own rally,
recalling gather troops, and activating pets still run for a profile that
reaches the trap.

## Taking turns

Enabled accounts on one emulator that have "Take turns" on share the same trap.
Each needs the same trap number and start time. The setting includes the
priority slot's early arrival and pauses the accounts' other tasks from the
preparation until the end.

- The account whose turn it is starts preparing on arrival, also during the
  early lead. On 2026-12-30 accounts that arrived early left again and lost
  their slot.
- Each account prepares once before the trap opens, highest profile priority
  first. After that they alternate. A visit calls an own rally when the last one
  is back, joins open rallies, and ends when no march is free, two checks find
  nothing to join, or 90 seconds have passed. One empty check is enough when the
  other account can call within 45 seconds. There is no switch in the last 90
  seconds.
- An account keeps its turn when its own rally is home within 110 seconds, about
  the time to switch there and back, unless the other account can call sooner.
  It goes to the trap 18 seconds ahead and calls as soon as the rally is home.
  No own rally is called in the last 345 seconds; it would not reach the trap.
- Rallies and marches continue in the game while an account is signed out
  (confirmed by the operator on 2026-12-26). The own rally's return time is kept
  in memory between visits. After a restart of the bot it is unknown, and a call
  can fail because the rally is still out. After two failed calls in one visit
  the next try waits 90 seconds.
- An account with its emulator to itself has one visit for the whole trap, so
  calls that went out never count towards that limit. On 2026-12-30 they did, and
  such an account stopped after two rallies.
- 202 direct switches between two accounts on 2026-12-24 to 2026-12-26 took a
  median of 37 seconds, 48 at the 90th percentile, and 90 at most. A sign-in
  loses its turn after 180 seconds, and the game is closed before the next
  account starts. After two missed sign-ins the account sits out the rest of the
  trap unless it is the only one left. A turn that stops reporting is taken away
  after 210 seconds.
- Paused accounts and accounts outside their active hours are skipped, unless they
  play the trap outside their hours (below).
- The marker that a trap is running cannot start or interrupt a turn. Turns
  follow the configured schedule only.

Live on 2026-12-28 (account logs): both accounts recalled, prepared, and
alternated for the whole trap, each calling four rallies and sending four joins.
The next call came 6:15 to 6:36 after the last one, although the rally was home
after 5:41 to 5:49. Waiting for the own rally was added for that; it has been
simulated with the step times of that log, not run live. A failed own rally
saves a frame under `logs/snapshot/beartrap/`.

## Taking turns across emulators

When accounts with "Take turns" and the same start time sit on more emulators
than may run at once, `BearTrapFleetOrder` shares the slots among all of them.
Otherwise the per-emulator order above applies. The trap number does not
matter for sharing. Once shared, a trap stays shared until its end. An account
that plays outside its active hours has an emulator on top of the limit, so it
stays out of this sharing.

- Preparation starts early enough for every account, at most 60 minutes before
  activation and never later than configured. It follows the configured number
  of emulators that may run at once: for 14 accounts 47 minutes on 1 slot and
  28 on 4 or 5. On 2026-12-30 emulators started one at a time in about 80
  seconds each (staggered startup), so more slots do not shorten it while that
  is on. Disabling autojoin, recalling, and pets took about 50 seconds. Other
  tasks of these accounts wait from then on. Accounts not prepared in time
  prepare on their first visit.
- From arrival through the end of the trap, a participating account skips
  staggered startup and the emulator launch lock. Its cold start can overlap
  the other trap accounts already holding slots. Ordinary accounts still start
  one at a time. On 2027-01-01 staggered startup stayed on during Bear Trap 1:
  the first five accounts ran, then the fleet was stuck at about two at a time
  because each returning visit queued behind the previous home-screen wait.
  Seven accounts missed a second visit. The planner still estimates capacity
  from the global stagger setting, which keeps preparation early.
- The recall is started without waiting for the troops, which keep moving after
  sign-out (confirmed by the operator on 2026-12-30). A march that was still on
  its way out is recalled on the next visit. An account that prepares after
  activation recalls the same way.
- A prepared account frees its slot while another one still has to prepare. The
  last prepared accounts stay signed in for the start.
- The account with the fewest visits goes next, then one whose rally is home
  when it arrives, then one on the same emulator. Visits follow the rules above,
  but an account does not stay for its own rally and does not hand over to
  another emulator in the last 180 seconds.
- Ordinary accounts on other emulators free one slot per waiting turn between
  two tasks. Their visits took 7 minutes at the median and up to 20. Each visit
  in the shared trap goes ahead in the slot queue without the two-slot limit.
- A trap start no longer waits for the previous account to reach the home
  screen. Ordinary cold starts still queue behind each other. After two failed
  starts or visits in a row the account sits out.
- After the trap, accounts without a slot plan the next one and resume gathering
  and autojoin without starting their emulator.

Simulated with the step times of 2026-12-30: all 14 accounts prepared in time
and called at least one rally. Not yet run on a live trap.

## Choosing between the two traps

The first rally an account calls or joins locks it to that trap for 48 hours,
and the game then refuses joins for the other trap (operator, 2026-12-30).
"Trap choice" applies to accounts that take turns and have both timers set:

- Only the selected trap (default).
- Selected trap, fall back to the other: waits for the selected trap. The other
  one is used when the selected trap is expected to be full, or after a planned
  trap ended without a march. The next cycle tries the selected trap again.
- Auto: the soonest trap with room.

`BearTrapPlanner` estimates room from the number of emulator slots: about 9
accounts on 1 slot, 18 on 2, and 22 on 4 with staggered startup. Accounts that
prefer a trap get its places first, by profile priority. Within an hour of its
start a planned trap is kept. The cooldown counts from the trap's start.

The lock is saved in `BEAR_TRAP_LOCK_STRING` before Deploy is tapped and lifted
only when the game clearly refused, so an unknown outcome stays locked. Every
account that takes turns records it. Traps played by hand are unknown. While
both traps are open, an account that calls its own rally does not join before
that rally is out. Covered by automated tests only.

## Late recall

The Gather task recalls only when it happens to run in the 15 minutes before
the Bear Trap task is due. An account that prepares after activation therefore
recalls at once. Its own rally waits up to 2 minutes for the recalled troops;
joining continues but leaves the last free march for that rally. The marches
are checked up to five more times, 30 seconds apart, to catch one that was still
on its way out. Only gathering marches show the recall button. Covered by a
saved frame of 2026-12-29; not yet run live.

## Pet skills

Pet skills last one hour (operator, 2026-12-30). When the trap ends more than
an hour from now, they are left for later: an account that stays signed in
activates them once they cover the whole trap, and one that handed over does so
on its next visit.

## Outside the active hours

With "Play the trap outside this account's active hours" on, an account whose hours
are closed signs in when its trap preparation starts (earlier with turns or the
priority slot) and signs out when the trap ends. Only Initialize and Bear Trap run
in between; everything else waits for the hours. The account's emulator runs in
addition to the maximum number of emulators, so accounts on another emulator can
play the same trap. The game signs out anyone who plays on the same login by hand.

Two emulators ran a whole trap on 2026-12-30 with the hours and the maximum changed
by hand. This setting itself has not run live.

## Joining

A rally this account already joined keeps a grey "+" at the top of the list until
it leaves; only a green "+" is open. Two cards fit on the screen, so the task
scrolls by one and a half cards while it sees no green "+", at most six times or
until the list no longer moves.

## Refused marches

The game can refuse a join or an own rally: the rally is full, the march would
arrive late, or the troops exceed the size limit. The formation screen then stays
open after Deploy.

- Late arrival opens a "Confirmation" dialog ("You won't arrive in time without a
  Speedup! Send anyway?"). It blurs the screen below, so the Deploy button is no
  longer recognizable. The task looks for the Deploy button or the dialog title.
- A march counts only when both are gone on two looks in a row, 0.7 seconds
  apart.
- A warning is never confirmed, and "Don't show this again today!" is never
  touched. If someone ticks it and confirms, the game sends late marches without
  asking for the rest of the day.
- The task closes the dialog, returns to the map, opens the list again, and tries
  the next open rally, at most three per check. A refused rally is recognized by
  the picture of its leader's name and skipped for 60 seconds.
- A formation that is unavailable does not count against the rally.
- The frame with the message is saved under `logs/snapshot/beartrap/` as
  `join-refused` or `own-rally-refused`.

Evidence: the late-arrival dialog and a list with a joined and an open rally are
covered by redacted operator screenshots from 2026-12-26, scaled to 720x1280.
Unverified: a live trap, scrolling the list, and the messages for a full rally
and for the size limit, of which no frame exists yet.

## Blocked trap screens

An Alliance Notice can cover the Alliance screen, on the way to disable autojoin
as well as on the way to the trap. When the wanted entry is missing, the notice
is closed with its close control. Confirmation is not pressed. A menu that still
lacks the entry is opened once more and then left for the map, so that recall
and pets do not run on the wrong screen. Pets wait until Home is confirmed and
the Task List is closed. The trap itself is still reached through Alliance
Territory and Special Buildings. The Task List can jump to Bear Hunt, but that
route is unused for now. Territory must show its title before Special Buildings
is tapped. Go is the detected button for the chosen trap, and the jump counts
only when the world map shows. A miss retries that path once. On 2026-12-31
Territory stayed on Bonus Overview and a fixed Go tap missed the map. Covered
by saved frames of 2026-12-29 and the Special Buildings fixture used by arrows.

After Hold Rally, an empty formation
read is checked once more after the flag labels have had time to appear.

The Rally button of the trap popup usually sits near (464, 1029), but it moves
with the camera. Taps that opened Hold Rally in December 2026 ranged from y=467
to y=1068. The search therefore covers the full screen height and leaves out
only the strip left of x=140. The "Rally" labels of the War screens sit there
near x=70, scroll with the list, and match the template at about 80. A search
that ended at y=980 missed every own rally on 2026-12-30. Covered by saved
frames of the popup and of the War screen; not yet confirmed on a live trap.

The operator reports that an own rally shows as a special rally with "1/1". No
saved frame shows it, so the first own rally after each start of the bot saves
the map and the War list as `own-rally-out` and `own-rally-war` under
`logs/snapshot/beartrap/`.

A join '+' that misses the formation can open the rally detail (Captain, Team,
Arrived) instead of leaving the War list. The list shows the Rally/Solo/Events
tabs; the detail page paints that strip as the red Rally banner. After a miss
the bot backs out of the detail page when that banner is present, then taps
the same '+' once more if the list is back. A tap that never left the list is
retried the same way. A second miss still counts as a refused rally. Covered
by the saved War list and War detail frames; not yet confirmed on a live trap.

## Priority slot

When Priority slot is enabled for participation:

- The participation schedule starts earlier by the priority lead minutes
  (default 8) before the shared preparation lead. That headroom is for
  Initialize / character switch and optional march recall before preparation
  work begins.
- While that arrival window is open through the end of the trap, the account
  waits ahead of ordinary and city shield accounts in the emulator slot queue,
  also when it joined that queue earlier. Bear Trap task priority rises so
  same-emulator handoff prefers it. The queued Bear Trap task must be due
  before this trap ends. When accounts take turns, only the one whose turn it
  is counts. An account gets at most two such slots per trap, except in a trap
  shared across emulators; handoffs from a sibling do not count. See `docs/architecture.md` for the slot order.
- A sibling holding the same emulator yields between tasks (and on idle
  handoff) when this account should claim now. Mid-task work is not
  interrupted. Priority Bear claims bypass the usual “other emulators still
  have due work” fairness gate so the trap window is not missed.

Priority slot is off by default. Lead minutes only apply when the option is on.
