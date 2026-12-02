package dev.anya.enhancement.recovery;

import static dev.anya.enhancement.recovery.FixtureIO.*;

import dev.anya.enhancement.config.EnhancementConfig;
import dev.anya.enhancement.core.EnhancementData;
import java.time.Instant;
import java.util.ArrayList;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** One new case; observes vanilla full-inventory handling without implementing recovery. */
final class FullInventoryServer {
    private static final String CASE = "full-inventory-loyalty3-plus13";
    private static final AABB ARENA = new AABB(-12, 230, -12, 12, 255, 40);
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<ItemStack> fullInventory = new ArrayList<>();
    private MinecraftServer server;
    private ServerPlayer player;
    private Cow target;
    private ItemEntity refill;
    private ThrownTrident trident;
    private ItemStack beforeThrow, expectedRecovery, launchWeapon;
    private Vec3 ownerStart, launchPosition;
    private String stage = "WAIT_CLIENT";
    private int stageTick, spawnTick, returnTick = -1, fullStartTick, recoveryTick;
    private int spawnCount, hitCount, blockedTicks, xpBefore;
    private double maxFlightDistance, maxOwnerDisplacement;
    private boolean finished, sawInventoryEmpty, refillPickedUp;
    private float incomingBefore, incomingAfter;

    FullInventoryServer() {
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::projectileJoined);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, this::beforeDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::afterDamage);
        if (FMLEnvironment.dist == Dist.CLIENT) FullInventoryClient.install();
    }

    private void started(ServerStartedEvent event) {
        if (!"server".equals(System.getProperty("enhancementforge.fixtureRole"))) return;
        server = event.getServer();
        try {
            report.put("provenance", provenance());
            report.put("startedAt", Instant.now().toString());
            report.put("scenario", CASE);
            var runtime = new LinkedHashMap<String, Object>();
            report.put("runtimeIdentity", runtime);
            VerificationRuntimeIdentity.verify(runtime, false);
            require(server.isDedicatedServer() && server.getPlayerList().getOps().getUserList().length == 0,
                    "Requires a disposable dedicated server with no operators");
            require(EnhancementConfig.tier(12).damageBonus() == 4 && EnhancementConfig.tier(13).damageBonus() == 10,
                    "Approved damage settings changed");
            report.put("nonVanillaProjectileParity", Map.of("status", "BLOCKED",
                    "reason", "No exact separately approved non-vanilla projectile-weapon artifact; no substitute or new dependency introduced"));
            report.put("retainedRuns", List.of("46534826416", "46833746711", "46848313466"));
            makeArena();
            transition("WAIT_CLIENT");
            write(OUT.resolve("SERVER_READY.json"), Map.of("status", "READY", "phase", PHASE));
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
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 30; z++) {
            level.setBlockAndUpdate(new BlockPos(x, 239, z), Blocks.SMOOTH_STONE.defaultBlockState());
            if (x == -5 || x == 5 || z == 30) for (int y = 240; y <= 245; y++)
                level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        }
    }

    private void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (server == null || !(event.getEntity() instanceof ServerPlayer joined)) return;
        try {
            require(player == null && joined.getGameProfile().getName().equals("ForgeRecovery"), "Unexpected fixture client");
            player = joined;
            ordinaryPlayer();
            player.connection.teleport(0.5, 240, 0.5, 0, 0);
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.giveExperiencePoints(1000);
            xpBefore = player.totalExperience;
            report.put("ordinaryPlayer", Map.of("gameMode", "survival", "operator", false,
                    "creative", player.getAbilities().instabuild, "invulnerable", player.getAbilities().invulnerable,
                    "permissionLevelAtLeastOne", player.hasPermissions(1), "connection", "Actual loopback multiplayer client"));
            transition("WAIT_CLIENT");
        } catch (Throwable failure) { fail(failure); }
    }

    private void prepare() throws Exception {
        ordinaryPlayer();
        player.getInventory().clearContent();
        beforeThrow = new ItemStack(Items.TRIDENT);
        beforeThrow.set(DataComponents.CUSTOM_NAME, Component.literal("Full Inventory +13 Loyalty Trident"));
        beforeThrow.setDamageValue(7);
        CompoundTag sentinel = new CompoundTag();
        sentinel.putString("disposable_fixture_marker", CASE);
        beforeThrow.set(DataComponents.CUSTOM_DATA, CustomData.of(sentinel));
        beforeThrow.enchant(server.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.LOYALTY), 3);
        EnhancementData.setLevel(beforeThrow, 13);
        EnhancementData.setUnlocked(beforeThrow, true);
        EnhancementData.setStyle(beforeThrow, "aurora");
        EnhancementData.setCosmeticSeed(beforeThrow, 314159265L);
        expectedRecovery = beforeThrow.copy();
        expectedRecovery.setDamageValue(8);
        player.getInventory().selected = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, beforeThrow.copy());
        for (int i = 1; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.COBBLESTONE, 64));
        ownerStart = player.position();
        player.containerMenu.broadcastChanges();
        // Prepared before the throw. Minecraft's ordinary item pickup fills the newly vacated slot.
        refill = new ItemEntity(server.overworld(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.DIRT, 64));
        refill.setDeltaMovement(Vec3.ZERO);
        refill.setNoPickUpDelay();
        server.overworld().addFreshEntity(refill);
        target = EntityType.COW.create(server.overworld());
        require(target != null, "Could not create vanilla target");
        target.setPos(0.5, 240, 18.5);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(1000);
        target.setCustomName(Component.literal("Full-inventory Loyalty +13 target"));
        target.setCustomNameVisible(true);
        server.overworld().addFreshEntity(target);
        require(mainSlotsFull() && inventoryUnits(Items.TRIDENT) == 1, "Starting inventory is not full");
        report.put("setup", Map.of("regularSlots", 36, "occupiedRegularSlots", 36, "offhandOccupied", true,
                "cobblestoneUnitsIncludingOffhand", 2304, "nearbyRefillDirtUnits", 64,
                "fillMechanism", "Real nearby item pickup after the normal throw, without inventory writes after launch"));
        transition("BEFORE");
    }

    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1000), "Timed out in " + stage);
            var control = read(OUT.resolve("control.json"));
            String action = text(control, "action");
            require(!action.equals("client_failed"), "Client failed: " + text(control, "reason"));
            if (stage.equals("WAIT_CLIENT") && player != null && action.equals("ready")) prepare();
            else if (stage.equals("BEFORE") && action.equals("before_captured")) transition("AIM");
            else if (stage.equals("FLYING") || stage.equals("RETURNING")) observeFlight();
            else if (stage.equals("FULL_WAIT")) {
                verifyBlocked();
                blockedTicks++;
                if (server.getTickCount() % 5 == 0) writeState();
                if (blockedTicks >= 120 && action.equals("full_wait_captured")) {
                    report.put("fullInventoryWait", Map.of("status", "PASS", "observedTicks", blockedTicks,
                            "occupiedRegularSlots", 36, "allRegularStacksAtCapacity", true, "offhandOccupied", true,
                            "inventoryTridents", 0, "returningProjectiles", 1, "droppedTridents", 0,
                            "refillPickedUpNormally", refillPickedUp, "componentsPreservedWhileBlocked", true));
                    transition("FREE_SLOT");
                }
            } else if (stage.equals("FREE_SLOT")) {
                ordinaryPlayer();
                verifyConservation();
                if (inventoryUnits(Items.TRIDENT) == 1 && trident.isRemoved() && worldTridents() == 0
                        && player.containerMenu.getCarried().isEmpty() && worldUnits(Items.COBBLESTONE) == 64
                        && action.equals("slot_freed_by_mouse")) {
                    verifyRecovered();
                    recoveryTick = server.getTickCount();
                    player.displayClientMessage(Component.literal("Recovered +13 trident once after freeing a slot; all data preserved"), false);
                    transition("RECOVERED");
                }
            } else if (stage.equals("RECOVERED")) {
                verifyRecovered();
                if (server.getTickCount() - recoveryTick >= 80 && action.equals("recovered_captured")) {
                    report.put("duplicateObservationTicks", server.getTickCount() - recoveryTick);
                    transition("REOPEN");
                }
            } else if (stage.equals("REOPEN")) {
                verifyRecovered();
                if (action.equals("reopened_captured")) complete();
            } else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true);
                report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report);
                finished = true;
                server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }

    private void projectileJoined(EntityJoinLevelEvent event) {
        if (server == null || event.getLevel().isClientSide || !(event.getEntity() instanceof ThrownTrident thrown)
                || thrown.getOwner() != player) return;
        try {
            require(stage.equals("AIM") && trident == null && ++spawnCount == 1, "Unexpected or duplicated trident");
            ordinaryPlayer();
            trident = thrown;
            spawnTick = server.getTickCount();
            launchPosition = trident.position();
            require(trident.pickup == AbstractArrow.Pickup.ALLOWED && trident.getWeaponItem() != null,
                    "Normal Survival trident launch is required");
            launchWeapon = trident.getWeaponItem().copy();
            require(ItemStack.matches(launchWeapon, expectedRecovery), "Throw changed item data beyond one durability point");
            transition("FLYING");
        } catch (Throwable failure) { fail(failure); }
    }

    private boolean ourHit(LivingIncomingDamageEvent event) {
        return server != null && target != null && trident != null && event.getEntity() == target
                && event.getSource().getDirectEntity() == trident && event.getSource().getEntity() == player;
    }
    private void beforeDamage(LivingIncomingDamageEvent event) { if (ourHit(event)) incomingBefore = event.getAmount(); }
    private void afterDamage(LivingIncomingDamageEvent event) {
        if (ourHit(event)) { incomingAfter = event.getAmount(); hitCount++; }
    }

    private void observeFlight() throws Exception {
        ordinaryPlayer();
        require(!trident.isRemoved(), "Trident disappeared before the full-inventory observation");
        if (inventoryUnits(Items.TRIDENT) == 0) sawInventoryEmpty = true;
        maxFlightDistance = Math.max(maxFlightDistance, trident.position().distanceTo(launchPosition));
        maxOwnerDisplacement = Math.max(maxOwnerDisplacement, player.position().distanceTo(ownerStart));
        require(maxOwnerDisplacement < 0.1, "Player moved instead of waiting for the returning trident");
        if (refill.isRemoved() && inventoryUnits(Items.DIRT) == 64 && mainSlotsFull()) refillPickedUp = true;
        verifyConservation();
        if (trident.isNoPhysics() && trident.getDeltaMovement().dot(player.getEyePosition().subtract(trident.position())) > 0) {
            if (returnTick < 0) { returnTick = server.getTickCount(); transition("RETURNING"); }
        }
        if (returnTick > spawnTick && trident.position().distanceTo(player.getEyePosition()) < 2) {
            require(sawInventoryEmpty && maxFlightDistance > 8 && hitCount == 1, "Missing real launch, hit or homeward flight");
            require(Math.abs(incomingAfter - incomingBefore - 10) < 0.001, "Enhanced trident damage changed");
            require(refillPickedUp && mainSlotsFull(), "Real refill pickup did not fill the throwing slot before return");
            for (int i = 0; i < 36; i++) fullInventory.add(player.getInventory().getItem(i).copy());
            fullStartTick = server.getTickCount();
            verifyBlocked();
            player.displayClientMessage(Component.literal("All 36 slots full: observing the returning +13 trident"), false);
            transition("FULL_WAIT");
        }
    }

    private void verifyBlocked() {
        ordinaryPlayer();
        require(mainSlotsFull() && player.getOffhandItem().is(Items.COBBLESTONE) && player.getOffhandItem().getCount() == 64,
                "Inventory or offhand unexpectedly gained room during the blocked interval");
        require(player.containerMenu.getCarried().isEmpty(), "Cursor must be empty while inventory is blocked");
        require(inventoryUnits(Items.TRIDENT) == 0 && worldTridents() == 1 && !trident.isRemoved()
                && trident.isNoPhysics() && worldUnits(Items.TRIDENT) == 0, "Full inventory lost or duplicated the returning trident");
        require(ItemStack.matches(trident.getWeaponItem(), launchWeapon), "Waiting return changed trident components");
        for (int i = 0; i < 36; i++) require(ItemStack.matches(fullInventory.get(i), player.getInventory().getItem(i)),
                "Blocked recovery changed inventory slot " + i);
        require(player.position().distanceTo(ownerStart) < 0.1, "Blocked owner moved");
        verifyConservation();
    }

    private boolean mainSlotsFull() {
        for (int i = 0; i < 36; i++) {
            var stack = player.getInventory().getItem(i);
            if (stack.isEmpty() || stack.getCount() != stack.getMaxStackSize()) return false;
        }
        return true;
    }
    private int inventoryUnits(Item item) {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }
    private int worldUnits(Item item) {
        return server.overworld().getEntitiesOfClass(ItemEntity.class, ARENA).stream()
                .filter(e -> e.getItem().is(item)).mapToInt(e -> e.getItem().getCount()).sum();
    }
    private int cursorUnits(Item item) {
        ItemStack carried = player.containerMenu.getCarried();
        return carried.is(item) ? carried.getCount() : 0;
    }
    private int worldTridents() { return server.overworld().getEntitiesOfClass(ThrownTrident.class, ARENA).size(); }
    private void verifyConservation() {
        require(inventoryUnits(Items.COBBLESTONE) + worldUnits(Items.COBBLESTONE) + cursorUnits(Items.COBBLESTONE) == 2304,
                "Cobblestone count changed across the user inventory action");
        require(inventoryUnits(Items.DIRT) + worldUnits(Items.DIRT) + cursorUnits(Items.DIRT) == 64,
                "Refill item count changed");
        require(inventoryUnits(Items.TRIDENT) <= 1 && worldTridents() <= 1 && worldUnits(Items.TRIDENT) == 0,
                "Trident duplicated or became a dropped item");
        require(player.totalExperience == xpBefore, "Recovery changed XP");
    }

    private void verifyRecovered() {
        ordinaryPlayer();
        verifyConservation();
        require(inventoryUnits(Items.TRIDENT) == 1 && worldTridents() == 0 && trident.isRemoved()
                && player.containerMenu.getCarried().isEmpty(), "Must recover exactly one trident with an empty cursor");
        require(mainSlotsFull() && worldUnits(Items.COBBLESTONE) == 64 && inventoryUnits(Items.COBBLESTONE) == 2240
                && inventoryUnits(Items.DIRT) == 64 && worldUnits(Items.DIRT) == 0, "Final filler item accounting is wrong");
        for (int i = 0; i < 36; i++) {
            ItemStack expected = i == 1 ? expectedRecovery : fullInventory.get(i);
            require(ItemStack.matches(expected, player.getInventory().getItem(i)), "Unexpected final inventory data in slot " + i);
        }
        require(ItemStack.matches(launchWeapon, player.getInventory().getItem(1)), "Recovered trident lost components");
        require(player.getOffhandItem().is(Items.COBBLESTONE) && player.getOffhandItem().getCount() == 64,
                "Offhand changed during inventory recovery");
    }

    private void complete() throws Exception {
        verifyRecovered();
        var result = new LinkedHashMap<String, Object>();
        result.put("status", "PASS");
        result.put("scenario", CASE);
        result.put("tier", 13);
        result.put("loyaltyLevel", 3);
        result.put("normalMainHandThrow", true);
        result.put("realProjectileCount", spawnCount);
        result.put("maxFlightDistance", maxFlightDistance);
        result.put("normalRefillPickup", refillPickedUp);
        result.put("blockedTicks", blockedTicks);
        result.put("occupiedRegularSlotsWhileBlocked", 36);
        result.put("offhandRemainedOccupied", true);
        result.put("ticksFromThrowToRecovery", recoveryTick - spawnTick);
        result.put("ticksFromBlockedReturnToRecovery", recoveryTick - fullStartTick);
        result.put("finalInventoryTridents", inventoryUnits(Items.TRIDENT));
        result.put("finalProjectileCount", worldTridents());
        result.put("finalDroppedTridents", worldUnits(Items.TRIDENT));
        result.put("cobblestoneInventoryUnitsIncludingOffhand", inventoryUnits(Items.COBBLESTONE));
        result.put("cobblestoneWorldUnits", worldUnits(Items.COBBLESTONE));
        result.put("cobblestoneTotalUnits", 2304);
        result.put("dirtInventoryUnits", inventoryUnits(Items.DIRT));
        result.put("cursorEmpty", true);
        result.put("allOtherSlotsAndOffhandUnchanged", true);
        result.put("tierUnlockStyleSeedLoyaltyNameForeignDataPreserved", true);
        result.put("normalDurabilityConsumed", 1);
        result.put("durabilityBefore", 7);
        result.put("durabilityAfter", player.getInventory().getItem(1).getDamageValue());
        result.put("launchedWeaponSha256", hash(launchWeapon.save(server.registryAccess()).toString()));
        result.put("recoveredWeaponSha256", hash(player.getInventory().getItem(1).save(server.registryAccess()).toString()));
        result.put("incomingBeforeEnhancement", incomingBefore);
        result.put("incomingAfterEnhancement", incomingAfter);
        result.put("closeReopenCountsPreserved", true);
        report.put("result", result);
        report.put("status", "PASS");
        report.put("caseCount", 1);
        report.put("finishedAt", Instant.now().toString());
        write(OUT.resolve("server-result.json"), report);
        transition("DISCONNECT");
    }

    private void ordinaryPlayer() {
        require(player != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !player.hasPermissions(1)
                && !player.getAbilities().instabuild && !player.getAbilities().invulnerable, "Requires an ordinary non-OP Survival player");
    }
    private void transition(String next) throws Exception {
        stage = next;
        stageTick = server.getTickCount();
        writeState();
        System.out.println("FULL_INVENTORY_STAGE " + stage);
    }
    private void writeState() throws Exception {
        write(OUT.resolve("state.json"), Map.of("stage", stage, "caseId", CASE, "blockedTicks", blockedTicks,
                "projectileId", trident == null ? -1 : trident.getId()));
    }
    private void fail(Throwable failure) {
        if (finished) return;
        finished = true;
        failure.printStackTrace();
        report.put("status", "FAIL");
        report.put("failure", failure.toString());
        report.put("stage", stage);
        report.put("blockedTicks", blockedTicks);
        if (player != null) report.put("failureCounts", Map.of("inventoryTridents", inventoryUnits(Items.TRIDENT),
                "worldTridents", worldTridents(), "droppedTridents", worldUnits(Items.TRIDENT),
                "inventoryCobblestone", inventoryUnits(Items.COBBLESTONE), "worldCobblestone", worldUnits(Items.COBBLESTONE),
                "cursorCobblestone", cursorUnits(Items.COBBLESTONE), "dirtInventory", inventoryUnits(Items.DIRT),
                "dirtWorld", worldUnits(Items.DIRT), "mainSlotsFull", mainSlotsFull()));
        try {
            write(OUT.resolve("server-result.json"), report);
            write(OUT.resolve("state.json"), Map.of("stage", "FAIL", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (server != null) server.halt(false);
    }
}
