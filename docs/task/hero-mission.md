# Hero's Mission

On 720×1280 event screens, the orange reward-progress track runs beneath the
chests. Its interior near y=1044 is orange through x=645 at the final 10 reward;
at progress 3 and 4, orange ends near x=280 and x=333, with grey track to the
right. Classify a continuous HSV-orange line from x=185 to x=645, allowing a
small interruption. An entirely grey track represents zero progress; this
state has only synthetic test coverage until a saved zero-progress frame is
available. A missing or irregular track is unknown, not completion.
The saved complete frame originated on a Pixel 9 at 1080×2424; scale it to
720×1616 and crop the bottom 720×1280 before comparing coordinates.

The tab can open while the event is still a preview. On the 9 November 2026
720x1280 frame, "Event Coming Soon" sits over the artwork around y=796-812 and
the white clock is directly under it around y=834-866. That page has no reward
track. Recognize the heading, wait until the clock plus one minute, and do not
pause or spend a progress visit. An unreadable clock rechecks in 30 minutes.
A missing track on any other page remains unknown.

Navigation and unknown progress each have a three-visit budget per profile.
An incomplete Events strip search spends a navigation visit, while a tab missing
from a complete search waits for the reset (`docs/task/event-navigation.md`).
The last failure timestamp is stored in UTC and compared with the game's 00:00
UTC daily reset, including after a bot restart. An unreadable bar does not prove
that the event is complete or that a rally was sent.
Claim reachable reward chests before scheduling the next reset, including when
the progress bar has reached the final reward.

Stamina and a free march slot are checked on the world map before the event
opens. Do not read the march queue while the event is open: opening the
Wilderness sidebar backs out of the event, which left every December 2026
visit without its Trace or Capture button.
