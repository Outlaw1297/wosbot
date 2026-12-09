# Pet Adventure chests

The map shows at most three treasure pins. An idle pin is a coloured chest
with no pet portrait and no countdown. An occupied pin still shows the same
chest rim, plus a pet portrait and a dark timer pill under the marker.

`chestRed`, `chestPurple`, and `chestBlue` are rim crops, so they match both
idle and occupied pins. A start is only sent to a pin whose nearby countdown
template (`chestAdventureTimer`) is absent.

After Select Pet and Start, the accepted screen is the overlay whose subtitle
is `In Adventure` (`chestInAdventure`). That overlay with a full remaining
duration is a confirmed start, not an occupied-chest miss. The 2026-10-01
`start-outcome` frames are that overlay at 05:00:00 / 03:59:59 / 04:59:59.

If Start disappears and `In Adventure` is missing (for example the stamina
Obtain more sheet), the visit is unverified: the next run only claims and
re-reads, and does not tap Start. Daily attempts exhausted uses the game
reset. The Select Pet power gate is red text such as
`300,000 Pet Power required! Current: 60,480` or wrapped `Insufficient Power`;
OCR uses a letter-capable red preset, not the digits-only duration whitelist.
A confirmed gate parks six hours.

The alliance treasure visit opens this same map. When stored stamina is
zero or at least 10, it starts idle chests before it opens Ally Treasure.
A start that cannot be confirmed does not change the alliance reset; the
visit still checks the ally claim. Failed Select Pet / power-gate stacks are
dismissed with two Back presses, and Ally Treasure locate retries after up to
four overlay dismissals at threshold 80 before deferring the alliance claim.
