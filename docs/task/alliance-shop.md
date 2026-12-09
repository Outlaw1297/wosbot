# Alliance Shop

Item identity uses template matching against cropped wiki icons under
`templates/alliance/shop/`. Weekly slots for Mythic Hero Shards, Pet Food, Pet
Chest, and Transfer Pass keep preferred card hints only to search the likely
grid position first; a hint never authorizes a purchase by itself.

VIP 10 and VIP 100 packs share one wiki icon, so both resolve to
`ALLIANCE_SHOP_VIP_XP`. After a VIP template match, denomination OCR on the
upper icon band must read exactly `10` or `100` for the requested pack. A
shared-icon match without a matching denomination is treated as not present.

Shop item templates use multi-scale search at threshold 82 because the wiki
crops omit the live rarity frame. Price and available-quantity OCR still gate
discount and buy quantity after identity is verified. Sold-out detection stays
template-based on the card area.

Live confirmation is still required for template scale against framed shop art
and for VIP denomination OCR on real packs before merge readiness.
