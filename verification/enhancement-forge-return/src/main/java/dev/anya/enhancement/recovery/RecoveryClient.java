package dev.anya.enhancement.recovery;

import static dev.anya.enhancement.recovery.FixtureIO.*;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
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
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Normal input, native screenshots and observations only; the client does not implement recovery. */
final class RecoveryClient {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>();
    private static boolean identityChecked, configured, finished, readySent, usePressed, released, switched;
    private static int ticks, stageTicks, usingTicks, walkingTicks;
    private static String stage = "", previousStage = "", caseId = "", previousCase = "";
    private static JsonObject state = new JsonObject();

    static void install() {
        NeoForge.EVENT_BUS.addListener(RecoveryClient::tick);
        NeoForge.EVENT_BUS.addListener(RecoveryClient::frame);
    }

    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            ticks++;
            require(ticks < 12000, "Recovery fixture exceeded ten minutes");
            if (!identityChecked) {
                REPORT.put("provenance", provenance());
                REPORT.put("startedAt", Instant.now().toString());
                var runtime = new LinkedHashMap<String, Object>();
                REPORT.put("runtimeIdentity", runtime);
                VerificationRuntimeIdentity.verify(runtime, false);
                identityChecked = true;
            }
            state = read(OUT.resolve("state.json"));
            stage = text(state, "stage");
            caseId = text(state, "caseId");
            if (stage.equals("FAIL")) throw new AssertionError("Server failed: " + text(state, "reason"));
            if (!stage.equals(previousStage) || !caseId.equals(previousCase)) {
                stageTicks = 0;
                previousStage = stage;
            }
            if (!caseId.equals(previousCase)) {
                usingTicks = 0;
                usePressed = released = switched = false;
                previousCase = caseId;
                mc.options.keyUse.setDown(false);
                mc.options.keyUp.setDown(false);
            }
            stageTicks++;
            if (mc.player == null || mc.level == null) return;
            require(mc.getSingleplayerServer() == null, "Dedicated server connection required");
            if (!configured) {
                mc.options.guiScale().set(2);
                mc.options.fov().set(60);
                mc.options.bobView().set(false);
                mc.options.pauseOnLostFocus = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                mc.resizeDisplay();
                configured = true;
            }
            if (!stage.equals("PICKUP")) mc.options.keyUp.setDown(false);
            if (stage.equals("WAIT_CLIENT")) {
                if (!readySent && mc.player.tickCount > 30 && mc.screen == null) {
                    control("ready");
                    readySent = true;
                }
            } else if (stage.equals("BEFORE") || stage.equals("RECOVERED")) {
                mc.options.keyUse.setDown(false);
                String suffix = stage.equals("BEFORE") ? "-before.png" : "-recovered.png";
                if (!CAPTURED.contains(caseId + suffix)) {
                    if (stageTicks == 2) KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
                    if (mc.screen == null && stageTicks % 10 == 1) KeyMapping.click(mc.options.keyInventory.getKey());
                    hoverTrident(mc);
                } else {
                    if (mc.screen != null) { mc.player.closeContainer(); return; }
                    control(stage.equals("BEFORE") ? "before_captured" : "recovered_captured");
                }
            } else if (stage.equals("AIM")) {
                if (mc.screen != null || stageTicks < 15 || !mc.player.getMainHandItem().is(Items.TRIDENT)) return;
                double y = state.get("loyaltyLevel").getAsInt() > 0 ? 241.45 : 239.2;
                aim(mc, 0.5, y, 18.5);
                if (!usePressed) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    mc.options.keyUse.setDown(true);
                    usePressed = true;
                }
                if (mc.player.isUsingItem()) usingTicks++;
                if (!released && usingTicks >= 35) {
                    mc.options.keyUse.setDown(false);
                    released = true;
                }
            } else if (stage.equals("FLYING") || stage.equals("RETURNING")) {
                mc.options.keyUse.setDown(false);
                if (!switched) {
                    KeyMapping.click(mc.options.keyHotbarSlots[8].getKey());
                    switched = true;
                }
                var projectile = mc.level.getEntity(state.get("projectileId").getAsInt());
                if (projectile != null) aim(mc, projectile.getX(), projectile.getY() + 0.1, projectile.getZ());
            } else if (stage.equals("GROUNDED")) {
                aimAtStateProjectile(mc);
                if (CAPTURED.contains(caseId + "-grounded.png")) control("grounded_captured");
            } else if (stage.equals("PICKUP")) {
                require(mc.screen == null, "Ground pickup should use ordinary movement with no screen open");
                aimAtStateProjectile(mc);
                mc.options.keyUp.setDown(true);
                walkingTicks++;
            } else if (stage.equals("DISCONNECT")) finish(mc, null);
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private static void aimAtStateProjectile(Minecraft mc) {
        aim(mc, state.get("projectileX").getAsDouble(), state.get("projectileY").getAsDouble() + 0.1,
                state.get("projectileZ").getAsDouble());
    }

    private static void aim(Minecraft mc, double x, double y, double z) {
        double dx = x - mc.player.getX(), dz = z - mc.player.getZ(), dy = y - mc.player.getEyeY();
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        mc.player.setYHeadRot(mc.player.getYRot());
    }

    private static void hoverTrident(Minecraft mc) {
        if (!(mc.screen instanceof AbstractContainerScreen<?> screen)) return;
        for (Slot slot : screen.getMenu().slots) if (slot.getItem().is(Items.TRIDENT)) {
            double scale = mc.getWindow().getGuiScale();
            // Keep the real cursor moving inside the slot, including after the first post-grab motion is ignored.
            GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), (screen.getGuiLeft() + slot.x + 8 + ticks % 2) * scale,
                    (screen.getGuiTop() + slot.y + 8) * scale);
            break;
        }
    }

    private static boolean clientHasTrident(Minecraft mc) {
        for (int i = 0; i < mc.player.getInventory().getContainerSize(); i++)
            if (mc.player.getInventory().getItem(i).is(Items.TRIDENT)) return true;
        return false;
    }

    private static void frame(RenderFrameEvent.Post event) {
        if (finished || !configured) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            if ((stage.equals("BEFORE") || stage.equals("RECOVERED")) && mc.screen instanceof InventoryScreen
                    && stageTicks > 25 && clientHasTrident(mc))
                capture(mc, caseId + (stage.equals("BEFORE") ? "-before.png" : "-recovered.png"),
                        stage.equals("BEFORE") ? "Original inventory before the normal Survival throw"
                                : "Original inventory after vanilla return or walking pickup; server checks full components and exactly one item");
            else if (stage.equals("AIM") && mc.player.isUsingItem() && usingTicks >= 15)
                capture(mc, caseId + "-normal-use.png", "Normal use key charging the actual trident in a rendered Survival client");
            else if (stage.equals("RETURNING") && stageTicks > 2
                    && mc.level.getEntity(state.get("projectileId").getAsInt()) != null)
                capture(mc, caseId + "-returning.png", "Actual Loyalty homeward flight observed by the dedicated server; owner remains stationary");
            else if (stage.equals("GROUNDED") && stageTicks > 10)
                capture(mc, caseId + "-grounded.png", "Actually thrown trident embedded in the floor before normal walking pickup");
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private static void capture(Minecraft mc, String name, String scope) throws Exception {
        if (CAPTURED.contains(name)) return;
        Files.createDirectories(OUT.resolve("screenshots"));
        try (NativeImage pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            require(pixels.getWidth() == 1280 && pixels.getHeight() == 800, "Unexpected native framebuffer size");
            pixels.writeToFile(OUT.resolve("screenshots").resolve(name));
        }
        CAPTURED.add(name);
        IMAGES.add(Map.of("file", name, "scenario", scope, "caseId", caseId, "phase", PHASE, "stage", stage));
        System.out.println("TRIDENT_RECOVERY_CAPTURE " + name);
    }

    private static void control(String action) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", caseId));
    }

    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        mc.options.keyUp.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL");
        REPORT.put("screenshots", IMAGES);
        REPORT.put("normalForwardKeyTicks", walkingTicks);
        REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 Minecraft framebuffer; no image edits, composites or generated media");
        REPORT.put("scope", "Real dedicated-server client; normal use-key throwing and forward-key pickup. Programmatic aiming and fixture preparation, not human aiming or network latency coverage.");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null) capture(mc, "failure.png", "Original failure framebuffer; diagnostic only");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable recovery verification complete"));
        mc.stop();
    }
}
