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

/** One missing combined boundary. The exact production JAR owns every upgrade and charge. */
final class AffixedUpgradeServer {
    private static final BlockPos FORGE = new BlockPos(0, 240, 3);
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final List<ItemStack> expectedInputs = new ArrayList<>(), afterInputs = new ArrayList<>();
    private MinecraftServer server;
    private ServerPlayer player;
    private ItemStack beforeWeapon;
    private String stage = "WAIT_CLIENT";
    private int stageTick, firstMenuId, consumedQuote, afterQuote;
    private long xpBefore, xpAfter;
    private boolean finished;

    AffixedUpgradeServer() {
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::joined);
        NeoForge.EVENT_BUS.addListener(this::tick);
        if (FMLEnvironment.dist == Dist.CLIENT) AffixedUpgradeClient.install();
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
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        expectedInputs.add(sword);
        expectedInputs.add(new ItemStack(Items.IRON_INGOT, 64));
        expectedInputs.add(new ItemStack(Items.LAPIS_LAZULI, 64));
        expectedInputs.add(new ItemStack(Items.QUARTZ, 4));
        expectedInputs.add(new ItemStack(Items.NETHER_STAR, 2));
        for (int i = 0; i < expectedInputs.size(); i++) player.getInventory().setItem(9 + i, expectedInputs.get(i).copy());
        player.containerMenu.broadcastChanges();
        report.put("fixtureSetup", "Official Apotheosis common Violent affix on an enchanted damaged diamond sword; +0 to +1 uses existing 100% odds; no RNG seam or configuration override");
        transition("OPEN");
    }

    private void tick(ServerTickEvent.Post event) {
        if (server == null || finished) return;
        try {
            require(server.getTickCount() - stageTick < (stage.equals("WAIT_CLIENT") ? 6000 : 1000), "Timed out in " + stage);
            var control = read(OUT.resolve("control.json"));
            String action = text(control, "action");
            require(!action.equals("client_failed"), "Client failed: " + text(control, "reason"));
            if (stage.equals("WAIT_CLIENT") && player != null && action.equals("ready")) prepare();
            else if (stage.equals("OPEN") && player.containerMenu instanceof ForgeMenu menu) {
                firstMenuId = menu.containerId;
                transition("LOAD");
            } else if (stage.equals("LOAD") && action.equals("inputs_loaded") && player.containerMenu instanceof ForgeMenu menu) {
                for (int i = 0; i < 5; i++) require(ItemStack.matches(expectedInputs.get(i), menu.inputs().getItem(i)), "Native loading changed input " + i);
                require(menu.getCarried().isEmpty() && EnhancementEngine.availableXp(player) == xpBefore, "Loading changed XP or cursor");
                require(menu.value(0) == 0 && menu.value(1) == 1 && menu.decimal(2) == 1 && menu.decimal(4) == 0,
                        "Safe starting quote differs from existing defaults");
                require(menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 1 && menu.decimal(12) == .1
                        && menu.value(10) == 1 && menu.value(9) == 0, "Costs, damage or eligibility changed");
                consumedQuote = menu.quoteRevision();
                beforeWeapon = menu.inputs().getItem(0).copy();
                report.put("displayedQuote", Map.of("fromTier", 0, "targetTier", 1, "successChance", 1,
                        "conditionalDowngradeChance", 0, "iron", 1, "lapis", 1, "xpPoints", 1,
                        "optionalQuartz", 1, "totalDamageBonus", .1, "revision", consumedQuote));
                transition("PREVIEW");
            } else if (stage.equals("PREVIEW") && player.containerMenu instanceof ForgeMenu menu
                    && EnhancementData.level(menu.inputs().getItem(0)) == 1 && menu.quoteRevision() != consumedQuote) {
                verifyUpgrade(menu);
                afterQuote = menu.quoteRevision();
                xpAfter = EnhancementEngine.availableXp(player);
                for (int i = 0; i < 5; i++) afterInputs.add(menu.inputs().getItem(i).copy());
                require(EnhancementEngine.preview(player, menu.inputs()).canEnhance(), "A duplicate must be rejected while another paid upgrade is otherwise possible");
                transition("UPGRADED");
            } else if (stage.equals("UPGRADED") && action.equals("replay_rejection_seen")) {
                require(control.get("consumedQuote").getAsInt() == consumedQuote, "Client replay did not identify the consumed quote");
                verifyUnchanged();
                transition("OBSERVE_REPLAY");
            } else if (stage.equals("OBSERVE_REPLAY")) {
                verifyUnchanged();
                if (server.getTickCount() - stageTick >= 80) {
                    report.put("consumedQuoteReplay", Map.of("status", "PASS", "consumedQuote", consumedQuote,
                            "currentQuote", afterQuote, "rejectionReplyObservedByClient", true, "observationTicks", server.getTickCount() - stageTick,
                            "allInputComponentsAndCountsUnchanged", true, "xpUnchanged", true,
                            "nextUpgradeOtherwiseAffordable", true));
                    transition("REPLAY_VERIFIED");
                }
            } else if (stage.equals("REPLAY_VERIFIED") && action.equals("evidence_captured")) {
                verifyUnchanged();
                report.put("status", "PASS");
                report.put("caseCount", 1);
                report.put("caseName", "already_affixed_native_upgrade_preserves_attributes_and_charges_once");
                report.put("productionChanges", "None; the exact prior production package and approved defaults are unchanged");
                report.put("finishedAt", Instant.now().toString());
                write(OUT.resolve("server-result.json"), report);
                transition("DISCONNECT");
            } else if (stage.equals("DISCONNECT") && server.getPlayerList().getPlayerCount() == 0) {
                server.saveEverything(false, true, true);
                report.put("gracefulPlayerDisconnectAndSave", true);
                write(OUT.resolve("server-result.json"), report);
                finished = true;
                server.halt(false);
            }
        } catch (Throwable failure) { fail(failure); }
    }

    private void verifyUpgrade(ForgeMenu menu) throws Exception {
        ordinaryPlayer();
        require(menu.containerId == firstMenuId && menu.getCarried().isEmpty(), "Upgrade changed menu or cursor");
        ItemStack after = menu.inputs().getItem(0);
        require(after.getCount() == 1 && EnhancementData.level(after) == 1, "Expected exactly one +1 weapon");
        require(apothComponents(beforeWeapon).equals(apothComponents(after)), "Upgrade changed existing Apotheosis affixes or rarity");
        List<String> attributesBefore = foreignModifiers(beforeWeapon), attributesAfter = foreignModifiers(after);
        require(attributesBefore.equals(attributesAfter), "Upgrade changed an existing attribute modifier");
        var oldEnchantments = EnchantmentHelper.getEnchantmentsForCrafting(beforeWeapon);
        var newEnchantments = EnchantmentHelper.getEnchantmentsForCrafting(after);
        for (var enchantment : oldEnchantments.keySet())
            require(newEnchantments.getLevel(enchantment) >= oldEnchantments.getLevel(enchantment), "Upgrade removed or reduced an existing enchantment");
        ItemStack normalized = after.copy();
        normalized.set(DataComponents.CUSTOM_DATA, beforeWeapon.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY));
        normalized.set(DataComponents.ENCHANTMENTS, beforeWeapon.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY));
        require(ItemStack.matches(beforeWeapon, normalized), "Unrelated item identity, name, durability or data component changed");
        var oldCustom = beforeWeapon.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        var newCustom = after.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        oldCustom.remove(EnhancementData.KEY); newCustom.remove(EnhancementData.KEY);
        require(oldCustom.equals(newCustom), "Foreign custom data changed");
        require(EnhancementData.style(beforeWeapon).equals(EnhancementData.style(after))
                && EnhancementData.cosmeticSeed(beforeWeapon) == EnhancementData.cosmeticSeed(after)
                && EnhancementData.unlocked(beforeWeapon) == EnhancementData.unlocked(after), "Upgrade changed persisted cosmetics or unlock");
        require(Math.abs(attackDamage(after) - attackDamage(beforeWeapon) - .1) < 0.000001, "Enhancement did not compose with the existing affix");
        require(menu.inputs().getItem(1).getCount() == 63 && menu.inputs().getItem(2).getCount() == 63
                && menu.inputs().getItem(3).getCount() == 3 && menu.inputs().getItem(4).getCount() == 2
                && EnhancementEngine.availableXp(player) == xpBefore - 1, "Upgrade inputs were not charged exactly once");
        report.put("preservation", Map.of("status", "PASS", "apotheosisComponentsSha256Before", hash(apothComponents(beforeWeapon).toString()),
                "apotheosisComponentsSha256After", hash(apothComponents(after).toString()),
                "foreignAttributeModifiersBefore", attributesBefore, "foreignAttributeModifiersAfter", attributesAfter,
                "attackModifierSumBefore", attackDamage(beforeWeapon), "attackModifierSumAfter", attackDamage(after),
                "allUnrelatedComponentsPreserved", true, "existingEnchantmentsPreserved", true, "cosmeticsAndUnlockPreserved", true));
        report.put("charging", Map.of("status", "PASS", "before", Map.of("iron", 64, "lapis", 64, "quartz", 4, "netherStars", 2, "xpPoints", xpBefore),
                "after", Map.of("iron", 63, "lapis", 63, "quartz", 3, "netherStars", 2, "xpPoints", EnhancementEngine.availableXp(player)),
                "charged", Map.of("iron", 1, "lapis", 1, "quartz", 1, "netherStars", 0, "xpPoints", 1)));
    }

    private void verifyUnchanged() {
        ordinaryPlayer();
        require(player.containerMenu instanceof ForgeMenu, "Replay closed the actual forge");
        var menu = (ForgeMenu) player.containerMenu;
        require(menu.containerId == firstMenuId && menu.quoteRevision() == afterQuote, "Replay changed the current menu or quote");
        for (int i = 0; i < 5; i++) require(ItemStack.matches(afterInputs.get(i), menu.inputs().getItem(i)), "Replay changed input " + i);
        require(EnhancementEngine.availableXp(player) == xpAfter && menu.getCarried().isEmpty(), "Replay changed XP or cursor");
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
        write(OUT.resolve("state.json"), Map.of("stage", stage, "caseId", "already-affixed-upgrade"));
        System.out.println("AFFIXED_UPGRADE_STAGE " + stage);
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
