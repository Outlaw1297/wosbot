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

The expert discount banner moves the grid down by 121 px.
`AllianceShopCardLocator` owns the grid geometry.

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

When no enabled priority is identified on any card, the routine logs one
warning with an `allianceshop/no-item-identified` snapshot. A broken template
would otherwise go unnoticed.

Known gaps:

- The Today tab can show twelve cards. Only the nine visible without scrolling
  are searched, so March Recall and the 10 VIP pack, when they sit on the
  fourth row, are never reached.
- Advanced Teleport and Territory Teleport still use wiki icons. They had no
  live frame yet, so they will not match.
- The Mythic Hero Shards base price in `AllianceShopItemEnum` (500,000) does not
  match the live card. 91,660 at -45% implies about 166,650. That overstates
  the discount the discount check sees.
