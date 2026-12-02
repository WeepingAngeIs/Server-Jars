# Enhancement Forge: normal trident return and pickup

The current hosted workflow advances only the new [full-inventory return case](full-inventory.md).
The four normal cases below retain their successful run `46848313466`; they are
not rerun by the full-inventory phase.

This independent, non-shipping fixture adds only the previously unfinished
Loyalty return and ground pickup checks. Production `weapon-enhancement` and the
two prior successful workflows are unchanged. The new workflow's paths do not
trigger those old suites. No local game, build or test launch is permitted.

## Exact reused candidate and runtimes

- JAR: `Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`
- Size: `80655` bytes
- SHA-256: `819c37b8b863f9b7120bad04fb0916de801a6a8c1a73bcab546aec5aad75c9ed`
- Production commit: `61bc53697fb25a9907040115037981438b69522f`
- Original green build: https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46534826416
- Retained ranged, Apotheosis and restart evidence: https://github.com/WeepingAngeIs/Server-Jars/actions/runs/46833746711

The existing candidate is downloaded from its original successful artifact and
verified by hash. Only this verification harness is compiled. Both real game
processes verify the physical production JAR, its loaded class/resource bytes,
Minecraft 1.21.1, NeoForge 21.1.249 and Java 21.0.13.1+2-LTS. Apotheosis 8.9.0
and the same six previously pinned public dependency artifacts remain loaded.
`dependency-lock.json` is copied unchanged from the prior approved fixture;
different or unavailable bytes stop verification. The Java vendor is observed,
not assumed to be identical to the live host's unspecified vendor.

## Four new scenarios

| Scenario | Normal player entry point | Required observation |
| --- | --- | --- |
| Loyalty III, +0 | Charge/release the actual trident with the use key | Real hit, homeward flight to stationary owner, one returned item |
| Loyalty III, +13 | Same normal throw with enhanced item components | Same normal return; enhancement data and enchantment preserved |
| Ground pickup, +0 | Throw an unenchanted trident into the floor, then walk forward | Actual embedding, normal movement into pickup range, one recovered item |
| Ground pickup, +13 | Same throw and walking pickup with enhanced components | Same recovery with complete item data preserved |

An ordinary non-OP Survival client connects to a dedicated server over loopback.
The test prepares an explicitly synthetic arena and starting items, and aims the
client programmatically. The normal Minecraft input and packet paths create and
launch the trident. The harness never constructs a projectile, calls a target's
damage method, forces homing, teleports into pickup range, or inserts an item into
the inventory after a throw. Tiered fixtures are not claims of earned upgrades.

The server observes the inventory becoming empty of tridents, real projectile
flight, native Loyalty return or floor embedding, and automatic item recovery.
Each recovered stack must exactly match all components of the launched stack.
Only the normal one durability point is spent by the throw. Checks include tier,
permanent unlock, style, seed, Loyalty enchantment, name and a foreign custom-data
sentinel. The final inventory must contain one trident, with no remaining thrown
or dropped trident. This condition is observed for at least 80 ticks afterward.

## Original evidence and limits

The named successful artifact is `Enhancement-Forge-249-trident-evidence`.
`trident-evidence.json` binds every original 1280x800 framebuffer capture to its
scenario, exact JAR, source commit/run and new harness commit/run/attempt. Native
captures cover the inventory before throwing, normal use, homeward flight or
ground embedding, and recovered inventory. Item component equality is established
by the server report; screenshots do not substitute for those comparisons.
The dedicated server is headless and has no screenshot. Its connected graphical
client supplies the images from the same test, not a separate visual demo.

No separate non-vanilla projectile-weapon artifact with an approved exact
version/hash was available for this project. That parity check is explicitly
**BLOCKED**, not passed using a substitute or the existing vanilla-arrow affix
test. No additional dependency or private pack input is introduced. Prior ranged,
Apotheosis, forge, cosmetic and restart evidence is retained under its original
run rather than repeated or relabeled.

These cases do not cover full inventories, death, cross-dimension or disconnected
owners, every Loyalty level, human aiming, latency, full Unyielding modpack parity,
or third-party projectile/rendering systems. No player saves, worlds, credentials,
private assets or dependency JARs are packaged with the evidence. Execution is
restricted to standard free GitHub-hosted `ubuntu-24.04` Actions in the existing
authorized repository and branch, without PC/TEST/live use, staging, installation,
merge, release or a new publication destination.
