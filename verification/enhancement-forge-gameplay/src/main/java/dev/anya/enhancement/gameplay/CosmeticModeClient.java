package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.enhancement.client.ClientEffectsConfig;
import dev.anya.enhancement.client.EffectSchedule;
import dev.anya.enhancement.client.ForgeScreen;
import dev.anya.enhancement.client.WeaponEffects;
import dev.anya.enhancement.core.EnhancementData;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** The packaged renderer emits every particle; this fixture observes its existing diagnostics. */
final class CosmeticModeClient {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>(), MODES = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>(), ACTIONS = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>(), MEASURED = new HashSet<>(), CLICKED = new HashSet<>();
    private static String stage = "", previousStage = "", measuring = "";
    private static int ticks, stageTicks, measurementStart, peakDelta;
    private static long lastArcs, lastArcTick = -1000, previousEmissions, fullEmissions;
    private static boolean identityChecked, configured, readySent, finished;
    private static ItemStack expected;
    private static List<String> originalModifiers;
    private static double originalAttack, originalSpeed;
    private static WeaponEffects.Diagnostics baseline;

    static void install() {
        // Observe after the production subscriber has emitted particles for this tick.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, CosmeticModeClient::tick);
        NeoForge.EVENT_BUS.addListener(CosmeticModeClient::prepareFrame);
        NeoForge.EVENT_BUS.addListener(CosmeticModeClient::frame);
    }
    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            require(++ticks < 8000, "Cosmetic mode fixture timed out");
            if (!identityChecked) {
                REPORT.put("provenance", provenance()); REPORT.put("startedAt", Instant.now().toString());
                var runtime = new LinkedHashMap<String, Object>(); REPORT.put("runtimeIdentity", runtime);
                VerificationRuntimeIdentity.verify(runtime, false); identityChecked = true;
            }
            var state = read(OUT.resolve("state.json")); stage = text(state, "stage");
            require(!stage.equals("FAIL"), "Server failed: " + text(state, "reason"));
            if (!stage.equals(previousStage)) { previousStage = stage; stageTicks = 0; }
            stageTicks++;
            if (mc.player == null || mc.level == null) return;
            require(mc.getSingleplayerServer() == null, "Only the approved dedicated fixture is allowed");
            if (!configured) {
                require(ClientEffectsConfig.SPEC.isLoaded() && ClientEffectsConfig.mode() == EffectSchedule.Mode.FULL,
                        "The fresh client must begin with the existing Full default");
                mc.options.guiScale().set(2); mc.options.fov().set(60); mc.options.bobView().set(false);
                mc.options.pauseOnLostFocus = false; mc.options.hideGui = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON); mc.resizeDisplay(); configured = true;
            }
            require(mc.options.particles().get() == ParticleStatus.ALL, "Vanilla particles must remain ALL throughout the test");
            var diagnostics = WeaponEffects.diagnostics();
            if (diagnostics.arcParticles() != lastArcs) lastArcTick = mc.level.getGameTime();
            lastArcs = diagnostics.arcParticles();
            if (expected != null) verifyUnchanged(mc);
            if (stage.equals("WAIT_CLIENT") && !readySent && mc.player.tickCount >= 30 && mc.screen == null) {
                control("ready"); readySent = true;
            } else if (stage.equals("FULL") || stage.equals("REDUCED") || stage.equals("OFF")) {
                if (mc.screen != null || stageTicks < 12 || EnhancementData.level(mc.player.getMainHandItem()) != 13) return;
                mc.player.setYRot(0); mc.player.setXRot(0); mc.player.setYHeadRot(0);
                observe(mc);
            } else if (stage.equals("OPEN_REDUCED") || stage.equals("OPEN_OFF")) {
                changeModeThroughStation(mc);
            } else if (stage.equals("DISCONNECT")) finish(mc, null);
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void observe(Minecraft mc) throws Exception {
        require(ClientEffectsConfig.mode().name().equals(stage), "Native setting does not match requested observation phase");
        if (MEASURED.contains(stage)) return;
        if (expected == null) {
            expected = mc.player.getMainHandItem().copy(); originalModifiers = CosmeticModeServer.modifiers(expected);
            originalAttack = mc.player.getAttributeValue(Attributes.ATTACK_DAMAGE);
            originalSpeed = mc.player.getAttributeValue(Attributes.ATTACK_SPEED);
            require(!EnchantmentHelper.getEnchantmentsForCrafting(expected).keySet().isEmpty(), "The supported fixture weapon must actually be enchanted");
            require(Math.abs(originalAttack - 17) < .000001, "Client did not receive the equipped +13 damage attribute");
            REPORT.put("before", snapshot(mc));
        }
        verifyUnchanged(mc);
        var now = WeaponEffects.diagnostics();
        if (!measuring.equals(stage)) {
            measuring = stage; measurementStart = ticks; baseline = now;
            previousEmissions = now.emittedParticles(); peakDelta = 0; return;
        }
        long delta = now.emittedParticles() - previousEmissions; previousEmissions = now.emittedParticles();
        require(delta >= 0 && delta <= (stage.equals("REDUCED") ? 12 : 24), "Actual single-weapon particle emission cap exceeded");
        peakDelta = Math.max(peakDelta, (int) delta);
        if (stage.equals("OFF")) {
            require(!mc.player.getMainHandItem().hasFoil(), "Off mode left enhancement shine on an enchanted weapon");
            require(now.emittedParticles() == baseline.emittedParticles() && now.renderedArcSegments() == baseline.renderedArcSegments(),
                    "Off mode still emitted particles or drew arc geometry");
        }
        int duration = stage.equals("OFF") ? 120 : 240;
        String shot = "enchanted-plus13-" + stage.toLowerCase(java.util.Locale.ROOT) + ".png";
        if (ticks - measurementStart < duration || !CAPTURED.contains(shot)) return;
        long emitted = now.emittedParticles() - baseline.emittedParticles();
        long arcs = now.arcParticles() - baseline.arcParticles();
        long rendered = now.renderedArcSegments() - baseline.renderedArcSegments();
        if (stage.equals("FULL")) {
            require(emitted > 0 && arcs > 0 && now.auraParticles() > baseline.auraParticles() && rendered > 0,
                    "Full mode did not actually emit and render its particles, aura and arcs");
            fullEmissions = emitted;
        } else if (stage.equals("REDUCED")) {
            require(emitted > 0 && emitted < fullEmissions / 2 && arcs > 0 && rendered > 0,
                    "Reduced mode did not visibly retain effects with substantially fewer emissions");
        }
        MODES.put(stage.toLowerCase(java.util.Locale.ROOT), Map.of("status", "PASS", "observedTicks", ticks - measurementStart,
                "emittedParticles", emitted, "arcParticles", arcs, "auraParticles", now.auraParticles() - baseline.auraParticles(),
                "renderedArcSegments", rendered, "maximumEmittedInTick", peakDelta,
                "completeWeaponAndAttackAttributesUnchanged", true, "weapon", snapshot(mc)));
        MEASURED.add(stage);
        control(stage.toLowerCase(java.util.Locale.ROOT) + "_observed");
    }
    private static void changeModeThroughStation(Minecraft mc) throws Exception {
        boolean toReduced = stage.equals("OPEN_REDUCED");
        String oldLabel = toReduced ? "Effects: Full" : "Effects: Reduced";
        EffectSchedule.Mode target = toReduced ? EffectSchedule.Mode.REDUCED : EffectSchedule.Mode.OFF;
        String shot = toReduced ? "forge-effects-reduced.png" : "forge-effects-off.png";
        if (mc.screen == null) {
            if (CLICKED.contains(stage)) {
                require(ClientEffectsConfig.mode() == target, "Selected local mode did not persist after native Escape");
                mc.player.setYRot(0); mc.player.setXRot(0); mc.player.setYHeadRot(0);
                control(toReduced ? "reduced_selected" : "off_selected"); return;
            }
            double dx = .5 - mc.player.getX(), dz = 3.5 - mc.player.getZ(), dy = 240.5 - mc.player.getEyeY();
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
            mc.player.setYHeadRot(mc.player.getYRot());
            if (stageTicks > 12 && stageTicks % 15 == 0 && mc.hitResult instanceof BlockHitResult hit
                    && hit.getBlockPos().equals(new BlockPos(0, 240, 3))) {
                KeyMapping.click(mc.options.keyUse.getKey());
                ACTIONS.add(Map.of("action", "use-key-open-for-" + target.name(), "clientTick", ticks));
            }
        } else if (mc.screen instanceof ForgeScreen screen) {
            require(screen.getMenu().inputs().isEmpty(), "Only the local Effects control may be used");
            if (!CLICKED.contains(stage)) {
                Button selected = null;
                for (var child : screen.children())
                    if (child instanceof Button button && button.getMessage().getString().equals(oldLabel)) selected = button;
                require(selected != null && selected.active && selected.visible, "Missing actual Effects button " + oldLabel);
                double x = selected.getX() + selected.getWidth() / 2.0, y = selected.getY() + selected.getHeight() / 2.0;
                require(screen.mouseClicked(x, y, 0), "Native Effects click not handled"); screen.mouseReleased(x, y, 0);
                require(ClientEffectsConfig.mode() == target, "Native Effects click did not change the mode");
                CLICKED.add(stage); ACTIONS.add(Map.of("action", oldLabel + " -> " + target.name(), "clientTick", ticks));
            } else if (CAPTURED.contains(shot)) {
                require(screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "Native Escape not handled");
                ACTIONS.add(Map.of("action", "escape-after-" + target.name(), "clientTick", ticks));
            }
        }
    }
    private static void verifyUnchanged(Minecraft mc) {
        require(ItemStack.matches(expected, mc.player.getMainHandItem()), "Mode changed complete client weapon data");
        require(originalModifiers.equals(CosmeticModeServer.modifiers(mc.player.getMainHandItem())), "Mode changed client attribute modifiers");
        require(mc.player.getAttributeValue(Attributes.ATTACK_DAMAGE) == originalAttack
                && mc.player.getAttributeValue(Attributes.ATTACK_SPEED) == originalSpeed, "Mode changed equipped client attack attributes");
    }
    private static Map<String, Object> snapshot(Minecraft mc) throws Exception {
        var stored = EnchantmentHelper.getEnchantmentsForCrafting(mc.player.getMainHandItem());
        var enchantments = new java.util.TreeMap<String, Integer>();
        for (var holder : stored.keySet()) enchantments.put(holder.unwrapKey().orElseThrow().location().toString(), stored.getLevel(holder));
        return Map.of("itemSha256", hash(mc.player.getMainHandItem().save(mc.level.registryAccess()).toString()),
                "tier", EnhancementData.level(mc.player.getMainHandItem()), "style", EnhancementData.style(mc.player.getMainHandItem()),
                "enchantments", enchantments,
                "attributeModifiers", CosmeticModeServer.modifiers(mc.player.getMainHandItem()),
                "equippedAttackDamage", mc.player.getAttributeValue(Attributes.ATTACK_DAMAGE),
                "equippedAttackSpeed", mc.player.getAttributeValue(Attributes.ATTACK_SPEED));
    }
    private static void prepareFrame(RenderFrameEvent.Pre event) {
        if (finished || !configured) return;
        var mc = Minecraft.getInstance(); if (mc.player == null || mc.level == null) return;
        try {
            mc.getToasts().clear();
            if (mc.screen instanceof ForgeScreen) {
                var callback = mc.mouseHandler.getClass().getDeclaredMethod("onMove", long.class, double.class, double.class);
                callback.setAccessible(true); callback.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 20.0, 100.0);
            }
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void frame(RenderFrameEvent.Post event) {
        if (finished || !configured) return;
        var mc = Minecraft.getInstance(); if (mc.player == null || mc.level == null) return;
        try {
            if (mc.screen instanceof ForgeScreen && CLICKED.contains(stage)) {
                if (stage.equals("OPEN_REDUCED")) capture(mc, "forge-effects-reduced.png", "Native Effects button selected Reduced while the same enchanted weapon stays equipped");
                else if (stage.equals("OPEN_OFF")) capture(mc, "forge-effects-off.png", "Native Effects button selected Off while the same enchanted weapon stays equipped");
            } else if (mc.screen == null && measuring.equals(stage) && ticks - measurementStart > 20) {
                long age = mc.level.getGameTime() - lastArcTick;
                if ((stage.equals("FULL") || stage.equals("REDUCED")) && age >= 2 && age <= 4)
                    capture(mc, "enchanted-plus13-" + stage.toLowerCase(java.util.Locale.ROOT) + ".png",
                            "Actual enchanted +13 Aurora weapon and rendered " + stage + " particles/connected arcs with Apotheosis 8.9.0 loaded");
                else if (stage.equals("OFF") && ticks - measurementStart >= 100)
                    capture(mc, "enchanted-plus13-off.png", "Actual enchanted +13 weapon in Off mode after 100 observed ticks; no enhancement particles, arcs or shine");
            }
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void capture(Minecraft mc, String name, String scope) throws Exception {
        if (CAPTURED.contains(name)) return;
        Files.createDirectories(OUT.resolve("screenshots"));
        try (NativeImage pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            require(pixels.getWidth() == 1280 && pixels.getHeight() == 800, "Unexpected framebuffer size");
            pixels.writeToFile(OUT.resolve("screenshots").resolve(name));
        }
        CAPTURED.add(name);
        IMAGES.add(Map.of("file", name, "scenario", scope, "phase", PHASE, "stage", stage, "guiScale", 2,
                "mode", ClientEffectsConfig.mode().name(), "clientTick", ticks));
        System.out.println("COSMETIC_MODE_CAPTURE " + name);
    }
    private static void control(String action) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", "enchanted-cosmetic-modes"));
    }
    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return; finished = true; mc.options.keyUse.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL"); REPORT.put("modes", MODES);
        REPORT.put("nativeActions", ACTIONS); REPORT.put("screenshots", IMAGES); REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 framebuffer; no image editing or compositing");
        REPORT.put("capturePreparation", "Disposable vanilla toasts cleared; native pointer callback kept the cursor off-panel under Xvfb; production renderer unchanged");
        REPORT.put("scope", "One supported enchanted weapon in the exact approved Apotheosis fixture; native Effects clicks, actual production emissions and arc drawing, no upgrade or affix-preservation rerun");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null && mc.level != null) capture(mc, "failure.png", "Original diagnostic framebuffer at failure");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable cosmetic mode verification complete"));
        mc.stop();
    }
}
