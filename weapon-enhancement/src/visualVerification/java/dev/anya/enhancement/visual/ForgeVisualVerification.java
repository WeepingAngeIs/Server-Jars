package dev.anya.enhancement.visual;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.client.ClientEffectsConfig;
import dev.anya.enhancement.client.EffectSchedule;
import dev.anya.enhancement.client.ForgeScreen;
import dev.anya.enhancement.client.WeaponEffects;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.menu.ForgeMenu;
import dev.anya.enhancement.network.ForgeActionPayload;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Verification-only: never included in the distributable mod JAR. */
@Mod("enhancementforge_visual")
public final class ForgeVisualVerification {
    private enum Stage {
        LOAD, FORGE_LOCKED, FORGE_UNLOCKED, FORGE_ROLL, FORGE_STALE_REPLAY,
        REROLL_BEFORE, REROLL_AFTER,
        EQUIP_7, TIER_7, EQUIP_12, TIER_12, EQUIP_13, TIER_13,
        REDUCED, OFF, THIRD_PERSON, DONE
    }

    private static final Path OUTPUT = Path.of(System.getProperty("enhancementforge.visualDir", "build/visual"));
    private static final BlockPos FORGE = new BlockPos(0, 240, 0);
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final Map<String, Object> RUNTIME_IDENTITY = new LinkedHashMap<>();
    private static final List<String> IMAGES = new ArrayList<>();
    private static final long STARTED = System.nanoTime();
    private static Stage stage = Stage.LOAD;
    private static int ticksInStage;
    private static volatile Throwable serverFailure;
    private static volatile long expectedSeed;
    private static volatile int actualRollTier = -1;
    private static WeaponEffects.Diagnostics baseline;
    private static ItemStack beforeModeChanges;
    private static long lastSparkTick = -1000, lastArcTick = -1000;
    private static long lastSparks, lastArcs;
    private static long fullParticles, reducedParticles;
    private static int shiningTicks, normalTicks;
    private static boolean lockedShot, unlockedShot, shineShot, sparkShot, arcShot, offShot, thirdShot;
    private static boolean reducedShot, rerollBeforeShot, rerollAfterShot;
    private static boolean captureLocked, captureUnlocked, captureRerollBefore, captureRerollAfter;
    private static int rollMaterialBefore, rollLapisBefore;
    private static int submittedQuote, materialAfterRoll, lapisAfterRoll, xpAfterRoll;
    private static ItemStack weaponAfterRoll;
    private static ItemStack weaponBeforeReroll, rerollMaterialBefore, rerollLapisBefore, rerollRelicBefore;
    private static int rerollPrismsBefore, rerollXpBefore, rerollQuote;
    private static boolean runtimeIdentityChecked;
    private static boolean finished;

    public ForgeVisualVerification() {
        NeoForge.EVENT_BUS.addListener(ForgeVisualVerification::tick);
        NeoForge.EVENT_BUS.addListener(ForgeVisualVerification::frame);
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (finished) {
            mc.stop();
            return;
        }
        try {
            if (!runtimeIdentityChecked) {
                REPORT.put("startedAt", java.time.Instant.now().toString());
                REPORT.put("runtimeIdentity", RUNTIME_IDENTITY);
                VerificationRuntimeIdentity.verify(RUNTIME_IDENTITY, true);
                runtimeIdentityChecked = true;
            }
            require(System.nanoTime() - STARTED < 480_000_000_000L, "Visual harness exceeded eight-minute wall-clock limit");
            if (serverFailure != null) throw new AssertionError("Integrated server action failed", serverFailure);
            if (mc.player == null || mc.level == null) {
                // A copied disposable verification world can show Minecraft's
                // experimental-settings warning before quick-play opens it.
                if (mc.screen != null) for (var child : List.copyOf(mc.screen.children())) {
                    if (child instanceof Button button && (button.getMessage().getString().equals("Proceed")
                            || button.getMessage().getString().equals("I know what I'm doing!"))) {
                        button.onPress();
                        break;
                    }
                }
                return;
            }
            ticksInStage++;
            require(ticksInStage < 700, "Timed out in visual stage " + stage);
            updateParticleTimes(mc);
            switch (stage) {
                case LOAD -> {
                    if (mc.player.tickCount < 50 || mc.getSingleplayerServer() == null) return;
                    require(ClientEffectsConfig.SPEC.isLoaded(), "Client config was not loaded");
                    setMode(EffectSchedule.Mode.FULL);
                    mc.options.guiScale().set(3);
                    mc.options.fov().set(65);
                    mc.options.bobView().set(false);
                    mc.options.particles().set(ParticleStatus.ALL);
                    mc.options.pauseOnLostFocus = false;
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.hideGui = false;
                    mc.resizeDisplay();
                    serverAction(mc, ForgeVisualVerification::prepareForge);
                    next(Stage.FORGE_LOCKED);
                }
                case FORGE_LOCKED -> {
                    if (!(mc.screen instanceof ForgeScreen) || !(mc.player.containerMenu instanceof ForgeMenu menu)
                            || EnhancementData.level(menu.inputs().getItem(0)) != 11 || ticksInStage < 15) return;
                    assertMenuPreview(menu, true);
                    assertWidgetsVisible(mc);
                    captureLocked = true;
                    if (!lockedShot) return;
                    REPORT.put("openedByServerGameModeUseItemOn", true);
                    REPORT.put("clientPreviewSuccess", menu.decimal(2));
                    REPORT.put("clientPreviewConditionalDowngrade", menu.decimal(4));
                    REPORT.put("clientPreviewDamage", menu.decimal(12));
                    pressActionButton(mc, "Unlock");
                    next(Stage.FORGE_UNLOCKED);
                }
                case FORGE_UNLOCKED -> {
                    if (!(mc.player.containerMenu instanceof ForgeMenu menu)
                            || !EnhancementData.unlocked(menu.inputs().getItem(0)) || ticksInStage < 10) return;
                    assertMenuPreview(menu, false);
                    require(menu.inputs().getItem(4).isEmpty(), "Unlock button did not consume exactly the one relic");
                    captureUnlocked = true;
                    if (!unlockedShot) return;
                    verifyEffectsButton(mc);
                    REPORT.put("actualUnlockPacket", "PASS via visible active Unlock button callback and quoted payload");
                    rollMaterialBefore = menu.inputs().getItem(1).getCount();
                    rollLapisBefore = menu.inputs().getItem(2).getCount();
                    submittedQuote = menu.quoteRevision();
                    pressActionButton(mc, "Enhance");
                    next(Stage.FORGE_ROLL);
                }
                case FORGE_ROLL -> {
                    if (!(mc.player.containerMenu instanceof ForgeMenu menu) || ticksInStage < 12
                            || menu.inputs().getItem(1).getCount() == rollMaterialBefore) return;
                    require(menu.inputs().getItem(1).getCount() == rollMaterialBefore - 1
                            && menu.inputs().getItem(2).getCount() == rollLapisBefore - 1,
                            "One client button packet did not charge exactly one attempt");
                    actualRollTier = EnhancementData.level(menu.inputs().getItem(0));
                    require(actualRollTier >= 10 && actualRollTier <= 12,
                            "Actual +12 attempt produced an invalid tier: " + actualRollTier);
                    require(EnhancementData.unlocked(menu.inputs().getItem(0)), "Attempt lost permanent unlock");
                    REPORT.put("actualEnhancePacket", "PASS via visible active Enhance button callback and quoted payload; retained weapon at +" + actualRollTier);
                    require(menu.quoteRevision() != submittedQuote, "Accepted attempt did not invalidate its previous quote");
                    materialAfterRoll = menu.inputs().getItem(1).getCount();
                    lapisAfterRoll = menu.inputs().getItem(2).getCount();
                    xpAfterRoll = menu.value(16);
                    weaponAfterRoll = menu.inputs().getItem(0).copy();
                    PacketDistributor.sendToServer(new ForgeActionPayload(menu.containerId, 0, submittedQuote));
                    next(Stage.FORGE_STALE_REPLAY);
                }
                case FORGE_STALE_REPLAY -> {
                    if (!(mc.player.containerMenu instanceof ForgeMenu menu) || ticksInStage < 20) return;
                    require(menu.inputs().getItem(1).getCount() == materialAfterRoll
                                    && menu.inputs().getItem(2).getCount() == lapisAfterRoll
                                    && menu.value(16) == xpAfterRoll,
                            "Replayed stale quote charged resources or XP");
                    require(ItemStack.isSameItemSameComponents(weaponAfterRoll, menu.inputs().getItem(0)),
                            "Replayed stale quote changed the weapon");
                    REPORT.put("staleQuoteReplay", "PASS: replayed real client payload did not charge or alter the weapon");
                    serverAction(mc, player -> {
                        require(player.containerMenu instanceof ForgeMenu, "Reroll fixture requires the actual open forge");
                        ForgeMenu serverMenu = (ForgeMenu) player.containerMenu;
                        ItemStack cosmetic = weapon(13, "aurora", 314159L);
                        EnhancementData.setUnlocked(cosmetic, true);
                        serverMenu.inputs().setItem(0, cosmetic);
                        serverMenu.inputs().setItem(3, new ItemStack(EnhancementForge.STYLE_PRISM.get(), 2));
                        serverMenu.broadcastChanges();
                    });
                    next(Stage.REROLL_BEFORE);
                }
                case REROLL_BEFORE -> {
                    if (!(mc.screen instanceof ForgeScreen) || !(mc.player.containerMenu instanceof ForgeMenu menu)
                            || ticksInStage < 15 || EnhancementData.level(menu.inputs().getItem(0)) != 13
                            || !EnhancementData.style(menu.inputs().getItem(0)).equals("aurora")
                            || menu.inputs().getItem(3).getCount() != 2 || menu.value(19) != 1) return;
                    assertWidgetsVisible(mc);
                    captureRerollBefore = true;
                    if (!rerollBeforeShot) return;
                    weaponBeforeReroll = menu.inputs().getItem(0).copy();
                    rerollMaterialBefore = menu.inputs().getItem(1).copy();
                    rerollLapisBefore = menu.inputs().getItem(2).copy();
                    rerollRelicBefore = menu.inputs().getItem(4).copy();
                    rerollPrismsBefore = menu.inputs().getItem(3).getCount();
                    rerollXpBefore = menu.value(16);
                    rerollQuote = menu.quoteRevision();
                    pressActionButton(mc, "Reroll style");
                    next(Stage.REROLL_AFTER);
                }
                case REROLL_AFTER -> {
                    if (!(mc.player.containerMenu instanceof ForgeMenu menu) || ticksInStage < 15
                            || menu.inputs().getItem(3).getCount() == rerollPrismsBefore) return;
                    require(menu.inputs().getItem(3).getCount() == rerollPrismsBefore - 1,
                            "Real cosmetic reroll did not consume exactly one prism");
                    require(menu.quoteRevision() != rerollQuote, "Real cosmetic reroll did not acknowledge its quote");
                    require(menu.value(16) == rerollXpBefore, "Cosmetic reroll charged XP");
                    require(ItemStack.matches(rerollMaterialBefore, menu.inputs().getItem(1))
                                    && ItemStack.matches(rerollLapisBefore, menu.inputs().getItem(2))
                                    && ItemStack.matches(rerollRelicBefore, menu.inputs().getItem(4)),
                            "Cosmetic reroll charged an unrelated input item");
                    ItemStack rerolled = menu.inputs().getItem(0);
                    String beforeStyle = EnhancementData.style(weaponBeforeReroll);
                    String afterStyle = EnhancementData.style(rerolled);
                    require(EnhancementData.isKnownStyle(afterStyle), "Cosmetic reroll produced an unknown style");
                    ItemStack normalized = rerolled.copy();
                    EnhancementData.setStyle(normalized, beforeStyle);
                    require(ItemStack.matches(weaponBeforeReroll, normalized),
                            "Actual client reroll changed weapon data other than cosmetic style");
                    REPORT.put("actualRerollPacket", Map.of("status", "PASS", "path", "visible active Reroll style button callback and quoted payload",
                            "styleBefore", beforeStyle, "styleAfter", afterStyle, "styleChanged", !beforeStyle.equals(afterStyle),
                            "prismsConsumed", 1, "xpUnchanged", true, "otherInputsUnchanged", true, "onlyStyleMayChange", true));
                    captureRerollAfter = true;
                    if (!rerollAfterShot) return;
                    mc.player.closeContainer();
                    // F1 also hides the first-person weapon; keep native hand
                    // and HUD visible so these captures actually show it.
                    mc.options.hideGui = false;
                    mc.gui.getChat().clearMessages(false);
                    equip(mc, 7, "pearl");
                    next(Stage.EQUIP_7);
                }
                case EQUIP_7 -> {
                    if (!equipped(mc, 7, "pearl")) return;
                    baseline = WeaponEffects.diagnostics();
                    shiningTicks = normalTicks = 0;
                    next(Stage.TIER_7);
                }
                case TIER_7 -> {
                    countShine(mc);
                    if (ticksInStage < 260 || !shineShot) return;
                    var now = WeaponEffects.diagnostics();
                    require(shiningTicks > 0 && normalTicks > shiningTicks * 5,
                            "+7 shine was absent or constant: shine=" + shiningTicks + ", normal=" + normalTicks);
                    require(now.sparkParticles() == baseline.sparkParticles()
                            && now.arcParticles() == baseline.arcParticles()
                            && now.auraParticles() == baseline.auraParticles(), "+7 leaked high-tier particles");
                    REPORT.put("tier7", Map.of("shiningTicks", shiningTicks, "normalTicks", normalTicks,
                            "particles", now.emittedParticles() - baseline.emittedParticles()));
                    equip(mc, 12, "rose");
                    next(Stage.EQUIP_12);
                }
                case EQUIP_12 -> {
                    if (!equipped(mc, 12, "rose")) return;
                    baseline = WeaponEffects.diagnostics();
                    next(Stage.TIER_12);
                }
                case TIER_12 -> {
                    if (ticksInStage < 120 || !sparkShot) return;
                    var now = WeaponEffects.diagnostics();
                    require(now.sparkParticles() > baseline.sparkParticles(), "+12 produced no actual sparks");
                    require(now.arcParticles() == baseline.arcParticles() && now.auraParticles() == baseline.auraParticles(),
                            "+12 leaked +13 arcs/aura");
                    REPORT.put("tier12", Map.of("sparks", now.sparkParticles() - baseline.sparkParticles()));
                    equip(mc, 13, "aurora");
                    next(Stage.EQUIP_13);
                }
                case EQUIP_13 -> {
                    if (!equipped(mc, 13, "aurora")) return;
                    baseline = WeaponEffects.diagnostics();
                    beforeModeChanges = mc.player.getMainHandItem().copy();
                    next(Stage.TIER_13);
                }
                case TIER_13 -> {
                    if (ticksInStage < 240 || !arcShot) return;
                    var now = WeaponEffects.diagnostics();
                    require(now.arcParticles() > baseline.arcParticles() && now.auraParticles() > baseline.auraParticles(),
                            "+13 did not emit both actual arcs and aura");
                    require(now.renderedArcSegments() > baseline.renderedArcSegments(),
                            "+13 render hook submitted no connected arc geometry");
                    require(now.maximumParticlesInTick() <= 32, "Default global particle cap exceeded");
                    fullParticles = now.emittedParticles() - baseline.emittedParticles();
                    REPORT.put("tier13Full", Map.of("particlesOver240Ticks", fullParticles,
                            "arcs", now.arcParticles() - baseline.arcParticles(),
                            "aura", now.auraParticles() - baseline.auraParticles(),
                            "renderedArcSegments", now.renderedArcSegments() - baseline.renderedArcSegments(),
                            "maximumParticlesInTick", now.maximumParticlesInTick()));
                    setMode(EffectSchedule.Mode.REDUCED);
                    baseline = WeaponEffects.diagnostics();
                    next(Stage.REDUCED);
                }
                case REDUCED -> {
                    if (ticksInStage < 240 || !reducedShot) return;
                    var now = WeaponEffects.diagnostics();
                    reducedParticles = now.emittedParticles() - baseline.emittedParticles();
                    require(reducedParticles > 0 && reducedParticles < fullParticles / 2,
                            "Reduced mode did not substantially reduce emissions: " + fullParticles + " / " + reducedParticles);
                    require(ItemStack.isSameItemSameComponents(beforeModeChanges, mc.player.getMainHandItem()),
                            "Local reduced mode changed weapon components");
                    REPORT.put("reduced", Map.of("particlesOver240Ticks", reducedParticles, "itemUnchanged", true));
                    setMode(EffectSchedule.Mode.OFF);
                    baseline = WeaponEffects.diagnostics();
                    next(Stage.OFF);
                }
                case OFF -> {
                    require(!mc.player.getMainHandItem().hasFoil(), "Off mode still forced enhancement shine");
                    if (ticksInStage < 60 || !offShot) return;
                    require(WeaponEffects.diagnostics().emittedParticles() == baseline.emittedParticles(),
                            "Off mode emitted enhancement particles");
                    require(WeaponEffects.diagnostics().renderedArcSegments() == baseline.renderedArcSegments(),
                            "Off mode rendered connected enhancement arc geometry");
                    require(ItemStack.isSameItemSameComponents(beforeModeChanges, mc.player.getMainHandItem()),
                            "Local off mode changed weapon components");
                    REPORT.put("off", Map.of("particlesOver60Ticks", 0, "renderedArcSegments", 0, "itemUnchanged", true));
                    setMode(EffectSchedule.Mode.FULL);
                    mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
                    baseline = WeaponEffects.diagnostics();
                    next(Stage.THIRD_PERSON);
                }
                case THIRD_PERSON -> {
                    if (ticksInStage < 80 || !thirdShot) return;
                    require(WeaponEffects.diagnostics().arcParticles() > baseline.arcParticles(),
                            "Third-person +13 emitted no arc");
                    REPORT.put("thirdPerson", "PASS: native third-person camera with held weapon effects");
                    finish(mc, null);
                }
                case DONE -> {}
            }
        } catch (Throwable failure) {
            finish(mc, failure);
        }
    }

    private static void frame(RenderFrameEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            if (captureLocked && !lockedShot && mc.screen instanceof ForgeScreen) {
                capture(mc, "forge-plus12-locked.png");
                lockedShot = true;
            } else if (captureUnlocked && !unlockedShot && mc.screen instanceof ForgeScreen) {
                capture(mc, "forge-plus12-ready.png");
                unlockedShot = true;
            } else if (captureRerollBefore && !rerollBeforeShot && mc.screen instanceof ForgeScreen) {
                capture(mc, "forge-style-before-reroll.png");
                rerollBeforeShot = true;
            } else if (captureRerollAfter && !rerollAfterShot && mc.screen instanceof ForgeScreen) {
                capture(mc, "forge-style-after-reroll.png");
                rerollAfterShot = true;
            }
            if (mc.screen != null) return;
            long now = mc.level.getGameTime();
            if (stage == Stage.TIER_7 && !shineShot && ticksInStage > 10 && mc.player.getMainHandItem().hasFoil()) {
                capture(mc, "weapon-plus7-occasional-shine.png");
                shineShot = true;
            } else if (stage == Stage.TIER_12 && !sparkShot && ticksInStage > 10
                    && now - lastSparkTick >= 2 && now - lastSparkTick <= 5) {
                capture(mc, "weapon-plus12-sparks.png");
                sparkShot = true;
            } else if (stage == Stage.TIER_13 && !arcShot && ticksInStage > 10
                    && now - lastArcTick >= 2 && now - lastArcTick <= 4) {
                capture(mc, "weapon-plus13-arcs-aura.png");
                arcShot = true;
            } else if (stage == Stage.REDUCED && !reducedShot && ticksInStage > 20
                    && now - lastArcTick >= 2 && now - lastArcTick <= 4) {
                require(ClientEffectsConfig.mode() == EffectSchedule.Mode.REDUCED, "Reduced capture mode changed unexpectedly");
                capture(mc, "weapon-plus13-effects-reduced.png");
                reducedShot = true;
            } else if (stage == Stage.OFF && !offShot && ticksInStage > 20) {
                capture(mc, "weapon-plus13-effects-off.png");
                offShot = true;
            } else if (stage == Stage.THIRD_PERSON && !thirdShot && ticksInStage > 12
                    && now - lastArcTick >= 2 && now - lastArcTick <= 4) {
                capture(mc, "weapon-plus13-third-person.png");
                thirdShot = true;
            }
        } catch (Throwable failure) {
            finish(mc, failure);
        }
    }

    private static void prepareForge(ServerPlayer player) {
        var level = player.serverLevel();
        level.getServer().setDifficulty(Difficulty.PEACEFUL, true);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, level.getServer());
        level.setDayTime(6000);
        level.setWeatherParameters(6000, 0, false, false);
        for (int x = -8; x <= 8; x++) for (int z = -8; z <= 8; z++) {
            level.setBlockAndUpdate(new BlockPos(x, 239, z), Blocks.SMOOTH_STONE.defaultBlockState());
        }
        for (int x = -6; x <= 6; x++) for (int y = 240; y <= 247; y++) {
            level.setBlockAndUpdate(new BlockPos(x, y, -3), Blocks.GRAY_CONCRETE.defaultBlockState());
        }
        level.setBlockAndUpdate(FORGE, EnhancementForge.FORGE_BLOCK.get().defaultBlockState());
        player.setGameMode(GameType.SURVIVAL);
        player.getAbilities().invulnerable = true;
        player.onUpdateAbilities();
        player.connection.teleport(0.5, 240, 2.5, 180, 0);
        player.fallDistance = 0;
        player.getInventory().clearContent();
        player.getInventory().selected = 0;
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.giveExperiencePoints(1000);
        var hit = new BlockHitResult(Vec3.atCenterOf(FORGE), Direction.SOUTH, FORGE, false);
        var result = player.gameMode.useItemOn(player, level, ItemStack.EMPTY, InteractionHand.MAIN_HAND, hit);
        require(result.consumesAction() && player.containerMenu instanceof ForgeMenu,
                "Actual ForgeBlock right-click did not open ForgeMenu");
        ForgeMenu menu = (ForgeMenu) player.containerMenu;
        ItemStack weapon = weapon(11, "moonstone", 0);
        menu.inputs().setItem(0, weapon);
        menu.inputs().setItem(1, new ItemStack(EnhancementForge.FLUORITE.get(), 64));
        menu.inputs().setItem(2, new ItemStack(Items.LAPIS_LAZULI, 64));
        menu.inputs().setItem(4, new ItemStack(Items.NETHER_STAR));
        menu.broadcastChanges();
    }

    private static void assertMenuPreview(ForgeMenu menu, boolean locked) {
        require(menu.value(0) == 11 && menu.value(1) == 12, "Client tier preview is wrong");
        require(Double.compare(menu.decimal(2), 0.0025) == 0, "Client success odds corrupted: " + menu.decimal(2));
        require(Double.compare(menu.decimal(4), 0.005) == 0, "Client downgrade odds corrupted: " + menu.decimal(4));
        require(Double.compare(menu.decimal(12), 4.0) == 0, "Client total damage corrupted: " + menu.decimal(12));
        require(menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 2, "Client costs do not match defaults");
        require(menu.value(9) == (locked ? 1 : 0), "One-time unlock requirement is not synchronized");
        require(menu.value(10) == (locked ? 0 : 1), "Enhance button readiness differs from server state");
    }

    private static void assertWidgetsVisible(Minecraft mc) {
        for (var child : mc.screen.children()) if (child instanceof Button button) {
            require(button.getX() >= 0 && button.getY() >= 0
                    && button.getX() + button.getWidth() <= mc.screen.width
                    && button.getY() + button.getHeight() <= mc.screen.height,
                    "Forge button clips outside the GUI-scale-3 screen: " + button.getMessage().getString());
        }
        REPORT.put("guiScale3ButtonsFit", true);
    }

    private static void verifyEffectsButton(Minecraft mc) throws Exception {
        Button effects = null;
        for (var child : mc.screen.children()) if (child instanceof Button button
                && button.getMessage().getString().startsWith("Effects:")) effects = button;
        require(effects != null, "Forge has no Effects button");
        effects.onPress();
        require(ClientEffectsConfig.mode() == EffectSchedule.Mode.REDUCED, "Effects button did not select Reduced");
        effects.onPress();
        require(ClientEffectsConfig.mode() == EffectSchedule.Mode.OFF, "Effects button did not select Off");
        effects.onPress();
        require(ClientEffectsConfig.mode() == EffectSchedule.Mode.FULL, "Effects button did not restore Full");
        String saved = Files.readString(FMLPaths.CONFIGDIR.get().resolve("enhancementforge-client.toml"));
        require(saved.matches("(?s).*\\bmode\\s*=\\s*\"FULL\".*"), "Effects preference was not saved to client config");
        REPORT.put("effectsButtonCycleAndPersistence", "PASS");
    }

    private static void pressActionButton(Minecraft mc, String label) {
        require(mc.screen instanceof ForgeScreen, "Expected the real ForgeScreen for " + label);
        Button selected = null;
        for (var child : mc.screen.children()) if (child instanceof Button button
                && button.getMessage().getString().equals(label)) selected = button;
        require(selected != null && selected.visible && selected.active,
                "Expected a visible active forge button: " + label);
        selected.onPress();
        // The real screen callback must lock all gameplay actions immediately
        // until the server returns a fresh quote; Effects remains local/usable.
        for (var child : mc.screen.children()) if (child instanceof Button button
                && List.of("Enhance", "Unlock", "Reroll style").contains(button.getMessage().getString())) {
            require(!button.active, "Forge did not mark its pending quote after pressing " + label);
        }
        String action = label.equals("Reroll style") ? "reroll" : label.toLowerCase(java.util.Locale.ROOT);
        REPORT.put(action + "ButtonPendingLock", true);
    }

    private static void equip(Minecraft mc, int tier, String style) {
        serverAction(mc, player -> {
            if (player.containerMenu instanceof ForgeMenu) player.closeContainer();
            expectedSeed = -player.serverLevel().getGameTime() - 40;
            ItemStack stack = weapon(tier, style, expectedSeed);
            EnhancementData.setUnlocked(stack, true);
            player.getInventory().selected = 0;
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.containerMenu.broadcastChanges();
        });
    }

    private static ItemStack weapon(int tier, String style, long seed) {
        ItemStack stack = new ItemStack(Items.DIAMOND_SWORD);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Moonlit Blade"));
        EnhancementData.setLevel(stack, tier);
        EnhancementData.setStyle(stack, style);
        EnhancementData.setCosmeticSeed(stack, seed);
        return stack;
    }

    private static boolean equipped(Minecraft mc, int tier, String style) {
        ItemStack stack = mc.player.getMainHandItem();
        return mc.screen == null && ticksInStage >= 12 && EnhancementData.level(stack) == tier
                && EnhancementData.style(stack).equals(style) && EnhancementData.cosmeticSeed(stack) == expectedSeed;
    }

    private static void updateParticleTimes(Minecraft mc) {
        var d = WeaponEffects.diagnostics();
        if (d.sparkParticles() != lastSparks) lastSparkTick = mc.level.getGameTime();
        if (d.arcParticles() != lastArcs) lastArcTick = mc.level.getGameTime();
        lastSparks = d.sparkParticles();
        lastArcs = d.arcParticles();
    }

    private static void countShine(Minecraft mc) {
        if (mc.player.getMainHandItem().hasFoil()) shiningTicks++; else normalTicks++;
    }

    private static void setMode(EffectSchedule.Mode mode) {
        ClientEffectsConfig.MODE.set(mode);
        ClientEffectsConfig.SPEC.save();
    }

    private static void capture(Minecraft mc, String filename) throws Exception {
        Files.createDirectories(OUTPUT);
        try (NativeImage pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            require(pixels.getWidth() == 1280 && pixels.getHeight() == 800,
                    "Unexpected native screenshot dimensions " + pixels.getWidth() + "x" + pixels.getHeight());
            pixels.writeToFile(OUTPUT.resolve(filename));
        }
        IMAGES.add(filename);
        System.out.println("ENHANCEMENT_FORGE_VISUAL_CAPTURE " + filename);
    }

    private static void serverAction(Minecraft mc, Consumer<ServerPlayer> action) {
        UUID id = mc.player.getUUID();
        var server = mc.getSingleplayerServer();
        require(server != null, "Visual check requires its disposable integrated server");
        server.execute(() -> {
            try {
                ServerPlayer player = server.getPlayerList().getPlayer(id);
                require(player != null, "Integrated server player not found");
                action.accept(player);
            } catch (Throwable failure) { serverFailure = failure; }
        });
    }

    private static void next(Stage value) {
        stage = value;
        ticksInStage = 0;
    }

    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return;
        finished = true;
        REPORT.put("status", failure == null ? "PASS" : "FAIL");
        REPORT.put("finishedAt", java.time.Instant.now().toString());
        REPORT.put("lastStage", stage.toString());
        REPORT.put("screenshots", IMAGES);
        REPORT.put("captureMethod", "Native Minecraft main render target after RenderFrameEvent.Post; 1280x800, no image compositing");
        REPORT.put("fixtureNote", "Actual forge block interaction and visible Unlock/Enhance/Reroll style button callbacks use gameplay entry points and the screen's pending-quote lock. Tiered visual weapons, including the pre-reroll +13 Aurora weapon, are server-synchronized test fixtures, not claimed random upgrade successes. The reroll outcome is the actual server roll and may retain the same style.");
        if (failure != null) {
            REPORT.put("failure", failure.toString());
            failure.printStackTrace();
        }
        try {
            Files.createDirectories(OUTPUT);
            Files.writeString(OUTPUT.resolve("visual-verification.json"),
                    new GsonBuilder().setPrettyPrinting().create().toJson(REPORT), StandardCharsets.UTF_8);
        } catch (Exception writeFailure) {
            writeFailure.printStackTrace();
            failure = writeFailure;
        }
        System.out.println(failure == null ? "ENHANCEMENT_FORGE_VISUAL_PASS" : "ENHANCEMENT_FORGE_VISUAL_FAIL");
        stage = Stage.DONE;
        mc.stop();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
