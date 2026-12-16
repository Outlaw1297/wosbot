# Training

Training locates each camp by its City sidebar icon. The list keeps its scroll
position between visits, and hidden completed rows move the remaining rows up,
so a camp has no fixed box. A missing icon leaves that queue unknown. Training
does not read or tap a remembered position.

When a camp row reads `Upgrading`, the same City sidebar can show that camp's
construction countdown in a Building Queue row titled `<Troop> Camp Upgrading`.
Training reads that title, then the row timer, and resumes one minute after the
countdown. A row that names another building is ignored. If no visible row
names the camp, or the timer is unreadable, Training falls back to the next
City Upgrade visit or the short default wait.

Building Queue, Furnace, and City Upgrade timers keep the `Nd` day prefix.
A digits-only read of `1d 10:23:23` becomes `d102323` and is rejected rather
than scheduled as 10:23:23.

On 16 December 2026 these three trees were merged into `nightly-dev`. Credit
goes to Miker2k, who created them:

- `fix/upgrade-queue-day-timer`
- `fix/training-camp-upgrade-handoff`
- `fix/training-sidebar-row-lookup`

Saved-frame coverage uses
`modules/tasks/src/test/resources/city/building-queue-day-timer-20261215.png`,
`training-camp-upgrading-20261215.png`, and
`training-sidebar-scrolled-20261215.png`. Live overnight confirmation remains
outstanding.
