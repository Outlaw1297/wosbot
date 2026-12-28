# Hero Recruitment

A free recruit plays a chest animation, may reveal a hero, and ends on a
rewards overlay. The overlay's Recruit once button spends a key, so these
screens are closed with Back until the recruitment screen is visible again.

The recruitment screen is identified by its panel layout, with the Advanced and
Epic titles as an OCR fallback. The Epic panel is orange, like the overlay's
Recruit once button, so that color cannot identify the overlay.

Only a complete `[Nd]HH:MM:SS` Next free countdown is accepted. A missing
countdown on either panel retries within five minutes.
