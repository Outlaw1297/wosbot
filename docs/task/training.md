# Training

Training locates each camp by its City sidebar icon. The list keeps its scroll
position between visits, and hidden completed rows move the remaining rows up,
so a camp has no fixed box. A missing icon leaves that queue unknown. Training
does not read or tap a remembered position. The row's text box ends 28 px below
the icon center so it keeps the descenders of the orange `Upgrading` state;
at 25 px OCR read `Uparading` and the upgrading camp stayed unknown.

Camp timers use the Building Queue countdown parser, which restores one colon
hidden by the progress bar (`05:4422` is `05:44:22`). An unreadable row is
retried on fresh frames and is only a warning when it is still unknown after
those retries.

When a camp row reads `Upgrading`, the same City sidebar can show that camp's
construction countdown in a Building Queue row titled `<Troop> Camp Upgrading`.
Training reads that title, then the row timer, and resumes one minute after the
countdown. A row that names another building is ignored. If no visible row
names the camp, or the timer is unreadable, Training falls back to the next
City Upgrade visit or the short default wait.

Building Queue, Furnace, and City Upgrade timers keep the `Nd` day prefix.
A digits-only read of `1d 10:23:23` becomes `d102323` and is rejected rather
than scheduled as 10:23:23.

The next run is always planned from the City sidebar timers read after training.

A locked T12 card scores about 88 against its colour template, so a card right
of the highest identified tier is retried in greyscale inside its own slot and
needs 95.

After a camp tab tap, Training reads the title at (180, 20)–(540, 70) and keeps
switching until that title names the requested camp. The earlier box starting
at x=140 garbled `Hardy Infantry` and `Heroic Lancer`. A missed Marksman tab on
31 December 2026 left Infantry or Lancer on screen, and the Marksman templates
then found no tier card. Three failed title checks skip that multi-tab camp and
fall back to a single-camp visit. Fixtures:
`modules/tasks/src/test/resources/training/camp-title-infantry-while-marksman-20261231.png`
and
`modules/tasks/src/test/resources/training/camp-title-lancer-while-marksman-20261231.png`.

Selecting a tier waits 500 ms, then looks for the lock. A later recheck covers
a lock that was not yet visible; a short probe treated locked Marksman T10 as
unlocked, and the later reselect then saw T8.

After the Train button is tapped, the camp title must name Infantry, Lancer, or
Marksman before the visit continues.

Promotion scanning steps the tier bar one card at a time toward higher tiers.
A missing T1 card does not always mean the camp closed: on 2026-12-31 one visit
still had the camp open after that miss. If the title is gone, Training reopens
the camp and retries that tier. If the camp is still open, that tier is skipped
and the scan continues. After that scan, the bar must again show the tier
confirmed earlier; a reset that stays below it is retried twice and then skips
training for that camp.

On 16 December 2026 these three trees were merged into `nightly-dev`. Credit
goes to Miker2k, who created them:

- `fix/upgrade-queue-day-timer`
- `fix/training-camp-upgrade-handoff`
- `fix/training-sidebar-row-lookup`

Saved-frame coverage uses
`modules/tasks/src/test/resources/city/building-queue-day-timer-20261215.png`,
`training-camp-upgrading-20261215.png`,
`training-sidebar-scrolled-20261215.png`, and
`training-sidebar-lancer-upgrading-20261216.png`. Live overnight confirmation remains
outstanding.

After a sidebar row is tapped, the camera gets 1.2 seconds to reach the camp before the camp is tapped.
