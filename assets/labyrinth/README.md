# Labyrinth Building Recognition Assets

This directory holds reference images, metadata, and externalized thresholds for
the `dev.frostguard.vision.labyrinth` recognition module.

## Directory Layout

```
assets/labyrinth/
  thresholds.properties
  land_of_the_brave/
    originals/     # Full uncropped in-game screenshots
    crops/         # Building crops (ingame_*.png preferred over guide_*.png)
    examples/      # Extra fog/lighting/resolution test examples
    metadata.json
  cave_of_monsters/
  earthlab/
  glowstone_mine/
  dark_forge/
  gaia_heart/
```

## Adding New Reference Images

1. Capture genuine in-game Labyrinth screenshots (avoid relying on generated artwork).
2. Crop the building and its immediate island/terrain silhouette — exclude the text nameplate below the building.
3. Save the crop under `assets/labyrinth/<building_id>/crops/` with an `ingame_` prefix (e.g. `ingame_clear_01.png`, `ingame_fog_02.png`).
4. Optionally store the uncropped source screenshot under `originals/` and additional validation frames under `examples/`.
5. `LabyrinthBuildingRecognizer` loads every `.png`/`.jpg` in `crops/` automatically, weighting `ingame_*` references above `guide_*` references.

## Tuning Confidence Thresholds

Edit `assets/labyrinth/thresholds.properties` (no recompilation required):

- `visual.min_confidence`: Minimum blended visual score for a building-only match.
- `visual.partial_quadrant_min_confidence`: Minimum best-quadrant score when fog obscures part of a building.
- `visual.min_margin_over_second`: Required gap over the runner-up class to avoid confusing similar buildings.
- `ocr.min_similarity`: Minimum normalized Levenshtein similarity for label matching.
- `combined.min_confidence`: Minimum final confidence before returning `unknown`.

## Adding Additional Event Buildings

Register a new `LabyrinthBuildingClass` (or custom `BuildingTarget` descriptor) with its `building_id`, display name, aliases, and asset directory — no changes to the visual or OCR matching engine are required.
