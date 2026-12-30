# Bear Trap Squads

Saves formations 1 to 7 for the Bear Trap (Chief Profile, Troops, Squads). It overwrites what is stored in them,
runs when enabled and then every configured number of days, and does not start within 30 minutes of the trap.

## Heroes

- Formation 1 calls the rally: Hector or Jeronimo, Mia, and Rufus or Blanchette. More stars win. With equal stars
  Hector and Rufus call, so the other two stay free to lead a joining squad.
- Formations 2 to 7 join. Only their first hero helps the rally, so the owned heroes out of Jessie, Jasser, Seo-yoon,
  Magnus, Jeronimo, Reina, Bradley, Blanchette and Sonya lead them, the ones with the most stars first.
- The strongest heroes without a place fill the remaining classes. Every hero is used once.
- Locked formations and formations without a lead or without troops stay as they are.

## Troops

Infantry and lancers per squad are settings, marksmen fill the rest. If marksmen run short, more lancers and then more
infantry complete the march. Formation 1 is filled first. The others get equal shares of what is left, so all squads
can march at once. The page counts troops that are out marching as well.

## Checks

- Every step waits for the screen it expects. A squad that fails starts over once; nothing wrong is saved.
- The typed troops must add up before saving. At the end each formation is loaded again and must show the same number
  of troops and the same heroes.
- An unfinished build keeps a snapshot under `bearsquads` and retries after 30 minutes, then every 6 hours.

## Evidence

Positions, hero portraits, stars, troop rows and the save window come from frames of four accounts (2026-12-29).

Not verified: a complete live run; Jeronimo's portrait, which was made from the locked hero picture because none of
these accounts owns the hero; a save window that has "Save by Troop Ratio" ticked.

The routine does not change the Join Flag setting of the Bear Trap task.
