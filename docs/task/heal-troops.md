# Heal Troops

Infirmary healing after Research Center sidebar centering. Promoted from the
Nightly Dev custom Heal task. Troop Training remains a separate military task.

## Navigation and controls

Reach Research Center, then tap the Infirmary near `(436, 394)` on the centered
city view (custom Heal task). Chief's House is up-right of that building; east
offsets open Chief Order. Romulus uses a nearby Infirmary area for camera flight;
do not merge those taps until live frames prove they are the same building hit.

City radial under a selected Infirmary is OCR on `(180,680)-(640,940)` for the
idle `Details|Heal` path. Busy evidence is read differently: on 17 Dec 2026 that
single pass read nothing on all twelve frames of a healing Infirmary, and the
visit retried every five minutes. Busy now reads the `Infirmary` title on
`(300,528)-(450,565)` and each busy caption on its own (Details, Finish,
Speedup, Heal at y=860-958), plus the countdown on the progress bar at
`(325,632)-(435,659)` with plain digit OCR, then white isolation. The Research
Center radial shows Finish and Speedup at the same places, so busy also needs
the Infirmary title or the Heal caption. Busy evidence schedules past the
countdown and must not tap Heal again. Idle Heal is confirmed by that radial containing `Heal`, else the
primary bottom band `(432,895)-(536,931)`, else the alternate band
`(377,918)-(456,957)`, then the matching fixed Heal tap. Wounded idle is OCR on
`(361,161)-(601,206)` starting with `0`. Free-speedup availability is OCR on
`(596,333)-(637,367)` starting with `(0)`; only that free path is automated.
Gem-paid heal is unsupported.

## Scheduling

| Outcome | Next run |
| --- | --- |
| Nothing to heal (`0` wounded) | Idle hours (default 8) |
| Heal action dispatched | Interval minutes (default 60) |
| Infirmary already healing (Speedup/Finish radial or syringe countdown) | Countdown +1m, or interval if unread |
| Navigation or OCR unknown | Five-minute retry; no success recorded |

One reschedule ends each visit. Saved Infirmary frames are still a follow-up;
v1 relies on the custom-task coordinates and OCR branches.

Disable the workspace custom Heal entry when the official task is enabled so
both do not run on the same profile.
