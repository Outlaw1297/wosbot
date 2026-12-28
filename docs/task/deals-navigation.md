# Deals Navigation

The Task Builder Deals node supports Bank and Journey of Light. Bank is reached
from the Deals carousel with the same timed edge-seek used for Events: rewind
left until the header strip stops changing, then walk right by a fixed pull
until the Bank tab appears or the strip stops changing again. Instant default
swipes do not move this carousel. A 250 ms pull of several hundred pixels
skips tabs, so each step is a 120 px drag over 700 ms that starts on a tab
(`docs/task/event-navigation.md`). Navigation taps the detected Bank tab only
inside the tab strip and succeeds only when a bank deposit control is visible.
Journey of Light uses that same carousel seek. Each settled viewport checks
the selected and unselected tab templates. A tab that is present is tapped,
then its main event tab is selected. When the strip has been walked and
neither template is present, the event is not active. The routine waits until
the daily reset and does not pause. Failing to open Deals remains an unknown
navigation retry. These navigation actions and destination checks live in
`NavigationHelper`; routines retain their scheduling and retry decisions.

The earlier Journey of Light search tapped the title bar and did not move the
carousel. On 9 November 2026 that left the Tundra Trading Station shop on
screen and paused after four attempts.

Saved frames cover the hidden and visible Bank carousel states. Journey of
Light still needs live confirmation that an active tab is reached by the
scroll, and that an absent tab waits until the daily reset without pausing.

Active Journey of Light status OCR must use a SPARSE letter layout over the
title and queue bands. SINGLE_LINE button OCR on those bands returns garbage
and leaves the routine UNKNOWN after a successful tab reach (Dia
2026-12-13 event-status frame). Classify ACTIVE from title plus Employ /
Dispatch / Complete queue controls; Dispatch All has a focused fallback crop.
Queue unlock, assemble, and timer reschedule details live in
`docs/task/journey-of-light.md`.
