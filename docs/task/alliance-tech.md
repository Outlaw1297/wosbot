# Alliance Tech

R4 accounts can open Alliance Tech on a researchable node instead of the
alliance-recommended node. The green research arrows do not identify the
recommended target; only the green thumbs-up template does.

The Tech title must be visible before scanning. A tap on the hub's Tech button
is sometimes ignored, so it is repeated once; otherwise navigation retries in
ten minutes with a `nav-failed` snapshot.

The routine visits each category once and checks its remembered position first.
`AllianceTechTreeScan` then drags the tree to its top and down to its bottom
with 700 ms drags between the node columns. Instant swipes left the tree at its
top in December 2026, so the scan never saw the lower nodes. An end is accepted
after a drag in each of the two columns leaves the tree unchanged. Category
tabs use fixed named regions because the tab artwork changes between selected
and unselected states and no stable category templates exist.

When every tree was fully scanned without a thumbs-up, the routine waits six
hours without a warning. A scan that could not reach both ends retries in an
hour with a `scan-incomplete` snapshot.

Saved frames from 2026-08-10 cover both observed states: the Growth frame with
researchable arrows must not match the thumbs-up template, while the Battle
frame with the recommended Lancer Lethality node must match at the runtime
threshold.
