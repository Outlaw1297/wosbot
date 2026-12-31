# Heal Troops

Infirmary healing after Research Center sidebar centering. Promoted from the
Nightly Dev custom Heal task. Troop Training remains a separate military task.

## Navigation and controls

Reach Research Center and confirm its selected title, then tap the Infirmary near `(436, 394)` on the centered
city view (custom Heal task). If the City sidebar stays open after the Research
Center Go retry, centering closes the sidebar and tries once more. Chief's House is up-right of that building; east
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
countdown and must not tap Heal again. The title is read with white isolation,
because the button-label preset garbled or missed it on many saved frames.

A tap from the centered Research Center view occasionally throws the camera far
across the city. Each alternate Infirmary offset therefore starts from a newly
centered Research Center, and an open Overview panel is closed first.

An upgrading Infirmary shows the same Finish/Speedup/Heal hexes, with its
progress bar about 24px lower. When only that lower bar is present, Heal is
opened from the rightmost hex. If the panel then has no Heal button, healing is
assumed to be running and the visit waits the configured interval.

Idle Heal is confirmed by that radial containing `Heal`, else the
primary bottom band `(432,895)-(536,931)`, else the alternate band
`(377,918)-(456,957)`, then the matching fixed Heal tap. The `Heal Injured`
title must be visible before the wounded count is read. Wounded idle is OCR on
`(361,161)-(601,206)` starting with `0`. The timed Heal button is tapped only
when its label reads `Heal`, and the panel must close afterwards. Quick Select
and the gem-paid Finish button are never tapped.

## Scheduling

| Outcome | Next run |
| --- | --- |
| Nothing to heal (`0` wounded) | Idle hours (default 8) |
| Heal action dispatched | Interval minutes (default 60) |
| Infirmary already healing (Speedup/Finish radial or syringe countdown) | Countdown +1m, or interval if unread |
| Navigation or OCR unknown | Five-minute retry; no success recorded |

One reschedule ends each visit. Diagnostic frames are saved only with warnings.

Disable the workspace custom Heal entry when the official task is enabled so
both do not run on the same profile.
