package dev.anya.enhancement.recovery;

import static dev.anya.enhancement.recovery.FixtureIO.*;

import com.google.gson.JsonObject;
import dev.anya.enhancement.config.EnhancementConfig;
import dev.anya.enhancement.core.EnhancementData;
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
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Observes Minecraft's real throw, return, collision and pickup; never performs them for the game. */
@Mod("enhancementforge_return_verify")
public final class RecoveryServer {
    private record Case(String id, int tier, int loyalty) {}
    private static final List<Case> CASES = List.of(
            new Case("loyalty3-plus0", 0, 3), new Case("loyalty3-plus13", 13, 3),
            new Case("ground-pickup-plus0", 0, 0), new Case("ground-pickup-plus13", 13, 0));
    private static final AABB ARENA = new AABB(-12, 230, -12, 12, 255, 40);
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<Map<String, Object>> results = new ArrayList<>();
    private MinecraftServer server;
    private ServerPlayer player;
    private Cow target;
    private ThrownTrident trident;
    private Case scenario;
    private ItemStack beforeThrow, expectedRecovery, launchWeapon;
    private Vec3 playerStart, lastPlayerPosition, launchPosition;
    private String stage = "WAIT_CLIENT";
    private int index, stageTick, spawnTick, returnTick, recoveryTick, groundedTicks;
    private int spawnCount, hitCount;
    private double maxDistance, walkedDistance, maxOwnerDisplacement;
    private boolean finished, sawInventoryEmpty, sawReturnMotion, sawGrounded;
    private float incomingBefore, incomingAfter;

    public RecoveryServer() {
        if (PHASE.equals("full-inventory")) {
            new FullInventoryServer();
            return;
        }
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::projectileJoined);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, this::beforeDamage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::afterDamage);
        if (FMLEnvironment.dist == Dist.CLIENT) RecoveryClient.install();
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
            require(server.isDedicatedServer(), "A real dedicated server is required");
            require(server.getPlayerList().getOps().getUserList().length == 0, "Fixture must have no operators");
            require(EnhancementConfig.tier(12).damageBonus() == 4 && EnhancementConfig.tier(13).damageBonus() == 10,
                    "Approved damage settings changed");
            report.put("fixture", "Real unprivileged Survival client; normal use and walking input; no FakePlayer, synthetic projectile, direct damage, forced return, teleport-to-pickup, or inventory insertion after throw");
            report.put("nonVanillaProjectileParity", Map.of("status", "BLOCKED",
                    "reason", "No separately approved non-vanilla projectile-weapon artifact/version/hash for this project; no substitute was introduced",
                    "priorApotheosisRangedRun", "46833746711"));
            report.put("registeredNonVanillaEntityIds", BuiltInRegistries.ENTITY_TYPE.keySet().stream()
                    .filter(id -> !id.getNamespace().equals("minecraft")).map(Object::toString).sorted().toList());
            makeArena();
            transition("WAIT_CLIENT");
            write(OUT.resolve("SERVER_READY.json"), Map.of("status", "READY", "phase", PHASE));
        } catch (Throwable failure) { fail(failure); }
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
            report.put("ordinaryPlayer", Map.of("gameMode", "survival", "operator", false,
                    "permissionLevelAtLeastOne", player.hasPermissions(1), "creative", player.getAbilities().instabuild,
                    "invulnerable", player.getAbilities().invulnerable, "connection", "Actual loopback multiplayer client"));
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
        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 30; z++) {
            level.setBlockAndUpdate(new BlockPos(x, 239, z), Blocks.SMOOTH_STONE.defaultBlockState());
            if (x == -5 || x == 5 || z == 30) for (int y = 240; y <= 245; y++)
                level.setBlockAndUpdate(new BlockPos(x, y, z), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
        }
    }

    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1000),
                    "Timed out in " + stage + " / " + (scenario == null ? "join" : scenario.id));
            JsonObject control = read(OUT.resolve("control.json"));
            String action = text(control, "action"), id = text(control, "caseId");
            require(!action.equals("client_failed"), "Client failed: " + text(control, "reason"));
            if (stage.equals("WAIT_CLIENT") && player != null && action.equals("ready")) beginCase();
            else if (stage.equals("BEFORE") && action.equals("before_captured") && id.equals(scenario.id)) transition("AIM");
            else if (List.of("FLYING", "RETURNING", "GROUNDED", "PICKUP").contains(stage)) {
                observeRecovery();
                if (stage.equals("GROUNDED") && action.equals("grounded_captured") && id.equals(scenario.id)) transition("PICKUP");
            } else if (stage.equals("RECOVERED")) {
                verifySingleRecoveredItem();
                if (server.getTickCount() - recoveryTick >= 80 && action.equals("recovered_captured") && id.equals(scenario.id)) {
                    finishCase();
                    if (++index < CASES.size()) beginCase();
                    else complete();
                }
            } else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true);
                report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report);
                finished = true;
                server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }

    private void beginCase() throws Exception {
        ordinaryPlayer();
        require(worldTridents() == 0 && droppedTridents() == 0, "Previous case left a trident in the world");
        if (target != null) { target.discard(); target = null; }
        scenario = CASES.get(index);
        trident = null;
        launchWeapon = null;
        groundedTicks = spawnCount = hitCount = 0;
        returnTick = recoveryTick = -1;
        maxDistance = walkedDistance = maxOwnerDisplacement = 0;
        sawInventoryEmpty = sawReturnMotion = sawGrounded = false;
        incomingBefore = incomingAfter = Float.NaN;
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        beforeThrow = new ItemStack(Items.TRIDENT);
        beforeThrow.set(DataComponents.CUSTOM_NAME, Component.literal(scenario.id));
        beforeThrow.setDamageValue(7);
        CompoundTag custom = new CompoundTag();
        custom.putString("disposable_fixture_marker", scenario.id);
        beforeThrow.set(DataComponents.CUSTOM_DATA, CustomData.of(custom));
        if (scenario.loyalty > 0) beforeThrow.enchant(server.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.LOYALTY), scenario.loyalty);
        if (scenario.tier > 0) {
            EnhancementData.setLevel(beforeThrow, scenario.tier);
            EnhancementData.setUnlocked(beforeThrow, true);
            EnhancementData.setStyle(beforeThrow, "aurora");
            EnhancementData.setCosmeticSeed(beforeThrow, 314159265L);
        }
        expectedRecovery = beforeThrow.copy();
        expectedRecovery.setDamageValue(beforeThrow.getDamageValue() + 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, beforeThrow.copy());
        player.getInventory().setItem(8, new ItemStack(Items.STICK));
        player.connection.teleport(0.5, 240, 0.5, 0, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        playerStart = lastPlayerPosition = player.position();
        player.containerMenu.broadcastChanges();
        if (scenario.loyalty > 0) {
            target = EntityType.COW.create(server.overworld());
            require(target != null, "Could not create vanilla fixture target");
            target.setPos(0.5, 240, 18.5);
            target.setNoAi(true);
            target.setPersistenceRequired();
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);
            target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            target.setHealth(1000);
            target.setCustomName(Component.literal(scenario.id + " | target"));
            target.setCustomNameVisible(true);
            server.overworld().addFreshEntity(target);
        }
        transition("BEFORE");
    }

    private void projectileJoined(EntityJoinLevelEvent event) {
        if (server == null || event.getLevel().isClientSide || !(event.getEntity() instanceof ThrownTrident thrown)
                || thrown.getOwner() != player) return;
        try {
            require(stage.equals("AIM") && trident == null && ++spawnCount == 1, "Unexpected or duplicate real trident launch");
            ordinaryPlayer();
            trident = thrown;
            spawnTick = server.getTickCount();
            launchPosition = thrown.position();
            require(thrown.pickup == AbstractArrow.Pickup.ALLOWED, "Survival throw is not normally pickable");
            require(thrown.getWeaponItem() != null, "Launch weapon missing");
            launchWeapon = thrown.getWeaponItem().copy();
            require(ItemStack.matches(launchWeapon, expectedRecovery), "Throw changed components beyond the expected one durability point");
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

    private void observeRecovery() throws Exception {
        ordinaryPlayer();
        require(trident != null && spawnCount == 1, "No real thrown trident to observe");
        int inventoryCount = inventoryTridents();
        require(inventoryCount <= 1 && worldTridents() <= 1 && droppedTridents() == 0, "Trident duplicated or dropped unexpectedly");
        if (inventoryCount == 0) sawInventoryEmpty = true;
        Vec3 now = player.position();
        walkedDistance += Math.sqrt(Math.pow(now.x - lastPlayerPosition.x, 2) + Math.pow(now.z - lastPlayerPosition.z, 2));
        maxOwnerDisplacement = Math.max(maxOwnerDisplacement, now.distanceTo(playerStart));
        lastPlayerPosition = now;
        if (!trident.isRemoved()) {
            maxDistance = Math.max(maxDistance, trident.position().distanceTo(launchPosition));
            if (scenario.loyalty > 0) {
                require(maxOwnerDisplacement < 0.1, "Loyalty owner moved instead of waiting for normal return");
                if (trident.isNoPhysics() && trident.getDeltaMovement().dot(player.getEyePosition().subtract(trident.position())) > 0) {
                    sawReturnMotion = true;
                    if (returnTick < 0) { returnTick = server.getTickCount(); transition("RETURNING"); }
                }
            } else {
                require(!trident.isNoPhysics(), "Unenchanted ground-pickup case entered automatic return");
                CompoundTag nbt = new CompoundTag();
                trident.saveWithoutId(nbt);
                if (nbt.getBoolean("inGround")) {
                    groundedTicks++;
                    if (!sawGrounded && groundedTicks >= 5) {
                        sawGrounded = true;
                        require(maxDistance > 8, "Ground pickup did not follow a real thrown flight");
                        transition("GROUNDED");
                    }
                }
            }
            if (server.getTickCount() % 5 == 0) writeState();
        }
        if (inventoryCount == 1 && trident.isRemoved() && worldTridents() == 0) {
            require(sawInventoryEmpty && maxDistance > 8, "Recovery lacked actual removal from inventory and flight");
            if (scenario.loyalty > 0) {
                require(hitCount == 1 && sawReturnMotion && returnTick > spawnTick, "Loyalty did not follow a real hit and homeward flight");
                double bonus = scenario.tier == 0 ? 0 : EnhancementConfig.tier(scenario.tier).damageBonus();
                require(Math.abs(incomingAfter - incomingBefore - bonus) < 0.001, "Unexpected damage during return prerequisite hit");
            } else require(sawGrounded && stage.equals("PICKUP") && walkedDistance > 4,
                    "Ground pickup was not performed by ordinary walking after embedding");
            verifySingleRecoveredItem();
            recoveryTick = server.getTickCount();
            player.displayClientMessage(Component.literal("Recovered " + scenario.id + ": one item; components preserved"), false);
            transition("RECOVERED");
        }
    }

    private int inventoryTridents() {
        int count = 0;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.TRIDENT)) count += stack.getCount();
        }
        return count;
    }

    private ItemStack recoveredStack() {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.TRIDENT)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private int worldTridents() { return server.overworld().getEntitiesOfClass(ThrownTrident.class, ARENA).size(); }
    private int droppedTridents() {
        return server.overworld().getEntitiesOfClass(ItemEntity.class, ARENA).stream()
                .filter(e -> e.getItem().is(Items.TRIDENT)).mapToInt(e -> e.getItem().getCount()).sum();
    }

    private void verifySingleRecoveredItem() {
        require(inventoryTridents() == 1 && worldTridents() == 0 && droppedTridents() == 0 && trident.isRemoved(),
                "Recovery must leave exactly one inventory trident and no projectile or dropped duplicate");
        ItemStack recovered = recoveredStack();
        require(ItemStack.matches(recovered, expectedRecovery) && ItemStack.matches(recovered, launchWeapon),
                "Recovery changed the full item components or durability");
    }

    private void finishCase() throws Exception {
        verifySingleRecoveredItem();
        var result = new LinkedHashMap<String, Object>();
        result.put("scenario", scenario.id);
        result.put("status", "PASS");
        result.put("tier", scenario.tier);
        result.put("loyaltyLevel", scenario.loyalty);
        result.put("method", scenario.loyalty > 0 ? "Normal Loyalty homing return after collision; stationary owner" : "Normal player movement into grounded thrown trident");
        result.put("realProjectileCount", spawnCount);
        result.put("maxFlightDistance", maxDistance);
        result.put("ticksFromThrowToRecovery", recoveryTick - spawnTick);
        result.put("returnFlightObserved", sawReturnMotion);
        result.put("groundedObserved", sawGrounded);
        result.put("groundedTicksObserved", groundedTicks);
        result.put("playerWalkedBlocks", walkedDistance);
        result.put("maximumOwnerDisplacement", maxOwnerDisplacement);
        result.put("inventoryCountWhileInFlight", 0);
        result.put("finalInventoryCount", inventoryTridents());
        result.put("finalProjectileCount", worldTridents());
        result.put("finalDroppedTridentCount", droppedTridents());
        result.put("duplicateObservationTicks", server.getTickCount() - recoveryTick);
        result.put("allRecoveredComponentsEqualToLaunchedItem", true);
        result.put("beforeThrowWeaponSha256", hash(beforeThrow.save(server.registryAccess()).toString()));
        result.put("launchedWeaponSha256", hash(launchWeapon.save(server.registryAccess()).toString()));
        result.put("recoveredWeaponSha256", hash(recoveredStack().save(server.registryAccess()).toString()));
        result.put("durabilityBefore", beforeThrow.getDamageValue());
        result.put("durabilityAfter", recoveredStack().getDamageValue());
        result.put("normalDurabilityConsumed", 1);
        result.put("tierUnlockStyleSeedEnchantmentsNameForeignDataPreserved", true);
        if (scenario.loyalty > 0) {
            result.put("prerequisiteActualHits", hitCount);
            result.put("incomingBeforeEnhancement", incomingBefore);
            result.put("incomingAfterEnhancement", incomingAfter);
            result.put("actualTargetHealthLost", 1000 - target.getHealth());
        }
        results.add(result);
        System.out.println("TRIDENT_RECOVERY_CASE_PASS " + JSON.toJson(result));
    }

    private void ordinaryPlayer() {
        require(player != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !player.hasPermissions(1) && !player.getAbilities().instabuild && !player.getAbilities().invulnerable,
                "Requires an ordinary non-OP Survival player");
    }

    private void transition(String next) throws Exception {
        stage = next;
        stageTick = server.getTickCount();
        writeState();
        System.out.println("TRIDENT_RECOVERY_STAGE " + stage + " " + (scenario == null ? "join" : scenario.id));
    }

    private void writeState() throws Exception {
        var state = new LinkedHashMap<String, Object>();
        state.put("stage", stage);
        state.put("caseId", scenario == null ? "join" : scenario.id);
        state.put("tier", scenario == null ? 0 : scenario.tier);
        state.put("loyaltyLevel", scenario == null ? 0 : scenario.loyalty);
        state.put("projectileId", trident == null ? -1 : trident.getId());
        if (trident != null) {
            state.put("projectileX", trident.getX());
            state.put("projectileY", trident.getY());
            state.put("projectileZ", trident.getZ());
        }
        write(OUT.resolve("state.json"), state);
    }

    private void complete() throws Exception {
        report.put("status", "PASS");
        report.put("cases", results);
        report.put("caseCount", results.size());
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
        report.put("caseId", scenario == null ? "join" : scenario.id);
        report.put("cases", results);
        if (trident != null) report.put("failureProjectile", Map.of("position", trident.position().toString(),
                "velocity", trident.getDeltaMovement().toString(), "removed", trident.isRemoved(), "ageTicks", trident.tickCount,
                "returnObserved", sawReturnMotion, "groundedObserved", sawGrounded));
        try {
            write(OUT.resolve("server-result.json"), report);
            write(OUT.resolve("state.json"), Map.of("stage", "FAIL", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (server != null) server.halt(false);
    }
}
