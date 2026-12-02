package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.core.EnhancementData;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A native compact-screen input check. No production rendering or gameplay code is replaced. */
final class CompactUiServer {
    private static final boolean VISUAL_ONLY = PHASE.equals("ui-visual");
    private static final BlockPos FORGE = new BlockPos(0, 240, 3);
    private static final AABB ARENA = new AABB(-15, 230, -15, 15, 255, 30);
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<ItemStack> expectedInputs = new ArrayList<>();
    private MinecraftServer server;
    private ServerPlayer player;
    private String stage = "WAIT_CLIENT", inventoryBefore;
    private int stageTick, xpBefore, firstMenuId, firstQuote, openTick;
    private boolean finished;

    CompactUiServer() {
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        if (FMLEnvironment.dist == Dist.CLIENT) CompactUiClient.install();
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
                    "Only the approved disposable non-OP dedicated fixture is allowed");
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
        for (int x = -12; x <= 12; x++) for (int z = -10; z <= 24; z++) {
            var block = (x + z) % 2 == 0 ? Blocks.SMOOTH_STONE : Blocks.POLISHED_ANDESITE;
            level.setBlockAndUpdate(new BlockPos(x, 239, z), block.defaultBlockState());
        }
        // Ordinary vanilla blocks make the live world recognizable outside both panel margins.
        for (int y = 240; y <= 243; y++) {
            level.setBlockAndUpdate(new BlockPos(-3, y, 4), Blocks.CYAN_CONCRETE.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(3, y, 4), Blocks.PINK_CONCRETE.defaultBlockState());
        }
        level.setBlockAndUpdate(FORGE, EnhancementForge.FORGE_BLOCK.get().defaultBlockState());
    }

    private void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (server == null || !(event.getEntity() instanceof ServerPlayer joined)) return;
        try {
            require(player == null && joined.getGameProfile().getName().equals("ForgeGameplay"), "Unexpected fixture client");
            player = joined;
            ordinaryPlayer();
            player.connection.teleport(0.5, 240, 0.5, 0, 20);
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
            player.giveExperiencePoints(1000);
            xpBefore = player.totalExperience;
            report.put("ordinaryPlayer", Map.of("gameMode", "survival", "operator", false,
                    "connection", "Actual rendered loopback multiplayer client"));
        } catch (Throwable failure) { fail(failure); }
    }

    private void prepare() throws Exception {
        ordinaryPlayer();
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        var sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.CUSTOM_NAME, Component.literal("Compact UI +11 fixture"));
        sword.setDamageValue(7);
        sword.enchant(server.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolderOrThrow(Enchantments.UNBREAKING), 2);
        var sentinel = new CompoundTag();
        sentinel.putString("disposable_fixture_marker", "compact-ui-input");
        sword.set(DataComponents.CUSTOM_DATA, CustomData.of(sentinel));
        EnhancementData.setLevel(sword, 11);
        EnhancementData.setStyle(sword, "aurora");
        EnhancementData.setCosmeticSeed(sword, 314159265L);
        expectedInputs.add(sword);
        expectedInputs.add(new ItemStack(EnhancementForge.FLUORITE.get(), 64));
        expectedInputs.add(new ItemStack(Items.LAPIS_LAZULI, 64));
        expectedInputs.add(ItemStack.EMPTY);
        expectedInputs.add(new ItemStack(Items.NETHER_STAR));
        for (int i = 0; i < 3; i++) player.getInventory().setItem(9 + i, expectedInputs.get(i).copy());
        player.getInventory().setItem(12, expectedInputs.get(4).copy());
        inventoryBefore = inventorySignature();
        player.containerMenu.broadcastChanges();
        report.put("fixtureSetup", "Controlled +11 weapon; no upgrade is rolled in this UI-only check");
        transition("OPEN");
    }

    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1000),
                    "Compact UI fixture timed out in " + stage);
            var control = read(OUT.resolve("control.json"));
            String action = text(control, "action");
            require(!action.equals("client_failed"), "Client failed: " + text(control, "reason"));
            if (stage.equals("WAIT_CLIENT") && player != null && action.equals("ready")) prepare();
            else if (stage.equals("OPEN") && player.containerMenu instanceof ForgeMenu menu) {
                firstMenuId = menu.containerId;
                openTick = server.getTickCount();
                transition("LOAD");
            } else if (stage.equals("LOAD") && action.equals("inputs_loaded") && player.containerMenu instanceof ForgeMenu menu) {
                verifyLoaded(menu);
                firstQuote = menu.quoteRevision();
                require(firstQuote > 0, "Missing server quote");
                report.put("displayedQuote", Map.of("fromTier", menu.value(0), "targetTier", menu.value(1),
                        "successChance", menu.decimal(2), "conditionalDowngradeChance", menu.decimal(4),
                        "fluorite", menu.value(6), "lapis", menu.value(7), "xpPoints", menu.value(8),
                        "totalDamageBonus", menu.decimal(12), "unlockRequired", menu.value(9) == 1));
                transition("PREVIEW");
            } else if (stage.equals("PREVIEW") && action.equals("effects_reduced")) {
                verifyUnchangedQuote();
                for (int y = 240; y <= 243; y++)
                    server.overworld().setBlockAndUpdate(new BlockPos(3, y, 4), Blocks.LIME_CONCRETE.defaultBlockState());
                report.put("liveWorldChangeWhileMenuOpen", "The vanilla pillar at world X=3 changed pink to lime while the same forge menu remained open");
                transition("REDUCED");
            } else if (VISUAL_ONLY && stage.equals("REDUCED") && action.equals("clean_visual_captured")) {
                verifyUnchangedQuote();
                report.put("status", "PASS");
                report.put("caseCount", 0);
                report.put("visualCaseCount", 1);
                report.put("scope", "Rendered visibility follow-up only; native input cycle and close/reopen remain verified by run 46940855523");
                report.put("serverQuoteAndItemsUnchanged", true);
                report.put("finishedAt", Instant.now().toString());
                write(OUT.resolve("server-result.json"), report);
                transition("DISCONNECT");
            } else if (stage.equals("REDUCED") && action.equals("effects_cycled")) {
                verifyUnchangedQuote();
                require(server.getTickCount() - openTick >= 30, "Insufficient live menu observation");
                report.put("effectsCycleGameplayIsolation", Map.of("status", "PASS", "quoteRevisionUnchanged", true,
                        "allInputComponentsAndCountsUnchanged", true, "xpUnchanged", true,
                        "worldTicksWhileMenuOpen", server.getTickCount() - openTick));
                transition("CLOSE");
            } else if (stage.equals("CLOSE") && action.equals("closed_by_escape") && !(player.containerMenu instanceof ForgeMenu)) {
                verifyReturned();
                report.put("escapeClose", Map.of("status", "PASS", "everyItemReturnedExactlyOnce", true,
                        "weaponAndForeignComponentsPreserved", true, "xpUnchanged", true));
                transition("REOPEN");
            } else if (stage.equals("REOPEN") && player.containerMenu instanceof ForgeMenu menu) {
                require(menu.containerId != firstMenuId, "Reopen did not create a new actual server menu");
                require(menu.inputs().isEmpty(), "Reopened tray must be empty");
                verifyReturned();
                transition("REOPENED");
            } else if (stage.equals("REOPENED") && action.equals("reopened_captured")) complete();
            else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true);
                report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report);
                finished = true;
                server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }

    private void verifyLoaded(ForgeMenu menu) {
        ordinaryPlayer();
        for (int i = 0; i < 5; i++)
            require(ItemStack.matches(expectedInputs.get(i), menu.inputs().getItem(i)), "Native slot loading changed input " + i);
        require(player.containerMenu.getCarried().isEmpty() && player.totalExperience == xpBefore,
                "Native input left a carried stack or changed XP");
        require(menu.value(0) == 11 && menu.value(1) == 12 && menu.value(9) == 1,
                "Approved preview tier or one-time unlock changed");
        require(menu.decimal(2) == 0.0025 && menu.decimal(4) == 0.005 && menu.decimal(12) == 4,
                "Approved preview odds, downgrade or damage changed");
        require(menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 2,
                "Approved preview cost changed");
        require(menu.value(10) == 0 && menu.value(18) == 1 && menu.value(19) == 0,
                "Unexpected Enhance / Unlock / Reroll eligibility");
    }

    private void verifyUnchangedQuote() {
        require(player.containerMenu instanceof ForgeMenu, "Effects input unexpectedly closed the forge");
        var menu = (ForgeMenu) player.containerMenu;
        verifyLoaded(menu);
        require(menu.containerId == firstMenuId && menu.quoteRevision() == firstQuote,
                "Local effects setting changed the server quote");
    }

    private String inventorySignature() {
        var entries = new ArrayList<String>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var item = player.getInventory().getItem(i);
            if (!item.isEmpty()) entries.add(item.save(server.registryAccess()).toString());
        }
        Collections.sort(entries);
        return String.join("\n", entries);
    }

    private void verifyReturned() {
        ordinaryPlayer();
        require(inventorySignature().equals(inventoryBefore), "Close or reopen lost, duplicated or changed an item");
        require(player.containerMenu.getCarried().isEmpty() && player.totalExperience == xpBefore,
                "Close or reopen changed the cursor or XP");
        require(server.overworld().getEntitiesOfClass(ItemEntity.class, ARENA).isEmpty(), "Unexpected dropped item");
    }

    private void complete() throws Exception {
        verifyReturned();
        require(player.containerMenu instanceof ForgeMenu menu && menu.inputs().isEmpty(), "Reopened tray is not empty");
        report.put("nativeReopen", "PASS: ordinary block use produced a new empty server forge menu");
        report.put("productionChanges", "None; exact previously verified production JAR reused");
        report.put("status", "PASS");
        report.put("caseCount", 1);
        report.put("finishedAt", Instant.now().toString());
        write(OUT.resolve("server-result.json"), report);
        transition("DISCONNECT");
    }

    private void ordinaryPlayer() {
        require(player != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && !player.hasPermissions(1) && !player.getAbilities().instabuild && !player.getAbilities().invulnerable,
                "Requires ordinary non-OP Survival");
    }
    private void transition(String next) throws Exception {
        stage = next;
        stageTick = server.getTickCount();
        write(OUT.resolve("state.json"), Map.of("stage", stage, "caseId", "compact-station-input"));
        System.out.println("COMPACT_UI_STAGE " + stage);
    }
    private void fail(Throwable failure) {
        if (finished) return;
        finished = true;
        failure.printStackTrace();
        report.put("status", "FAIL");
        report.put("stage", stage);
        report.put("failure", failure.toString());
        try {
            write(OUT.resolve("server-result.json"), report);
            write(OUT.resolve("state.json"), Map.of("stage", "FAIL", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (server != null) server.halt(false);
    }
}
