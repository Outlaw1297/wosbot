# War Academy research

War Academy has two research trees behind the selected building: **Fire Crystal
Tech** and **Flame Tech**. They share one City sidebar queue named
`War Academy Research`. The existing War Academy Shards task only redeems
shards.

## Navigation

Both trees use the Research Center sidebar icon. After regular research is
finished, that icon is the only Tech Research row and Go opens War Academy.
A single remaining row is therefore not proof that War Academy is locked.
Centering reads the selected title. One row that opens Research Center means
War Academy is still locked.

The selected War Academy radial has two layouts. Without Upgrade the buttons
are Details, Fire Crystal Tech, and Flame Tech. Upgrade inserts a fourth
button and shifts both trees to the right. A locked Flame Tech button is grey.
Frostguard finds Details and taps the measured tree slot for that layout. On
2027-01-01 the three-button Fire Crystal Tech hex was `(359, 882)` and Flame
Tech was `(483, 853)`. With Upgrade present those hexes moved to `(417, 879)`
and `(524, 811)`. A fixed tap above those buttons missed both layouts.

Redeem is inside the research trees, not on the city radial. The shard task
opens Fire Crystal Tech, then taps Redeem.

## Fire Crystal Tech

The tree is a pannable Helios map with Marksman, Infantry, and Lancer
branches. Finished nodes show `MAX`. Incomplete nodes show `n/m`. Badge text
is small and sits on node art, so Frostguard clusters the near-white badge
glyphs and OCRs those boxes instead of tiling the whole map. A startable
dialog has a blue Research button and spends Fire Crystal Shards. Missing
shards opens Obtain more with pack, lore, weekly-card, exchange, and Labyrinth
Shop routes. Frostguard closes that screen and does not buy.

On 2027-01-01, Helios Marksman, Infantry, and Lancer Training were
`7/10` and cost `836` shards.

## Flame Tech

Flame Tech uses Exalted Infantry, Lancer, and Marksman tabs. Opening the
tree lands on the lower rows. The root node, the first four-node row, and
the named mid-tree node sit above that default view, so Frostguard scrolls
to the top with slow upward swipes before scanning. A 2500 ms swipe is
required; the first swipe after a view change can leave the tree unmoved.
Each tab is the same shape: root, four Molten I nodes, one troop skill,
two nodes, one node, four Molten II nodes, Solar Supremacy, then four
Molten III nodes. Molten I caps at 20. Indomitable Wall, Meridian Phalanx,
and Starfire have 3 levels; level 1/2/3 need all four Molten I nodes at
5/10/15. Solar Supremacy is separate and has 15 levels. Molten II and III
cap at 50. Named nodes use dedicated templates because a finished skill
shows `MAX` and an unread `n/3` badge would otherwise be skipped. A named
node whose nearest badge already reads `MAX` is not surveyed.

Research options can focus one Fire Crystal branch (Infantry right,
Marksman up, Lancer down) or work every branch. Flame Tech can focus one
troop tab and ranks Attack, Defense, Lethality, and Health. Special skills
cover healing resource cost, healing time, training cost, and the named
Flame Tech skills. On 2027-01-01 the visible incomplete nodes were
`2/10` and `4/10` on every tab, plus Infantry `7/50` and `30/50`. Molten I
and the troop skills were already `MAX`. Nodes can be startable at `0/x`
when prerequisites are met. Solar Supremacy showed `0/15` and, with the
later Molten III rows, Go requirements instead of Research. Costs include Fire Crystal
Shards and Refined Fire Crystals. Missing Refined Fire Crystals opens
Obtain more with pack and Crystal Laboratory routes; Frostguard does not
buy. Commissions can cover the rightmost node of the first four-node row.

## Start confirmation

Gem Finish is never pressed. A start is accepted only when Help or Speedup
appears, or the sidebar queue reads a running countdown. Help and Speedup
templates are the regular Research Center buttons; that match is still
unverified on War Academy. An unconfirmed start does not record completion.

## Research Center hop

When Research Center Go opens War Academy, centering taps the Research Center
up and to the left at `(180, 280)` and requires the Research Center title.
The selected War Academy title sits higher than the Research Center title, so
centering reads a separate white-title crop at `(275, 388)`–`(520, 416)`.

Obtain more is closed from the measured title and X on the 2027-01-01 frames.
Frostguard does not buy packs, lore, weekly cards, exchange, Labyrinth Shop, or
Crystal Laboratory routes. A startable node is identified by the Research
action, not by the words Research Cost on a prerequisite dialog. The maxed
label is faint brown on cream, so that dialog is read from a dedicated crop
around `Tech level maxed!`.
