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

/** One native insufficient-XP boundary; the already-green paid control is reused, never repeated. */
final class SafeTierGuardServer {
    private static final BlockPos FORGE = new BlockPos(0, 240, 3);
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<ItemStack> expectedInputs = new ArrayList<>();
    private MinecraftServer server;
    private ServerPlayer player;
    private String stage = "WAIT_CLIENT";
    private int stageTick, firstMenuId, originalQuote, verifiedTicks;
    private Map<String, Object> before;
    private boolean finished;

    SafeTierGuardServer() {
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        if (FMLEnvironment.dist == Dist.CLIENT) SafeTierGuardClient.install();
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
            require(EnhancementEngine.availableXp(player) == 0, "Fresh ordinary player must have zero XP");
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
        // Recreate the same approved synthetic template as the reused sufficient control, run 46959916602.
        // Only fixture creation uses dependency commands; the player remains non-OP throughout gameplay.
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
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        expectedInputs.add(sword);
        expectedInputs.add(new ItemStack(Items.IRON_INGOT, 64));
        expectedInputs.add(new ItemStack(Items.LAPIS_LAZULI, 64));
        expectedInputs.add(new ItemStack(Items.QUARTZ, 4));
        expectedInputs.add(new ItemStack(Items.NETHER_STAR, 2));
        for (int i = 0; i < expectedInputs.size(); i++) player.getInventory().setItem(9 + i, expectedInputs.get(i).copy());
        player.containerMenu.broadcastChanges();
        report.put("fixtureSetup", "Same approved common Violent +0 damaged Unbreaking II diamond sword and 64 iron / 64 lapis / 4 quartz / 2 relic inputs as the sufficient control in run 46959916602, now at zero XP; no paid upgrade or affix-preservation test rerun");
        transition("OPEN");
    }

    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1000), "Timed out in " + stage);
            var control = read(OUT.resolve("control.json")); String action = text(control, "action");
            require(!action.equals("client_failed"), "Client failed: " + text(control, "reason"));
            if (before != null && !stage.equals("DISCONNECT")) verifyUnchanged();
            if (stage.equals("WAIT_CLIENT") && player != null && action.equals("ready")) prepare();
            else if (stage.equals("OPEN") && player.containerMenu instanceof ForgeMenu menu) {
                firstMenuId = menu.containerId; transition("LOAD");
            } else if (stage.equals("LOAD") && action.equals("inputs_loaded") && player.containerMenu instanceof ForgeMenu menu) {
                for (int i = 0; i < 5; i++) require(ItemStack.matches(expectedInputs.get(i), menu.inputs().getItem(i)), "Native loading changed input " + i);
                originalQuote = menu.quoteRevision();
                require(originalQuote > 0, "No synchronized production quote");
                require(menu.value(0) == 0 && menu.value(1) == 1 && menu.decimal(2) == 1 && menu.decimal(4) == 0,
                        "Existing documented safe +1 odds changed");
                require(menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 1 && menu.decimal(12) == .1
                        && menu.value(10) == 0 && menu.value(9) == 0, "Safe-tier costs or affordability boundary changed");
                var preview = EnhancementEngine.preview(player, menu.inputs());
                require(!preview.canEnhance() && preview.reason().equals("Not enough XP points."), "XP must be the only blocking resource");
                before = snapshot(menu); report.put("before", before);
                report.put("displayedQuote", Map.of("fromTier", 0, "targetTier", 1, "successChance", 1,
                        "conditionalDowngradeChance", 0, "iron", 1, "lapis", 1, "xpPoints", 1,
                        "optionalQuartz", 1, "totalDamageBonus", .1, "revision", originalQuote));
                report.put("rejectionReason", preview.reason());
                transition("PREVIEW");
            } else if (stage.equals("PREVIEW") && action.equals("disabled_click_attempted")) {
                require(control.get("quoteRevision").getAsInt() == originalQuote, "Native attempt used an unexpected quote");
                transition("OBSERVE");
            } else if (stage.equals("OBSERVE") && server.getTickCount() - stageTick >= 80) {
                report.put("observationTicksAfterNativeClick", server.getTickCount() - stageTick);
                report.put("after", snapshot((ForgeMenu) player.containerMenu));
                transition("VERIFIED");
            } else if (stage.equals("VERIFIED") && action.equals("evidence_captured")) {
                report.put("status", "PASS"); report.put("caseCount", 1);
                report.put("caseName", "native_safe_plus1_insufficient_xp_does_not_charge_or_change_items");
                report.put("unchangedServerTicks", verifiedTicks); report.put("nativeDisabledEnhanceClickCount", 1);
                report.put("submittedEnhancementActions", 0); report.put("paidControlRerun", false);
                report.put("scope", "Ordinary native screen blocks an unfunded Enhance click; no injected action or button bypass. Server-side refusal already passed in exact run 46534826416; sufficient native +1 control is reused from run 46959916602.");
                report.put("finishedAt", Instant.now().toString());
                write(OUT.resolve("server-result.json"), report); transition("DISCONNECT");
            } else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true); report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report); finished = true; server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }
    private void verifyUnchanged() throws Exception {
        ordinaryPlayer();
        require(player.containerMenu instanceof ForgeMenu, "Native denial closed the forge");
        var menu = (ForgeMenu) player.containerMenu;
        require(menu.containerId == firstMenuId && menu.quoteRevision() == originalQuote, "Disabled click submitted or changed the quote");
        require(menu.value(15) == 0 && menu.value(10) == 0, "Unfunded click caused an action result or became affordable");
        for (int i = 0; i < 5; i++) require(ItemStack.matches(expectedInputs.get(i), menu.inputs().getItem(i)), "Disabled click changed full input " + i);
        require(EnhancementEngine.availableXp(player) == 0 && player.totalExperience == 0
                && player.experienceLevel == 0 && player.experienceProgress == 0, "XP changed");
        require(menu.getCarried().isEmpty(), "Cursor changed");
        for (int i = 0; i < player.getInventory().getContainerSize(); i++)
            require(player.getInventory().getItem(i).isEmpty(), "Unexpected inventory item after native transfer");
        require(EnhancementEngine.preview(player, menu.inputs()).reason().equals("Not enough XP points."), "XP no longer the blocking condition");
        require(before.equals(snapshot(menu)), "Full server observation changed");
        verifiedTicks++;
    }
    private Map<String, Object> snapshot(ForgeMenu menu) throws Exception {
        var result = new LinkedHashMap<String, Object>();
        var hashes = new ArrayList<String>(); var counts = new ArrayList<Integer>();
        for (int i = 0; i < 5; i++) {
            var stack = menu.inputs().getItem(i);
            hashes.add(hash(stack.save(server.registryAccess()).toString())); counts.add(stack.getCount());
        }
        result.put("inputSha256", hashes); result.put("inputCounts", counts);
        result.put("xpPoints", EnhancementEngine.availableXp(player)); result.put("quoteRevision", menu.quoteRevision());
        result.put("tier", EnhancementData.level(menu.inputs().getItem(0)));
        result.put("attributeModifiers", CosmeticModeServer.modifiers(menu.inputs().getItem(0)));
        result.put("apotheosisComponentsSha256", hash(apothComponents(menu.inputs().getItem(0)).toString()));
        result.put("resultCode", menu.value(15)); result.put("canEnhance", menu.value(10));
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
        write(OUT.resolve("state.json"), Map.of("stage", stage, "caseId", "safe-tier-insufficient-xp"));
        System.out.println("SAFE_TIER_GUARD_STAGE " + stage);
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
