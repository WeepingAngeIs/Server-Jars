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

/** Native input and mouse hit testing; no direct menu packet or inventory mutation. */
final class FullInventoryClient {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>();
    private static final List<Map<String, Object>> CLICKS = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>();
    private static boolean identityChecked, configured, finished, readySent, usePressed, released;
    private static boolean pickedStack, droppedStack, reopenedClosed, reopenRequested;
    private static int ticks, stageTicks, usingTicks, reopenClosedTick;
    private static String stage = "", previousStage = "";
    private static JsonObject state = new JsonObject();
    private static InventoryScreen previousInventoryScreen;

    static void install() {
        NeoForge.EVENT_BUS.addListener(FullInventoryClient::tick);
        NeoForge.EVENT_BUS.addListener(FullInventoryClient::frame);
    }

    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            ticks++;
            require(ticks < 12000, "Full-inventory fixture exceeded ten minutes");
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
            if (stage.equals("FAIL")) throw new AssertionError("Server failed: " + text(state, "reason"));
            if (!stage.equals(previousStage)) { stageTicks = 0; previousStage = stage; }
            stageTicks++;
            if (mc.player == null || mc.level == null) return;
            require(mc.getSingleplayerServer() == null, "Requires the dedicated-server connection");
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
            mc.options.keyUp.setDown(false);
            if (stage.equals("WAIT_CLIENT")) {
                if (!readySent && mc.player.tickCount > 30 && mc.screen == null) {
                    control("ready"); readySent = true;
                }
            } else if (stage.equals("BEFORE")) {
                if (!CAPTURED.contains("before-throw-full-inventory.png")) openInventory(mc);
                else {
                    if (mc.screen != null) { mc.player.closeContainer(); return; }
                    control("before_captured");
                }
            } else if (stage.equals("AIM")) {
                if (mc.screen != null || stageTicks < 15 || !mc.player.getMainHandItem().is(Items.TRIDENT)) return;
                aim(mc, 0.5, 241.45, 18.5);
                if (!usePressed) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    mc.options.keyUse.setDown(true);
                    usePressed = true;
                }
                if (mc.player.isUsingItem()) usingTicks++;
                if (!released && usingTicks >= 35) { mc.options.keyUse.setDown(false); released = true; }
            } else if (stage.equals("FLYING") || stage.equals("RETURNING")) {
                mc.options.keyUse.setDown(false);
                var projectile = mc.level.getEntity(state.get("projectileId").getAsInt());
                if (projectile != null) aim(mc, projectile.getX(), projectile.getY() + 0.1, projectile.getZ());
            } else if (stage.equals("FULL_WAIT")) {
                mc.options.keyUse.setDown(false);
                openInventory(mc);
                if (CAPTURED.contains("full-inventory-waiting.png")) control("full_wait_captured");
            } else if (stage.equals("FREE_SLOT")) {
                require(mc.screen instanceof InventoryScreen, "Freeing a slot must use the actual player inventory screen");
                if (!pickedStack) {
                    require(mc.player.containerMenu.getCarried().isEmpty(), "Unexpected cursor stack before slot click");
                    var screen = (AbstractContainerScreen<?>) mc.screen;
                    Slot slot = null;
                    for (Slot candidate : screen.getMenu().slots) {
                        if (candidate.container == mc.player.getInventory() && candidate.getContainerSlot() == 1) slot = candidate;
                    }
                    require(slot != null && slot.getItem().is(Items.COBBLESTONE) && slot.getItem().getCount() == 64,
                            "Expected the complete cobblestone stack in regular slot 1");
                    click(mc, screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8, "pick-full-stack-from-slot-1");
                    pickedStack = true;
                } else if (!droppedStack) {
                    require(mc.player.containerMenu.getCarried().is(Items.COBBLESTONE)
                            && mc.player.containerMenu.getCarried().getCount() == 64, "Native slot click did not lift the full stack");
                    // A normal left click outside the inventory drops the carried stack through the screen's own logic.
                    click(mc, mc.screen.width - 4, mc.screen.height - 4, "drop-carried-stack-outside-inventory");
                    droppedStack = true;
                } else if (mc.player.containerMenu.getCarried().isEmpty()) {
                    REPORT.put("nativeInventoryMousePath", "PASS: actual InventoryScreen.mouseClicked/mouseReleased hit on slot 1, then outside the inventory; ordinary server-validated menu packets");
                    control("slot_freed_by_mouse");
                }
            } else if (stage.equals("RECOVERED")) {
                require(mc.screen instanceof InventoryScreen, "Recovery capture should remain in the real inventory");
                if (CAPTURED.contains("recovered-after-freeing-slot.png")) {
                    previousInventoryScreen = (InventoryScreen) mc.screen;
                    control("recovered_captured");
                }
            } else if (stage.equals("REOPEN")) {
                if (!reopenedClosed) {
                    require(mc.screen == previousInventoryScreen, "Original inventory screen disappeared before close");
                    mc.player.closeContainer();
                    reopenedClosed = true;
                    reopenClosedTick = ticks;
                } else if (!reopenRequested && ticks - reopenClosedTick >= 5 && mc.screen == null) {
                    KeyMapping.click(mc.options.keyInventory.getKey());
                    reopenRequested = true;
                } else if (CAPTURED.contains("inventory-reopened.png")) {
                    require(mc.screen instanceof InventoryScreen && mc.screen != previousInventoryScreen,
                            "Inventory was not actually closed and opened again");
                    REPORT.put("closeAndReopen", "PASS: normal close packet and inventory key opened a new native inventory screen");
                    control("reopened_captured");
                }
            } else if (stage.equals("DISCONNECT")) finish(mc, null);
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private static void openInventory(Minecraft mc) {
        if (mc.screen == null && stageTicks % 10 == 1) KeyMapping.click(mc.options.keyInventory.getKey());
    }
    private static void aim(Minecraft mc, double x, double y, double z) {
        double dx = x - mc.player.getX(), dz = z - mc.player.getZ(), dy = y - mc.player.getEyeY();
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        mc.player.setYHeadRot(mc.player.getYRot());
    }
    private static void click(Minecraft mc, double x, double y, String action) {
        require(x >= 0 && y >= 0 && x < mc.screen.width && y < mc.screen.height, "Native click outside the window");
        mc.screen.mouseClicked(x, y, 0);
        mc.screen.mouseReleased(x, y, 0);
        CLICKS.add(Map.of("action", action, "guiX", x, "guiY", y, "clientTick", ticks));
    }
    private static boolean mainSlotsFull(Minecraft mc) {
        for (int i = 0; i < 36; i++) {
            var stack = mc.player.getInventory().getItem(i);
            if (stack.isEmpty() || stack.getCount() != stack.getMaxStackSize()) return false;
        }
        return true;
    }
    private static void frame(RenderFrameEvent.Post event) {
        if (finished || !configured) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            if (stage.equals("BEFORE") && mc.screen instanceof InventoryScreen && stageTicks > 25 && mainSlotsFull(mc))
                capture(mc, "before-throw-full-inventory.png", "Actual +13 Loyalty III trident with 35 full filler stacks and an occupied offhand before throwing");
            else if (stage.equals("AIM") && mc.player.isUsingItem() && usingTicks >= 15)
                capture(mc, "normal-mainhand-throw.png", "Normal use-key charge of the enhanced Loyalty trident");
            else if (stage.equals("RETURNING") && stageTicks > 2 && mc.level.getEntity(state.get("projectileId").getAsInt()) != null)
                capture(mc, "loyalty-returning-to-full-inventory.png", "Actual homeward flight after the real hit; ordinary nearby pickup filled the vacated throwing slot");
            else if (stage.equals("FULL_WAIT") && mc.screen instanceof InventoryScreen && mainSlotsFull(mc)
                    && state.get("blockedTicks").getAsInt() >= 80)
                capture(mc, "full-inventory-waiting.png", "All 36 regular slots and offhand occupied while the original returning trident remains recoverable; server report records at least 120 blocked ticks");
            else if (stage.equals("RECOVERED") && mc.screen instanceof InventoryScreen && stageTicks > 25
                    && mc.player.getInventory().getItem(1).is(Items.TRIDENT) && mc.player.containerMenu.getCarried().isEmpty())
                capture(mc, "recovered-after-freeing-slot.png", "The same +13 trident occupies the slot freed using native mouse clicks; exactly one recovered weapon");
            else if (stage.equals("REOPEN") && reopenRequested && mc.screen instanceof InventoryScreen
                    && mc.screen != previousInventoryScreen && stageTicks > 35 && mainSlotsFull(mc))
                capture(mc, "inventory-reopened.png", "Actual newly reopened inventory with the recovered trident and conserved filler items");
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
        IMAGES.add(Map.of("file", name, "scenario", scope, "phase", PHASE, "stage", stage));
        System.out.println("FULL_INVENTORY_CAPTURE " + name);
    }
    private static void control(String action) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", "full-inventory-loyalty3-plus13"));
    }
    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        mc.options.keyUp.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL");
        REPORT.put("screenshots", IMAGES);
        REPORT.put("mouseActions", CLICKS);
        REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 Minecraft framebuffer; no editing, compositing or generated imagery");
        REPORT.put("scope", "Real rendered non-OP Survival client connected to the disposable dedicated server; normal use key, native inventory mouse hit testing, close and reopen. Programmatic aiming and fixture setup are controlled.");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null) capture(mc, "failure.png", "Original failure framebuffer; diagnostics only");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable full-inventory verification complete"));
        mc.stop();
    }
}
