# Research Constraints

The Tech Research row of the City sidebar is located by its icon, because a
scrolled sidebar moves it away from its usual y=821. War Academy uses the same
icon on the row below. Research Center navigation keeps the uppermost of those
matches. On 2026-12-31 the best-score hit at y=821 opened War Academy. After regular
research is finished, that War Academy row is the only Tech Research entry, so
centering taps the Research Center up and to the left and requires the
Research Center title. War Academy Fire Crystal Tech and Flame Tech are
separate tasks; see `war-academy-research.md`.

Idle is white text,
Upgrading is orange, and a running research shows a white countdown over a
green and black bar. Only a complete `HH:MM:SS` countdown, optionally with a
day prefix, is accepted.

While the Research Center is upgrading, research waits on that building's
countdown in the Building Queue. Without a readable countdown it checks again
after a 30-minute fallback.
