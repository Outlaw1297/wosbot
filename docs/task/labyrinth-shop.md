# Labyrinth Shop

Once a week the task spends Glowstones on a fixed list, in this order:

| Item | Weekly limit | Price each |
|---|---|---|
| Mithril | 1 | 2,500 |
| Refined Fire Crystal | 3 | 1,500 |
| Mythic General Hero Shard | 5 | 500 |

`LabyrinthShopItem` owns the list. The switch is per profile and off by default.

## Finding the shop and the cards

The Labyrinth tab does not settle on the footer's 198 px grid: after the same
swipes it was at x=217 once and x=444 another time. `ShopNavigator` therefore
taps the tab where its label template is seen. The selected tab has a different
label template, which must be visible before anything is read or tapped. A Buy
dialog darkens the footer, so an open dialog never passes as the shop page.

Measured on the 2026-12-25 frames, without color:

- an item's own card scores 98-100, also when it is greyed out as sold out;
- any other card scores at most 61, including the house-shaped puzzle piece
  next to the hero shard.

The threshold is 90. "Sold out" uses the Mystery Shop template on the card's
price position.

## Payment rules

A payment needs the expected item name and a total that is a whole multiple of
the known price, no higher than the weekly limit and the balance allow. A
changed price is refused. The maximum button is used only when the full weekly
limit is affordable; otherwise the plus button raises the quantity. The balance
must then drop by exactly the total before anything else is bought.

If Glowstones run short, the affordable part is bought from the top of the list.
A lower item is never bought while a higher one is unaffordable.

## Next visit

- Every item sold out: one minute after the weekly reset (Monday 00:00 UTC).
- Glowstones short, or an item not on the shelf: one minute after the daily reset.
- Shop, name, total or balance not verified: a 30-minute fallback retry, then
  the daily reset if the next visit also fails. A
  `labyrinthshop/unverified` frame is kept and the week is not complete.

## Evidence

Saved frames cover the balance, all three cards, their sold-out state, both tab
labels and the Buy dialogs. The frames come from purchases made by hand. A live
visit on 2026-12-25 reached the shop and read all three items as sold out. No
live purchase by the task has been confirmed, and neither has the plus button
path or the shelf swipe.
