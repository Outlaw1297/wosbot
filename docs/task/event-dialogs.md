# Event Dialogs

## Operator choices

Story reply choices (such as Mr. Bear), voyage choice panels (such as Sails
Unfurled), and event gem shops (such as Grizzly Bazaar) are left to the
operator. Startup and screen navigation check for them before trusting the
Home anchor, which can still match behind a dimmed dialog. Frostguard sends no
input, saves a snapshot under `eventdialog`, and pauses the profile for 30
minutes with an action-required notice.

Detection relies on the fixed button layout and colors of each dialog. Story
dialogs without choices are not treated as blockers.

## Mia's Fortune Hut

When Deals opens onto the wish dialog, navigation selects the first reward and
confirms only while the cost line reads exactly `Free`. The enabled state of
the confirm button has not been observed; any non-grey fill counts as enabled.
A paid, unselectable, or still-open wish saves a snapshot and fails that Deals
navigation.
