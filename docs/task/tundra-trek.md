# Tundra Trek Automation

The Daily row opens from its blue arrow. The left row icon does not enter the trek.

On the trek screen, Idle is above Auto. Idle is used when its label reads
`Idle`. The Idle dialog has no checkbox: press its blue count button. The
backpack icon beside that count can read as letters, so the digits are read
from (364, 858)-(412, 894), and the red `Idle Trek` banner means the dialog is
open even when the wide box does not contain a number. Idle then
leaves the trek screen and keeps running, one event about every 5 seconds, with
the remaining count on the city. The next check waits for that many events plus
one minute.

Auto is used only when Idle is absent or its dialog does not open. Check
`Auto-manage options and mini-games`, then press the blue count button. Auto
stays on the trek screen, and the top `remaining/100` counter is what marks
completion. A missing label or a confirm button that does not show a count is
an unknown retry, not a completed trek.
