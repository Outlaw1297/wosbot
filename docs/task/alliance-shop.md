# Alliance Shop

Item identity uses template matching on each card's area. The templates under
`templates/alliance/shop/` are crops of live shop tiles. Each crop is the inside
of the icon tile, without the corner count or the top label. Wiki icon crops
on transparent backgrounds scored at most 66 on real cards, so they never
matched. From 2026-12-03 to 2026-12-16 no account bought anything.

Measured on live frames (`AllianceShopCardFrameTest`):

- an item's own available card scores 99-100;
- the same card greyed out as sold out scores 79-81;
- any other item's card scores at most 51.

The threshold is 70. At 70, sold-out cards are still identified, so the
sold-out check reports them as sold out rather than absent.

The shop is opened through the shared Alliance navigation. A plain wait after
tapping Alliance let the Alliance Help injection tap through to Alliance Tech.
A missed Shop button is retried once from the home screen, and an unreadable
coin balance reopens the coin details once.

Finding the Shop button is not enough. On 31 December 2026 the tap left the
Alliance hub on screen, and the coin-details tap at (580, 30)–(670, 50) opened
Alliance info. The visit treats the hub Shop tile as proof that the shop is
still closed, taps that tile once more, and stops with an
`allianceshop/shop-unconfirmed` snapshot if the tile remains. Fixture:
`modules/tasks/src/test/resources/alliance/hub-shop-unopened-20261231.png`.

The expert discount banner moves the grid down by 121 px.
`AllianceShopCardLocator` owns the grid geometry. A tab without a fourth row
also sits about 13 px lower, so each tab visit measures the grid offset from
the pale price strip and shifts every card region by it.

On two accounts' Week tabs, the weekly cards are Scene Fragments at 1, Mythic
Hero Shards at 2, Pet Food at 3, Pet Chest at 4, and Transfer Pass at 5. These hints only set which
card is searched first; a hint never authorizes a purchase. The older fixed
slots were one card off, so purchases logged under one item name bought the
neighbouring card.

VIP 10 and VIP 100 packs share one icon (`ALLIANCE_SHOP_VIP_XP`). After a VIP
match, the pack size comes from matching the "100" and "10" label crops in the
upper icon band, not OCR: Linux Tesseract read the "100" label as "00". The
"10" label also matches inside "100", so the "100" label is checked first. The
size must equal the requested pack.

Card price and available quantity must read the same twice in a row, up to
ten reads half a second apart. Right after a purchase on the same tab, a live
card read once as price 900 and quantity 1 while it showed 20,000 and 9. A
price that implies more than a 90% discount is also rejected; the deepest
badge seen is -85%. A price read too low would size the purchase past the coin
reserve before the coin-balance check catches it.

`AllianceShopPriceReader` finds the price strip and the digit span on each
frame, because the coin icon moves right as the price gets shorter. It reads
slate digits and the red digits of unaffordable prices with separate colour
settings, and rejects a reading whose digit count does not fit the span. On
145 saved shop frames it read all 1,149 visible prices.

If no stable, plausible price or quantity is read, only that card is skipped,
with an `allianceshop/price-unread` or `allianceshop/quantity-ocr` snapshot.
An unverified purchase still stops the cycle.

Base prices reproduce the live badge discounts on two characters
(`AllianceShopPurchaseQuantityTest`).

When no enabled priority is identified on any card, the routine logs one
warning with an `allianceshop/no-item-identified` snapshot. A broken template
would otherwise go unnoticed.

Known gaps:

- The Today tab can show twelve cards. Only the nine visible without scrolling
  are searched, so March Recall and the 10 VIP pack, when they sit on the
  fourth row, are never reached.
- An item that meets the discount but cannot be afforded ends the cycle, so a
  cheaper later priority is not checked.
- A sold-out VIP card is fully grey, so its icon no longer matches and it is
  reported as not on the tab instead of sold out. Nothing is bought either way.
