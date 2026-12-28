# Tundra Truck

My Truck shows `Remaining Departures: N/N` in `(192,1137)-(552,1189)`. An open
Escort setup covers that line with the Escort button, so the visit closes Escort
with Android Back and re-selects My Truck before reading the count.

When departures are `0/N`, read `Reset in …` just above that line before treating
empty/garbage return-timer OCR as an unknown transit state. Idle trucks have no
return timers; prefer Reset-in, then a confirmed in-transit return schedule, then
the configured activation time or daily reset.

Saved-frame coverage uses
`exploration/tundra-truck-escort-open-20261207.png` for Escort-open detection.

When a complete Events strip seek misses the Tundra Truck tab, the event is not
available right now. The visit rests until activation/daily reset immediately —
no ERROR retry and no five-minute false navigation retry. Another visible body
such as King of Icefield (City Construction) is optional log evidence only.
An incomplete strip search gets one retry five minutes later; see
`docs/task/event-navigation.md`.
