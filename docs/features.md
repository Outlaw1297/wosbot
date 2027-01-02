# Frostguard feature overview

Frostguard combines configurable game routines with multi-profile scheduling,
visual navigation, and runtime diagnostics. Availability and exact behavior can
change as Whiteout Survival evolves; use Stable for normal operation and check
the release notes for recent changes.

## Combat and events

- Arena battles, including configurable target and formation behavior
- Polar Terror hunts
- Bear Trap preparation, protection, participation, and rally behavior
- Bear Trap squads: builds and saves formations 1 to 7
- Bear Trap arrows: donates Explosive Arrowheads to the alliance's traps
- Alliance rally autojoin
- Beast Hunting with march, level, and stamina settings
- Tundra Truck processing
- Alliance Championship configuration
- Alliance Mobilization tasks
- Refreshing unwanted shared Alliance Mobilization tasks (R4 or R5)

## City progression

- Troop training and promotion
- Research automation
- Furnace and city upgrade priorities
- Intel missions and Expert management
- Resource gathering, recalled and paused for the SvS shield day
- Hero recruitment
- Crystal Lab and War Academy collection
- War Academy Fire Crystal Tech and Flame Tech research, including troop focus, Flame stat order, and special skills
- Daily missions, Mail, VIP, and recurring city rewards

## Pets and exploration

- Pet Adventure food, treasure, and stamina handling
- Tundra Trek
- Journey of Light
- Exploration battles and chest collection
- Wilderness exploration routines

## Alliance, shops, and rewards

- Alliance Tech contribution
- Scouting a list of cities and saving their troop counts and levels
- Alliance Gifts and help requests
- Alliance Shop purchasing priorities
- Weekly Labyrinth Shop purchases
- Nomadic Merchant processing
- Gift Code Hub
- Time-based and recurring reward collection

## Profiles and scheduling

- Multiple profiles with independent configuration and priorities
- Search, filtering, tags, saved views, import, export, and bulk updates
- Program templates: named fleet task programs (Load/Create/Remove) that apply the same task enables/settings and profile enabled flag to every account without changing Edit Profile identity fields
- Task templates: named task-config sets applied to one profile (including optionally when creating a profile)
- Bulk task edit: host the same setup panel used for one account and apply it across user-selected profiles
- Independent Stable, Nightly, and development workspaces
- Priority-aware scheduling for time-sensitive events
- Optional wait that lets tasks gather before the bot changes accounts
- Queue pausing, resuming, and controlled task injection
- Configurable idle, stop, reconnect, and autostart behavior

## Visibility and diagnostics

- Live runtime logs filterable by profile, task, and level
- Profile and queue state in the desktop interface
- ADB capture and image-recognition debugging tools
- Workspace-specific logs, caches, screenshots, and process locks
- Optional Telegram integration and watcher behavior

## How automation interacts with the game

Frostguard controls supported Android emulators through their command-line
interfaces and ADB. It observes the visible game UI using OCR and image
recognition and performs configured screen interactions through the emulator.
It does not modify the game client. Optional staggered startup keeps the next
emulator from launching until ADB reports the game package running on the
previous starter. Bear Trap accounts skip that wait while they are arriving
for the trap or playing it.

For required emulator and game settings, see the
[installation guide](installation.md). For implementation boundaries and
technical ownership, see [architecture.md](architecture.md).
