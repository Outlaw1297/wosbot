# Beast Hunting

The world search strip remembers its last position and ignores instant swipes.
Beast Hunting, Polar Terror, and Gather share the timed pulls in
`WorldSearchStrip.SEEK`.

A tap on the Beasts tab is sometimes ignored and leaves Polar Terror selected.
Frostguard checks that the white selection brackets surround the Beasts tab,
taps once more if they do not, and otherwise skips the attack.

The beast popup can open above or below its target. Frostguard taps the
recognized Attack button, falls back to the upper popup position when it is
not recognized, and taps once more if Attack is still visible.

If Deploy is still absent after that, the visit warns once and retries in five
minutes without reading the deployment values.
