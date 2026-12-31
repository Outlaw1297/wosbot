# Mercenary Event

The Events tab strip is walked to both edges before the Mercenary tab is
treated as missing. On 9 November 2026 that walk ended on Alliance Showdown,
with Hero's Mission, Link & Earn, and Community visible and no Mercenary tab.
The event is not active. The routine waits until the next UTC daily reset and
does not pause or record a hunt. Failing to open the Events panel remains an
unknown navigation retry.

The tab appears up to a day before the event. That page shows "Event Coming
Soon" with a countdown and no hunt controls. The label is read first, because a
running event shows its remaining time in the same format. The next visit is one
minute after the countdown. A countdown that cannot be read stays a five-minute
retry with a `start-countdown` frame. Evidence: five frames of 2026-12-24/25.

After the last level, the hunt controls are replaced by "Challenge at
Difficulty ... completed". That text confirms completion, and the next visit is
the next UTC daily reset. Evidence: six frames of 2026-12-28. Any other screen
without hunt controls stays a five-minute retry with a `hunt-controls` frame.
