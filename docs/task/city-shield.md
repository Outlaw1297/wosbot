# City Shield

Two City Bonus → Wars tasks keep a consumable shield on the city.

## Maintain (`CITY_SHIELD_MAINTAIN`)

Runs with the normal account queue. Opens City Bonus, reads the Shield row
timer, and re-applies when unprotected or when remaining cover is in the
configured reapply lead (`CITY_SHIELD_REAPPLY_MINUTES_INT`, default 60 minutes
before expiry, through 0). Longer timers schedule the next visit when that
window opens. Applying a shield resets the on-screen timer to the used duration.
Near-expiry (or unprotected) accounts receive a large emulator-slot priority
boost and the task itself ranks just under city-upgrade urgency. When backpack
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
