# Enhancement Forge: remaining real gameplay checks

The current workflow selects only the clean rendered follow-up described in the
[station UI audit](ui-audit.md). Its previous compact native-input result and the
ranged, Apotheosis and cold-restart results below remain attached to their
original successful runs and are not repeated by that visual-only mode.

This is a non-shipping disposable verification fixture. The production mod stays
in `weapon-enhancement`. No production source, enhancement cost, or cosmetic
behavior is changed by this project. Its independent workflow path deliberately
does not retrigger the previously passing full suite.

## Exact reused candidate

- File: `Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`
- Bytes: `80655`
- SHA-256: `819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed`
- Production commit: `61bc53697fb25a9907040115037981438b69522f`
- Successful prior run: https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46534826416

The workflow downloads that existing artifact, verifies the exact JAR, and
compiles only this harness against it. Each real game process verifies its
physical owning JAR/hash/resources and exact Minecraft 1.21.1, NeoForge 21.1.249,
Java 21.0.13.1+2-LTS, and Apotheosis 8.9.0 runtime. The hosted Java vendor is
observed; parity with the unspecified live vendor is not asserted.

`dependency-lock.json` copies the already verified author-published dependency
URLs, versions and SHA-256 values from the prior green artifact. Required files
are downloaded to the ephemeral runner only. Unavailable or different bytes
fail the fixture rather than substituting another dependency. There are no real
player saves, private pack assets, recordings, credentials or unauthorized media
inputs. The server binds only to loopback with no operators or remote console.

## New checks only

An actual rendered Minecraft client connects over the normal multiplayer
connection to an actual dedicated server as a non-OP Survival player. Normal
client use-key processing fires bows, crossbows and tridents. The harness never
constructs a projectile or calls a target's damage method. Targets are stationary
vanilla cows in an isolated arena; tiered and affixed weapons are explicit
fixtures, not claims of earned random upgrades.

Initial scenarios cover bow/crossbow +0/+12/+13, trident +0/+13, and real Apotheosis
Elven bows at +0/+13. Projectile creation, flight distance, collision, captured
weapon tier, the observed incoming-damage addition and actual lost health are
recorded. The client switches its held item while the projectile travels, so the
test also checks launch-weapon attribution. The Elven affix is created with
Apotheosis's real commands as fixture setup; the player's permissions remain zero.

The client then opens the registered forge with its use key, transfers the actual
affixed bow and materials using ordinary slot packets, and hits the production
Reroll style button through the screen's mouse-event hitbox. The server checks
one prism consumed and all non-cosmetic components, affixes, XP and enhancement
materials unchanged. The Effects button selects Reduced for the restart check.

The real player inventory, XP, weapon components, permanent unlock, cosmetic
style/seed, enchantments, name, durability and affixes are saved normally. Both
client and dedicated-server processes exit. A second process pair opens the same
world and client config; the restored data is compared before any fixture weapon
is changed or reconstructed. The persisted affixed +13 bow is fired again, and
the client must retain its Reduced preference.

## Evidence and limits

One successful artifact is named `Enhancement-Forge-249-gameplay-evidence`.
`gameplay-evidence.json` identifies the unchanged candidate source commit/run,
the new harness commit/run/attempt, and each original native 1280x800 screenshot's
scenario, size and SHA-256. The dedicated server is headless and has no screenshot;
images belong to its actual connected client. No composites or generated images
are used. The prior full-suite evidence retains its original run and is not
relabeled as new testing.

Programmatic aiming, fixture item/arena preparation and test coordination are
explicitly controlled. This does not establish human aiming, multiplayer latency,
the entire Unyielding modpack, all custom projectile systems or renderer/shader
compatibility. Trident pickup and Loyalty return are outside these checks.
Only standard free GitHub-hosted Actions may execute this fixture. No local,
live or Windows TEST launch, staging, installation, merge, release, visibility
change or additional publication destination is involved.
