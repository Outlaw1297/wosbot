# Alliance Mobilization Constraints

Alliance Mobilization is a monthly Events-strip tab. When the strip walk reports
`TAB_ABSENT`, the routine skips immediately until the next `00:00` UTC day rather
than burning navigation retries or a five-minute soft retry. That skip is an
inactive event, so it is logged without pausing the queue. That keeps the task
from holding the global emulator slot and blocking the rest of a multi-emulator
fleet while the event is simply not present.

The bot knows a task type only when one of the `AM_*` icon templates matches
near the slot's bonus badge. An unrecognized task is refreshed, never
accepted, and the routine saves an `unrecognized-task-type` frame so the
missing icon can be added. The 120% slots are still evaluated after the 200%
slot unless the 200% task was just accepted. A 120% match on the 200% slot is
ignored, because that badge scores about 0.84 against the 120% template.
