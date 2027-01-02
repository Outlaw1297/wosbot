# Gather

While a City Shield Event / SvS window is active, gather marches can be
attacked. Gather recalls every gather march, skips deployment until the
window ends, and is queued as soon as the window opens. A failed recall
retries in 10 minutes and does not resume gathering.

After a node is found, Gather taps the node Gather button and waits for
`GATHER_DEPLOY_BUTTON`. An expanded Marching panel is collapsed before that
button is located, because a locate-then-collapse order can leave the tap on
stale coordinates.

A returning-march toast can sit on the node popup. On 31 December 2026 the
Gather popup stayed open after the tap, including one frame with
`Your Troops reached the Rally Point`. If the formation does not open, Gather
waits, relocates the still-visible Gather button, and taps once more. A second
miss cancels that deployment.
