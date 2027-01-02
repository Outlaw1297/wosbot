# Expert Skill Training

When the Expert building has no selected expert, the Skills controls are not
usable until a portrait is chosen from the Expert List overlay.

List identity uses screenshot portrait templates under
`templates/experts/list/`. Accounts acquire experts in different orders, so
the grid is not a fixed Cyrille→Agnes→… layout. Each visit matches portraits
by template, then orders carousel taps from the on-screen positions found on
that account. Slot hints from the 2026-12-03 example frame
(row 1 y≈774 / row 2 y≈921) are log-only and must not drive selection.

A portrait template match still authorizes the tap. After the first
selection, the routine opens the Skills tab and keeps using skill-page badge
templates for verification and carousel moves.

Priority tags accept both `cyrille_skill_1` config keys and `CYRILLE_SLOT_1`
enum names. After a portrait tap or carousel move, the skill-page badge must
confirm the expert. A missed badge reopens Expert List and taps that portrait
once more. On 2026-12-31 a Baldur tap left Agnes on screen. The first remaining
badge miss in a visit saves `badge-missing` and skips the rest of that expert's
priorities so the carousel is not retried for every skill row. An empty Expert List parks for six hours with `list-empty`. A
visit that trains nothing parks for one hour instead of leaving the schedule
unchanged. Live confirmation is still required for selection → Skills tab
transition and for training-start outcomes before merge readiness.
