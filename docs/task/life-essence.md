# Life Essence collection

The player stated on 2026-09-22 that the island shows at most three claim
markers at once. Those markers can return before the daily reset, so an empty
island is not evidence that the next opportunity is the reset itself. No
recharge duration was supplied. The scheduler must not invent one, and the
marker count is not a storage capacity.

A valid capture with no marker means the island is already collected. That
capture has to be the loaded My Island screen. The visit waits until the
island header is visible, then gives the marker bubble a moment to finish,
before an empty read can end the collection. A screen that never shows the
header is retried and is not recorded as an empty island. A failed capture — device
missing or offline, incomplete screencap, null frame, unsupported pixel depth,
or an invalid pixel buffer — uses `LifeEssenceRetryPolicy` and keeps the
failure count. A Daily sidebar scan that finds no Life Essence row parks for
six hours; that is not a capture failure and must not climb the short retry
ladder.

A claim counts only after the tapped marker is absent from the next capture.
The loop stops at three confirmed claims. Ignored taps remain inside the
six-capture bound; exhausting that bound without a clean finish uses the same
retry policy. The weekly scroll and the Like action run only after a clean
finish. The free scroll follows the Marketplace weekly cycle (`Refreshes In:
[Nd] HH:MM:SS`). A Marketplace page with no free-scroll tile is already claimed
for the week when its refresh banner counts down to within five minutes of the
next Monday 00:00 UTC: persist that reset and do not climb the short
unknown-offer retry ladder. The countdown is read separately with digits only,
because the full-line read turns day counts into letters such as `Ad` or `Id`.
The stored scroll time is UTC and must be compared in UTC. The Life Essence
Shop / Mark of Revival Shop sub-tab row (2026-12-18 frame) pushed that banner to
y 303-322; the single-line OCR band must not include the sub-tab label above it.
The player confirmed the unclaimed free scroll appears in the top rows without
scrolling, so its absence from the first screen is meaningful.
The Marketplace reopens on the last sub-tab used. The Mark of Revival Shop has
neither the banner nor the free scroll, and its paid treasure maps must never be
taken for the offer, so the routine selects the Life Essence Shop sub-tab first
and confirms its light-blue pill, the active Marketplace tab, and the refresh
banner below the row before reading anything. Snowy city and world views share
that light blue. If two taps do not select it, the outcome stays unknown. No
sub-tab tap is sent while the Marketplace tab is not visible.
Accounts without the Mark of Revival Shop have no sub-tab row. Their blue
refresh banner fills that row, so the routine reads it there and sends no
sub-tab tap. The Marketplace tab must also be the active one.

Alliance Life Essence caring is a separate routine: it spends up to three
daily assists on other members' islands, then schedules the reset. Before
opening that ranking it claims the leaf on the island already on screen.
That leaf is the current account's essence. A tap counts only when the
marker is absent from the next capture. The ranking drag runs through the
chief rows from (320, 860) to (320, 480), above the pinned self row. A
stroke that leaves those rows unchanged is retried once from (320, 720).
If the list still does not move after earlier successful scrolls, that is the
end of the ranking, not a failed scroll. A first-scroll miss still saves
`ranking-scroll`. On 2026-12-31 nine scrolls reached ranks 34–37 and the tenth
unchanged stroke was the end of a short list.

A marker is an orange region with a vivid-green leaf in its upper part. On both
saved island frames the leaf centroid sits 6 to 14 pixels above the box center,
because the bubble tail and the tutorial finger extend the orange region
downward. The tap point is that centroid. The same upper-leaf rule rejects the
alliance Tech node at (360, 406) and the alliance event icon at (573, 953).
No other saved task or automation frame produced an accepted marker.

`tools/life-essence-detection` draws this same detector onto PNG copies. A
green box is accepted, a red box is rejected, the cyan cross is the tap, and
the orange cross is the box center. The pictures are local inspection output.

`threeMenu.png` scores about 50 to 57 percent on the island frames and about
48 to 53 percent on those alliance frames, with hits away from the menu button,
so it is not an island-screen proof. The Like button is also absent from a real
island log. An overlay whose green mass sits in the upper part of an orange
region can still be tapped. Live confirmation is still required.
