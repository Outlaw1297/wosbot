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
An active shield is left alone until remaining cover enters the reapply lead,
even if that timer does not yet reach UTC midnight. Gather is also queued at
window start so marches can be recalled and stay home for the rest of that
UTC day.

In the UI, the date/time preview updates while typing; **Apply** is what writes
the start to the profile. Clear removes the saved start. Cooldown days save on
their own field binding.

## Shared settings

- Duration: `2h` / `8h` / `12h` / `24h` / `72h` paid consumables. The task
  detects visible Use pills, matches each row title template, and taps only
  the matching duration. OCR drops the leading digit of those titles. The old
  fixed Y table was one row high because the rechargeable Left N/M control
  sits where 2h Use was assumed, so a configured 24h tap opened the 12h row.
  If the configured title is not visible, the catalog is swiped up to three
  times.
- Reapply minutes before expire: wake/apply once remaining cover is at or under
  this many minutes (default 60).
- Prefer free: when enabled, try the top rechargeable Protection Shield row
  first if its charge control is usable, then fall back to the selected paid
  duration.
- After a paid apply, remaining cover must be at least 80% of the configured
  duration. A shorter remaining timer is treated as the wrong shield.
- Obtain more after Use must name the configured duration. The dialog title
  is read by OCR (`24h Shield` stays intact there) and by Obtain-more duration
  templates; catalog title templates do not match that larger dark-on-light
  text. Buy & Use is the orange button component, not the union of that button
  with the shield icon. Obtain more is classified before Purchase confirm so a
  noisy lower-dialog OCR cannot skip Buy & Use.
- A leftover Obtain more dialog, including the stamina replenish sheet left
  after the HUD stamina read, is dismissed with Back before City Bonus is
  opened.
- Inventory Use and the rechargeable Left N/M control are valid when a shield
  is already owned. After Use, Confirmation to replace an active shield is not
  a gem Purchase; Cancel is the left orange control and Confirm is the right
  blue control. The dialog also shows Shield Time Remaining, which is checked
  against the stored remaining cover. After Confirm, Obtain more / Purchase can
  still appear and is handled as usual. Confirm is accepted only when the Wars
  menu timer grows past the stored remaining cover. Gem Buy & Use runs only
  when Owned is 0.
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
- `city-bonus-shield-catalog-20261207.png` — rechargeable Left N/M plus paid
  2h/8h/12h/24h/72h Use rows. Title templates live under
  `templates/shield/shieldTitle*.png`.
- `city-home-bonus-entry-20261207.png` — Home City Bonus entry
- `city-shield-obtain-more-20261208.png` — Owned: 0 Obtain more + Buy & Use
- `city-shield-obtain-more-12h-20270101.png` — live 12h Obtain more after a
  missed 24h tap; Buy & Use is the right-hand orange button
- `city-shield-obtain-more-24h-20270101.png` — live 24h Obtain more; OCR reads
  `24h Shield` and Buy & Use sits on the orange button
- `city-shield-stamina-obtain-more-20270101.png` — leftover stamina Obtain more
  that blocked City Bonus
- `city-shield-purchase-confirm-20261208.png` — gem Purchase confirm
- `city-shield-replace-confirm-20270101.png` — replace Confirmation with Shield
  Time Remaining, orange Cancel, and blue Confirm

Gem counters on City Bonus fixtures are redacted. Active-timer OCR region is
`(322,266)-(458,300)` on 720×1280.

## Out of scope

Auto-detecting SvS from game UI.
