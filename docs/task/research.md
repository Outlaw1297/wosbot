# Research Constraints

The Tech Research row of the City sidebar is located by its icon, because a
scrolled sidebar moves it away from its usual y=821. Idle is white text,
Upgrading is orange, and a running research shows a white countdown over a
green and black bar. Only a complete `HH:MM:SS` countdown, optionally with a
day prefix, is accepted.

While the Research Center is upgrading, research waits on that building's
countdown in the Building Queue. Without a readable countdown it checks again
after a 30-minute fallback.
