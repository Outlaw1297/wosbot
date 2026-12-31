# City Shield

Two City Bonus → Wars tasks keep a consumable shield on the city.

## Maintain (`CITY_SHIELD_MAINTAIN`)

Runs with the normal account queue. Opens City Bonus, reads the Shield row
timer, and re-applies when unprotected or when remaining cover is in the
configured reapply lead (`CITY_SHIELD_REAPPLY_MINUTES_INT`, default 60 minutes
before expiry, through 0). Longer timers schedule the next visit when that
window opens. Applying a shield resets the on-screen timer to the used duration.
The task ranks just under city-upgrade urgency while cover is thin. When backpack
Owned is 0, Use opens Obtain more; with buy-with-gems enabled the task taps
Buy & Use then the gem Purchase confirm, then verifies the Wars timer. With
buy-with-gems off, or if the timer never appears, it retries later.

## Event / SvS (`CITY_SHIELD_EVENT`)

Uses a UTC start (`dd-MM-yyyy HH:mm`) and cooldown days (default 28). The hold
window is from that start through the next UTC midnight. Incomplete UTC starts
are not queued. After the window ends, the persisted start advances by the
cooldown. Inside the window the task stays high priority while cover is thin.

In the UI, the date/time preview updates while typing; **Apply** is what writes
the start to the profile. Clear removes the saved start. Cooldown days save on
their own field binding.

## Shared settings

- Duration: `2h` / `8h` / `12h` / `24h` / `72h` paid consumables.
- Reapply minutes before expire: wake/apply once remaining cover is at or under
  this many minutes (default 60).
- Prefer free: when enabled, try the top rechargeable Protection Shield row
  first if its charge control is usable, then fall back to the selected paid
  duration.
- Buy with gems (`CITY_SHIELD_BUY_WITH_GEMS_BOOL`, default true): after Use,
  if Obtain more / Purchase appears, complete Buy & Use + confirm, then require
  an active Wars timer.
- Status service feeds the window title and profile table as
  `Shielded HH:MM:SS` / `Xd HH:MM:SS` or `Unprotected`.
- The expiry is saved in `cache/account-status.properties` of the workspace and
  restored on start while still ahead. The next shield visit reads the game again.

## Emulator slot priority

An account whose shield task is due within a minute, and whose cover is then
unknown or inside the reapply lead, waits ahead of ordinary accounts for an
emulator slot. An event task also has to be inside its window. Bear Trap
accounts go first, and a shield task paused by Bear Trap protection is not
urgent.

Failures retry every 10 to 15 minutes, so an account gets at most two such
slots. Later attempts wait in the normal order until a shield reaching past the
reapply lead is confirmed, or four hours have passed since the first of them.
The count is kept in memory. Covered by automated tests only.

## Evidence

Saved frames under `modules/tasks/src/test/resources/city/`:

- `city-bonus-wars-active-20261207.png` — green timer band under Shield
- `city-bonus-wars-idle-20261207.png` — Wars list without active shield
- `city-bonus-shield-catalog-20261207.png` — rechargeable + duration Use rows
- `city-home-bonus-entry-20261207.png` — Home City Bonus entry
- `city-shield-obtain-more-20261208.png` — Owned: 0 Obtain more + Buy & Use
- `city-shield-purchase-confirm-20261208.png` — gem Purchase confirm

Gem counters on City Bonus fixtures are redacted. Active-timer OCR region is
`(322,266)-(458,300)` on 720×1280.

## Out of scope

Auto-detecting SvS from game UI.
