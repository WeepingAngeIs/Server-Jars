package dev.anya.enhancement.verification;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.serialization.Codec;
import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.client.EffectSchedule;
import dev.anya.enhancement.config.EnhancementConfig;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.core.EnhancementEngine;
import dev.anya.enhancement.menu.ForgeMenu;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.Tiers;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Hosted-only integration harness. Never include this source set in the release jar. */
@Mod(EnhancementForgeVerification.MOD_ID)
public final class EnhancementForgeVerification {
    public static final String MOD_ID = "enhancementforge_verification";
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, MOD_ID);
    private static final DeferredItem<SwordItem> TEST_SWORD = ITEMS.register("test_sword", () ->
            new SwordItem(Tiers.IRON, new Item.Properties().attributes(SwordItem.createAttributes(Tiers.IRON, 3, -2.4F))));
    // Deliberately neither a SwordItem nor in the configurable accepted-weapon tags.
    private static final DeferredItem<Item> ATTRIBUTE_WEAPON = ITEMS.register("attribute_weapon", () ->
            new Item(new Item.Properties().durability(400).attributes(ItemAttributeModifiers.builder()
                    .add(Attributes.ATTACK_DAMAGE, new AttributeModifier(id("attribute_weapon_damage"), 6, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND)
                    .add(Attributes.ATTACK_SPEED, new AttributeModifier(id("attribute_weapon_speed"), -2.4, AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.MAINHAND).build())));
    private static final DeferredHolder<DataComponentType<?>, DataComponentType<String>> PRESERVATION_MARKER = COMPONENTS.register(
            "preservation_marker", () -> DataComponentType.<String>builder().persistent(Codec.STRING).build());

    private final JsonArray cases = new JsonArray();
    private final JsonObject observations = new JsonObject();
    private final Map<String, Object> runtimeIdentity = new LinkedHashMap<>();
    private MinecraftServer server;
    private FakePlayer player;
    private int failures;

    public EnhancementForgeVerification(IEventBus modBus) {
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener(this::started);
    }

    private void started(ServerStartedEvent event) {
        server = event.getServer();
        if (!server.isDedicatedServer()) return;
        JsonObject report = new JsonObject();
        report.addProperty("startedAt", Instant.now().toString());
        report.addProperty("harness", MOD_ID);
        report.addProperty("scope", "Dedicated server with real registries, block interaction, menu and engine; fake-player menu transport adapter; no multiplayer packet or visual-render assertion.");
        report.addProperty("apotheosisLoaded", ModList.get().isLoaded("apotheosis"));
        report.addProperty("apothicEnchantingLoaded", ModList.get().isLoaded("apothic_enchanting"));
        try {
            VerificationRuntimeIdentity.verify(runtimeIdentity, false);
            player = FakePlayerFactory.getMinecraft(server.overworld());
            resetPlayer(player);
            runCase("required_runtime_mods", this::requiredRuntimeMods);
            runCase("default_balance_contract", this::defaults);
            runCase("real_forge_entry_quoted_menu_replay_and_stale_quotes", this::realForgeMenu);
            runCase("invalid_and_unfunded_requests_do_not_charge", this::refusals);
            runCase("registered_modded_sword_and_attribute_weapon", this::moddedWeapons);
            runCase("weighted_pool_filters_conflicts_and_catalyst_only_biases_choice", this::compatibleWeights);
            runCase("existing_enchantments_and_other_components_survive_success", this::preservation);
            runCase("empty_eligible_pool_still_enhances_without_changing_enchantments", this::emptyPool);
            runCase("late_failure_keeps_weapon_and_charges_exactly_once", this::safeFailure);
            runCase("unlock_once_forced_11_to_10_downgrade_and_persistence", this::downgradeAndUnlock);
            runCase("plus_12_and_13_success_damage_is_total_not_accumulated", this::damageBonuses);
            runCase("ranged_damage_uses_captured_weapon_and_real_incoming_damage_event", this::rangedDamage);
            runCase("cosmetic_reroll_changes_only_style_and_spends_one_prism", this::rerollIsolation);
            if (ModList.get().isLoaded("apotheosis")) runCase("real_apotheosis_affix_preserved_through_all_operations", this::apotheosisAffix);
            runCase("pure_effect_tiers_modes_and_particle_bounds", this::effectSchedule);
        } catch (Throwable failure) {
            recordFailure("harness_setup", failure);
        } finally {
            report.add("cases", cases);
            report.add("observations", observations);
            report.add("runtimeIdentity", new GsonBuilder().create().toJsonTree(runtimeIdentity));
            report.addProperty("caseCount", cases.size());
            report.addProperty("failureCount", failures);
            report.addProperty("status", failures == 0 ? "PASS" : "FAIL");
            report.addProperty("finishedAt", Instant.now().toString());
            Path output = Path.of(System.getProperty("enhancementforge.verificationDir", "build/verification"));
            try {
                Files.createDirectories(output);
                Files.writeString(output.resolve("enhancementforge-verification.json"),
                        new GsonBuilder().setPrettyPrinting().create().toJson(report) + "\n", StandardCharsets.UTF_8);
                Files.writeString(output.resolve(failures == 0 ? "PASS" : "FAIL"), "cases=" + cases.size() + " failures=" + failures + "\n", StandardCharsets.UTF_8);
                System.out.println((failures == 0 ? "ENHANCEMENTFORGE_VERIFICATION_PASS" : "ENHANCEMENTFORGE_VERIFICATION_FAIL")
                        + " cases=" + cases.size() + " failures=" + failures + " evidence=" + output.toAbsolutePath());
            } catch (Throwable writeFailure) {
                failures++;
                writeFailure.printStackTrace();
                System.err.println("ENHANCEMENTFORGE_VERIFICATION_FAIL evidence_write_failed");
            }
            // Hosted workflow must gate on the JSON status and PASS sentinel, not merely normal server shutdown.
            server.halt(false);
        }
    }

    private void requiredRuntimeMods() {
        for (String mod : System.getProperty("enhancementforge.requiredMods", "").split(",")) {
            if (!mod.isBlank()) require(ModList.get().isLoaded(mod.trim()), "Required compatibility mod missing: " + mod.trim());
        }
    }

    private void defaults() {
        double[] chance = {0, 1, 1, 1, 1, 1, 1, .25, .10, .02, .01, .005, .0025, .001};
        double[] damage = {0, .10, .20, .35, .50, .75, 1, 1.25, 1.5, 2, 2.5, 3, 4, 10};
        for (int tier = 1; tier <= 13; tier++) {
            var c = EnhancementConfig.tier(tier);
            equal(chance[tier], c.successChance(), "Default chance at +" + tier);
            equal(tier == 12 ? .005 : 0, c.downgradeChance(), "Default conditional downgrade at +" + tier);
            equal(damage[tier], c.damageBonus(), "Default total damage at +" + tier);
            require(c.materialCost() == 1 && c.lapisCost() == 1 && c.xpCost() == (tier <= 11 ? 1 : 2), "Default costs at +" + tier);
        }
    }

    private void realForgeMenu() {
        ServerLevel level = server.overworld();
        BlockPos pos = new BlockPos(0, 90, 0);
        level.setBlock(pos, EnhancementForge.FORGE_BLOCK.get().defaultBlockState(), 3);
        MenuPlayer actor = new MenuPlayer(level);
        resetPlayer(actor);
        actor.setPos(pos.getX() + .5, pos.getY() + 1, pos.getZ() + 2.5);
        actor.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        actor.gameMode.useItemOn(actor, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        require(actor.openedMenus == 1 && actor.containerMenu instanceof ForgeMenu, "Actual forge block must open its real ForgeMenu");
        ForgeMenu menu = (ForgeMenu) actor.containerMenu;
        require(menu.stillValid(actor), "Freshly opened forge menu must be valid at interaction distance");
        Container slots = menu.inputs();
        slots.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        slots.setItem(1, new ItemStack(Items.IRON_INGOT, 16));
        slots.setItem(2, new ItemStack(Items.LAPIS_LAZULI, 16));
        menu.broadcastChanges();
        var nativeBefore = snapshot(slots);
        long nativeXp = EnhancementEngine.availableXp(actor);
        require(!menu.clickMenuButton(actor, 0), "Unquoted native enhance button cannot bypass quote validation");
        unchanged(nativeBefore, slots, nativeXp, actor);

        int beforeSwapRevision = menu.quoteRevision();
        slots.setItem(0, new ItemStack(Items.NETHERITE_SWORD));
        var immediatelySwapped = snapshot(slots);
        require(!menu.handleQuotedAction(actor, 0, beforeSwapRevision), "Immediate input mutation invalidates old token before a broadcast tick");
        unchanged(immediatelySwapped, slots, nativeXp, actor);
        menu.broadcastChanges();
        require(menu.quoteRevision() != beforeSwapRevision, "Swapping a weapon invalidates the original quote even when costs match");
        require(EnhancementEngine.preview(actor, slots).canEnhance(), "Swapped weapon is otherwise funded and valid");
        var swapped = snapshot(slots);
        require(!menu.handleQuotedAction(actor, 0, beforeSwapRevision), "Stale quote from the previous weapon rejected");
        unchanged(swapped, slots, nativeXp, actor);
        slots.setItem(0, new ItemStack(Items.DIAMOND_SWORD));
        menu.broadcastChanges();

        List<? extends String> originalPool = new ArrayList<>(EnhancementConfig.ENCHANTMENT_POOL.get());
        try {
            int beforeConfigRevision = menu.quoteRevision();
            EnhancementConfig.ENCHANTMENT_POOL.set(List.of("minecraft:sharpness|1|precision"));
            menu.broadcastChanges();
            require(menu.quoteRevision() != beforeConfigRevision, "Changed server enchantment pool invalidates an advertised quote");
            require(EnhancementEngine.preview(actor, slots).canEnhance(), "Changed-config request is otherwise funded and valid");
            var configured = snapshot(slots);
            require(!menu.handleQuotedAction(actor, 0, beforeConfigRevision), "Stale quote from previous server settings rejected");
            unchanged(configured, slots, nativeXp, actor);
        } finally {
            EnhancementConfig.ENCHANTMENT_POOL.set(originalPool);
            menu.broadcastChanges();
        }

        int insufficientXpRevision = menu.quoteRevision();
        clearXp(actor); // Simulate XP changing after the player received the displayed quote.
        var beforeXpRefusal = snapshot(slots);
        require(!menu.handleQuotedAction(actor, 0, insufficientXpRevision), "Previously quoted action refuses if XP is no longer sufficient");
        unchanged(beforeXpRefusal, slots, 0, actor);
        require(menu.quoteRevision() != insufficientXpRevision, "Refused current-token action publishes a fresh revision so the client can retry");
        actor.giveExperiencePoints(10000);
        menu.broadcastChanges();
        require(EnhancementEngine.preview(actor, slots).canEnhance(), "Restored XP makes the next fresh-token attempt eligible");

        long xp = EnhancementEngine.availableXp(actor);
        int lastSuccessRevision = -1;
        for (int target = 1; target <= 6; target++) {
            menu.broadcastChanges();
            int revision = menu.quoteRevision();
            require(menu.handleQuotedAction(actor, 0, revision), "Quoted enhance action accepted for +" + target);
            require(EnhancementData.level(slots.getItem(0)) == target, "Actual menu advances one tier to +" + target);
            require(menu.quoteRevision() != revision, "Charged successful action consumes its quote token");
            var afterSuccess = snapshot(slots);
            long afterSuccessXp = EnhancementEngine.availableXp(actor);
            require(!menu.handleQuotedAction(actor, 0, revision), "Replaying a successful action cannot charge twice");
            unchanged(afterSuccess, slots, afterSuccessXp, actor);
            lastSuccessRevision = revision;
        }
        require(slots.getItem(1).getCount() == 10 && slots.getItem(2).getCount() == 10, "Six menu actions consume six of each material");
        require(EnhancementEngine.availableXp(actor) == xp - 6, "Six menu actions consume six raw XP points");
        var before = snapshot(slots);
        long beforeXp = EnhancementEngine.availableXp(actor);
        require(!menu.clickMenuButton(actor, 99), "Unknown menu action rejected");
        unchanged(before, slots, beforeXp, actor);

        // Give +7 its proper material, so rejecting the consumed +6 quote cannot be explained by missing payment.
        slots.setItem(1, new ItemStack(EnhancementForge.FLUORITE.get(), 20));
        slots.setItem(2, new ItemStack(Items.LAPIS_LAZULI, 20));
        menu.broadcastChanges();
        require(EnhancementEngine.preview(actor, slots).canEnhance(), "+7 request is fully funded");
        var afterSix = snapshot(slots);
        long afterSixXp = EnhancementEngine.availableXp(actor);
        require(!menu.handleQuotedAction(actor, 0, lastSuccessRevision), "Old +5-to-+6 token cannot authorize a paid +6-to-+7 roll");
        unchanged(afterSix, slots, afterSixXp, actor);

        // Select a seed using this player's actual RandomSource, then rewind it for the real menu operation.
        double chance = EnhancementEngine.preview(actor, slots).successChance();
        long failureSeed = -1;
        for (long seed = 0; seed < 100; seed++) {
            actor.getRandom().setSeed(seed);
            if (actor.getRandom().nextDouble() >= chance) { failureSeed = seed; break; }
        }
        require(failureSeed >= 0, "Deterministic failing seed available for +7");
        actor.getRandom().setSeed(failureSeed);
        int failureRevision = menu.quoteRevision();
        require(menu.handleQuotedAction(actor, 0, failureRevision), "A valid failed roll is still one charged operation");
        require(EnhancementData.level(slots.getItem(0)) == 6, "Scripted +7 roll fails without changing tier");
        require(slots.getItem(1).getCount() == 19 && slots.getItem(2).getCount() == 19
                && EnhancementEngine.availableXp(actor) == afterSixXp - 1, "Failed roll charges exactly once");
        require(menu.quoteRevision() != failureRevision, "Charged failure also consumes its quote token");
        var afterFailure = snapshot(slots);
        long afterFailureXp = EnhancementEngine.availableXp(actor);
        require(!menu.handleQuotedAction(actor, 0, failureRevision), "Failed-roll token cannot be replayed for another charge");
        unchanged(afterFailure, slots, afterFailureXp, actor);

        ItemStack weapon = slots.getItem(0);
        EnhancementData.setLevel(weapon, 11);
        EnhancementData.setStyle(weapon, "aurora");
        EnhancementData.setCosmeticSeed(weapon, 271828L);
        slots.setItem(4, new ItemStack(Items.NETHER_STAR, 2));
        menu.broadcastChanges();
        require(menu.handleQuotedAction(actor, 1, menu.quoteRevision()), "Actual quoted unlock action handled");
        require(EnhancementData.unlocked(slots.getItem(0)) && slots.getItem(4).getCount() == 1, "Menu unlock costs one relic");
        slots.setItem(3, new ItemStack(EnhancementForge.STYLE_PRISM.get(), 2));
        long rerollXp = EnhancementEngine.availableXp(actor);
        menu.broadcastChanges();
        require(menu.handleQuotedAction(actor, 2, menu.quoteRevision()), "Actual quoted reroll action handled");
        require(slots.getItem(3).getCount() == 1 && EnhancementData.level(slots.getItem(0)) == 11
                && EnhancementData.unlocked(slots.getItem(0)), "Menu reroll preserves combat tier and unlock");
        require(EnhancementEngine.availableXp(actor) == rerollXp, "Menu reroll charges no XP");
        slots.clearContent();
        actor.closeContainer();
        level.removeBlock(pos, false);
    }

    private void refusals() {
        for (String kind : List.of("invalid_item", "weapon_stack_of_two", "missing_material", "wrong_material", "missing_lapis", "no_xp", "locked", "maximum", "prism_in_upgrade_slot")) {
            resetPlayer(player);
            SimpleContainer slots = funded(new ItemStack(Items.DIAMOND_SWORD), 0);
            switch (kind) {
                case "invalid_item" -> slots.setItem(0, new ItemStack(Items.DIRT));
                case "weapon_stack_of_two" -> slots.getItem(0).setCount(2);
                case "missing_material" -> slots.setItem(1, ItemStack.EMPTY);
                case "wrong_material" -> slots.setItem(1, new ItemStack(Items.COBBLESTONE, 10));
                case "missing_lapis" -> slots.setItem(2, ItemStack.EMPTY);
                case "no_xp" -> clearXp(player);
                case "locked" -> { EnhancementData.setLevel(slots.getItem(0), 11); slots.setItem(1, new ItemStack(EnhancementForge.FLUORITE.get(), 10)); }
                case "maximum" -> { EnhancementData.setLevel(slots.getItem(0), 13); EnhancementData.setUnlocked(slots.getItem(0), true); }
                case "prism_in_upgrade_slot" -> slots.setItem(3, new ItemStack(EnhancementForge.STYLE_PRISM.get(), 2));
                default -> throw new AssertionError(kind);
            }
            List<ItemStack> before = snapshot(slots);
            long xp = EnhancementEngine.availableXp(player);
            require(!EnhancementEngine.preview(player, slots).canEnhance(), kind + " preview rejected");
            var result = EnhancementEngine.enhance(player, slots, rolls(0));
            require(!result.changed() && !result.success(), kind + " operation rejected");
            unchanged(before, slots, xp, player);
        }
    }

    private void moddedWeapons() {
        for (Item item : List.of(TEST_SWORD.get(), ATTRIBUTE_WEAPON.get())) {
            resetPlayer(player);
            SimpleContainer slots = funded(new ItemStack(item), 0);
            require(EnhancementEngine.isWeapon(slots.getItem(0)), "Registered representative weapon accepted: " + EnhancementEngine.itemId(slots.getItem(0)));
            var result = EnhancementEngine.enhance(player, slots, rolls(0));
            require(result.success() && EnhancementData.level(slots.getItem(0)) == 1, "Representative weapon upgrades");
            require(slots.getItem(0).is(item), "Representative item identity preserved");
        }
    }

    private void compatibleWeights() {
        List<? extends String> oldPool = new ArrayList<>(EnhancementConfig.ENCHANTMENT_POOL.get());
        try {
            // Apothic Enchanting intentionally makes Sharpness non-exclusive. Honor the live registry.
            observations.addProperty("sharpnessSmiteCompatible", Enchantment.areCompatible(enchantment(Enchantments.SHARPNESS), enchantment(Enchantments.SMITE)));
            observations.addProperty("sharpnessBaneCompatible", Enchantment.areCompatible(enchantment(Enchantments.SHARPNESS), enchantment(Enchantments.BANE_OF_ARTHROPODS)));
            EnhancementConfig.ENCHANTMENT_POOL.set(List.of("minecraft:sharpness|1|precision", "minecraft:fire_aspect|1|fire"));
            resetPlayer(player);
            ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
            sword.enchant(enchantment(Enchantments.SHARPNESS), 1);
            SimpleContainer unassisted = funded(sword.copy(), 0);
            SimpleContainer assisted = funded(sword.copy(), 0);
            SimpleContainer notGuaranteed = funded(sword.copy(), 0);
            assisted.setItem(3, new ItemStack(Items.QUARTZ, 2));
            notGuaranteed.setItem(3, new ItemStack(Items.QUARTZ, 2));
            var plain = EnhancementEngine.preview(player, unassisted);
            var biased = EnhancementEngine.preview(player, assisted);
            require(plain.eligibleEnchantments() == 2 && biased.eligibleEnchantments() == 2, "Both compatible weighted choices remain eligible");
            equal(plain.successChance(), biased.successChance(), "Catalyst cannot change enhancement chance");
            equal(plain.downgradeChance(), biased.downgradeChance(), "Catalyst cannot change downgrade chance");
            var without = EnhancementEngine.enhance(player, unassisted, rolls(0, .55));
            var with = EnhancementEngine.enhance(player, assisted, rolls(0, .55));
            var other = EnhancementEngine.enhance(player, notGuaranteed, rolls(0, .99));
            require(without.success() && with.success(), "Paired weighted-choice controls succeed");
            require(without.enchantmentId().equals("minecraft:fire_aspect"), "Unbiased midpoint selects fire aspect");
            require(with.enchantmentId().equals("minecraft:sharpness"), "Precision catalyst changes same weighted midpoint to sharpness");
            require(other.success() && other.enchantmentId().equals("minecraft:fire_aspect"), "Catalyst biases selection without guaranteeing its favored enchantment");
            require(assisted.getItem(3).getCount() == 1, "One catalyst consumed");
            verifyRuntimeConflictPair();
        } finally {
            EnhancementConfig.ENCHANTMENT_POOL.set(oldPool);
        }
    }

    private void verifyRuntimeConflictPair() {
        List<Holder<Enchantment>> registered = new ArrayList<>();
        server.registryAccess().registryOrThrow(Registries.ENCHANTMENT).holders().forEach(registered::add);
        registered.sort((a, b) -> a.unwrapKey().orElseThrow().location().toString().compareTo(b.unwrapKey().orElseThrow().location().toString()));
        for (Item item : List.of(Items.DIAMOND_SWORD, Items.DIAMOND_AXE, Items.BOW, Items.CROSSBOW, Items.TRIDENT, Items.MACE)) {
            ItemStack probe = new ItemStack(item);
            for (Holder<Enchantment> existing : registered) {
                if (!probe.supportsEnchantment(existing) || existing.value().getMaxLevel() < 1) continue;
                for (Holder<Enchantment> candidate : registered) {
                    if (existing.equals(candidate) || !probe.supportsEnchantment(candidate) || candidate.value().getMaxLevel() < 1
                            || Enchantment.areCompatible(existing, candidate)) continue;
                    String existingId = existing.unwrapKey().orElseThrow().location().toString();
                    String candidateId = candidate.unwrapKey().orElseThrow().location().toString();
                    EnhancementConfig.ENCHANTMENT_POOL.set(List.of(candidateId + "|100000|conflict_probe"));
                    SimpleContainer allowed = funded(probe.copy(), 0);
                    ItemStack occupied = probe.copy();
                    occupied.enchant(existing, 1);
                    SimpleContainer blocked = funded(occupied, 0);
                    require(EnhancementEngine.preview(player, allowed).eligibleEnchantments() == 1, "Positive control accepts the supported candidate without a conflict");
                    require(EnhancementEngine.preview(player, blocked).eligibleEnchantments() == 0, "Actual runtime-incompatible enchantment is excluded regardless of its high weight");
                    var positive = EnhancementEngine.enhance(player, allowed, rolls(0));
                    var negative = EnhancementEngine.enhance(player, blocked, rolls(0));
                    require(positive.success() && positive.enchantmentId().equals(candidateId), "Positive control actually adds candidate enchantment");
                    require(negative.success() && negative.enchantmentId().isEmpty(), "Blocked candidate is never selected while tier progression still works");
                    Map<String, Integer> after = enchantments(blocked.getItem(0));
                    require(after.getOrDefault(existingId, 0) == 1 && !after.containsKey(candidateId), "Existing enchantment preserved and real conflicting enchantment absent");
                    observations.addProperty("runtimeConflictWeapon", EnhancementEngine.itemId(probe));
                    observations.addProperty("runtimeConflictExisting", existingId);
                    observations.addProperty("runtimeConflictCandidate", candidateId);
                    System.out.println("ENHANCEMENTFORGE_RUNTIME_CONFLICT_VERIFIED weapon=" + EnhancementEngine.itemId(probe)
                            + " existing=" + existingId + " rejected=" + candidateId);
                    return;
                }
            }
        }
        throw new AssertionError("No genuinely incompatible supported enchantment pair exists in this runtime; conflict-filter fixture needs a declared test enchantment pair");
    }

    private void preservation() {
        resetPlayer(player);
        ItemStack sword = decoratedSword();
        SimpleContainer slots = funded(sword, 6);
        ItemStack before = slots.getItem(0).copy();
        Map<String, Integer> oldEnchantments = enchantments(before);
        var result = EnhancementEngine.enhance(player, slots, rolls(0));
        ItemStack after = slots.getItem(0);
        require(result.success() && EnhancementData.level(after) == 7, "Decorated enchanted weapon upgrades");
        Map<String, Integer> newEnchantments = enchantments(after);
        for (var entry : oldEnchantments.entrySet()) {
            require(newEnchantments.getOrDefault(entry.getKey(), 0) >= entry.getValue(), "Preserve existing enchantment level: " + entry.getKey());
        }
        require(newEnchantments.size() >= oldEnchantments.size(), "Existing enchantment count not reduced");
        sameUnrelatedComponents(before, after, true);
        require(EnhancementData.unlocked(after), "Existing permanent unlock preserved");
        ItemStack decoded = ItemStack.parse(server.registryAccess(), after.save(server.registryAccess())).orElseThrow();
        require(ItemStack.matches(after, decoded), "Enhanced item round-trips through actual registry-aware serialization");
    }

    private void emptyPool() {
        List<? extends String> oldPool = new ArrayList<>(EnhancementConfig.ENCHANTMENT_POOL.get());
        try {
            EnhancementConfig.ENCHANTMENT_POOL.set(List.of());
            resetPlayer(player);
            SimpleContainer slots = funded(decoratedSword(), 0);
            Map<String, Integer> before = enchantments(slots.getItem(0));
            require(EnhancementEngine.preview(player, slots).eligibleEnchantments() == 0, "Empty pool control is empty");
            var result = EnhancementEngine.enhance(player, slots, rolls(0));
            require(result.success() && EnhancementData.level(slots.getItem(0)) == 1, "Empty eligible pool does not block tier progression");
            require(before.equals(enchantments(slots.getItem(0))), "Empty pool preserves all existing enchantments");
        } finally {
            EnhancementConfig.ENCHANTMENT_POOL.set(oldPool);
        }
    }

    private void safeFailure() {
        resetPlayer(player);
        SimpleContainer slots = funded(decoratedSword(), 12);
        ItemStack before = slots.getItem(0).copy();
        long xp = EnhancementEngine.availableXp(player);
        var result = EnhancementEngine.enhance(player, slots, rolls(.999999, 0));
        require(result.changed() && !result.success() && !result.downgraded() && result.newTier() == 12, "+13 failure keeps +12 by default");
        require(ItemStack.matches(before, slots.getItem(0)), "Failed +13 attempt preserves complete weapon components");
        paidOnce(slots, xp, 2);
    }

    private void downgradeAndUnlock() {
        resetPlayer(player);
        SimpleContainer slots = funded(decoratedSword(), 11);
        EnhancementData.setUnlocked(slots.getItem(0), false);
        slots.setItem(4, new ItemStack(Items.NETHER_STAR, 2));
        long xp = EnhancementEngine.availableXp(player);
        var unlocked = EnhancementEngine.unlock(player, slots);
        require(unlocked.success() && EnhancementData.unlocked(slots.getItem(0)), "Relic unlock succeeds");
        require(slots.getItem(4).getCount() == 1 && EnhancementEngine.availableXp(player) == xp, "Unlock consumes exactly one relic and no XP");
        var afterFirstUnlock = snapshot(slots);
        require(!EnhancementEngine.unlock(player, slots).changed(), "Already unlocked weapon cannot be charged again");
        unchanged(afterFirstUnlock, slots, xp, player);
        ItemStack before = slots.getItem(0).copy();
        var failure = EnhancementEngine.enhance(player, slots, rolls(.999999, 0));
        require(!failure.success() && failure.downgraded() && failure.oldTier() == 11 && failure.newTier() == 10, "Forced failure drops exactly +11 to +10");
        require(EnhancementData.level(slots.getItem(0)) == 10 && EnhancementData.unlocked(slots.getItem(0)), "Downgrade keeps permanent unlock");
        require(slots.getItem(0).getCount() == 1 && !slots.getItem(0).isEmpty(), "Weapon never destroyed");
        require(enchantments(before).equals(enchantments(slots.getItem(0))), "Downgrade preserves enchantments");
        sameUnrelatedComponents(before, slots.getItem(0), false);
        paidOnce(slots, xp, 2);
        ItemStack saved = ItemStack.parse(server.registryAccess(), slots.getItem(0).save(server.registryAccess())).orElseThrow();
        require(EnhancementData.level(saved) == 10 && EnhancementData.unlocked(saved), "Downgrade and unlock survive serialization");
        slots.setItem(0, saved);
        require(EnhancementEngine.enhance(player, slots, rolls(0)).success() && EnhancementData.level(slots.getItem(0)) == 11, "Weapon can recover +11");
        require(!EnhancementEngine.preview(player, slots).needsUnlock(), "Recovered +11 requires no second relic");
        require(slots.getItem(4).getCount() == 1, "Recovery consumes no additional relic");
    }

    private void damageBonuses() {
        resetPlayer(player);
        SimpleContainer slots = funded(new ItemStack(Items.DIAMOND_SWORD), 11);
        EnhancementData.setUnlocked(slots.getItem(0), true);
        ItemStack baseline = new ItemStack(Items.DIAMOND_SWORD);
        double baseDamage = attackDamage(baseline);
        for (int tier : List.of(12, 13)) {
            var result = EnhancementEngine.enhance(player, slots, rolls(0));
            require(result.success() && EnhancementData.level(slots.getItem(0)) == tier, "Actual engine success to +" + tier);
            double expected = tier == 12 ? 4 : 10;
            for (int repeat = 0; repeat < 8; repeat++) {
                equal(baseDamage + expected, attackDamage(slots.getItem(0)), "Event-adjusted total attack damage at +" + tier);
                long own = slots.getItem(0).getAttributeModifiers().modifiers().stream()
                        .filter(e -> e.attribute().equals(Attributes.ATTACK_DAMAGE) && e.modifier().id().getNamespace().equals("enhancementforge")).count();
                require(own == 1, "One enhancement modifier after repeated attribute queries");
            }
        }
    }

    private void rerollIsolation() {
        resetPlayer(player);
        SimpleContainer slots = funded(decoratedSword(), 13);
        EnhancementData.setStyle(slots.getItem(0), "aurora");
        EnhancementData.setCosmeticSeed(slots.getItem(0), 123456789L);
        slots.setItem(3, new ItemStack(EnhancementForge.STYLE_PRISM.get(), 2));
        slots.setItem(4, new ItemStack(Items.NETHER_STAR, 2));
        ItemStack before = slots.getItem(0).copy();
        var inventoryBefore = snapshot(slots);
        long xp = EnhancementEngine.availableXp(player);
        double damage = attackDamage(before);
        var result = EnhancementEngine.reroll(player, slots, rolls(0));
        require(result.success() && EnhancementData.style(slots.getItem(0)).equals("pearl"), "Forced style roll selects a different known style");
        ItemStack normalized = slots.getItem(0).copy();
        EnhancementData.setStyle(normalized, EnhancementData.style(before));
        require(ItemStack.matches(before, normalized), "Only the persisted style field changed on the complete weapon");
        require(slots.getItem(3).getCount() == 1, "Exactly one style prism charged");
        for (int slot : List.of(1, 2, 4)) require(ItemStack.matches(inventoryBefore.get(slot), slots.getItem(slot)), "Reroll does not charge slot " + slot);
        require(EnhancementEngine.availableXp(player) == xp, "Reroll does not charge XP");
        equal(damage, attackDamage(slots.getItem(0)), "Reroll leaves combat damage unchanged");
    }

    /** Real entity damage/event path; projectile flight, collision and client aiming are outside this fixture. */
    private void rangedDamage() {
        resetPlayer(player);
        ServerLevel level = server.overworld();
        for (Item rangedItem : List.of(Items.BOW, Items.CROSSBOW)) {
            for (int tier : List.of(0, 12, 13)) {
                ItemStack captured = new ItemStack(rangedItem);
                EnhancementData.setLevel(captured, tier);
                player.setItemInHand(InteractionHand.MAIN_HAND, captured);
                Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), captured);
                // Replace the shooter's hand after construction. Unenhanced arrows must not borrow its bonus.
                ItemStack replacement = new ItemStack(tier == 0 ? Items.DIAMOND_SWORD : Items.STICK);
                if (tier == 0) EnhancementData.setLevel(replacement, 13);
                player.setItemInHand(InteractionHand.MAIN_HAND, replacement);
                projectileDamage(arrow, 2 + EnhancementConfig.damageBonus(tier), rangedItem + " +" + tier);
            }
        }
        ItemStack tridentItem = new ItemStack(Items.TRIDENT);
        EnhancementData.setLevel(tridentItem, 13);
        ThrownTrident trident = new ThrownTrident(level, player, tridentItem);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        projectileDamage(trident, 12, "thrown trident +13");

        ItemStack unrelated = new ItemStack(Items.DIAMOND_SWORD);
        EnhancementData.setLevel(unrelated, 13);
        player.setItemInHand(InteractionHand.MAIN_HAND, unrelated);
        Arrow unattributed = new Arrow(level, player, new ItemStack(Items.ARROW), null);
        projectileDamage(unattributed, 2, "arrow without captured weapon");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
    }

    private void projectileDamage(AbstractArrow projectile, double expected, String label) {
        ServerLevel level = server.overworld();
        var target = EntityType.COW.create(level);
        require(target != null, "Damage target created");
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);
        target.setHealth(100);
        target.setAbsorptionAmount(0);
        target.setInvulnerable(false);
        float before = target.getHealth();
        require(target.hurt(level.damageSources().arrow(projectile, player), 2), "Projectile damage accepted: " + label);
        equal(expected, before - target.getHealth(), "Damage-event flat bonus and captured-weapon attribution: " + label);
        target.discard();
        projectile.discard();
    }

    private void apotheosisAffix() throws Exception {
        resetPlayer(player);
        double vanillaDamage = attackDamage(new ItemStack(Items.DIAMOND_SWORD));
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD));
        var source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        // Apotheosis returns 0 even on success, so the actual item components and attributes are the oracle.
        server.getCommands().getDispatcher().execute("apoth set_rarity apotheosis:common", source);
        server.getCommands().getDispatcher().execute("apoth affix apply apotheosis:melee/attribute/violent 1", source);
        ItemStack affixed = player.getMainHandItem().copy();
        CompoundTag affixComponents = namespacedComponents(affixed, "apotheosis:");
        require(!affixComponents.isEmpty(), "Real Apotheosis commands must create actual Apotheosis components");
        double affixedBaseDamage = attackDamage(affixed);
        require(affixedBaseDamage > vanillaDamage, "Real violent affix contributes its damage modifier");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        SimpleContainer slots = funded(affixed, 11);
        EnhancementData.setUnlocked(slots.getItem(0), true);
        EnhancementData.setStyle(slots.getItem(0), "aurora");
        EnhancementData.setCosmeticSeed(slots.getItem(0), 987654321L);

        ItemStack beforeUpgrade = slots.getItem(0).copy();
        require(EnhancementEngine.enhance(player, slots, rolls(0)).success(), "Affixed weapon can enhance to +12");
        require(affixComponents.equals(namespacedComponents(slots.getItem(0), "apotheosis:")), "Upgrade preserves actual affix/rarity components exactly");
        sameUnrelatedComponents(beforeUpgrade, slots.getItem(0), true);
        equal(affixedBaseDamage + 4, attackDamage(slots.getItem(0)), "Enhancement +4 composes with the real affix modifier");

        EnhancementData.setLevel(slots.getItem(0), 11);
        ItemStack beforeDowngrade = slots.getItem(0).copy();
        var failure = EnhancementEngine.enhance(player, slots, rolls(.999999, 0));
        require(failure.downgraded() && failure.newTier() == 10, "Affixed weapon follows exact downgrade rule");
        require(affixComponents.equals(namespacedComponents(slots.getItem(0), "apotheosis:")), "Downgrade preserves actual affix/rarity components exactly");
        sameUnrelatedComponents(beforeDowngrade, slots.getItem(0), false);
        equal(affixedBaseDamage + 2.5, attackDamage(slots.getItem(0)), "Downgrade updates enhancement amount while retaining real affix modifier");

        slots.setItem(3, new ItemStack(EnhancementForge.STYLE_PRISM.get(), 2));
        ItemStack beforeReroll = slots.getItem(0).copy();
        require(EnhancementEngine.reroll(player, slots, rolls(0)).success(), "Affixed weapon cosmetic reroll succeeds");
        ItemStack normalized = slots.getItem(0).copy();
        EnhancementData.setStyle(normalized, EnhancementData.style(beforeReroll));
        require(ItemStack.matches(beforeReroll, normalized), "Reroll changes only style even with real Apotheosis data");
        require(affixComponents.equals(namespacedComponents(slots.getItem(0), "apotheosis:")), "Reroll preserves actual affix/rarity components exactly");
    }

    private CompoundTag namespacedComponents(ItemStack stack, String namespace) {
        var saved = stack.save(server.registryAccess());
        require(saved instanceof CompoundTag, "Serialized item has compound structure");
        CompoundTag components = ((CompoundTag) saved).getCompound("components");
        CompoundTag selected = new CompoundTag();
        for (String key : components.getAllKeys()) if (key.startsWith(namespace)) selected.put(key, components.get(key).copy());
        return selected;
    }

    private void effectSchedule() {
        require(EffectSchedule.frame(6, 0, 0, "pearl", EffectSchedule.Mode.FULL).particles() == 0, "Below +7 has no particles");
        var seven = EffectSchedule.frame(7, 0, 0, "pearl", EffectSchedule.Mode.FULL);
        require(seven.shine() && seven.motes() > 0 && seven.sparks() == 0 && seven.auraPoints() == 0 && seven.arcPoints() == 0, "+7 basic shine/motes only");
        var twelve = EffectSchedule.frame(12, 0, 0, "pearl", EffectSchedule.Mode.FULL);
        require(twelve.sparks() > 0 && twelve.auraPoints() == 0 && twelve.arcPoints() == 0, "+12 adds sparks without +13 effects");
        var thirteen = EffectSchedule.frame(13, 0, 0, "pearl", EffectSchedule.Mode.FULL);
        require(thirteen.auraPoints() > 0 && thirteen.arcPoints() > 0, "+13 adds aura and arcs");
        for (String style : List.of("pearl", "rose", "moonstone", "starlight", "aurora")) {
            for (int tier = 7; tier <= 13; tier++) {
                int full = 0, reduced = 0;
                for (long tick = 0; tick < 720; tick++) {
                    var normal = EffectSchedule.frame(tier, tick, 0, style, EffectSchedule.Mode.FULL);
                    var quiet = EffectSchedule.frame(tier, tick, 0, style, EffectSchedule.Mode.REDUCED);
                    var off = EffectSchedule.frame(tier, tick, 0, style, EffectSchedule.Mode.OFF);
                    require(normal.particles() <= EffectSchedule.MAX_PARTICLES_PER_WEAPON_PER_TICK && quiet.particles() <= EffectSchedule.MAX_PARTICLES_PER_WEAPON_PER_TICK, "Per-weapon particle budget respected");
                    require(off.particles() == 0 && !off.shine(), "OFF disables all scheduled effects");
                    full += normal.particles(); reduced += quiet.particles();
                }
                require(reduced < full, "REDUCED produces fewer particles at tier " + tier + " style " + style);
            }
        }
    }

    private ItemStack decoratedSword() {
        ItemStack stack = new ItemStack(TEST_SWORD.get());
        stack.setDamageValue(31);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Verification: keep my name"));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("Unrelated lore line one"), Component.literal("Unrelated lore line two"))));
        stack.set(DataComponents.REPAIR_COST, 27);
        stack.set(PRESERVATION_MARKER.get(), "opaque external component: exact contents");
        CompoundTag external = new CompoundTag();
        external.putString("owner", "verification-owner");
        CompoundTag nested = new CompoundTag();
        nested.putIntArray("payload", new int[] {7, 11, 13});
        nested.putString("sentinel", "preserve unrelated namespaced data");
        external.put("othermod:state", nested);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(external));
        stack.enchant(enchantment(Enchantments.SHARPNESS), 9);
        stack.enchant(enchantment(Enchantments.UNBREAKING), 7);
        stack.enchant(enchantment(Enchantments.MENDING), 1);
        stack.enchant(enchantment(Enchantments.LOOTING), 1);
        stack.enchant(enchantment(Enchantments.FIRE_ASPECT), 1);
        stack.enchant(enchantment(Enchantments.KNOCKBACK), 1);
        EnhancementData.setUnlocked(stack, true);
        EnhancementData.setStyle(stack, "rose");
        EnhancementData.setCosmeticSeed(stack, 314159L);
        return stack;
    }

    private Holder<Enchantment> enchantment(net.minecraft.resources.ResourceKey<Enchantment> key) {
        return server.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key);
    }

    private Map<String, Integer> enchantments(ItemStack stack) {
        Map<String, Integer> result = new TreeMap<>();
        ItemEnchantments enchantments = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        for (Holder<Enchantment> holder : enchantments.keySet()) result.put(holder.unwrapKey().orElseThrow().location().toString(), enchantments.getLevel(holder));
        return result;
    }

    private static SimpleContainer funded(ItemStack weapon, int tier) {
        EnhancementData.setLevel(weapon, tier);
        SimpleContainer slots = new SimpleContainer(5);
        slots.setItem(0, weapon);
        slots.setItem(1, new ItemStack(tier < 6 ? Items.IRON_INGOT : EnhancementForge.FLUORITE.get(), 20));
        slots.setItem(2, new ItemStack(Items.LAPIS_LAZULI, 20));
        return slots;
    }

    private static void resetPlayer(ServerPlayer actor) {
        actor.getInventory().clearContent();
        actor.setGameMode(GameType.SURVIVAL);
        clearXp(actor);
        actor.giveExperiencePoints(10000);
    }

    private static void clearXp(ServerPlayer actor) {
        actor.experienceLevel = 0;
        actor.experienceProgress = 0;
        actor.totalExperience = 0;
    }

    private static List<ItemStack> snapshot(Container slots) {
        List<ItemStack> result = new ArrayList<>();
        for (int i = 0; i < slots.getContainerSize(); i++) result.add(slots.getItem(i).copy());
        return result;
    }

    private static void unchanged(List<ItemStack> before, Container after, long xp, ServerPlayer actor) {
        for (int i = 0; i < before.size(); i++) require(ItemStack.matches(before.get(i), after.getItem(i)), "Refused request changed slot " + i);
        require(xp == EnhancementEngine.availableXp(actor), "Refused request charged XP");
    }

    private void paidOnce(Container slots, long beforeXp, int xpCost) {
        require(slots.getItem(1).getCount() == 19 && slots.getItem(2).getCount() == 19, "Valid attempt charges exactly one material and lapis");
        require(EnhancementEngine.availableXp(player) == beforeXp - xpCost, "Valid attempt charges exact raw XP once");
    }

    private static void sameUnrelatedComponents(ItemStack before, ItemStack after, boolean permitEnchantChange) {
        CompoundTag beforeExternal = before.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        CompoundTag afterExternal = after.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        beforeExternal.remove(EnhancementData.KEY); afterExternal.remove(EnhancementData.KEY);
        require(beforeExternal.equals(afterExternal), "Unrelated custom data changed");
        ItemStack normalized = after.copy();
        normalized.set(DataComponents.CUSTOM_DATA, before.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY));
        if (permitEnchantChange) normalized.set(DataComponents.ENCHANTMENTS, before.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
        require(ItemStack.matches(before, normalized), "An unrelated component, item identity, name, lore, durability, or repair cost changed");
    }

    private static double attackDamage(ItemStack stack) {
        return stack.getAttributeModifiers().modifiers().stream()
                .filter(e -> e.attribute().equals(Attributes.ATTACK_DAMAGE) && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE)
                .mapToDouble(e -> e.modifier().amount()).sum();
    }

    /** Scripted probability draws; all other RNG calls delegate to a stable seeded real RandomSource. */
    private static RandomSource rolls(double... values) {
        RandomSource delegate = RandomSource.create(12345);
        AtomicInteger cursor = new AtomicInteger();
        return (RandomSource) Proxy.newProxyInstance(RandomSource.class.getClassLoader(), new Class<?>[] {RandomSource.class}, (proxy, method, args) -> {
            if (method.getName().equals("nextDouble")) return values[Math.min(cursor.getAndIncrement(), values.length - 1)];
            if (method.getName().equals("nextFloat")) return (float) values[Math.min(cursor.getAndIncrement(), values.length - 1)];
            return method.invoke(delegate, args);
        });
    }

    private void runCase(String name, CheckedAction action) {
        try {
            action.run();
            JsonObject result = new JsonObject();
            result.addProperty("name", name); result.addProperty("status", "PASS");
            cases.add(result);
            System.out.println("ENHANCEMENTFORGE_CASE_PASS " + name);
        } catch (Throwable failure) {
            recordFailure(name, failure);
        }
    }

    private void recordFailure(String name, Throwable failure) {
        failures++;
        JsonObject result = new JsonObject();
        result.addProperty("name", name); result.addProperty("status", "FAIL");
        result.addProperty("error", failure.toString());
        StringWriter trace = new StringWriter(); failure.printStackTrace(new PrintWriter(trace));
        result.addProperty("trace", trace.toString()); cases.add(result);
        System.err.println("ENHANCEMENTFORGE_CASE_FAIL " + name + " " + failure);
        failure.printStackTrace();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void equal(double expected, double actual, String message) {
        require(Math.abs(expected - actual) <= 1.0e-8, message + ": expected " + expected + ", actual " + actual);
    }

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MOD_ID, path); }
    @FunctionalInterface private interface CheckedAction { void run() throws Exception; }

    /**
     * NeoForge's FakePlayer deliberately disables openMenu. The adapter accepts
     * the actual block-supplied MenuProvider and creates its real server menu;
     * it does not emulate a client or assert network packet transport.
     */
    private static final class MenuPlayer extends FakePlayer {
        private int openedMenus;
        private MenuPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.fromString("b9967559-2bbd-4b36-8bfa-bfd4905e729f"), "ForgeVerifier"));
        }
        @Override
        public OptionalInt openMenu(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> extraDataWriter) {
            if (provider == null) return OptionalInt.empty();
            AbstractContainerMenu menu = provider.createMenu(++openedMenus, getInventory(), this);
            if (menu == null) return OptionalInt.empty();
            containerMenu = menu;
            return OptionalInt.of(menu.containerId);
        }
    }
}
