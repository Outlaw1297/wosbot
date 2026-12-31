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

Large pets stand behind that subtitle and drop the template score to 60-80.
The subtitle is then read as white text, and the full yellow countdown bar
under the pet confirms the start when the subtitle cannot be read.

The pet picker can finish opening late after Select Pet, and the red
`Insufficient` attempts message is brief. Poll for both. Tap Select Pet a
second time only while the treasure sheet is still open. The 2026-12-24 misses
include frames with a complete Start button, taken just after a single 0.5 s
look had failed.

The Daily row disappears once nothing is left to do there. A completed sidebar
scan without it parks two hours, or until the game reset if that is sooner. An
incomplete scan or a row that does not open still retries after 15 minutes.

If Start disappears and `In Adventure` is missing (for example the stamina
Obtain more sheet), the visit is unverified: the next run only claims and
re-reads, and does not tap Start. Daily attempts exhausted uses the game
reset. The Select Pet power gate is red text such as
`300,000 Pet Power required! Current: 60,480` or wrapped `Insufficient Power`;
OCR uses a letter-capable red preset, not the digits-only duration whitelist.
A confirmed gate closes Select Pet and the treasure spot with two Backs and
tries the next lower chest tier. The refused tier is skipped for the rest of
the visit. When no chest could be started, the task parks six hours.

The same red line reads `This pet is adventuring elsewhere.` when the picker
has no free pet. On the 2026-12-28 and 2026-12-29 frames every listed pet was
`In Adventure`, so no lower chest is tried and the task waits the usual two
hours for the running adventures.

The alliance treasure visit opens this same map. When stored stamina is
zero or at least 10, it starts idle chests before it opens Ally Treasure.
A start that cannot be confirmed does not change the alliance reset; the
visit still checks the ally claim. Overlays are closed one Back at a time, at
most twice, until the Ally Treasure control is visible at threshold 80. A
running adventure needs one Back and Select Pet needs two; another Back on the
map leaves Pet Adventure. If the control is still missing, the alliance claim
is deferred.
