# Activated Apotheosis affix: normal melee around one native safe upgrade

This one disposable hosted case closes the remaining normal melee gap. It reuses the exact production package `Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar` (80,655 bytes, SHA-256 `819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed`) from source commit `61bc53697fb25a9907040115037981438b69522f`, hosted run `46534826416`. No production source or configuration changes are made. The harness does not build a replacement mod.

The existing standard free `ubuntu-24.04` fixture uses Minecraft 1.21.1, NeoForge 21.1.249 and Temurin Java 21.0.13.1+2-LTS. The unchanged lock supplies exact approved Apotheosis 8.9.0, Placebo 9.9.4, Patchouli 1.21.1-93-NEOFORGE, ApothicAttributes 2.11.0, ApothicSpawners 1.4.0 and ApothicEnchanting 1.6.4. Both actual processes verify the physical candidate hash, class/resource origin and exact runtime versions.

## One meaningful case

The synthetic weapon is the already-approved common Violent damaged diamond sword with Unbreaking II and the existing Aurora cosmetic identity. Official Apotheosis commands create that affix during fixture setup. The exact 8.9.0 Haven advancement and `apoth set_world_tier ForgeGameplay haven` command activate identification. The public dependency API must report `HAVEN`, `unlocked=true`, `tutorialActive=false` on both dedicated server and rendered client. The player remains an ordinary non-OP Survival player.

The client aims and clicks the native attack key once with full cooldown, feet on the ground and no sprint. It then uses the actual station block, moves all five inputs through native screen mouse clicks, reviews the original 100% +0 to +1 quote, and clicks Enhance once. It retrieves the upgraded weapon into its original hotbar slot and closes the screen with Escape. A second native fully charged melee hit attacks a fresh matched target. No direct attack/damage invocation or upgrade packet injection is used.

Both targets are ordinary synthetic cows with the same starting health (1,000), zero armor/toughness, no effects and identical knockback resistance. Targets are isolated and removed after their evidence capture. There is no player data or copied world. The actual equipped attack damage must be 10.0 before and 10.1 after: player base 1, diamond sword 6, retained Violent affix 3, then the original +1 enhancement bonus 0.1. The original safe roll may naturally add an enchantment. Its actual contribution is computed from the registered enchantments and recorded separately. Natural ApothicAttributes critical strikes are observed before/after its event handler without changing chance, RNG or damage.

The server records native attack events, actual incoming damage, completed damage and immediate target health loss. It verifies one iron, one lapis, one quartz and one XP point charged, no Nether Star charged, and the intended +1 tier with all existing affix attributes and unrelated data retained. This is the transaction necessary for the before/after combat comparison; the prior replay/refusal/cosmetic/ranged/persistence matrices are not repeated.

## Original rendered evidence

`Enhancement-Forge-249-affixed-combat-evidence` contains the exact package, client/server logs and JSON observations, exact dependency lock, per-file SHA-256 manifest and four unedited 1280×800 captures:

- `affixed-combat-before-hit.png`: original world frame after the native +0 attack.
- `affixed-combat-forge-before.png`: the same identified affixed weapon in the native station before the +1 transaction.
- `affixed-combat-forge-after.png`: native +1 result before retrieval for the second hit.
- `affixed-combat-after-hit.png`: original world frame after the native +1 attack.

The target's native in-world custom name displays the server-observed immediate physical-hit health. This is fixture instrumentation, not an edited image or independent measurement from pixels. Vanilla setup toasts are cleared, and the real mouse-handler callback positions the pointer over the weapon so its identified tooltip renders. Production rendering is unchanged. The manifest ties every original image to its own run, harness commit and physical production JAR hash. Automated logs establish the numeric comparison; original screenshots establish the rendered gameplay and tooltip scope.

Previous consolidated evidence from successful run `47031421915` is copied byte-for-byte beneath `reused/47031421915` and retains all original run and capture provenance. It is not relabeled as a new test. No world/player saves, third-party JARs, secrets or private assets are uploaded.

## Exact dependency source basis

The author repository's 8.9.0 source is pinned to Apotheosis commit `84e27e7031c7e2ab2f2e8328daf491c88203fcbc` (`gradle.properties` declares 8.9.0):

- [Official WorldTier command](https://github.com/Shadows-of-Fire/Apotheosis/blob/84e27e7031c7e2ab2f2e8328daf491c88203fcbc/src/main/java/dev/shadowsoffire/apotheosis/commands/WorldTierCommand.java).
- [WorldTier activation and tutorial API](https://github.com/Shadows-of-Fire/Apotheosis/blob/84e27e7031c7e2ab2f2e8328daf491c88203fcbc/src/main/java/dev/shadowsoffire/apotheosis/tiers/WorldTier.java).
- [Haven unlock advancement](https://github.com/Shadows-of-Fire/Apotheosis/blob/84e27e7031c7e2ab2f2e8328daf491c88203fcbc/src/generated/resources/data/apotheosis/advancement/progression/haven.json).

ApothicAttributes 2.11.0 source is pinned to commit `d596c092adff85c00207145d2a7a6b679e7f1275`. Its [AttributeEvents](https://github.com/Shadows-of-Fire/Apothic-Attributes/blob/d596c092adff85c00207145d2a7a6b679e7f1275/src/main/java/dev/shadowsoffire/apothic_attributes/impl/AttributeEvents.java) applies critical strikes at HIGH priority. The harness only observes HIGHEST/LOWEST incoming events and the completed damage event. No external source is compiled into the harness; the approved runtime artifacts remain unchanged.

## Scope limits

This is one common affix, one weapon and two matched vanilla melee targets, not every affix/weapon combination or a full live modpack. Haven activation is synthetic setup using official APIs, not a test of the dependency's tier-selection UI. No non-vanilla projectile is guessed or downloaded. Earlier passing checks retain their original scope. All execution occurs in the approved disposable hosted fixture; no TEST, live server, personal PC, installation, merge or release is involved.
