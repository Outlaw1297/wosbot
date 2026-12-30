# Bear Trap

Unless accounts take turns, the active trap keeps the current character on the
emulator until the window ends.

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

## Priority slot

When Priority slot is enabled for participation:

- The participation schedule starts earlier by the priority lead minutes
  (default 8) before the shared preparation lead. That headroom is for
  Initialize / character switch and optional march recall before preparation
  work begins.
- While that arrival window is open through the end of the trap, the account
  gets the same magnitude of emulator slot-queue boost used for near-expiry
  city shield, and Bear Trap task priority rises so same-emulator handoff
  prefers it.
- A sibling holding the same emulator yields between tasks (and on idle
  handoff) when this account should claim now. Mid-task work is not
  interrupted. Priority Bear claims bypass the usual “other emulators still
  have due work” fairness gate so the trap window is not missed.

Priority slot is off by default. Lead minutes only apply when the option is on.
