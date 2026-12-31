# Chief Order Constraints

The Chief Order shelf is a 2x3 book grid on 720x1280. Current shelf orders are
Crunch Time, Rush Job, Comprehensive Care, Double Time, Advanced Training, and
Dawn Alliance Commendation. Each enabled order uses its shelf-icon template, then the shared `Enact`
control on the order detail page. The Enact word is also printed on the grey
disabled control, so a tap requires a clearly blue button. A grey control, or
a status line that says there are no sick survivors, is left unused and
checked again in 60 minutes. That recheck does not record an enact and does
not pause the queue. A blue control is enacted even when the status line is
misread.

Crunch Time's detail page shows a 12-hour cooldown. Comprehensive Care's
detail page shows a 4-hour cooldown, used only after a successful enact.
The other new shelf orders use a 12-hour reschedule until measured otherwise.
Rush Job remains 24 hours.
Legacy Urgent Mobilisation and Productivity Day stay available for older shelves.
Crunch Time replaces Urgent Mobilization, Advanced Training replaces
Productivity Day, and Dawn Alliance Commendation replaces Festivities, after
the account levels up. A shelf contains only one book from each pair.
Productivity Day occupies the bottom-left slot until that upgrade. Festivities
occupies the bottom-right slot until Dawn Alliance Commendation replaces it.
Festivities is not a scheduled order and has no icon template. An Active or
cooldown ribbon covers the book icon, so the nameplate under the book is read
when the icon does not match.
When the requested book is missing and its level counterpart is visible, the
order is not enacted and is checked again after its own cooldown, without
pausing the queue.

Every account moves from the older shelf to the newer one, so a level-paired
order missing from a shelf with at least two readable nameplates is also an
informational skip with the same recheck, even when its counterpart was not
read. Rush Job, Comprehensive Care, and Double Time are on both shelves. When
one of those is missing, or the shelf itself cannot be read, the order is
treated as unavailable and retried later rather than as a false enact success. Orders
without a level counterpart, including Comprehensive Care, use the same
nameplate read to open the book when the icon template misses.

The Alliance Help shortcut at (535, 1135) lies over the bottom-right book's
nameplate. A queued help tap during the opening transition opened Festivities
or Dawn Alliance Commendation instead of leaving the shelf, so Chief Order
refuses injections. The detail title at `(215, 565)-(505, 620)` identifies an
open order page. When the requested icon is missing and such a page is open,
the visit backs out to the shelf once. A page titled with a different order is
never enacted; the visit reselects once and otherwise retries later. An
unreadable title keeps the normal enact checks, because only some of the
titles have been seen on saved frames. Frames are in `modules/tasks/src/test/resources/chieforder`.
