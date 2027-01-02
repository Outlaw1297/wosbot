# Polar Terror Reward Details

The supported 720x1280 Reward Details dialog has two layouts. Without Expert Bonus, `Special Rewards
(N left)` is initially at `(35,510)`–`(685,565)`. When Expert Bonus is active, its header is at
`(35,510)`–`(685,565)` and `Special Rewards (N left)` is initially at `(35,800)`–`(685,860)`. Both
layouts are read directly without scrolling.

`Not defined` probes the Expert Bonus header when Reward Details opens. A confirmed header persists
`Exists` per profile. Otherwise the count is read from the no-Expert position, which is the normal
layout on accounts without Expert Bonus. If that position has no count, the Expert Bonus position is
tried for this read without saving a layout. Operators can set `Exists` or `Missing` when the Expert
lifecycle is known.

A world-map object popup is closed before the search panel is opened. The Polar Terror tab on the world search strip is confirmed by its selection brackets before the level
is set. Some profiles cannot select level 1; if the selector stops while moving down, the hunt uses that lowest selectable level. An ignored tap left the Beasts tab selected, and its Reward Details has no Special Rewards.

In Special Rewards mode, the first successful count read becomes an in-memory budget for that task visit.
Each confirmed rally consumes one unit; failed, cancelled, and contested attempts do not. A zero budget
defers to daily reset. Any later visit reads the game counter again. A terminal failed hunt action retains
one workspace diagnostic frame and logs its retry decision.

`Rallies per Day` below 10 leaves the difference on the counter: with a limit of 5 the hunt stops for the
day once the counter shows 5 left. This assumes the game grants 10 a day and also counts rallies started by
hand. Unlimited mode ignores the limit.

## Rally Return Times

A predicted return is gathering time plus the march both ways. It is the latest expected return, not an
exact one: a rally departs as soon as it fills. Every visit therefore reads the March Queue first, even
when the predictions already account for all configured rallies, and drops the predictions that no
occupied march can explain. Gathering, reinforcing, encamped, and garrisoned marches are never counted as
rallies. Joined rallies cannot be told apart from own ones, so they keep a prediction alive. An unreadable
queue changes nothing.

While rallies are out, the next visit is at most 45 seconds away when this is the only enabled profile.
With several enabled profiles the predicted return is kept, because each extra visit costs an account
switch.

The world search panel covers the City/World toggle. If that toggle is still visible after the search button tap, the button is tapped once more. A panel that stays closed is not swiped, because the strip swipes would drag the world map.
