# Character Switch Constraints

Chief Profile OCR runs only after the Settings control is visible. On the
measured 720x1280 name plate the name glyphs sit around y=849-868 and x=301-533,
and the ID row sits around y=901-927 out to x=488. The name box covers that
glyph band instead of ending early and cutting the letters off. The ID box
reaches the last digits instead of stopping at x=430. A higher fallback name
box is tried when the primary strip still OCR's `ID …`. Alliance tags in
brackets are left in the OCR alphabet and ignored when comparing names. A roster
read that glues the tag to the name and drops one letter still matches, as in
`jiREXILi Mike` and `iREXIL Mike` for Lil Mike. Roster OCR that truncates a long
name or changes one letter still matches after a short glued tag is stripped:
`[REX]Poopybuttt` for Poopybutthole, `[REX]Rick Sanch` for Rick Sanchez,
`[REX]Outlaw_12` for Outlaw_1297, and `_[NFG]CheryI` for Cheryl. Unrelated
sibling rows such as Woodhouse or Archer must not match. When the profile has
a configured server and/or alliance code, a readable `Server #NNNN` header
above the card or a bracket tag in the name OCR hard-rejects mismatches
(`[AV7]Outlaw…` on another state must not win over `[REX]Outlaw_1297`).
Unreadable server/alliance OCR does not reject. Same-state same-alliance
siblings such as Lil Mike and Earl Grey on Server #1160 / `[REX]` still rely
on the name. The roster name box stays on the name line: on the 30 Nov 2026
emulator 18 list, furnace anchor y=682, the clean read was
`(212,629)-(398,665)`. A box out to x=500 and down onto the furnace label
pulled the checkmark into the name. Digit
runs shorter than six characters are rejected as furnace or power bleed rather
than a character ID. A configured ID also matches when the OCR text is that
ID plus one trailing digit, which is the copy icon beside the ID row. That
ID match verifies the account when the name line is misread.

The home/World avatar tap uses the measured top-left control
`(0,1)-(92,78)` on 720x1280, above the stamina HUD band. Startup overlays left
on home can still swallow that tap. Verification retries opening Chief Profile
with Back recovery, and Initialize dismisses known startup dialogs before each
attempt. Unreadable OCR or a profile that never becomes ready is not a character
mismatch and must not continue into the rest of the task list: Initialize yields
the emulator slot on a short profile cooldown.
When the roster already shows the target active with a matching name OCR,
unreadable Chief Profile confirmation accepts that roster evidence instead of
failing the switch.
