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

A missing shelf-icon match with no visible counterpart nameplate is treated as
unavailable and retried later rather than as a false enact success. Orders
without a level counterpart, including Comprehensive Care, use the same
nameplate read to open the book when the icon template misses. 
