# Tundra Trek Automation

The Daily row opens from its blue arrow. The left row icon does not enter the trek.
A genuine missing Daily row parks for six hours with a `row-absent` snapshot; a
found row that still fails to open retries in ten minutes with `row-open-failed`.

Accounts that just unlocked Frontier Trek can land on the Frontier/Tundra hub
with a forced tutorial hand on Frontier. That is an operator first-time guide,
not an Idle/Auto miss; do not invent a hub tap until that tutorial is cleared.

On the trek screen, Idle is above Auto. Idle is used when its label reads
`Idle`. The Idle dialog has no checkbox: press its blue count button. The
backpack icon beside that count can read as letters, so the digits are read
from (364, 858)-(412, 894), and the red `Idle Trek` banner means the dialog is
open even when the wide box does not contain a number. Idle then
leaves the trek screen and keeps running, one event about every 5 seconds, with
the remaining count on the city. A successful Idle start next checks in four
hours.

Auto is used only when Idle is absent or its dialog does not open. Check
`Auto-manage options and mini-games`, then press the blue count button. Auto
stays on the trek screen, and the top `remaining/100` counter is what marks
completion. When Idle and Auto are both unavailable after the trek screen opens,
park for six hours with an `idle-auto-unavailable` snapshot instead of a
ten-minute hammer.
