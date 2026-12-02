package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import dev.anya.enhancement.EnhancementForge;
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
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Observe unchanged combat data while the real client changes its local cosmetic setting. */
final class CosmeticModeServer {
    private final Map<String, Object> report = new LinkedHashMap<>(), observations = new LinkedHashMap<>();
    private final List<Integer> menus = new ArrayList<>();
    private MinecraftServer server;
    private ServerPlayer player;
    private ItemStack expected;
    private List<String> originalModifiers;
    private String stage = "WAIT_CLIENT";
    private int stageTick, verifiedTicks;
    private long originalXp;
    private double originalAttack, originalSpeed;
    private boolean armed, menuObserved, finished;

    CosmeticModeServer() {
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        if (FMLEnvironment.dist == Dist.CLIENT) CosmeticModeClient.install();
    }
    private void started(ServerStartedEvent event) {
        if (!"server".equals(System.getProperty("enhancementforge.fixtureRole"))) return;
        server = event.getServer();
        try {
            report.put("provenance", provenance()); report.put("startedAt", Instant.now().toString());
            var runtime = new LinkedHashMap<String, Object>(); report.put("runtimeIdentity", runtime);
            VerificationRuntimeIdentity.verify(runtime, false);
            require(server.isDedicatedServer() && server.getPlayerList().getOps().getUserList().length == 0,
                    "Only the approved non-OP disposable dedicated fixture is allowed");
            var level = server.overworld();
            server.setDifficulty(Difficulty.NORMAL, true);
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
            level.setDayTime(6000); level.setWeatherParameters(60000, 0, false, false);
            for (int x = -8; x <= 8; x++) for (int z = -6; z <= 8; z++)
                level.setBlockAndUpdate(new BlockPos(x, 239, z), Blocks.SMOOTH_STONE.defaultBlockState());
            for (int x = -8; x <= 8; x++) for (int y = 240; y <= 246; y++)
                level.setBlockAndUpdate(new BlockPos(x, y, 7), Blocks.GRAY_CONCRETE.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(0, 240, 3), EnhancementForge.FORGE_BLOCK.get().defaultBlockState());
            transition("WAIT_CLIENT");
            write(OUT.resolve("SERVER_READY.json"), Map.of("status", "READY", "phase", PHASE));
        } catch (Throwable failure) { fail(failure); }
    }
    private void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (server == null || !(event.getEntity() instanceof ServerPlayer joined)) return;
        try {
            require(player == null && joined.getGameProfile().getName().equals("ForgeGameplay"), "Unexpected fixture player");
            player = joined; ordinaryPlayer();
            player.connection.teleport(.5, 240, .5, 0, 0);
            player.setHealth(player.getMaxHealth()); player.getFoodData().setFoodLevel(20);
            player.giveExperiencePoints(1000); originalXp = EnhancementEngine.availableXp(player);
            report.put("ordinaryPlayer", Map.of("gameMode", "survival", "operator", false, "connection", "Actual rendered loopback multiplayer client"));
        } catch (Throwable failure) { fail(failure); }
    }
    private void prepare() throws Exception {
        player.getInventory().clearContent(); player.getInventory().selected = 0;
        var sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Enchanted cosmetic fixture"));
        sword.setDamageValue(7);
        var enchantments = server.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        sword.enchant(enchantments.getHolderOrThrow(Enchantments.SHARPNESS), 3);
        sword.enchant(enchantments.getHolderOrThrow(Enchantments.UNBREAKING), 2);
        var marker = new CompoundTag(); marker.putString("disposable_fixture_marker", "enchanted-effects-mode");
        sword.set(DataComponents.CUSTOM_DATA, CustomData.of(marker));
        EnhancementData.setLevel(sword, 13); EnhancementData.setUnlocked(sword, true);
        EnhancementData.setStyle(sword, "aurora"); EnhancementData.setCosmeticSeed(sword, 123456789L);
        expected = sword.copy(); originalModifiers = modifiers(expected);
        player.setItemInHand(InteractionHand.MAIN_HAND, sword);
        player.containerMenu.broadcastChanges();
        report.put("fixtureSetup", "Server-synchronized synthetic +13 Aurora diamond sword, Sharpness III and Unbreaking II, seven durability damage; not a rolled upgrade or an Apotheosis affix case");
        transition("WARMUP");
    }
    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1200), "Timed out in " + stage);
            var control = read(OUT.resolve("control.json")); String action = text(control, "action");
            require(!action.equals("client_failed"), "Client failed: " + text(control, "reason"));
            if (armed && !stage.equals("DISCONNECT")) verifyUnchanged();
            if (stage.equals("WAIT_CLIENT") && player != null && action.equals("ready")) prepare();
            else if (stage.equals("WARMUP") && server.getTickCount() - stageTick >= 12) {
                originalAttack = player.getAttributeValue(Attributes.ATTACK_DAMAGE);
                originalSpeed = player.getAttributeValue(Attributes.ATTACK_SPEED);
                require(Math.abs(originalAttack - 17) < .000001, "Expected the equipped diamond sword's existing +13 total damage attribute");
                armed = true; verifyUnchanged(); observations.put("before", snapshot()); transition("FULL");
            } else if (stage.equals("FULL") && action.equals("full_observed")) {
                observations.put("full", snapshot()); transition("OPEN_REDUCED");
            } else if (stage.equals("REDUCED") && action.equals("reduced_observed")) {
                observations.put("reduced", snapshot()); transition("OPEN_OFF");
            } else if (stage.equals("OPEN_REDUCED") || stage.equals("OPEN_OFF")) {
                if (player.containerMenu instanceof ForgeMenu menu) {
                    require(menu.inputs().isEmpty(), "Cosmetic option must not receive upgrade inputs");
                    if (!menuObserved) menus.add(menu.containerId);
                    menuObserved = true;
                }
                String expectedAction = stage.equals("OPEN_REDUCED") ? "reduced_selected" : "off_selected";
                if (action.equals(expectedAction)) {
                    require(menuObserved && !(player.containerMenu instanceof ForgeMenu), "Requires native station opening and closing");
                    transition(stage.equals("OPEN_REDUCED") ? "REDUCED" : "OFF");
                }
            } else if (stage.equals("OFF") && action.equals("off_observed")) {
                observations.put("off", snapshot());
                require(menus.size() == 2 && !menus.get(0).equals(menus.get(1)), "Two actual station interactions were not observed");
                report.put("status", "PASS"); report.put("caseCount", 1);
                report.put("caseName", "enchanted_weapon_native_reduced_off_cosmetics_preserve_combat_data");
                report.put("observations", observations); report.put("unchangedServerTicks", verifiedTicks);
                report.put("nativeStationMenuIds", menus); report.put("enhancementAttempts", 0);
                report.put("productionChanges", "None; all server odds, costs and production code unchanged");
                report.put("finishedAt", Instant.now().toString());
                write(OUT.resolve("server-result.json"), report); transition("DISCONNECT");
            } else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true); report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report); finished = true; server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }
    private void verifyUnchanged() {
        ordinaryPlayer();
        require(ItemStack.matches(expected, player.getMainHandItem()), "Local cosmetic mode changed complete server weapon data");
        require(originalModifiers.equals(modifiers(player.getMainHandItem())), "Local cosmetic mode changed a server item attribute modifier");
        require(player.getAttributeValue(Attributes.ATTACK_DAMAGE) == originalAttack
                && player.getAttributeValue(Attributes.ATTACK_SPEED) == originalSpeed, "Equipped server attack attributes changed");
        require(EnhancementEngine.availableXp(player) == originalXp && player.getInventory().selected == 0,
                "Cosmetic control changed XP or selected inventory slot");
        for (int i = 1; i < player.getInventory().getContainerSize(); i++) require(player.getInventory().getItem(i).isEmpty(), "Unexpected additional item");
        require(player.containerMenu.getCarried().isEmpty(), "Cosmetic control left an item on the cursor");
        verifiedTicks++;
    }
    private Map<String, Object> snapshot() throws Exception {
        return Map.of("status", "PASS", "itemSha256", hash(player.getMainHandItem().save(server.registryAccess()).toString()),
                "tier", EnhancementData.level(player.getMainHandItem()), "style", EnhancementData.style(player.getMainHandItem()),
                "attributeModifiers", modifiers(player.getMainHandItem()), "equippedAttackDamage", player.getAttributeValue(Attributes.ATTACK_DAMAGE),
                "equippedAttackSpeed", player.getAttributeValue(Attributes.ATTACK_SPEED), "xpPoints", EnhancementEngine.availableXp(player));
    }
    static List<String> modifiers(ItemStack stack) {
        var result = new ArrayList<String>();
        for (var entry : stack.getAttributeModifiers().modifiers())
            result.add(entry.attribute().unwrapKey().orElseThrow().location() + "|" + entry.modifier().id() + "|"
                    + entry.modifier().operation() + "|" + entry.modifier().amount() + "|" + entry.slot());
        Collections.sort(result); return result;
    }
    private void ordinaryPlayer() {
        require(player != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !player.hasPermissions(1) && !player.getAbilities().instabuild && !player.getAbilities().invulnerable,
                "Requires ordinary non-OP Survival");
    }
    private void transition(String next) throws Exception {
        stage = next; stageTick = server.getTickCount(); menuObserved = false;
        write(OUT.resolve("state.json"), Map.of("stage", stage, "caseId", "enchanted-cosmetic-modes"));
        System.out.println("COSMETIC_MODE_STAGE " + stage);
    }
    private void fail(Throwable failure) {
        if (finished) return; finished = true; failure.printStackTrace();
        report.put("status", "FAIL"); report.put("stage", stage); report.put("failure", failure.toString());
        try {
            write(OUT.resolve("server-result.json"), report);
            write(OUT.resolve("state.json"), Map.of("stage", "FAIL", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (server != null) server.halt(false);
    }
}
