# Heal Troops

Infirmary healing after Research Center sidebar centering. Promoted from the
Nightly Dev custom Heal task. Troop Training remains a separate military task.

## Navigation and controls

Reach Research Center, then tap the Infirmary near `(436, 394)` on the centered
city view. Romulus uses a nearby Infirmary area for camera flight; do not merge
those taps until live frames prove they are the same building hit.

Heal is confirmed by OCR containing `Heal` in the primary bottom band
`(432,895)-(536,931)`, else the alternate band `(377,918)-(456,957)`, then the
matching fixed Heal tap. Wounded idle is OCR on `(361,161)-(601,206)` starting
with `0`. Free-speedup availability is OCR on `(596,333)-(637,367)` starting
with `(0)`; only that free path is automated. Gem-paid heal is unsupported.

## Scheduling

| Outcome | Next run |
| --- | --- |
| Nothing to heal (`0` wounded) | Idle hours (default 8) |
| Heal action dispatched | Interval minutes (default 60) |
| Navigation or OCR unknown | Five-minute retry; no success recorded |

One reschedule ends each visit. Saved Infirmary frames are still a follow-up;
v1 relies on the custom-task coordinates and OCR branches.

Disable the workspace custom Heal entry when the official task is enabled so
both do not run on the same profile.
