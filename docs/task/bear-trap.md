# Bear Trap

The active trap keeps the current character on the emulator until the window
ends. It does not switch to another character on that emulator during the run.

Rally joining runs when Join Rally is enabled. Another enabled profile on the
same emulator turns joining off unless this profile is the priority joiner.
When more than one profile on that emulator is marked, the higher profile
priority joins, and the lower account id breaks a tie. Calling an own rally,
recalling gather troops, and activating pets still run for a profile that
reaches the trap.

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
