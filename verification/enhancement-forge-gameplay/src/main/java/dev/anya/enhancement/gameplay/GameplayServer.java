package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;
import com.google.gson.JsonObject;
import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.config.EnhancementConfig;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.menu.ForgeMenu;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Disposable harness only. The candidate mod is an external, hash-verified production JAR. */
@Mod("enhancementforge_gameplay_verify")
public final class GameplayServer {
    private record Shot(String id, Item item, int tier, boolean affix) {}
    private final List<Shot> shots = new ArrayList<>();
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<Map<String, Object>> results = new ArrayList<>();
    private MinecraftServer server;
    private ServerPlayer player;
    private Cow target;
    private AbstractArrow projectile;
    private Shot shot;
    private String stage = "WAIT_CLIENT";
    private int index, stageTick, spawnTick;
    private boolean finished, incomingSeen;
    private float incomingBefore, incomingAfter;
    private Vec3 launchPosition;
    private double launchArrowAttribute;
    private ItemStack beforeReroll;
    private int xpBeforeReroll, quoteBefore;
    private static final BlockPos FORGE = new BlockPos(2, 240, 1);

    public GameplayServer() {
        if (PHASE.equals("affixed-combat")) {
            new AffixedCombatServer();
            return;
        }
        if (PHASE.equals("safe-tier-guard")) {
            new SafeTierGuardServer();
            return;
        }
        if (PHASE.equals("cosmetic-modes")) {
            new CosmeticModeServer();
            return;
        }
        if (PHASE.equals("affixed-upgrade")) {
            new AffixedUpgradeServer();
            return;
        }
        if (PHASE.equals("ui-compact") || PHASE.equals("ui-visual")) {
            new CompactUiServer();
            return;
        }
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::projectileJoined);
        // Apotheosis/Attributes load before this harness. HIGH observes their critical-strike handling,
        // then Enhancement Forge's NORMAL listener adds its flat bonus. This harness never sets damage.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, this::incomingBeforeEnhancement);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::incomingAfterEnhancement);
        if (FMLEnvironment.dist == Dist.CLIENT) GameplayClient.install();
    }

    private void started(ServerStartedEvent event) {
        if (!System.getProperty("enhancementforge.fixtureRole").equals("server")) return;
        server = event.getServer();
        try {
            report.put("provenance", provenance());
            report.put("startedAt", Instant.now().toString());
            var runtime = new LinkedHashMap<String, Object>();
            report.put("runtimeIdentity", runtime);
            VerificationRuntimeIdentity.verify(runtime, false);
            require(server.isDedicatedServer(), "A real dedicated server is required");
            require(server.getPlayerList().getOps().getUserList().length == 0, "Disposable fixture must have no operators");
            require(EnhancementConfig.tier(12).damageBonus() == 4 && EnhancementConfig.tier(13).damageBonus() == 10,
                    "Approved damage settings changed");
            report.put("fixture", "New public-code-only arena; real unprivileged Survival client; no FakePlayer and no direct hurt calls");
            if (PHASE.equals("initial")) {
                for (Item item : List.of(Items.BOW, Items.CROSSBOW)) {
                    String name = BuiltInRegistries.ITEM.getKey(item).getPath();
                    for (int tier : List.of(0, 12, 13)) shots.add(new Shot(name + "-plus" + tier, item, tier, false));
                }
                shots.add(new Shot("trident-plus0", Items.TRIDENT, 0, false));
                shots.add(new Shot("trident-plus13", Items.TRIDENT, 13, false));
                shots.add(new Shot("apotheosis-bow-plus0", Items.BOW, 0, true));
                shots.add(new Shot("apotheosis-bow-plus13", Items.BOW, 13, true));
                makeArena();
            } else shots.add(new Shot("persisted-apotheosis-bow-plus13", Items.BOW, 13, true));
            transition("WAIT_CLIENT");
            write(OUT.resolve("SERVER_READY.json"), Map.of("status", "READY", "phase", PHASE));
        } catch (Throwable failure) { fail(failure); }
    }

    private void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (server == null || !(event.getEntity() instanceof ServerPlayer joined)) return;
        try {
            require(joined.getGameProfile().getName().equals("ForgeGameplay"), "Unexpected player in disposable fixture");
            require(player == null, "Only the one real fixture client may connect");
            player = joined;
            requireOrdinaryPlayer();
            if (PHASE.equals("initial")) {
                player.connection.teleport(0.5, 240, 0.5, 0, 1);
                player.setHealth(player.getMaxHealth());
                player.getFoodData().setFoodLevel(20);
                player.giveExperiencePoints(1000);
            } else verifyPersistedInventory();
            report.put("ordinaryPlayer", Map.of("gameMode", player.gameMode.getGameModeForPlayer().getName(),
                    "operator", false, "permissionLevelAtLeastOne", player.hasPermissions(1),
                    "creative", player.getAbilities().instabuild, "invulnerable", player.getAbilities().invulnerable,
                    "clientConnection", "actual loopback multiplayer connection"));
            transition("WAIT_CLIENT");
        } catch (Throwable failure) { fail(failure); }
    }

    private void makeArena() {
        var level = server.overworld();
        server.setDifficulty(Difficulty.NORMAL, true);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.setDayTime(6000);
        level.setWeatherParameters(60000, 0, false, false);
        for (int x = -5; x <= 5; x++) for (int z = -4; z <= 25; z++) {
            level.setBlockAndUpdate(new BlockPos(x, 239, z), Blocks.SMOOTH_STONE.defaultBlockState());
            if (x == -5 || x == 5 || z == 25) for (int y = 240; y <= 244; y++)
                level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        }
        level.setBlockAndUpdate(FORGE, EnhancementForge.FORGE_BLOCK.get().defaultBlockState());
    }

    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1000), "Timed out in " + stage + " / " + (shot == null ? "join" : shot.id));
            if ((stage.equals("AIM") || stage.equals("FLYING")) && target != null)
                require(!target.isRemoved() && target.isAlive(), "Disposable target disappeared before the real projectile hit");
            JsonObject control = read(OUT.resolve("control.json"));
            if (text(control, "action").equals("client_failed")) throw new AssertionError("Client reported failure: " + text(control, "reason"));
            if (stage.equals("WAIT_CLIENT") && player != null && text(control, "action").equals("ready")) beginShot();
            else if (stage.equals("FLYING") && target.getHealth() < 999.99F) finishHit();
            else if (stage.equals("HIT") && text(control, "action").equals("hit_captured") && text(control, "caseId").equals(shot.id)) {
                if (target != null) target.discard();
                if (projectile != null) projectile.discard();
                if (++index < shots.size()) beginShot();
                else if (PHASE.equals("initial")) prepareForge();
                else complete();
            } else if (stage.equals("FORGE_OPEN") && player.containerMenu instanceof ForgeMenu) transition("FORGE_LOAD");
            else if (stage.equals("FORGE_LOAD") && player.containerMenu instanceof ForgeMenu menu
                    && EnhancementData.level(menu.inputs().getItem(0)) == 13
                    && menu.inputs().getItem(3).getCount() == 2
                    && menu.inputs().getItem(1).getCount() == 64 && menu.inputs().getItem(2).getCount() == 64) {
                beforeReroll = menu.inputs().getItem(0).copy();
                xpBeforeReroll = menu.value(16);
                quoteBefore = menu.quoteRevision();
                require(!apothComponents(beforeReroll).isEmpty(), "Actual inserted bow lost its Apotheosis affix");
                transition("FORGE_REROLL");
            } else if (stage.equals("FORGE_REROLL") && player.containerMenu instanceof ForgeMenu menu
                    && menu.inputs().getItem(3).getCount() == 1 && menu.quoteRevision() != quoteBefore) {
                ItemStack after = menu.inputs().getItem(0);
                ItemStack normalized = after.copy();
                EnhancementData.setStyle(normalized, EnhancementData.style(beforeReroll));
                require(ItemStack.matches(normalized, beforeReroll), "Real Apotheosis forge reroll changed non-cosmetic components");
                require(menu.value(16) == xpBeforeReroll && menu.inputs().getItem(1).getCount() == 64
                        && menu.inputs().getItem(2).getCount() == 64, "Reroll charged XP or enhancement materials");
                require(apothComponents(beforeReroll).equals(apothComponents(after)), "Reroll changed real affix components");
                report.put("actualApotheosisForgeReroll", Map.of("status", "PASS", "styleBefore", EnhancementData.style(beforeReroll),
                        "styleAfter", EnhancementData.style(after), "prismsConsumed", 1, "otherComponentsUnchanged", true,
                        "xpAndEnhancementMaterialsUnchanged", true, "normalClientSlotTransfers", true));
                transition("FORGE_AFTER");
            } else if (stage.equals("FORGE_AFTER") && !(player.containerMenu instanceof ForgeMenu)
                    && text(control, "action").equals("forge_closed")) {
                saveCheckpoint();
                transition("PERSIST_READY");
            } else if (stage.equals("PERSIST_READY") && text(control, "action").equals("persistence_captured")) complete();
            else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true);
                report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report);
                finished = true;
                server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }

    private void beginShot() throws Exception {
        shot = shots.get(index);
        projectile = null;
        incomingSeen = false;
        incomingBefore = incomingAfter = Float.NaN;
        requireOrdinaryPlayer();
        if (PHASE.equals("initial")) {
            player.getInventory().clearContent();
            player.getInventory().selected = 0;
            player.setItemInHand(InteractionHand.MAIN_HAND, makeWeapon(shot.item, shot.tier, shot.affix));
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 64));
        } else {
            int slot = findPersistedBow();
            require(slot >= 0 && slot < 9, "Persisted bow is not in the hotbar");
            player.getInventory().selected = slot;
            require(player.getOffhandItem().is(Items.ARROW), "Saved ammunition did not persist");
        }
        ItemStack replacement = new ItemStack(Items.DIAMOND_SWORD);
        if (shot.tier == 0) EnhancementData.setLevel(replacement, 13);
        player.getInventory().setItem(8, replacement);
        player.connection.teleport(0.5, 240, 0.5, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.containerMenu.broadcastChanges();
        target = EntityType.COW.create(server.overworld());
        require(target != null, "Could not create disposable target");
        target.setPos(0.5, 240, 18.5);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(1000);
        target.setCustomName(Component.literal(shot.id + " | target"));
        target.setCustomNameVisible(true);
        server.overworld().addFreshEntity(target);
        transition("AIM");
    }

    private ItemStack makeWeapon(Item item, int tier, boolean affix) throws Exception {
        ItemStack stack = new ItemStack(item);
        if (affix) {
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
            // Fixture setup only: commands create authentic affix components without granting the player OP.
            server.getCommands().getDispatcher().execute("apoth set_rarity apotheosis:common", source);
            server.getCommands().getDispatcher().execute("apoth affix apply apotheosis:ranged/attribute/elven 1", source);
            stack = player.getMainHandItem().copy();
            require(apothComponents(stack).toString().contains("ranged/attribute/elven"), "Official Elven bow affix was not created");
            stack.enchant(server.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.POWER), 2);
        }
        if (tier > 0) {
            EnhancementData.setLevel(stack, tier);
            EnhancementData.setUnlocked(stack, true);
            EnhancementData.setStyle(stack, "aurora");
            EnhancementData.setCosmeticSeed(stack, 314159265L);
        }
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(affix ? "Elven Fluorite Bow" : "Fluorite " + BuiltInRegistries.ITEM.getKey(item).getPath()));
        stack.setDamageValue(7);
        return stack;
    }

    private void projectileJoined(EntityJoinLevelEvent event) {
        if (server == null || event.getLevel().isClientSide || !stage.equals("AIM")
                || !(event.getEntity() instanceof AbstractArrow arrow) || arrow.getOwner() != player) return;
        try {
            require(projectile == null, "A single use produced duplicate projectiles");
            projectile = arrow;
            spawnTick = server.getTickCount();
            launchPosition = arrow.position();
            var attr = BuiltInRegistries.ATTRIBUTE.getHolder(ResourceLocation.parse("apothic_attributes:arrow_damage")).orElseThrow();
            launchArrowAttribute = player.getAttributeValue(attr);
            requireOrdinaryPlayer();
            require(arrow.getWeaponItem() != null && EnhancementData.level(arrow.getWeaponItem()) == shot.tier,
                    "Real fired projectile did not retain the launching weapon tier");
            if (shot.affix) require(!apothComponents(arrow.getWeaponItem()).isEmpty() && launchArrowAttribute > 1,
                    "Real Apotheosis bow attribute/source components missing at launch");
            transition("FLYING");
        } catch (Throwable failure) { fail(failure); }
    }

    private boolean isOurHit(LivingIncomingDamageEvent event) {
        return server != null && target != null && projectile != null && event.getEntity() == target
                && event.getSource().getDirectEntity() == projectile && event.getSource().getEntity() == player;
    }
    private void incomingBeforeEnhancement(LivingIncomingDamageEvent event) {
        if (isOurHit(event)) incomingBefore = event.getAmount();
    }
    private void incomingAfterEnhancement(LivingIncomingDamageEvent event) {
        if (isOurHit(event)) { incomingAfter = event.getAmount(); incomingSeen = true; }
    }

    private void finishHit() throws Exception {
        requireOrdinaryPlayer();
        require(incomingSeen && !Float.isNaN(incomingBefore), "Target changed health without an observed real projectile hit");
        require(server.getTickCount() > spawnTick && projectile.position().distanceTo(launchPosition) > 8,
                "Projectile did not fly through the world before collision");
        double bonus = shot.tier == 0 ? 0 : EnhancementConfig.tier(shot.tier).damageBonus();
        require(Math.abs((incomingAfter - incomingBefore) - bonus) < 0.001,
                "Wrong enhancement addition during real hit: before=" + incomingBefore + " after=" + incomingAfter + " expectedBonus=" + bonus);
        int heldTier = EnhancementData.level(player.getMainHandItem());
        require(heldTier != shot.tier, "Client did not switch its held item before impact");
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("scenario", shot.id);
        result.put("status", "PASS");
        result.put("weapon", BuiltInRegistries.ITEM.getKey(shot.item).toString());
        result.put("tier", shot.tier);
        result.put("projectile", BuiltInRegistries.ENTITY_TYPE.getKey(projectile.getType()).toString());
        result.put("flightTicks", server.getTickCount() - spawnTick);
        result.put("travelledBlocks", projectile.position().distanceTo(launchPosition));
        result.put("incomingBeforeEnhancement", incomingBefore);
        result.put("incomingAfterEnhancement", incomingAfter);
        result.put("enhancementBonus", bonus);
        result.put("actualTargetHealthLost", 1000 - target.getHealth());
        result.put("capturedWeaponTier", EnhancementData.level(projectile.getWeaponItem()));
        result.put("heldTierAtImpact", heldTier);
        result.put("heldItemChangedBeforeImpact", true);
        result.put("apotheosisAffixed", shot.affix);
        result.put("arrowDamageAttributeAtLaunch", launchArrowAttribute);
        result.put("projectileBaseDamage", projectile.getBaseDamage());
        results.add(result);
        target.setCustomName(Component.literal(shot.id + " | hit " + String.format(java.util.Locale.ROOT, "%.1f", 1000 - target.getHealth())));
        player.displayClientMessage(Component.literal("Verified " + shot.id + ": actual hit; enhancement +" + bonus), false);
        transition("HIT");
    }

    private void prepareForge() throws Exception {
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        ItemStack weapon = makeWeapon(Items.BOW, 13, true);
        player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        player.getInventory().setItem(1, new ItemStack(EnhancementForge.STYLE_PRISM.get(), 2));
        player.getInventory().setItem(2, new ItemStack(EnhancementForge.FLUORITE.get(), 64));
        player.getInventory().setItem(3, new ItemStack(Items.LAPIS_LAZULI, 64));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.ARROW, 64));
        player.connection.teleport(0.5, 240, 0.5, -90, 20);
        player.containerMenu.broadcastChanges();
        transition("FORGE_OPEN");
    }

    private CompoundTag apothComponents(ItemStack stack) {
        var saved = (CompoundTag) stack.save(server.registryAccess());
        var source = saved.getCompound("components");
        var selected = new CompoundTag();
        for (String key : source.getAllKeys()) if (key.startsWith("apotheosis:")) selected.put(key, source.get(key).copy());
        return selected;
    }

    private CompoundTag inventorySnapshot() {
        var tag = new CompoundTag();
        tag.put("Inventory", player.getInventory().save(new ListTag()));
        tag.putInt("experienceLevel", player.experienceLevel);
        tag.putFloat("experienceProgress", player.experienceProgress);
        tag.putInt("totalExperience", player.totalExperience);
        return tag;
    }

    private int findPersistedBow() {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (stack.is(Items.BOW) && EnhancementData.level(stack) == 13 && !apothComponents(stack).isEmpty()) return i;
        }
        return -1;
    }

    private void saveCheckpoint() throws Exception {
        int slot = findPersistedBow();
        require(slot >= 0 && slot < 9, "Closed forge did not return the affixed bow to the hotbar");
        player.getInventory().selected = slot;
        player.containerMenu.broadcastChanges();
        ItemStack stack = player.getInventory().getItem(slot);
        require(EnhancementData.unlocked(stack) && EnhancementData.cosmeticSeed(stack) == 314159265L,
                "Permanent unlock or cosmetic seed was lost before save");
        CompoundTag snapshot = inventorySnapshot();
        String serialized = snapshot.toString();
        String weapon = stack.save(server.registryAccess()).toString();
        write(CHECKPOINT, Map.of("inventory", serialized, "weapon", weapon, "inventorySha256", hash(serialized),
                "weaponSha256", hash(weapon), "style", EnhancementData.style(stack), "phase", PHASE));
        server.getPlayerList().saveAll();
        server.saveEverything(false, true, true);
        report.put("checkpoint", Map.of("inventorySha256", hash(serialized), "weaponSha256", hash(weapon),
                "tier", 13, "unlock", true, "style", EnhancementData.style(stack), "seed", EnhancementData.cosmeticSeed(stack),
                "apotheosisComponentSha256", hash(apothComponents(stack).toString()), "durabilityDamage", stack.getDamageValue(),
                "save", "Actual player inventory/world save; snapshot fixture stays private to the disposable job"));
    }

    private void verifyPersistedInventory() throws Exception {
        JsonObject expected = read(CHECKPOINT);
        require(expected.has("inventory"), "Initial process did not save a checkpoint");
        CompoundTag actual = inventorySnapshot();
        CompoundTag before = TagParser.parseTag(text(expected, "inventory"));
        require(before.equals(actual), "Actual player inventory/XP changed across dedicated-server restart");
        int slot = findPersistedBow();
        require(slot >= 0, "Saved affixed +13 bow absent after restart");
        ItemStack bow = player.getInventory().getItem(slot);
        require(TagParser.parseTag(text(expected, "weapon")).equals(bow.save(server.registryAccess())),
                "Weapon components changed across actual restart");
        report.put("restartPersistence", Map.of("status", "PASS", "beforeInventorySha256", text(expected, "inventorySha256"),
                "afterInventorySha256", hash(actual.toString()), "beforeWeaponSha256", text(expected, "weaponSha256"),
                "afterWeaponSha256", hash(bow.save(server.registryAccess()).toString()), "allInventoryAndXpEqual", true,
                "tierUnlockStyleSeedEnchantmentsAffixesNameDurabilityEqual", true));
    }

    private void requireOrdinaryPlayer() {
        require(player != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !player.hasPermissions(1) && !player.getAbilities().instabuild && !player.getAbilities().invulnerable,
                "Gameplay requires an ordinary non-OP Survival player with normal abilities");
    }

    private void transition(String next) throws Exception {
        stage = next;
        stageTick = server.getTickCount();
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("stage", next);
        state.put("phase", PHASE);
        state.put("caseId", shot == null ? "join" : shot.id);
        state.put("item", shot == null ? "" : BuiltInRegistries.ITEM.getKey(shot.item).toString());
        state.put("tier", shot == null ? 0 : shot.tier);
        state.put("weaponSlot", player == null ? 0 : player.getInventory().selected);
        state.put("targetId", target == null ? -1 : target.getId());
        state.put("projectileId", projectile == null ? -1 : projectile.getId());
        write(OUT.resolve("state.json"), state);
        System.out.println("FORGE_GAMEPLAY_STAGE " + PHASE + " " + next + " " + state.get("caseId"));
    }

    private void complete() throws Exception {
        report.put("status", "PASS");
        report.put("shots", results);
        report.put("shotCount", results.size());
        report.put("finishedAt", Instant.now().toString());
        write(OUT.resolve("server-result.json"), report);
        transition("DISCONNECT");
    }

    private void fail(Throwable failure) {
        if (finished) return;
        finished = true;
        failure.printStackTrace();
        report.put("status", "FAIL");
        report.put("failure", failure.toString());
        report.put("stage", stage);
        report.put("shots", results);
        if (target != null) report.put("failureTarget", Map.of("position", target.position().toString(),
                "removed", target.isRemoved(), "alive", target.isAlive(), "health", target.getHealth()));
        if (projectile != null) report.put("failureProjectile", Map.of("position", projectile.position().toString(),
                "velocity", projectile.getDeltaMovement().toString(), "removed", projectile.isRemoved(), "ageTicks", projectile.tickCount));
        try {
            write(OUT.resolve("server-result.json"), report);
            write(OUT.resolve("state.json"), Map.of("stage", "FAIL", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (server != null) server.halt(false);
    }
}
