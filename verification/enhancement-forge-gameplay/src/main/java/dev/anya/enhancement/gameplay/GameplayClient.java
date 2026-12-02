package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.enhancement.client.ClientEffectsConfig;
import dev.anya.enhancement.client.EffectSchedule;
import dev.anya.enhancement.client.ForgeScreen;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.menu.ForgeMenu;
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
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Real rendered multiplayer client; normal use-key handling and production menu packets. */
final class GameplayClient {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>();
    private static boolean identityChecked, configured, finished, usePressed, released, crossbowFired, switched;
    private static boolean readySent, rerollPressed, forgeClosed, checkpointAck, restartInventoryOpened;
    private static int ticks, caseTicks, usingTicks, loadSlot, stageTicks;
    private static String caseId = "", stage = "", previousStage = "";
    private static JsonObject state = new JsonObject();
    private static final Set<String> DRAW_SHOTS = Set.of("bow-plus12", "crossbow-plus13", "trident-plus13", "apotheosis-bow-plus13");

    static void install() {
        NeoForge.EVENT_BUS.addListener(GameplayClient::tick);
        NeoForge.EVENT_BUS.addListener(GameplayClient::frame);
    }

    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            ticks++;
            require(ticks < 12000, "Client fixture exceeded ten minutes");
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
            if (stage.equals("FAIL")) throw new AssertionError("Dedicated server failed: " + text(state, "reason"));
            if (!stage.equals(previousStage)) { stageTicks = 0; previousStage = stage; }
            stageTicks++;
            if (mc.player == null || mc.level == null) return;
            require(mc.getSingleplayerServer() == null, "This check requires a dedicated server connection");
            if (!configured) {
                require(ClientEffectsConfig.SPEC.isLoaded(), "Client effects config did not load");
                mc.options.guiScale().set(2);
                mc.options.fov().set(60);
                mc.options.bobView().set(false);
                mc.options.pauseOnLostFocus = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                mc.resizeDisplay();
                if (PHASE.equals("initial")) {
                    ClientEffectsConfig.MODE.set(EffectSchedule.Mode.FULL);
                    ClientEffectsConfig.SPEC.save();
                } else {
                    require(ClientEffectsConfig.mode() == EffectSchedule.Mode.REDUCED, "Effects preference did not survive a full client restart");
                    REPORT.put("clientEffectsPreferenceRestart", "PASS: Reduced loaded from the prior client process without resetting it");
                }
                configured = true;
            }
            if (stage.equals("WAIT_CLIENT")) {
                if (mc.player.tickCount < 30 || readySent) return;
                if (PHASE.equals("restart")) {
                    if (!restartInventoryOpened) {
                        if (mc.screen != null) return;
                        KeyMapping.click(mc.options.keyInventory.getKey());
                        restartInventoryOpened = true;
                    }
                    if (!CAPTURED.contains("restart-restored-inventory.png")) { hoverBow(mc); return; }
                    if (mc.screen != null) { mc.player.closeContainer(); return; }
                } else if (mc.screen != null) return;
                control("ready", "join");
                readySent = true;
                return;
            }
            if (stage.equals("AIM")) {
                String next = text(state, "caseId");
                if (!caseId.equals(next)) {
                    caseId = next;
                    caseTicks = usingTicks = 0;
                    usePressed = released = crossbowFired = switched = false;
                    mc.options.keyUse.setDown(false);
                    KeyMapping.click(mc.options.keyHotbarSlots[state.get("weaponSlot").getAsInt()].getKey());
                }
                caseTicks++;
                if (mc.screen != null || caseTicks < 15) return;
                var held = mc.player.getMainHandItem();
                if (!BuiltInRegistries.ITEM.getKey(held.getItem()).toString().equals(text(state, "item"))
                        || EnhancementData.level(held) != state.get("tier").getAsInt()) return;
                // Aim through normal client rotation; the projectile itself is created, moved and collided by Minecraft.
                double dx = 0.5 - mc.player.getX(), dz = 18.5 - mc.player.getZ();
                double dy = 241.45 - mc.player.getEyeY();
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
                mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
                mc.player.setYHeadRot(mc.player.getYRot());
                if (!usePressed) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    mc.options.keyUse.setDown(true);
                    usePressed = true;
                }
                if (mc.player.isUsingItem()) usingTicks++;
                if (usePressed && !released && usingTicks >= 35) {
                    mc.options.keyUse.setDown(false);
                    released = true;
                }
                if (held.is(Items.CROSSBOW) && released && !crossbowFired && CrossbowItem.isCharged(held)) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    crossbowFired = true;
                }
                require(caseTicks < 250, "Normal use key did not fire " + caseId + "; usingTicks=" + usingTicks);
            } else if (stage.equals("FLYING")) {
                mc.options.keyUse.setDown(false);
                if (!switched) {
                    KeyMapping.click(mc.options.keyHotbarSlots[8].getKey());
                    switched = true;
                }
            } else if (stage.equals("HIT")) {
                mc.options.keyUse.setDown(false);
                if (CAPTURED.contains(text(state, "caseId") + "-hit.png")) control("hit_captured", text(state, "caseId"));
            } else if (stage.equals("FORGE_OPEN")) {
                mc.options.keyUse.setDown(false);
                if (mc.screen != null) return;
                if (stageTicks == 2) KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
                double dx = 2.5 - mc.player.getX(), dz = 1.5 - mc.player.getZ(), dy = 240.5 - mc.player.getEyeY();
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
                mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
                if (stageTicks > 12 && stageTicks % 15 == 0) KeyMapping.click(mc.options.keyUse.getKey());
            } else if (stage.equals("FORGE_LOAD")) {
                if (!(mc.screen instanceof ForgeScreen) || !(mc.player.containerMenu instanceof ForgeMenu menu)) return;
                if (stageTicks % 10 != 0 || loadSlot >= 4) return;
                int inventorySlot = loadSlot++;
                for (int i = 0; i < menu.slots.size(); i++) {
                    Slot slot = menu.slots.get(i);
                    if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == inventorySlot) {
                        mc.gameMode.handleInventoryMouseClick(menu.containerId, i, 0, ClickType.QUICK_MOVE, mc.player);
                        break;
                    }
                }
            } else if (stage.equals("FORGE_REROLL")) {
                if (!(mc.screen instanceof ForgeScreen) || !(mc.player.containerMenu instanceof ForgeMenu menu)) return;
                require(EnhancementData.level(menu.inputs().getItem(0)) == 13, "Wrong weapon in real forge");
                if (CAPTURED.contains("apotheosis-forge-before-reroll.png") && !rerollPressed) {
                    clickButton(mc, "Effects: Full");
                    require(ClientEffectsConfig.mode() == EffectSchedule.Mode.REDUCED, "Actual Effects button did not choose Reduced");
                    clickButton(mc, "Reroll style");
                    rerollPressed = true;
                    REPORT.put("apotheosisForgeEntry", "PASS: actual use key on block, ordinary client QUICK_MOVE slot packets, and screen mouse hit on Reroll style");
                }
            } else if (stage.equals("FORGE_AFTER")) {
                if (CAPTURED.contains("apotheosis-forge-after-reroll.png") && !forgeClosed) {
                    mc.player.closeContainer();
                    forgeClosed = true;
                    control("forge_closed", "forge");
                }
            } else if (stage.equals("PERSIST_READY")) {
                if (!CAPTURED.contains("before-restart-inventory.png")) {
                    if (mc.screen == null && stageTicks % 10 == 1) KeyMapping.click(mc.options.keyInventory.getKey());
                    hoverBow(mc);
                } else if (!checkpointAck) {
                    if (mc.screen != null) mc.player.closeContainer();
                    control("persistence_captured", "persistence");
                    checkpointAck = true;
                }
            } else if (stage.equals("DISCONNECT")) finish(mc, null);
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private static void frame(RenderFrameEvent.Post event) {
        if (finished || !configured) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            if (stage.equals("AIM") && DRAW_SHOTS.contains(caseId) && mc.player.isUsingItem() && usingTicks >= 15)
                capture(mc, caseId + "-normal-use.png", "Actual Survival client holding the normal use key; projectile preparation");
            else if (stage.equals("HIT") && stageTicks >= 3) {
                var entity = mc.level.getEntity(state.get("targetId").getAsInt());
                if (entity != null && entity.getDisplayName().getString().contains("| hit"))
                    capture(mc, text(state, "caseId") + "-hit.png", "Actual projectile collision observed by the dedicated server; held item was switched during flight");
            } else if (stage.equals("FORGE_REROLL") && mc.screen instanceof ForgeScreen && stageTicks > 5)
                capture(mc, "apotheosis-forge-before-reroll.png", "Actual Elven +13 bow in the production forge after normal slot-transfer packets");
            else if (stage.equals("FORGE_AFTER") && mc.screen instanceof ForgeScreen && stageTicks > 5)
                capture(mc, "apotheosis-forge-after-reroll.png", "Actual server cosmetic reroll on the affixed bow; one prism consumed; gameplay data preserved");
            else if (stage.equals("PERSIST_READY") && mc.screen instanceof InventoryScreen && stageTicks > 20)
                capture(mc, "before-restart-inventory.png", "Native inventory and affixed bow tooltip before complete dedicated-server/client shutdown");
            else if (stage.equals("WAIT_CLIENT") && PHASE.equals("restart") && mc.screen instanceof InventoryScreen && stageTicks > 30)
                capture(mc, "restart-restored-inventory.png", "Native inventory restored from disk after both game processes restarted; no weapon reconstruction");
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private static void clickButton(Minecraft mc, String label) {
        Button selected = null;
        for (var child : mc.screen.children()) if (child instanceof Button button && button.getMessage().getString().equals(label)) selected = button;
        require(selected != null && selected.active && selected.visible, "No active visible button " + label);
        double x = selected.getX() + selected.getWidth() / 2.0, y = selected.getY() + selected.getHeight() / 2.0;
        require(x >= 0 && y >= 0 && x < mc.screen.width && y < mc.screen.height, "Button is outside the actual screen");
        mc.screen.mouseClicked(x, y, 0);
        mc.screen.mouseReleased(x, y, 0);
    }

    private static void hoverBow(Minecraft mc) {
        if (!(mc.screen instanceof AbstractContainerScreen<?> screen)) return;
        for (Slot slot : screen.getMenu().slots) if (slot.getItem().is(Items.BOW)) {
            double scale = mc.getWindow().getGuiScale();
            GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), (screen.getGuiLeft() + slot.x + 8) * scale,
                    (screen.getGuiTop() + slot.y + 8) * scale);
            break;
        }
    }

    private static void capture(Minecraft mc, String name, String scope) throws Exception {
        if (CAPTURED.contains(name)) return;
        Files.createDirectories(OUT.resolve("screenshots"));
        try (NativeImage pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            require(pixels.getWidth() == 1280 && pixels.getHeight() == 800, "Unexpected framebuffer dimensions");
            pixels.writeToFile(OUT.resolve("screenshots").resolve(name));
        }
        CAPTURED.add(name);
        IMAGES.add(Map.of("file", name, "scenario", scope, "phase", PHASE, "stage", stage));
        System.out.println("FORGE_GAMEPLAY_CAPTURE " + PHASE + " " + name);
    }

    private static void control(String action, String id) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", id));
    }

    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL");
        REPORT.put("screenshots", IMAGES);
        REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 Minecraft render target; no compositing or generated imagery");
        REPORT.put("scope", "Real rendered multiplayer client connected to a disposable dedicated server; normal use-key processing and client gameplay packets. Programmatic fixture aiming, setup and test coordination are not human play or latency coverage.");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null) capture(mc, "failure.png", "Original client framebuffer at failure; diagnostic only");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable verification complete"));
        mc.stop();
    }
}
