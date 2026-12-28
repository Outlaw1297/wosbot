# Events Navigation

`NavigationHelper.openEventMenu` rewinds the Events tab strip to its left end and
then walks right in 120 px, 700 ms swipes. Edge detection compares only the tab
row down to y=185; animated pages such as State of Power show below it.

A swipe that starts in the 4 px gap between tabs does not move the strip. In
December 2026 this ended about a quarter of searches early, and several active
Hero's Mission tabs were reported absent. `EventTabStrip` starts each swipe at
least 30 px from a gap and moves to another point after a swipe that did nothing.

Tabs are clipped at x=32 and x=687. At an end the outer tab stops about 7 px
inside that line, so tab pixels on the clip line or the red overflow badge mean
the strip continues. If four swipes in a row still do not move it, or the swipe
budget runs out, the result is `SEARCH_INCOMPLETE`. Only a walk that reached both
ends reports `TAB_ABSENT`. Deals uses the same layout.

An incomplete search gets a bounded retry with a snapshot of the Events panel.
An absent tab waits for the routine's normal rest without a warning or snapshot.
