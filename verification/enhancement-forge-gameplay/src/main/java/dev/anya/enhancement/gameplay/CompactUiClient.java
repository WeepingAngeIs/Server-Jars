package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.enhancement.client.ClientEffectsConfig;
import dev.anya.enhancement.client.EffectSchedule;
import dev.anya.enhancement.client.ForgeScreen;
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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Uses the real screen's native mouse/key entry points, not Button.onPress or direct gameplay calls. */
final class CompactUiClient {
    private static final boolean VISUAL_ONLY = PHASE.equals("ui-visual");
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>(), ACTIONS = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>();
    private static String stage = "", previousStage = "";
    private static int ticks, stageTicks, transferStep, effectsStep;
    private static boolean identityChecked, configured, readySent, finished, reducedSent, closePressed, reopenSent;
    private static ForgeScreen originalScreen;

    static void install() {
        NeoForge.EVENT_BUS.addListener(CompactUiClient::tick);
        NeoForge.EVENT_BUS.addListener(CompactUiClient::frame);
        if (VISUAL_ONLY) NeoForge.EVENT_BUS.addListener(CompactUiClient::prepareVisualFrame);
    }

    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            ticks++;
            require(ticks < 6000, "Compact UI fixture exceeded five minutes");
            if (!identityChecked) {
                REPORT.put("provenance", provenance());
                REPORT.put("startedAt", Instant.now().toString());
                var runtime = new LinkedHashMap<String, Object>();
                REPORT.put("runtimeIdentity", runtime);
                VerificationRuntimeIdentity.verify(runtime, false);
                identityChecked = true;
            }
            var state = read(OUT.resolve("state.json"));
            stage = text(state, "stage");
            require(!stage.equals("FAIL"), "Server failed: " + text(state, "reason"));
            if (!stage.equals(previousStage)) { previousStage = stage; stageTicks = 0; }
            stageTicks++;
            if (mc.player == null || mc.level == null) return;
            require(mc.getSingleplayerServer() == null, "Requires the approved dedicated-server fixture");
            if (!configured) {
                require(ClientEffectsConfig.SPEC.isLoaded(), "Client effects configuration did not load");
                mc.options.guiScale().set(3);
                mc.options.fov().set(60);
                mc.options.bobView().set(false);
                mc.options.pauseOnLostFocus = false;
                mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false;
                ClientEffectsConfig.MODE.set(EffectSchedule.Mode.FULL);
                ClientEffectsConfig.SPEC.save();
                mc.resizeDisplay();
                configured = true;
            }
            if (stage.equals("WAIT_CLIENT")) {
                if (mc.player.tickCount >= 30 && mc.screen == null && !readySent) {
                    control("ready");
                    readySent = true;
                }
            } else if (stage.equals("OPEN") || stage.equals("REOPEN")) {
                if (mc.screen != null) return;
                aimAtStation(mc);
                if (stage.equals("OPEN") && !CAPTURED.contains("compact-world-before-open.png")) return;
                if (stageTicks > 12 && stageTicks % 15 == 0
                        && mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(new BlockPos(0, 240, 3))) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    ACTIONS.add(Map.of("action", stage.equals("OPEN") ? "use-key-open-station" : "use-key-reopen-station",
                            "clientTick", ticks));
                }
            } else if (stage.equals("LOAD")) {
                if (!(mc.screen instanceof ForgeScreen screen) || !(mc.player.containerMenu instanceof ForgeMenu menu)) return;
                if (originalScreen == null) originalScreen = screen;
                verifyLayout(mc, screen);
                if (stageTicks % 6 != 0) return;
                if (transferStep < 8) {
                    int pair = transferStep / 2;
                    Slot selected;
                    if (transferStep % 2 == 0) {
                        require(menu.getCarried().isEmpty(), "Cursor not empty before native inventory pickup");
                        selected = null;
                        for (Slot slot : menu.slots)
                            if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == 9 + pair) selected = slot;
                        require(selected != null && selected.hasItem(), "Missing controlled inventory input");
                    } else {
                        require(!menu.getCarried().isEmpty(), "Native inventory pickup did not carry the stack");
                        selected = menu.slots.get(pair == 3 ? 4 : pair);
                    }
                    click(mc, screen.getGuiLeft() + selected.x + 8, screen.getGuiTop() + selected.y + 8,
                            transferStep % 2 == 0 ? "pick-inventory-slot-" + (9 + pair) : "place-forge-input-" + (pair == 3 ? 4 : pair));
                    transferStep++;
                } else if (menu.getCarried().isEmpty() && menu.inputs().getItem(4).getCount() == 1) {
                    movePointerToMargin(mc);
                    control("inputs_loaded");
                }
            } else if (stage.equals("PREVIEW")) {
                if (!(mc.screen instanceof ForgeScreen screen) || !(mc.player.containerMenu instanceof ForgeMenu menu)) return;
                verifyLayout(mc, screen);
                require(menu.value(0) == 11 && menu.value(1) == 12 && menu.decimal(2) == 0.0025
                        && menu.decimal(4) == 0.005 && menu.decimal(12) == 4
                        && menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 2,
                        "Visible quote differs from the approved server preview");
                require(!button(mc, "Enhance").active && button(mc, "Unlock").active && !button(mc, "Reroll style").active,
                        "Visible gameplay eligibility changed");
                if (CAPTURED.contains("compact-forge-ready.png") && !reducedSent) {
                    clickButton(mc, "Effects: Full");
                    require(ClientEffectsConfig.mode() == EffectSchedule.Mode.REDUCED, "Native Effects click did not choose Reduced");
                    movePointerToMargin(mc);
                    control("effects_reduced");
                    reducedSent = true;
                }
            } else if (stage.equals("REDUCED")) {
                if (!(mc.screen instanceof ForgeScreen screen)) return;
                verifyLayout(mc, screen);
                if (VISUAL_ONLY && CAPTURED.contains("compact-effects-reduced.png")) {
                    REPORT.put("visualFollowup", "PASS: original live-world captures after dismissing disposable join/recipe toasts; native input results reused from run 46940855523");
                    control("clean_visual_captured");
                    return;
                }
                if (CAPTURED.contains("compact-effects-reduced.png") && stageTicks % 6 == 0) {
                    if (effectsStep == 0) {
                        clickButton(mc, "Effects: Reduced");
                        require(ClientEffectsConfig.mode() == EffectSchedule.Mode.OFF, "Native Effects click did not choose Off");
                        effectsStep++;
                    } else if (effectsStep == 1) {
                        clickButton(mc, "Effects: Off");
                        require(ClientEffectsConfig.mode() == EffectSchedule.Mode.FULL, "Native Effects click did not return to Full");
                        effectsStep++;
                        REPORT.put("nativeEffectsCycle", "PASS: Full -> Reduced -> Off -> Full through screen mouse hit testing");
                        control("effects_cycled");
                    }
                }
            } else if (stage.equals("CLOSE")) {
                if (!closePressed && mc.screen instanceof ForgeScreen) {
                    boolean handled = mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                    require(handled, "Native Escape was not handled");
                    ACTIONS.add(Map.of("action", "escape-close-station", "clientTick", ticks));
                    closePressed = true;
                } else if (closePressed && mc.screen == null) control("closed_by_escape");
            } else if (stage.equals("REOPENED")) {
                if (!(mc.screen instanceof ForgeScreen screen)) return;
                require(screen != originalScreen, "Expected a newly reopened screen instance");
                require(screen.getMenu().inputs().isEmpty(), "Reopened work tray is not empty");
                verifyLayout(mc, screen);
                movePointerToMargin(mc);
                if (CAPTURED.contains("compact-forge-reopened.png") && !reopenSent) {
                    REPORT.put("nativeCloseAndReopen", "PASS: Escape closed the station; normal use key opened a new screen with an empty tray");
                    control("reopened_captured");
                    reopenSent = true;
                }
            } else if (stage.equals("DISCONNECT")) finish(mc, null);
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private static void aimAtStation(Minecraft mc) {
        double dx = 0.5 - mc.player.getX(), dz = 3.5 - mc.player.getZ(), dy = 240.5 - mc.player.getEyeY();
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        mc.player.setYHeadRot(mc.player.getYRot());
    }

    private static void verifyLayout(Minecraft mc, ForgeScreen screen) {
        require(mc.getWindow().getGuiScale() == 3 && screen.width == 427 && screen.height == 267,
                "Expected 1280x800 at actual GUI scale 3 (427x267 logical)");
        int left = screen.getGuiLeft(), top = screen.getGuiTop();
        require(left >= 8 && top >= 8 && left + 270 <= screen.width - 8 && top + 238 <= screen.height - 8,
                "Station panel does not leave visible world margins");
        List<Button> buttons = new ArrayList<>();
        for (var child : screen.children()) if (child instanceof Button button && button.visible) {
            require(button.getX() >= left && button.getY() >= top
                    && button.getX() + button.getWidth() <= left + 270
                    && button.getY() + button.getHeight() <= top + 238, "Control leaves the local station panel");
            require(mc.font.width(button.getMessage()) <= button.getWidth() - 4, "Control text does not fit: " + button.getMessage().getString());
            buttons.add(button);
        }
        require(buttons.size() == 4, "Expected the four existing controls only");
        for (int i = 0; i < buttons.size(); i++) for (int j = i + 1; j < buttons.size(); j++) {
            Button a = buttons.get(i), b = buttons.get(j);
            require(a.getX() + a.getWidth() <= b.getX() || b.getX() + b.getWidth() <= a.getX()
                    || a.getY() + a.getHeight() <= b.getY() || b.getY() + b.getHeight() <= a.getY(),
                    "Visible controls overlap");
        }
        for (Slot slot : screen.getMenu().slots)
            require(slot.x >= 0 && slot.y >= 0 && slot.x + 16 <= 270 && slot.y + 16 <= 238, "Inventory slot clipped");
        for (String line : List.of("+11 > +12     Success: 0.25%", "Cost: 1 Fluorite, 1 lapis, 2 XP pts",
                "Bonus at +12: +4 attack damage", "Failure: 0.5% risk of -1 level", "Unlock: 1 Nether Star (once)",
                "Place one weapon in the forge.", "Iron through +6; Fluorite from +7.",
                "Every roll is decided by the server.", "Costs use XP points, not XP levels."))
            require(mc.font.width(line) <= 246, "Existing preview text exceeds its local backing: " + line);
        REPORT.put("compactLayout", Map.of("status", "PASS", "framebufferWidth", 1280, "framebufferHeight", 800,
                "guiScale", 3, "logicalWidth", screen.width, "logicalHeight", screen.height,
                "panelLeft", left, "panelTop", top, "panelWidth", 270, "panelHeight", 238));
        REPORT.put("readabilityGeometry", "All four controls, every inventory slot and the default preview lines fit their backing without control overlap");
    }

    private static Button button(Minecraft mc, String label) {
        for (var child : mc.screen.children())
            if (child instanceof Button button && button.getMessage().getString().equals(label)) return button;
        throw new AssertionError("No existing button " + label);
    }
    private static void clickButton(Minecraft mc, String label) {
        Button button = button(mc, label);
        require(button.active && button.visible, "Button is not active and visible: " + label);
        click(mc, button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0, label);
    }
    private static void click(Minecraft mc, double x, double y, String action) {
        require(x >= 0 && x < mc.screen.width && y >= 0 && y < mc.screen.height, "Native click is outside the screen");
        boolean handled = mc.screen.mouseClicked(x, y, 0);
        mc.screen.mouseReleased(x, y, 0);
        require(handled, "Native screen click was not handled: " + action);
        ACTIONS.add(Map.of("action", action, "guiX", x, "guiY", y, "clientTick", ticks));
    }
    private static void movePointerToMargin(Minecraft mc) {
        GLFW.glfwFocusWindow(mc.getWindow().getWindow());
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 20, 100);
    }
    private static void prepareVisualFrame(RenderFrameEvent.Pre event) {
        if (finished || !configured) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            // Capture preparation only in the non-shipping visual fixture. No game UI is patched.
            mc.getToasts().clear();
            if (mc.screen instanceof ForgeScreen) {
                // Xvfb did not deliver GLFW cursor-warp callbacks in the first run. Enter the same
                // native MouseHandler callback at an off-panel position; do not edit the image.
                var callback = mc.mouseHandler.getClass().getDeclaredMethod("onMove", long.class, double.class, double.class);
                callback.setAccessible(true);
                callback.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 20.0, 100.0);
            }
            REPORT.put("capturePreparation", "Disposable vanilla toast queue cleared; native MouseHandler.onMove callback placed the pointer off-panel under Xvfb. No production rendering modification or image editing.");
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void frame(RenderFrameEvent.Post event) {
        if (finished || !configured) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            if (stage.equals("OPEN") && mc.screen == null && stageTicks >= 8
                    && mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(new BlockPos(0, 240, 3)))
                capture(mc, "compact-world-before-open.png", "Original live vanilla landmark arena before ordinary station interaction");
            else if (stage.equals("PREVIEW") && mc.screen instanceof ForgeScreen && stageTicks >= 10)
                capture(mc, "compact-forge-ready.png", "Compact existing forge: exact +12 odds/costs/downgrade preview, Full effects and world on both sides");
            else if (stage.equals("REDUCED") && mc.screen instanceof ForgeScreen && stageTicks >= 10
                    && mc.level.getBlockState(new BlockPos(3, 241, 4)).is(Blocks.LIME_CONCRETE))
                capture(mc, "compact-effects-reduced.png", "Native Effects click selected Reduced; live pillar at world X=3 updated pink to lime while menu stayed open");
            else if (stage.equals("REOPENED") && mc.screen instanceof ForgeScreen && stageTicks >= 10)
                capture(mc, "compact-forge-reopened.png", "New station screen after native Escape and ordinary block use; empty tray and readable existing instructions");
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
        IMAGES.add(Map.of("file", name, "scenario", scope, "phase", PHASE, "stage", stage, "guiScale", 3));
        System.out.println("COMPACT_UI_CAPTURE " + name);
    }
    private static void control(String action) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", "compact-station-input"));
    }
    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return;
        finished = true;
        mc.options.keyUse.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL");
        REPORT.put("nativeActions", ACTIONS);
        REPORT.put("screenshots", IMAGES);
        REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 Minecraft framebuffer; no editing, compositing or generated imagery");
        REPORT.put("scope", VISUAL_ONLY
                ? "Separate rendered visibility follow-up; controlled setup/aiming and native station loading. Full input cycle and Escape/reopen results belong to prior run 46940855523."
                : "One new compact GUI input case; real non-OP Survival multiplayer client, native mouse hit testing and Escape; controlled aiming and fixture setup");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null) capture(mc, "failure.png", "Original framebuffer at failure; diagnostic only");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable UI verification complete"));
        mc.stop();
    }
}
