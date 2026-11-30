# Matched runtime and evidence

## Target supplied by the user

On November 30, 2026, Anya supplied a verified running Unyielding target from the
dedicated-server startup header: Minecraft **1.21.1**, NeoForge **21.1.249**, Java
**21**, deployed JVM **21.0.13.1+2-LTS**. The startup was **21:13:34 UTC** and the
user checked the supplied log against the live bridge file size and **22:54 UTC**
tail. This project accepts that current verified target; it does not infer the
target from an older modpack baseline, inspect live player data, or upgrade a
server/client to accommodate the mod.

The workflow installs official **Eclipse Temurin JDK 21.0.13.1+2** with the pinned
`actions/setup-java` v6.3.0 implementation. Gradle toolchain auto-detection and
auto-download are disabled, and the configured toolchain is found through
`JAVA_HOME`. The actual game JVM must report numeric version `[21,0,13,1]`, build
`2`, and `java.runtime.version` equal to `21.0.13.1+2-LTS`. Its vendor, VM name and
VM version are observed and recorded. The live vendor was not supplied, so no
vendor equivalence is claimed.

## Production artifact and ranges

Production compilation uses NeoForge **21.1.249**, Java 21 class files (major
version 65), ModDevGradle **2.0.148**, and Gradle **9.2.1**. The independent mod
version remains **0.1.0**. The classifier makes the tested target visible:

`Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`

| Packaged requirement | Declared range | Exact runtime verified by this workflow |
| --- | --- | --- |
| Minecraft | `[1.21.1,1.21.2)` | `1.21.1` |
| NeoForge | `[21.1.249,21.2)` | `21.1.249` |
| Java feature | `[21,)` | `21.0.13.1+2-LTS` |
| JavaFML language loader | `[4,)` | Loader supplied with NeoForge 21.1.249 |
| Apotheosis | No required dependency | `8.9.0` in the compatibility stage |

The game and NeoForge requirements apply to both sides. A metadata acceptance
range does not certify every admitted version. No dependency JAR or verification
harness is bundled in the production artifact. Fluorite progression, configurable
economics, weighted enchantments, unlock persistence, damage and cosmetics retain
their existing behavior; the target change is not a progression rebalance.

## Verification of the packaged JAR

The build packages the production mod before any game verification. It writes a
descriptor from Gradle's actual `jar.archiveFile`, including the physical path,
filename, bytes and SHA-256. Each launcher hashes that file before and after its
game process. Verification sources compile against production classes, while
their game runtime classpaths contain the production **JAR** and exclude
production output folders. Only non-shipping harnesses use development-mod
folder mappings.

A prelaunch Gradle gate verifies these classpaths and the expected archive hash.
Inside every actual game process, the harness obtains the production mod's owning
file from FML, requires a physical regular JAR at the expected path, hashes it,
and compares the loaded class and language-resource bytes with that archive.
It also checks exact game/loader/JVM versions and records all loaded mod versions.
This prevents a metadata-only compatibility claim or a test that silently loads
development classes instead of the deliverable. Final audit rechecks every
runtime report against the delivered JAR and reads dependency ranges from its
packaged metadata.

## Three stages in one free hosted run

| Stage | Scope | Image evidence |
| --- | --- | --- |
| Standalone dedicated server | Real registries, forge block/menu and engine; 14 gameplay cases; fake-player adapter for missing client transport | Headless: no screenshot |
| Apotheosis 8.9.0 dedicated server | Same core cases plus real affix creation and stacking; 15 gameplay cases; actual author-published dependencies with hashes | Headless: no screenshot |
| Standalone graphical client | Actual software-rendered Minecraft client and disposable integrated server; registered forge interaction, visible button callbacks, quoted packets, persistence and effects | Ten original native 1280×800 PNGs |

The Apotheosis version is pinned to official Modrinth version ID `veL1ccTb` and
verified again in the running game. Official required dependencies are downloaded
only into the disposable hosted job, checked against published hashes, and listed
in `evidence/apotheosis-dependencies.json`. Dependency unavailability or the wrong
runtime version blocks successful delivery. The remaining live modpack and its
exact transitive dependency versions have not been asserted to match this
isolated compatibility environment.

The real client opens the forge and invokes its visible active Unlock, Enhance
and Reroll style button callbacks. These send the production quoted gameplay
payload. It checks pending-button locking, server acknowledgement, stale replay,
and cosmetic-only mutation. Tiered rendering weapons are server-synchronized
fixtures, including the pre-reroll +13 Aurora weapon. The actual cosmetic roll may
return the same style. Rare upgrade outcomes in the dedicated tests use controlled
randomness; screenshots do not claim naturally earned high-tier results.

## Original screenshot provenance

All successful evidence is consolidated under the named Actions artifact
**Enhancement-Forge-1.21.1-verified**. `delivery/screenshot-provenance.json` maps
each original to its scenario, native dimensions, byte size and SHA-256, together
with the exact production JAR, source commit, Actions run and attempt. Captures
come directly from the Minecraft main render target after rendering; they are
not generated pictures, composites, or proof of the separate headless stages.

| Original filename | Scenario |
| --- | --- |
| `forge-plus12-locked.png` | Actual forge; +12 preview and required permanent unlock |
| `forge-plus12-ready.png` | Same forge after the real Unlock button |
| `forge-style-before-reroll.png` | +13 Aurora fixture before the real cosmetic roll |
| `forge-style-after-reroll.png` | Actual server result after Reroll style |
| `weapon-plus7-occasional-shine.png` | Intermittent +7 sweep |
| `weapon-plus12-sparks.png` | Occasional +12 sparks |
| `weapon-plus13-arcs-aura.png` | +13 electrical arcs and aura, Full |
| `weapon-plus13-effects-reduced.png` | +13 Reduced effects |
| `weapon-plus13-effects-off.png` | +13 effects Off |
| `weapon-plus13-third-person.png` | Native third-person held-weapon effects |

The artifact includes concise JSON results, three runtime logs, dependency
provenance, generated configuration examples when observed, this documentation,
the JAR and its checksum. It excludes world saves, player data, credentials,
downloaded third-party JARs and unauthorized assets. Existing earlier evidence
remains associated with its original run and runtime; it is never relabeled as
this matched build.

## Limits and deployment boundary

This is an isolated hosted verification environment. It does not verify the full
Unyielding modpack, multiplayer latency or reconnect behavior, every third-party
weapon renderer, shaders, custom spell/projectile systems, or Apotheosis client
visuals. Ranged tests exercise real projectile damage attribution and hooks but
do not simulate projectile flight/collision or human aiming. Screenshots provide
specific views rather than a complete animation recording.

The workflow is restricted to the existing isolated branch and a standard free
GitHub-hosted `ubuntu-24.04` runner in this public repository. It performs no
live/TEST installation, server/client upgrade, merge, release, or visibility
change. If branch upload is denied, work stops at that boundary.
