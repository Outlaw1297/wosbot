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
  nothing to join, or 90 seconds have passed. There is no switch in the last 90
  seconds.
- Rallies and marches continue in the game while an account is signed out
  (confirmed by the operator on 2026-12-26). The own rally's return time is kept
  in memory between visits. After a restart of the bot it is unknown, and the
  account tries at most two calls per visit.
- 202 direct switches between two accounts on 2026-12-24 to 2026-12-26 took a
  median of 37 seconds, 48 at the 90th percentile, and 90 at most. A sign-in
  loses its turn after 180 seconds, and the game is closed before the next
  account starts. After two missed sign-ins the account sits out the rest of the
  trap unless it is the only one left. A turn that stops reporting is taken away
  after 150 seconds.
- Paused accounts and accounts outside their active hours are skipped.
- The marker that a trap is running cannot start or interrupt a turn. Turns
  follow the configured schedule only.

Unverified: turns have been simulated, not run in a live trap. A failed own
rally saves a frame under `logs/snapshot/beartrap/`.

## Refused marches

The game can refuse a join or an own rally: the rally is full, the march would
arrive late, or the troops exceed the size limit. In each case the formation
screen stays open after Deploy, below a short message or a dialog. The task
checks for that instead of recognizing each message:

- A march counts only when the Deploy button is gone, looked at twice 0.7
  seconds apart.
- A warning is never confirmed. Back leaves the dialog and the formation screen.
- The next open rally is tried, at most three per check. The following check
  starts behind the refused ones, so a full rally cannot hold up the trap.
- The frame with the message is saved under `logs/snapshot/beartrap/` as
  `join-refused` or `own-rally-refused`.

Unverified: no frame of these messages exists yet. The three causes come from
players' reports on 2026-12-26.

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
