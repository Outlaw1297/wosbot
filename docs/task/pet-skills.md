# Pet Skills

## Cooldown Reads

Evidence: `pets/pet-skill-day-cooldown-20260810.png` (Stamina single-line and
Gathering two-line icon clocks) and `pets/treasure-selected-cooldown-20261221.png`
(Treasure selected), plus raw OCR from live runs on 17-20 Dec 2026.

- The selected skill shows a centred red line, `On cooldown: 06:41:44`, at
  y=1082-1098. Red-text OCR keeps the label colon (`:22:59:55`) or reads it as
  `0:`; `PetSkillCooldownText` strips that residue.
- Treasure (Mystical Finding) has a `1d 07:00:00` cooldown. Its centred
  `1d` prefix widens the line on both sides; the box must reach past x=503.
  Red OCR drops or misreads the `d` (`106:59:53`, `1406:59:53`);
  `GameTimeUtils` recovers one day only.
- Icon clocks over a day wrap to `1d` above the time. Gathering and Treasure
  read single-line first, then two-line. Treasure tiles sit one row (146 px)
  below Stamina.
- Only a full clock is a timer. A fragment such as `5` or `30` is an unread
  timer: the routine retries in 5 minutes, names it a fallback, and saves
  `petskills/<skill>-cooldown-unread`.

Unverified: a day-long Treasure frame. The `1d` width and the two-line
Treasure icon box are derived from the measured single-line frames above.
