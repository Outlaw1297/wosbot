# Journey of Light

Reaches the event through the Deals carousel. Absent tab waits until daily
reset. Active status requires SPARSE OCR of the title plus Employ / Dispatch /
Complete / Claim queue controls; SINGLE_LINE button OCR on those bands returns
garbage.

Optional spends (off by default):

- Unlock 2nd queue: tap the second Employ tile, confirm only when dialog OCR
  shows 2000 gems.
- Unlock 3rd queue: same for the third tile at 10000 gems.
- Assemble chests: open My Treasures, tap blue Assemble fills, Max, confirm.
  Does not Enable/open chests.

Left primary action reuses one ROI: green Claim All first when chests are ready,
then blue Dispatch All to send expeditions, grey while waiting. Queue reschedule
reads white `HH:MM:SS` above Finish. The band is y=1034-1064 because the
digits moved between frames: y=1044-1058 on 13 Dec 2026, y=1040-1054 on 17 Dec.
The old band from y=1042 clipped them on 17 Dec, so every scan was incomplete
and retried in five minutes. Only a full `HH:MM:SS` read counts as a timer:
idle tiles leave stray digits such as `1` or `11` that the general duration
parser accepts as seconds. Idle Employ / Claim tiles without a timer are not
treated as OCR failures.
