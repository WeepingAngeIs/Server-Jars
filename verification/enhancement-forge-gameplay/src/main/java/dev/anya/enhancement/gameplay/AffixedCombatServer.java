package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.config.EnhancementConfig;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.core.EnhancementEngine;
import dev.anya.enhancement.menu.ForgeMenu;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Real normal melee before and after one native safe upgrade, with Apotheosis Haven activated. */
final class AffixedCombatServer {
    private static final BlockPos FORGE = new BlockPos(2, 240, 1);
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<ItemStack> expectedInputs = new ArrayList<>();
    private final List<Map<String, Object>> hits = new ArrayList<>();
    private net.minecraft.world.entity.animal.Cow target;
    private String hitCase = "before";
    private int attackEvents, hitEvents;
    private float incomingRaw, incomingFinal, healthBeforeHit;
    private double equippedDamage, expectedVanillaDamage;
    private Map<String, Object> targetBaseline, currentHit;
    private boolean hitComplete;
    private MinecraftServer server;
    private ServerPlayer player;
    private ItemStack beforeWeapon;
    private String stage = "WAIT_CLIENT";
    private int stageTick, firstMenuId, consumedQuote;
    private long xpBefore;
    private boolean finished;

    AffixedCombatServer() {
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::attack);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.HIGHEST, this::incomingFirst);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, this::incomingLast);
        NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, this::damaged);
        if (FMLEnvironment.dist == Dist.CLIENT) AffixedCombatClient.install();
    }

    private void started(ServerStartedEvent event) {
        if (!"server".equals(System.getProperty("enhancementforge.fixtureRole"))) return;
        server = event.getServer();
        try {
            report.put("provenance", provenance());
            report.put("startedAt", Instant.now().toString());
            var runtime = new LinkedHashMap<String, Object>();
            report.put("runtimeIdentity", runtime);
            VerificationRuntimeIdentity.verify(runtime, false);
            require(server.isDedicatedServer() && server.getPlayerList().getOps().getUserList().length == 0,
                    "Requires the approved disposable dedicated fixture with no operators");
            require(EnhancementConfig.tier(1).successChance() == 1 && EnhancementConfig.tier(1).damageBonus() == .1,
                    "Existing safe +1 defaults must remain unchanged");
            var level = server.overworld();
            server.setDifficulty(Difficulty.NORMAL, true);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            level.setDayTime(6000);
            level.setWeatherParameters(60000, 0, false, false);
            for (int x = -12; x <= 12; x++) for (int z = -10; z <= 24; z++)
                level.setBlockAndUpdate(new BlockPos(x, 239, z),
                        ((x + z) % 2 == 0 ? Blocks.SMOOTH_STONE : Blocks.POLISHED_ANDESITE).defaultBlockState());
            for (int y = 240; y <= 243; y++) {
                level.setBlockAndUpdate(new BlockPos(-3, y, 4), Blocks.CYAN_CONCRETE.defaultBlockState());
                level.setBlockAndUpdate(new BlockPos(3, y, 4), Blocks.PINK_CONCRETE.defaultBlockState());
            }
            level.setBlockAndUpdate(FORGE, EnhancementForge.FORGE_BLOCK.get().defaultBlockState());
            transition("WAIT_CLIENT");
            write(OUT.resolve("SERVER_READY.json"), Map.of("status", "READY", "phase", PHASE));
        } catch (Throwable failure) { fail(failure); }
    }

    private void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (server == null || !(event.getEntity() instanceof ServerPlayer joined)) return;
        try {
            require(player == null && joined.getGameProfile().getName().equals("ForgeGameplay"), "Unexpected fixture client");
            player = joined;
            ordinaryPlayer();
            player.connection.teleport(.5, 240, .5, 0, 20);
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.giveExperiencePoints(1000);
            xpBefore = EnhancementEngine.availableXp(player);
            report.put("ordinaryPlayer", Map.of("operator", false, "gameMode", "survival",
                    "connection", "Actual rendered loopback multiplayer client"));
        } catch (Throwable failure) { fail(failure); }
    }

    private void prepare() throws Exception {
        ordinaryPlayer();
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        var sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.setDamageValue(7);
        sword.enchant(server.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.UNBREAKING), 2);
        var marker = new CompoundTag();
        marker.putString("disposable_fixture_marker", "already-affixed-upgrade");
        sword.set(DataComponents.CUSTOM_DATA, CustomData.of(marker));
        player.setItemInHand(InteractionHand.MAIN_HAND, sword);
        // Only fixture creation uses the dependency's official commands; the player remains non-OP.
        var source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
        server.getCommands().getDispatcher().execute("apoth set_rarity apotheosis:common", source);
        server.getCommands().getDispatcher().execute("apoth affix apply apotheosis:melee/attribute/violent 1", source);
        sword = player.getMainHandItem().copy();
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Affixed boundary fixture"));
        require(apothComponents(sword).toString().contains("melee/attribute/violent"), "Actual Violent affix was not created");
        require(attackDamage(sword) > attackDamage(new ItemStack(Items.DIAMOND_SWORD)), "Affix contributes no real damage modifier");
        EnhancementData.setLevel(sword, 0);
        EnhancementData.setStyle(sword, "aurora");
        EnhancementData.setCosmeticSeed(sword, 271828182L);
        player.setItemInHand(InteractionHand.MAIN_HAND, sword);
        expectedInputs.add(sword);
        expectedInputs.add(new ItemStack(Items.IRON_INGOT, 64));
        expectedInputs.add(new ItemStack(Items.LAPIS_LAZULI, 64));
        expectedInputs.add(new ItemStack(Items.QUARTZ, 4));
        expectedInputs.add(new ItemStack(Items.NETHER_STAR, 2));
        for (int i = 1; i < expectedInputs.size(); i++) player.getInventory().setItem(8 + i, expectedInputs.get(i).copy());
        if (!(Boolean) tierState(player).get("unlocked"))
            server.getCommands().getDispatcher().execute("advancement grant ForgeGameplay only apotheosis:progression/haven", source);
        server.getCommands().getDispatcher().execute("apoth set_world_tier ForgeGameplay haven", source);
        player.getStats().sendStats(player);
        requireActiveTier(player);
        report.put("activation", Map.of("method", "Official 8.9.0 set_world_tier command during approved synthetic setup, with the Haven advancement unlocked; player remains non-OP", "serverState", tierState(player)));
        player.containerMenu.broadcastChanges();
        report.put("fixtureSetup", "Approved common Violent damaged Unbreaking II diamond sword; original +0 to +1 defaults and natural enchantment roll; two matched fresh unarmored cows; no forced damage, attack, RNG, critical chance or config changes");
        beginHit("before");
    }

    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1200), "Timed out in " + stage);
            var control = read(OUT.resolve("control.json")); String action = text(control, "action");
            require(!action.equals("client_failed"), "Client failed: " + text(control, "reason"));
            if (stage.equals("WAIT_CLIENT") && player != null && action.equals("ready")) prepare();
            else if (stage.equals("AIM") && hitComplete) {
                require(attackEvents == 1 && hitEvents == 1, "Expected one actual native attack and damage event");
                hits.add(currentHit); transition("HIT");
            } else if (stage.equals("HIT") && action.equals(hitCase + "_hit_captured")) {
                require(attackEvents == 1 && hitEvents == 1, "Duplicate melee hit");
                target.discard(); target = null;
                if (hitCase.equals("before")) {
                    expectedInputs.set(0, player.getMainHandItem().copy());
                    beforeWeapon = player.getMainHandItem().copy();
                    transition("OPEN");
                } else {
                    verifyComparison(); report.put("status", "PASS"); report.put("caseCount", 1);
                    report.put("caseName", "activated_apotheosis_affix_normal_melee_before_after_native_safe_upgrade");
                    report.put("hits", hits); report.put("finishedAt", Instant.now().toString());
                    report.put("scope", "One ordinary non-OP Survival weapon, two native attack-key hits, one native +0 to +1 forge upgrade; fresh matched target per hit; existing chance-driven enchantments and critical strikes observed without overrides");
                    write(OUT.resolve("server-result.json"), report); transition("DISCONNECT");
                }
            } else if (stage.equals("OPEN") && player.containerMenu instanceof ForgeMenu menu) {
                firstMenuId = menu.containerId; transition("LOAD");
            } else if (stage.equals("LOAD") && action.equals("inputs_loaded") && player.containerMenu instanceof ForgeMenu menu) {
                for (int i = 0; i < 5; i++) require(ItemStack.matches(expectedInputs.get(i), menu.inputs().getItem(i)), "Native transfer changed input " + i);
                require(menu.getCarried().isEmpty() && EnhancementEngine.availableXp(player) == xpBefore, "Transfer changed XP or cursor");
                require(menu.value(0) == 0 && menu.value(1) == 1 && menu.decimal(2) == 1 && menu.decimal(4) == 0
                        && menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 1 && menu.decimal(12) == .1 && menu.value(10) == 1,
                        "Original safe +1 quote changed");
                consumedQuote = menu.quoteRevision();
                report.put("displayedQuote", Map.of("fromTier", 0, "targetTier", 1, "successChance", 1,
                        "iron", 1, "lapis", 1, "xpPoints", 1, "optionalQuartz", 1, "damageBonus", .1));
                transition("FORGE_READY");
            } else if (stage.equals("FORGE_READY") && player.containerMenu instanceof ForgeMenu menu
                    && EnhancementData.level(menu.inputs().getItem(0)) == 1 && menu.quoteRevision() != consumedQuote) {
                verifyUpgrade(menu); transition("UPGRADED");
            } else if (stage.equals("UPGRADED") && action.equals("weapon_retrieved") && !(player.containerMenu instanceof ForgeMenu)) {
                require(EnhancementData.level(player.getMainHandItem()) == 1 && EnhancementEngine.availableXp(player) == xpBefore - 1,
                        "Native pickup did not equip the actual upgraded weapon");
                require(apothComponents(beforeWeapon).equals(apothComponents(player.getMainHandItem())), "Native pickup lost the affix");
                beginHit("after");
            } else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true); report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report); finished = true; server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }
    private void beginHit(String which) throws Exception {
        hitCase = which; attackEvents = hitEvents = 0; hitComplete = false;
        incomingRaw = incomingFinal = Float.NaN; currentHit = null;
        ordinaryPlayer(); requireActiveTier(player);
        player.connection.teleport(.5, 240, .5, 0, 0); player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO); player.fallDistance = 0;
        target = net.minecraft.world.entity.EntityType.COW.create(server.overworld());
        require(target != null, "Cannot create the approved vanilla matched target");
        target.setPos(.5, 240, 3); target.setNoAi(true); target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0); target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1); target.setHealth(1000);
        target.setCustomName(Component.literal(which + " | matched target")); target.setCustomNameVisible(true);
        server.overworld().addFreshEntity(target);
        targetBaseline = Map.of("entity", "minecraft:cow", "health", target.getHealth(), "maxHealth", target.getMaxHealth(),
                "armor", target.getAttributeValue(Attributes.ARMOR), "toughness", target.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                "knockbackResistance", target.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), "effects", target.getActiveEffects().size());
        require(target.getHealth() == 1000 && target.getArmorValue() == 0 && target.getActiveEffects().isEmpty(), "Target differs from the matched unarmored fixture");
        transition("AIM");
    }
    private void attack(net.neoforged.neoforge.event.entity.player.AttackEntityEvent event) {
        if (server == null || finished || event.getEntity() != player || event.getTarget() != target) return;
        try {
            require(stage.equals("AIM") && !hitComplete, "Attack outside the single planned native hit");
            require(++attackEvents == 1 && server.getTickCount() - stageTick >= 30, "Premature or repeated attack");
            ordinaryPlayer(); requireActiveTier(player);
            require(player.onGround() && !player.isSprinting() && player.fallDistance == 0
                    && player.getAttackStrengthScale(.5F) >= .999F, "Requires a stationary fully charged non-jumping native attack");
            int tier = hitCase.equals("before") ? 0 : 1;
            require(EnhancementData.level(player.getMainHandItem()) == tier, "Wrong actual attacking weapon tier");
            equippedDamage = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            require(Math.abs(equippedDamage - (tier == 0 ? 10 : 10.1)) < .000001, "Actual equipped attribute lost the +3 Violent affix or enhancement");
            expectedVanillaDamage = EnchantmentHelper.modifyDamage(server.overworld(), player.getMainHandItem(), target,
                    player.damageSources().playerAttack(player), (float) equippedDamage);
            currentHit = new LinkedHashMap<>(); currentHit.put("phase", hitCase); currentHit.put("tier", tier);
            currentHit.put("targetBaseline", targetBaseline); currentHit.put("activeWorldTier", tierState(player));
            currentHit.put("equippedAttackDamage", equippedDamage); currentHit.put("expectedVanillaDamageWithEnchantments", expectedVanillaDamage);
            currentHit.put("enchantmentDamageContribution", expectedVanillaDamage - equippedDamage);
            currentHit.put("enchantments", enchantments(player.getMainHandItem()));
            currentHit.put("attributeModifiers", CosmeticModeServer.modifiers(player.getMainHandItem()));
            currentHit.put("apotheosisComponentsSha256", hash(apothComponents(player.getMainHandItem()).toString()));
            currentHit.put("fullyCharged", true); currentHit.put("onGround", true); currentHit.put("sprinting", false);
        } catch (Throwable failure) { fail(failure); }
    }
    private boolean ownHit(net.minecraft.world.entity.LivingEntity entity, net.minecraft.world.damagesource.DamageSource source) {
        return server != null && !finished && target != null && entity == target && source.getEntity() == player && source.getDirectEntity() == player;
    }
    private void incomingFirst(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (!ownHit(event.getEntity(), event.getSource())) return;
        try {
            require(attackEvents == 1 && !hitComplete, "Damage without the planned native attack");
            require(++hitEvents == 1, "Repeated physical damage event");
            incomingRaw = event.getAmount(); healthBeforeHit = target.getHealth();
            require(Math.abs(incomingRaw - expectedVanillaDamage) < .001, "Actual native damage does not match equipped weapon and registry enchantments");
        } catch (Throwable failure) { fail(failure); }
    }
    private void incomingLast(net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent event) {
        if (ownHit(event.getEntity(), event.getSource())) incomingFinal = event.getAmount();
    }
    private void damaged(net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) {
        if (!ownHit(event.getEntity(), event.getSource())) return;
        try {
            require(!hitComplete && currentHit != null && hitEvents == 1 && Float.isFinite(incomingRaw) && Float.isFinite(incomingFinal), "Missing real hit observations");
            float healthAfter = target.getHealth(), loss = healthBeforeHit - healthAfter;
            require(event.getNewDamage() > 0 && Math.abs(loss - event.getNewDamage()) < .001
                    && Math.abs(incomingFinal - event.getNewDamage()) < .001, "Actual target health loss differs from completed damage");
            currentHit.put("incomingBeforeApothicCrit", incomingRaw); currentHit.put("incomingAfterApothicCrit", incomingFinal);
            currentHit.put("observedCritMultiplier", incomingFinal / incomingRaw);
            currentHit.put("finalDamage", event.getNewDamage()); currentHit.put("healthBefore", healthBeforeHit);
            currentHit.put("healthAfter", healthAfter); currentHit.put("healthLoss", loss); currentHit.put("status", "PASS");
            target.setCustomName(Component.literal(hitCase + " +" + EnhancementData.level(player.getMainHandItem()) + " | " + ForgeMenu.number(healthAfter) + " / 1000 HP"));
            hitComplete = true;
        } catch (Throwable failure) { fail(failure); }
    }
    private void verifyUpgrade(ForgeMenu menu) throws Exception {
        ordinaryPlayer(); requireActiveTier(player); var after = menu.inputs().getItem(0);
        require(menu.containerId == firstMenuId && menu.getCarried().isEmpty() && EnhancementData.level(after) == 1 && after.getCount() == 1, "Wrong actual upgrade result");
        require(apothComponents(beforeWeapon).equals(apothComponents(after)) && foreignModifiers(beforeWeapon).equals(foreignModifiers(after)), "Native upgrade changed existing affix attributes");
        var oldEnchantments = EnchantmentHelper.getEnchantmentsForCrafting(beforeWeapon);
        var nextEnchantments = EnchantmentHelper.getEnchantmentsForCrafting(after);
        for (var enchantment : oldEnchantments.keySet()) require(nextEnchantments.getLevel(enchantment) >= oldEnchantments.getLevel(enchantment), "An existing enchantment was reduced");
        ItemStack normalized = after.copy(); normalized.set(DataComponents.CUSTOM_DATA, beforeWeapon.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY));
        normalized.set(DataComponents.ENCHANTMENTS, beforeWeapon.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
        require(ItemStack.matches(beforeWeapon, normalized), "Upgrade changed unrelated item components");
        require(EnhancementData.style(beforeWeapon).equals(EnhancementData.style(after)) && EnhancementData.cosmeticSeed(beforeWeapon) == EnhancementData.cosmeticSeed(after), "Upgrade changed cosmetic identity");
        require(menu.inputs().getItem(1).getCount() == 63 && menu.inputs().getItem(2).getCount() == 63
                && menu.inputs().getItem(3).getCount() == 3 && menu.inputs().getItem(4).getCount() == 2
                && EnhancementEngine.availableXp(player) == xpBefore - 1, "Native upgrade did not charge exactly one original cost");
        report.put("nativeUpgrade", Map.of("status", "PASS", "oldTier", 0, "newTier", 1,
                "charged", Map.of("iron", 1, "lapis", 1, "quartz", 1, "xpPoints", 1, "netherStars", 0),
                "enchantmentsBefore", enchantments(beforeWeapon), "enchantmentsAfter", enchantments(after),
                "existingAffixAndModifiersRetained", true, "allUnrelatedComponentsRetained", true));
    }
    private void verifyComparison() {
        require(hits.size() == 2, "Expected exactly two matched native melee hits");
        var first = hits.get(0); var second = hits.get(1);
        require(first.get("targetBaseline").equals(second.get("targetBaseline")), "Targets were not matched");
        require(first.get("apotheosisComponentsSha256").equals(second.get("apotheosisComponentsSha256")), "Actual attacking affix changed");
        double attributeDelta = ((Number) second.get("equippedAttackDamage")).doubleValue() - ((Number) first.get("equippedAttackDamage")).doubleValue();
        double rawDelta = ((Number) second.get("incomingBeforeApothicCrit")).doubleValue() - ((Number) first.get("incomingBeforeApothicCrit")).doubleValue();
        double enchantDelta = ((Number) second.get("enchantmentDamageContribution")).doubleValue() - ((Number) first.get("enchantmentDamageContribution")).doubleValue();
        require(Math.abs(attributeDelta - .1) < .000001 && Math.abs(rawDelta - enchantDelta - .1) < .001, "Native melee did not retain the affix plus the intended safe-tier bonus");
        report.put("comparison", Map.of("status", "PASS", "sameTargetConditions", true, "equippedAttributeIncrease", attributeDelta,
                "nativeDamageIncreaseBeforeCrit", rawDelta, "naturalEnchantmentDamageIncrease", enchantDelta,
                "enhancementDamageIncreaseAfterAccountingForEnchantments", rawDelta - enchantDelta,
                "criticalStrikePolicy", "Unchanged; actual incoming before/after HIGH-priority ApothicAttributes critical-strike handler and completed health loss recorded"));
    }
    static Map<String, Object> tierState(net.minecraft.world.entity.player.Player player) throws Exception {
        Class<?> type = Class.forName("dev.shadowsoffire.apotheosis.tiers.WorldTier");
        Object tier = type.getMethod("getTier", net.minecraft.world.entity.player.Player.class).invoke(null, player);
        boolean tutorial = (Boolean) type.getMethod("isTutorialActive", net.minecraft.world.entity.player.Player.class).invoke(null, player);
        boolean unlocked = (Boolean) type.getMethod("isUnlocked", net.minecraft.world.entity.player.Player.class, type).invoke(null, player, tier);
        return Map.of("tier", tier.toString(), "tutorialActive", tutorial, "unlocked", unlocked);
    }
    static void requireActiveTier(net.minecraft.world.entity.player.Player player) throws Exception {
        var state = tierState(player);
        require(state.get("tier").equals("HAVEN") && state.get("tutorialActive").equals(false) && state.get("unlocked").equals(true), "Apotheosis Haven must be unlocked and activated");
    }
    private static Map<String, Integer> enchantments(ItemStack stack) {
        var result = new java.util.TreeMap<String, Integer>(); var entries = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        for (var holder : entries.keySet()) result.put(holder.unwrapKey().orElseThrow().location().toString(), entries.getLevel(holder));
        return result;
    }
    private CompoundTag apothComponents(ItemStack stack) {
        var all = ((CompoundTag) stack.save(server.registryAccess())).getCompound("components");
        var result = new CompoundTag();
        for (String key : all.getAllKeys()) if (key.startsWith("apotheosis:")) result.put(key, all.get(key).copy());
        return result;
    }
    private static List<String> foreignModifiers(ItemStack stack) {
        var result = new ArrayList<String>();
        for (var entry : stack.getAttributeModifiers().modifiers()) {
            var modifier = entry.modifier();
            if (!modifier.id().equals(EnhancementForge.DAMAGE_ID))
                result.add(entry.attribute().unwrapKey().orElseThrow().location() + "|" + modifier.id() + "|"
                        + modifier.operation() + "|" + modifier.amount() + "|" + entry.slot());
        }
        Collections.sort(result);
        return result;
    }
    private static double attackDamage(ItemStack stack) {
        return stack.getAttributeModifiers().modifiers().stream()
                .filter(e -> e.attribute().equals(Attributes.ATTACK_DAMAGE) && e.modifier().operation() == AttributeModifier.Operation.ADD_VALUE)
                .mapToDouble(e -> e.modifier().amount()).sum();
    }
    private void ordinaryPlayer() {
        require(player != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !player.hasPermissions(1) && !player.getAbilities().instabuild && !player.getAbilities().invulnerable,
                "Requires ordinary non-OP Survival");
    }
    private void transition(String next) throws Exception {
        stage = next; stageTick = server.getTickCount();
        write(OUT.resolve("state.json"), Map.of("stage", stage, "caseId", "activated-affixed-combat", "hitCase", hitCase, "targetId", target == null ? -1 : target.getId()));
        System.out.println("AFFIXED_COMBAT_STAGE " + stage);
    }
    private void fail(Throwable failure) {
        if (finished) return;
        finished = true; failure.printStackTrace();
        report.put("status", "FAIL"); report.put("stage", stage); report.put("failure", failure.toString());
        try {
            write(OUT.resolve("server-result.json"), report);
            write(OUT.resolve("state.json"), Map.of("stage", "FAIL", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (server != null) server.halt(false);
    }
}
