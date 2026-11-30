# Forge rules and data integrity

The initial version targets Minecraft 1.21.1 with NeoForge. The gameplay code is independent of Apotheosis and other weapon mods; those are optional compatibility subjects, not required dependencies.

## Server authority

The forge menu owns five temporary input slots: weapon, iron/Fluorite, lapis, optional catalyst or style prism, and the once-per-weapon unlock item. The menu sends only an action request. The server independently verifies the weapon, target tier, unlock, costs, XP, and catalyst, then selects the outcome with server RNG. No packet supplies a tier, damage value, probability, resource amount, enchantment, or style.

The engine prepares a copy of the resulting weapon and completes enchantment selection before charging resources. Invalid attempts consume nothing. Every valid enhancement attempt consumes its displayed material, lapis, XP points, and one catalyst when present, including a failed attempt. Creative mode does not bypass this accounting. The weapon is never consumed by the forge.

XP is measured in **points**, not levels. Available XP is derived from the player's level and progress bar, because the historical `totalExperience` counter can diverge after other enchanting operations.

## Upgrade outcomes

The enhancement tier is separate from ordinary enchantment levels. A successful enhancement increases the tier by exactly one. It also adds one level of one eligible enchantment when an eligible weighted entry exists. A fully enchanted or otherwise unsupported enchantment pool does not prevent the tier, damage, or cosmetic progression: the success message explicitly reports that no compatible enchantment could increase.

The first six tiers never downgrade, even if a server operator enters a nonzero downgrade probability for them. By default, only a failed attempt from +11 to +12 can downgrade. That event takes the item to **+10 exactly**. Downgrades keep acquired enchantments, item damage/durability, the cosmetic style and seed, the permanent unlock, and unrelated item data. The tier-based damage bonus follows the resulting tier.

The default +12 downgrade setting is **0.5% conditional on a failed roll**, not 0.5% on top of successful rolls. With the proposed 0.25% success rate, the absolute downgrade probability per attempt is 99.75% × 0.5% = 0.49875%. The engine does not add a pity counter, protection consumable, automatic batch rolling, or hidden success modifier.

## Enchantment selection and catalysts

Server configuration entries use `enchantment_id|weight|group`. The engine filters each entry against the item's NeoForge `supportsEnchantment` hook, its registered maximum level, and compatibility with the union of the item's stored and effective gameplay enchantments. Existing above-maximum levels are preserved. The engine neither replaces an existing enchantment with an incompatible one nor erases enchantments to make a selected outcome fit. Unknown registry IDs are skipped; duplicate entries use the first occurrence.

The defaults include melee, bow, crossbow, trident, and mace enchantments. Blaze powder multiplies the weight of eligible `fire` entries by 2; quartz multiplies eligible `precision` entries by 1.5. Those multipliers change relative pool weights, **never the upgrade success probability**. A catalyst cannot make an incompatible enchantment eligible. If only one eligible enchantment remains, it is the only possible enchantment regardless of catalyst. If no eligible enchantments remain, upgrading still works, and using a catalyst still costs the optional catalyst.

Vanilla swords, axes, bows, crossbows, tridents, and maces are accepted. Modded weapons are accepted through subclasses, configured item IDs/tags, or a positive attack-damage attribute. Weapons with completely custom combat systems can be added using `extraWeapons` or `extraWeaponTags`. Only one weapon may be enhanced at a time, including mods that allow weapon stacks.

## Permanent high-tier unlock

At +11 or higher, the Unlock action consumes one configured rare item, initially a **Nether Star**. It marks this particular weapon as permanently eligible for +12 and +13 attempts. The item is never requested or charged again for that weapon, including after a downgrade and recovery. The default is a proposed boss-earned unlock; a pack author can replace its item ID with a suitable dungeon reward.

## Cosmetics and rerolls

A style is assigned when the weapon first reaches +7. Defaults are Pearl 40%, Rose 30%, Moonstone 20%, Starlight 8%, and Aurora 2%. These are proposed relative rarity weights, all configurable. One style prism in the catalyst slot enables the separate Reroll action. A reroll may select the same style again.

Rerolling consumes one prism and changes only the namespaced cosmetic style. It preserves the tier, damage setting, stored enchantments, upgrade odds, unlock, seed, durability, and every unrelated item data component. Items created externally without a cosmetic seed receive their initial cosmetic seed on the first cosmetic assignment. Style rarity does not change combat behavior or upgrade success.

## Storage and reloads

The item stores `tier`, `ascended`, `style`, `cosmetic_seed`, and a schema version inside its existing `minecraft:custom_data` component under the `enhancementforge` compound. Updates preserve unknown keys even inside that compound. Custom names, lore, attributes, enchantment components, repair cost, damage, mod attachments/components and foreign custom data are retained by copying the existing stack, not by constructing a replacement from its item ID.

Odds, resource quantities, XP points, total tier damage, downgrade probabilities, compatible pool weights, catalyst weights, accepted custom weapons, unlock item, and cosmetic rarity weights are server config values. They are read for each operation and synced by NeoForge; the implementation does not retain a stale private configuration cache. The specified +12 damage bonus is **+4 total**, and +13 is **+10 total**, not +4 plus another +10.
