# Enhancement Forge — Minecraft 1.21.1 / NeoForge

A standalone weapon enhancement mod for Anya. This module lives on `codex/standalone-enhancement-forge`; it does not change, combine with, or require the other Server-Jars projects.

## Using the forge

Craft an **Enhancement Forge** with four iron ingots, one lapis block, one amethyst shard, and three stone. Place it and right-click. Its work tray has five labeled slots: weapon, enhancement material, lapis, optional catalyst, and the one-time unlock relic. Closing the screen returns every remaining item.

Each valid attempt consumes the displayed material, lapis, and **raw XP points**, including on failure. A catalyst is optional; if inserted, one is consumed on each attempt. Unsupported weapons, missing resources, missing unlocks, and other rejected actions consume nothing. The screen shows the next tier, exact success probability, total damage bonus, costs, and failure/downgrade risk before the Enhance button is available. Each submission carries the displayed server quote's revision; changed inputs/settings and repeated old clicks are rejected without charging, so a second click cannot silently attempt a new tier.

**+1 through +6** use iron, lapis, and one XP point, with 100% success by default. **+7 onward** uses Fluorite. One gold ingot and four amethyst shards craft **16 Fluorite**.

At +11, put **one Nether Star** in Relic and press Unlock. This permanently unlocks attempts to both +12 and +13 for that particular weapon. Retries and downgrades retain the unlock. The relic ID is configurable, allowing a pack-specific boss or dungeon item.

The default catalyst examples are blaze powder (fire enchantments receive 2× selection weight) and quartz (precision enchantments receive 1.5×). Catalysts never change the upgrade success probability. A successful upgrade adds one level to one eligible enchantment. Compatibility and registered maximum levels are respected; existing stronger enchantments are retained. If no configured enchantment can increase, the enhancement tier can still increase.

## Proposed balance defaults

The requested +8/+9/+10/+11 rates and +12/+13 damage values are preserved. Unspecified tiers, costs, lower-tier damage, the one-time Nether Star, and downgrade rates are **proposed initial defaults**, not additional fixed decisions by Anya. See [the balance table and expected-cost calculations](docs/balance.md).

At the fixed 0.5% +11 chance, recovering from +10 takes **200 attempts on average**: 200 Fluorite, 200 lapis, and 200 XP points with these defaults. This is why the proposed conditional downgrade chance on a failed +12 attempt is only 0.5%. A failed +12 attempt can drop exactly +11 → +10. The weapon is never destroyed or consumed. Failed +13 attempts retain +12 by default.

The enhancement modifier is the total bonus at the current level: **+12 = +4 attack damage; +13 = +10 total**. It does not accumulate into +14. Existing enchantments, affixes, modifiers, durability, names, lore, and unrelated data components are preserved.

## Cosmetic styles

At +7 a weapon receives a persistent random style. Craft a **Style Prism** with one Fluorite, one quartz, and one amethyst shard. Put it in Catalyst and press Reroll style. A reroll consumes only one prism, can return the same style, and does not change tier, damage, enchantments, upgrade odds, durability, or the permanent unlock.

Default rarity pool: **Pearl 40%, Rose 30%, Moonstone 20%, Starlight 8%, Aurora 2%**. Style weights are configurable. All styles gain a short intermittent shine at +7, occasional sparks at +12, and electrical arcs plus a compact aura at +13. The forge's Effects button cycles local Full / Reduced / Off preferences. See [cosmetic schedules, caps, and renderer limits](docs/cosmetics.md).

## Compatibility and configuration

The matched compile and verification target is **Minecraft 1.21.1, NeoForge 21.1.249, Java 21.0.13.1+2-LTS**, using the running Unyielding target supplied by Anya on November 30, 2026. The workflow uses Eclipse Temurin for that exact Java version/build; the live server's JVM vendor was not supplied. This mod is required on **both client and server**. There are no required third-party mod dependencies.

The packaged metadata declares Minecraft `[1.21.1,1.21.2)`, NeoForge `[21.1.249,21.2)`, Java `[21,)`, and JavaFML `[4,)`. Those are acceptance ranges, not evidence that every admitted combination was tested. The version-matched file is `Enhancement-Forge-1.21.1-0.1.0-nf21.1.249.jar`; the mod version remains `0.1.0`. Apotheosis is optional for players and is required at **8.9.0** in the dedicated compatibility verification stage.

The server configuration is `enhancementforge-server.toml`, generated and synchronized by NeoForge; its observed disposable-server path and a copy are recorded in the delivery audit. A `defaultconfigs/enhancementforge-server.toml` file can seed new worlds where supported by the loader's configuration layout. It exposes target-tier odds, costs, total damage, conditional downgrade chances, weighted enchantment pools, catalysts, extra weapon IDs/tags, unlock item, and cosmetic rarity weights. Local effect preferences are in `config/enhancementforge-client.toml`.

Vanilla swords, axes, bows, crossbows, tridents, and maces are accepted. Custom weapons can qualify through a vanilla superclass, a supported tag, positive attack-damage attributes, or configured IDs/tags. A stackable custom weapon can be inserted one item at a time. Existing incompatible enchantments are not removed; the forge excludes conflicting additions.

The damage modifier applies to main-hand melee attack damage. Vanilla bow/crossbow arrows and thrown tridents also receive the flat bonus through their retained firing weapon before armor mitigation. Arrow subclasses that retain this source item can use the same path. Firework rockets and arbitrary mod-specific spell/projectile systems are not generically intercepted; those require their own integration. Acceptance of a custom item does not guarantee every bespoke combat or rendering system uses vanilla hooks.

## Hosted verification and scope

The isolated workflow is `.github/workflows/build-enhancement-forge.yml`. It uses a standard GitHub-hosted `ubuntu-24.04` runner in this public repository, the exact Java runtime above, Gradle 9.2.1, and NeoForge ModDevGradle 2.0.148. It compiles production sources against NeoForge **21.1.249**, packages the mod, and then launches that physical JAR in dedicated-server and software-rendered graphical-client checks. Production output directories are excluded from both game runtime classpaths and development-mod mappings. Each actual game process must verify its exact Minecraft, NeoForge and JVM versions, the mod's owning JAR path/hash/size, and matching loaded class/resource bytes. The real Apotheosis **8.9.0** stage must pass; unavailable dependencies block successful delivery. Production JARs exclude verification mods and all downloaded dependency JARs.

The dedicated-server harness uses real registered items, blocks, menus, registries, and the enhancement engine; its fake-player adapter replaces missing client transport. The separate client harness uses an actual integrated server/client and real quoted menu-action packets. Controlled high-tier fixtures and deterministic RNG seams verify rare branches without pretending thousands of random manual attempts were observed. JSON reports and screenshots describe the exact tested scope.

One successful artifact, **Enhancement-Forge-1.21.1-verified**, contains the exact JAR, raw SHA-256 and byte size, source commit/run, dependency provenance, test results, logs, and ten original 1280×800 screenshots. The screenshots cover the locked/ready forge, actual cosmetic reroll before/after, +7 shine, +12 sparks, +13 Full/Reduced/Off, and third person. `delivery/screenshot-provenance.json` gives each original image's scenario, dimensions and hash and identifies the exact JAR and graphical run. Dedicated-server checks are headless and have **no screenshots**; graphical fixtures are not evidence of those checks or of random high-tier successes. A normal game exit is insufficient: every stage and the final artifact audit must pass. See [the runtime and evidence contract](docs/runtime-verification.md). No workflow installs into Anya's TEST profile or a live server, merges branches, or creates a release.
