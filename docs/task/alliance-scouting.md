# Alliance Scouting Constraints

"Alliance Scouting" scouts a list of cities once and saves the troop counts,
levels and stat bonuses from the reports. It runs only on an order from its
panel. The order lives in memory, so a restart never sends scouts by itself.
Evidence comes from about 90 cities scouted by hand-run script on 2026-12-29.
The task itself has not run live yet.

- The game offers no Scout on members of the character's own alliance. Leaving,
  rejoining and warning the other side stay with the operator.
- Scouts are refused for cities more than 10 furnace levels above the
  character's own.
- The price is 1,000 meat per furnace level, and FC1 counts as level 31. The
  minimum furnace level is checked with this price before anything is sent.
- A card without Visit Island (seen at level 27) has Attack where Scout
  normally is, so the button label is read before every tap. Such low cities
  are reported as "Scouting not possible".
- A Domain Bonuses row moves the buttons one row down. No complete frame of
  that card was kept, so its test uses a shifted copy of a normal card.
- Both screen edges glow red while a hostile march approaches. The run stops.
- A shield raised while the scout is under way produces a mail that names no
  city.

## Reports

Counts above a million and the percentages are cut off, not rounded. A report
is accepted only when all counts, the total and the percentages can be true
together, which catches misread and most missing lines. A missing group far
below 0.01% of the total stays unnoticed. For reinforced cities the percentages
include the guests, so they are not used and only the owner's row is checked.
Stat bonuses have no such cross-check; one of about 400 was off by 0.6.

It is unknown whether troops that are away from the city are counted.

Results contain other players' names and troops. They stay in the workspace
under `alliance-scouting/` and are never uploaded.
