# Sidebar Navigation

Whiteout Survival's August 2026 sidebar separates status and destination rows into
`City`, `Wilderness`, and `Daily`. Frostguard treats the selected section as screen-state
evidence rather than assuming that an open or tab tap succeeded.

The selected tab is classified from the fill brightness of fixed interior samples. In the
five supplied 720 x 1280 frames, the selected sample averages 165-172 while unselected
samples average 84-97. The classifier requires both a minimum brightness and a wide lead
over the next tab. It also requires the stable near-white close-handle anchor so changing
map scenery cannot masquerade as a selected tab. A missing classification is an
unknown/closed state, not permission to continue tapping.

Opening the collapsed panel retains one fixed handle area because no stable visible target
exists in the supplied open-panel frames. The tap region is restricted to the interior of the
thin arrow at `x=6..16, y=546..554`. This stays clear of the absolute display edge, where
MuMu can discard a tap. An expanded World Marching panel can still cover Quick Access and
that handle, so every left-side button checks the Marching header caret first.
Search, missions, and the sidebar handle all fail while that list is expanded.
The city Overview panel (Schedule / Resource Production) leaves the top bar
visible, so the Home anchor still matches while it covers the city. It has been
seen opening while Frostguard sent no input. Home and World checks, and a
sidebar open that finds no root anchor, close it through its X button. The
title template matches the 2026-12-31 Schedule frame; the word Overview is also
read from `(10, 340)`–`(180, 375)` in case the template misses. The Task List
covers Pets and other city buttons the same way; its title is read at
`(20, 340)`–`(180, 375)` and the close X sits at about `(683, 356)`. Leftover
lists are closed so those city controls can be used. The list itself can jump
to Bear Hunt and other events; that route is unused for now. The sidebar
trigger also closes Overview before and after each tap, and one covered tap is
not counted against the trigger limit. Alliance hub navigation closes Overview
and Task List first.
An expanded list can sit above the original header box. The older caret
template misses that bar, so the left strip is also searched for the current caret and
only a detected caret is tapped. A side button is not used while that caret is still visible. A trigger tap is allowed only while a Home or World anchor is present.
After the initial 400 ms settle, the navigator polls fresh frames for up to
roughly two seconds because live logs show that a successful tap can temporarily classify as
closed or unknown. If no section appears and a fresh Home or World anchor still proves the root
screen, the trigger is retried once; the second attempt is terminal. Section changes use the
same bounded polling but never repeat the tab tap from an unknown state. When a
section change leaves a verified root screen with the sidebar closed, the
sidebar is reopened once. Scrolls and close taps
likewise require the expected panel state. The retry decision uses one captured frame for both
the selected-section check and the Home or World anchor check. If that frame already shows the
panel, no second trigger is sent.

Queue inspection opens or reuses its verified City or Wilderness section without changing the
scroll position. This avoids unconditional reset gestures and allows one logical operation to
inspect and act on the same frame.

The left City and Daily icons provide row identity. Row order, text, height, and right-side
controls do not: completed rows may disappear when `Hide after mission completion` is enabled,
and a row can expose either Go or Claim. The navigator first matches the destination icon, derives
that row's action area, and only then accepts an allowed Go or Claim pattern inside the same row.
Go has saved variants with and without the notification badge. The first scan frame must still
show the requested section before any row match or swipe. A scan that loses the selected section
or is interrupted is reported as an unavailable sidebar, never as a missing destination.

Opening the collapsed sidebar or changing its section resets the game's list to the top. A
reused section keeps its current position. A destination scan checks that viewport and then
moves toward the bottom in short overlapping 120-pixel gestures. It waits two seconds for the
list to settle and scans the icon column after every gesture. An unchanged settled icon column
establishes that boundary. If the destination is still absent, the scan walks back toward the
top. `Hide after mission completion` can move a remaining row above the starting viewport.
Life Essence is one of those rows: its skull icon still identifies Tree of Life when the footer
checkbox is on. If that icon is still absent and the checkbox is checked, the scan clears it,
looks through the list, and checks it again before a row is used. The box is left on. A row
that is visible only while the box is clear stays absent. The checkbox is recognized only after
the list has stopped at the bottom, where that footer rests.
The scan is bounded, and a destination action must close the sidebar to confirm the transition.
When the same section is still open and a fresh frame shows the same row with a Go
action, that Go action is tapped once more; live logs showed occasional dropped taps.
Lighthouse Intel is the exception: after its Daily row is validated, navigation closes the sidebar
and uses the shared Wilderness Intel shortcut opener, which confirms the Intel screen rather than
treating a closed sidebar as transition evidence. Other destinations retain their direct row-action
behavior.
Code that deliberately reuses an already-open section preserves its current position; March Queue
recovery closes and reopens Wilderness once when no visible row contains reliable queue evidence.

City destination icons use the same row-relative Go association. Research Center is migrated
through its detected Center Research icon. War Academy reuses that icon on the
lower row, so Research Center keeps the uppermost match. After the Go transition, the building's detected
Research button is preferred; the detected tutorial hand supplies a relative target only while
the onboarding overlay occludes that button.

Expert Training is the Learn Skills row under the Expert header. Its book icon
starts below the first City viewport and only identifies the row. The arrow on
that row opens the building. A missed arrow template still taps that action slot.
The book icon itself does not. A 77-pixel flick does not move that list.

Infantry Camp, Lancer Camp, and Marksman Camp are City rows identified by their existing
left icons. On the live City frame those rows show a green check in the action slot rather
than the blue Go arrow. The left icon does not move the camera, and Back leaves the menu.
When Go and Claim are both absent, navigation taps that derived action slot and still
requires the sidebar to close before treating the barracks as open. Romulus troops then
searches for the claim bubble on the barracks and does not press Back. A row that stays
open is an unknown navigation retry, not a completed claim.
Training queue inspection uses the same camp icons. See `docs/task/training.md`.
The icon-lookup change came from Miker2k's `fix/training-sidebar-row-lookup`
and was merged into `nightly-dev` on 16 December 2026.

Trek Supplies is a conditional Daily destination: it is absent after the timed reward has
already been claimed and on accounts without Dawn Academy. The claim routine waits for the next
supply refresh when it is absent rather than scanning the unrelated City queues. When present, the
existing supply icon identifies its row; the routine then accepts either direct claim-panel entry
or Dawn Academy entry followed by the supply counter. Its green check opens the trek screen, so an
unchanged check is tapped once more like a Go action.

Saved evidence lives under
`modules/automation/src/test/resources/navigation/sidebar-update-20260817` and
`modules/automation/src/test/resources/navigation/sidebar-dynamic-20260821`. A sanitized current
Crystal Laboratory frame lives under `sidebar-update-20260912`. It proves that Crystal Laboratory
is a Daily destination with its own stable cube icon and a row-relative Go action, replacing the
old Lancer-icon/fixed-coordinate route. The evidence covers City,
Wilderness, multiple Daily positions, notification and non-notification Go actions, Claim,
the active-tab classifier, Research Center, Arena, Pet Adventure, Land of Heroes, Life Essence,
and the dynamic shift caused by hiding completed rows. Other destinations must not be migrated
to a guessed section or reused icon without a real post-update frame.
