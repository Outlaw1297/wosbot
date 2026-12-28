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

The Polar Terror tab on the world search strip is confirmed by its selection brackets before the level
is set. An ignored tap left the Beasts tab selected, and its Reward Details has no Special Rewards.

In Special Rewards mode, the first successful count read becomes an in-memory budget for that task visit.
Each confirmed rally consumes one unit; failed, cancelled, and contested attempts do not. A zero budget
defers to daily reset. Any later visit reads the game counter again. A terminal failed hunt action retains
one workspace diagnostic frame and logs its retry decision.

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
