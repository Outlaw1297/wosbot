# Enlistment

Enlistment Office survivor enlist after Research Center sidebar centering.
Promoted from the Nightly Dev custom Enlistment task. This is not troop
Training or hero recruitment.

## Navigation and controls

Reach Research Center, then tap the Enlistment Office near `(290, 308)`. Idle
availability is OCR on `(338,305)-(565,333)` starting with `0`. When survivors
remain, OCR for `Enlist` on `(259,722)-(464,764)` and tap that control when
present, then the bottom confirm. Free-speedup availability is OCR on
`(585,346)-(622,377)` starting with `(0)`; only that free path is automated.
Gem-paid enlist is unsupported. When the availability OCR stays blank, the
camera may have jumped away, so Research Center is centered once more and the
office is tapped again.

## Scheduling

| Outcome | Next run |
| --- | --- |
| Nobody to enlist (`0` available) | Idle hours (default 8) |
| Enlist action dispatched | Interval minutes (default 60) |
| Navigation or OCR unknown | Five-minute retry; no success recorded |

One reschedule ends each visit. Saved Enlistment Office frames are still a
follow-up; v1 relies on the custom-task coordinates and OCR branches.

Disable the workspace custom Enlistment entry when the official task is enabled
so both do not run on the same profile.
