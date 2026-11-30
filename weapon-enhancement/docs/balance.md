# Enhancement Forge balance

These are **proposed initial defaults**. The user specified the +8/+9/+10/+11 success probabilities and the +12/+13 damage totals; the remaining rates, lower-tier damage curve, exact costs, and downgrade probability are implementation proposals. Server configuration can change success probabilities, conditional downgrade probabilities, costs, enchantment weights, and damage bonuses. All XP costs below are **raw experience points**, not experience levels.

| Target level | Success | Failure outcome | Total enhancement attack bonus | Material per attempt | Lapis | XP points |
| --- | ---: | --- | ---: | --- | ---: | ---: |
| +1 | 100% | Keep current level | +0.10 | 1 iron ingot | 1 | 1 |
| +2 | 100% | Keep current level | +0.20 | 1 iron ingot | 1 | 1 |
| +3 | 100% | Keep current level | +0.35 | 1 iron ingot | 1 | 1 |
| +4 | 100% | Keep current level | +0.50 | 1 iron ingot | 1 | 1 |
| +5 | 100% | Keep current level | +0.75 | 1 iron ingot | 1 | 1 |
| +6 | 100% | Keep current level | +1.00 | 1 iron ingot | 1 | 1 |
| +7 | 25% | Keep +6 | +1.25 | 1 Fluorite | 1 | 1 |
| +8 | 10% | Keep +7 | +1.50 | 1 Fluorite | 1 | 1 |
| +9 | 2% | Keep +8 | +2.00 | 1 Fluorite | 1 | 1 |
| +10 | 1% | Keep +9 | +2.50 | 1 Fluorite | 1 | 1 |
| +11 | 0.5% | Keep +10 | +3.00 | 1 Fluorite | 1 | 1 |
| +12 | 0.25% | After failure, 0.5% chance of +11 to +10; otherwise keep +11 | +4.00 | 1 Fluorite | 1 | 2 |
| +13 | 0.1% | Keep +12 | +10.00 | 1 Fluorite | 1 | 2 |

The attack bonus is the total bonus for the current enhancement level. Going from +12 to +13 changes the bonus from +4 to +10: an increase of six damage. It does not add ten more damage to the existing four. The original weapon and its enchantments remain separate from this one enhancement modifier.

Melee attacks use the main-hand attack-damage modifier. Vanilla bow and crossbow arrows, and thrown tridents, receive the configured flat bonus from the weapon captured by the projectile. Changing the shooter's held item after firing must not change that projectile's bonus. The flat projectile addition occurs before damage reduction. Firework rockets and independent modded spell/projectile systems do not have a generic bonus adapter in this release.

## Material economy and unlock

The batch recipe uses one gold ingot and four amethyst shards to make sixteen Fluorite. The low late-game success rates are the main material sink, so per-attempt material costs stay small.

The rare high-tier unlock is paid once per weapon and covers both +12 and +13. The unlock remains on that weapon after a downgrade. It is not charged again for retries or recovery.

An unsuccessful valid attempt consumes that attempt's material, lapis, and XP exactly once. An invalid request, ineligible weapon, missing resource, insufficient XP, maximum-level weapon, or missing required unlock consumes nothing. Weapons are never destroyed by enhancement and failure does not damage them.

## What the odds mean

For independent rolls with success probability `p`, the mean number of attempts is `1 / p`. The chance of at least one success after `n` eligible attempts is `1 - (1 - p)^n`. A mean is not a guarantee and these defaults do not add a hidden pity counter.

| Target | Mean target-level attempts | At least 50% success by | At least 95% success by |
| --- | ---: | ---: | ---: |
| +7 | 4 | 3 | 11 |
| +8 | 10 | 7 | 29 |
| +9 | 50 | 35 | 149 |
| +10 | 100 | 69 | 299 |
| +11 | 200 | 139 | 598 |
| +12 | 400 | 277 | 1,197 |
| +13 | 1,000 | 693 | 2,995 |

The +12 row counts only attempts made while the weapon is +11. Attempts spent regaining +11 after a downgrade are additional. At +11's 0.5% success rate, 200 attempts give approximately a 63.3% chance of success. At +13's 0.1% rate, 1,000 attempts give approximately a 63.2% chance.

## Downgrade cost

The downgrade probability is checked **only after the success roll fails**. With the defaults, an attempt to reach +12 has these overall outcomes:

- 0.25%: reach +12.
- 0.49875%: fail and drop exactly from +11 to +10.
- 99.25125%: fail and remain +11.

Regaining +11 from +10 takes 200 attempts on average. Before a +12 success, the expected 399 failed +12 rolls cause `399 * 0.005 = 1.995` downgrades. Recovery therefore adds 399 rolls on average, for **799 total attempts from +11 to +12**.

The general formula is:

`expected +11-to-+12 attempts = 1 / p12 + ((1 - p12) / p12) * downgradeChanceAfterFailure / p11`

| Downgrade chance after a failed +12 roll | Mean total attempts from +11 to +12 |
| --- | ---: |
| 0% | 400 |
| 0.5% (default) | 799 |
| 1% | 1,198 |
| 2% | 1,996 |
| 5% | 4,390 |
| 10% | 8,380 |

Under the defaults, reaching +11 from an unenhanced weapon averages 370 attempts, reaching +12 from +11 averages another 799 attempts including recovery, and reaching +13 from +12 averages another 1,000 attempts. The full progression therefore averages **2,169 attempts**.

That corresponds to an average of six iron ingots, 2,163 Fluorite, 2,169 lapis, and 3,569 raw XP points, plus the once-per-weapon unlock. The Fluorite is equivalent to approximately 135.19 gold ingots and 540.75 amethyst shards averaged across many weapons. Actual recipe crafts are whole batches and actual outcomes vary widely.

## Configuration cautions

Keep success probability and downgrade probability separate and document the unit used in configuration. A probability of `0.005` means 0.5%, not 5% or 0.005%.

Adding a conditional 0.5% downgrade risk to +12-to-+13 would increase that step from 1,000 to approximately 4,991 attempts on average, because regaining +12 is already expensive. Its default failure outcome is therefore to keep +12.

Changing damage bonuses must replace the existing enhancement modifier, not accumulate a new modifier. Cosmetic rerolls must not alter this level, damage bonus, unlock state, durability, existing enchantments, or unrelated item components.

## Verification scope

The verification source set is a separate, non-shipping mod intended for a disposable hosted dedicated server. It exercises real registered items and the actual forge/menu and enhancement code, and writes structured evidence. Its fake-player menu adapter replaces client transport only; it does not establish that a human client rendered the screen. Rendering evidence must come from the separate client verification run.

The menu action checks cover server-issued quote revisions: rejected native-button bypass, stale quotes after weapon or configuration changes, and replayed quotes after both successful and failed paid attempts. These checks assert that rejected actions leave all input stacks and XP unchanged. A current-token request refused because XP became insufficient must publish a fresh revision and allow retry after XP is restored.

Compatibility verification uses the live registered enchantment rules. It selects a supported pair that the current runtime declares incompatible and checks a positive control without the existing enchantment alongside a blocked control with it. The chosen pair is recorded in the JSON evidence. Weighted-choice and catalyst tests use a separate compatible pool, including a control proving that the catalyst does not guarantee its favored result. This accommodates intentional changes such as Apothic Enchanting making Sharpness non-exclusive; it does not impose vanilla incompatibility rules on a modded runtime.

Ranged verification constructs actual arrow and thrown-trident entities with captured weapon stacks, then invokes the real entity damage pipeline on an unarmored target. It checks the event hook and attribution after changing the shooter's hand. It does not simulate flight, collision, client aiming, firework damage, or other mods' projectile implementations. The required hosted Apotheosis 8.9.0 stage creates a real affix through Apotheosis commands and checks its components and damage modifier across enhancement, downgrade, and cosmetic reroll. Apotheosis remains an optional player dependency.
