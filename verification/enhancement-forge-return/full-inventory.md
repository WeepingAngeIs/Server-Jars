# Enhancement Forge: full-inventory returning trident

This adds one previously unfinished check to the existing disposable hosted
return fixture. The workflow selects `-PgameplayPhase=full-inventory`; the four
already passing normal return/pickup cases are not executed again. Their source
and scripts remain available under the original `recovery` phase.

## Unchanged candidate and approved inputs

- File: `Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`
- Size: `80655` bytes
- SHA-256: `819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed`
- Candidate source commit: `61bc53697fb25a9907040115037981438b69522f`
- Original green build: https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46534826416
- Retained ranged/Apotheosis/restart run: https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46833746711
- Retained normal Loyalty/pickup run: https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46848313466

Only this non-shipping test harness is compiled. The actual unchanged packaged
production JAR is downloaded from its original artifact. Both real game processes
verify its owning physical JAR, SHA-256 and loaded class/resource bytes, Minecraft
1.21.1, NeoForge 21.1.249 and Java 21.0.13.1+2-LTS. Apotheosis 8.9.0 and the same
six pinned author-published dependencies remain loaded; the lock is unchanged.
The hosted Java vendor is reported, without claiming parity with an unspecified
live vendor. No production code, balance cost or cosmetic setting changes.

## One actual player path

The dedicated server prepares a disposable arena and an ordinary non-OP Survival
client with a +13, ascension-unlocked, Aurora-style, Loyalty III trident. The item
also has a known cosmetic seed, name, damage value and foreign custom-data marker.
These are explicit fixture items, not claims of earned random upgrades.

All 36 regular inventory slots are occupied: the trident and 35 full cobblestone
stacks. The offhand contains another full stack. A normal item entity containing
64 dirt is placed nearby before throwing. The client charges/releases the actual
main-hand trident with the normal use key. Minecraft's own item pickup fills the
vacated throwing slot with dirt. No inventory writes, forced return, projectile
construction or direct damage calls are used after launch.

The real trident hits a vanilla target and returns to the stationary owner. With
all 36 regular slots at capacity and the offhand occupied, the server observes
the same recoverable returning projectile for at least 120 ticks. It must not
vanish, duplicate, become a dropped trident or lose its item components.

The client opens the native inventory screen. Actual mouse hit testing lifts the
64 cobblestone from regular slot 1, then clicks outside the inventory to drop that
carried stack through the normal screen/packet path. Vanilla pickup can now put
the original returning trident in the freed slot. The server verifies one trident
in inventory, no surviving projectile, no dropped trident, an empty cursor, and
the same complete item components as at launch. Only the normal one durability
point was consumed by throwing. All other slots, offhand and XP must be unchanged.

Filler counts are conserved: 2304 cobblestone units total (2240 in inventory and
offhand plus 64 normally dropped), and 64 dirt in inventory. Counts remain valid
for at least 80 ticks after recovery and after an actual inventory close/reopen.

## Original evidence and scope

The single named artifact is `Enhancement-Forge-249-full-inventory-evidence`.
`full-inventory-evidence.json` links the exact candidate and new harness commit,
run and attempt to all original native 1280x800 captures and their SHA-256 hashes.
Captures show the initial inventory, ordinary throw, actual return, full-inventory
wait, recovered item and reopened inventory. Component equality and exact counts
are established by the server reports. The dedicated server is headless and has
no screenshot; images are from its actual connected client in the same run.

Non-vanilla projectile parity is explicitly **BLOCKED** because no exact separately
approved projectile-weapon artifact is available for this project. No substitute
or additional dependency is introduced. The scenario does not establish death,
disconnected-owner, dimension-change, full-modpack or indefinite-wait behavior.
Programmatic aiming and prepared arena/items are disclosed fixture controls.

The workflow uses only the standard free GitHub-hosted Ubuntu runner in the same
authorized repository and branch. No local build/game, PC, TEST or live access,
staging, installation, merge, release or additional exposure is involved. Evidence
excludes player saves, worlds, secrets, private assets and dependency JARs.
