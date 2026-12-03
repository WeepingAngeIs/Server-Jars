package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.enhancement.client.ForgeScreen;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.core.EnhancementEngine;
import dev.anya.enhancement.menu.ForgeMenu;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Native screen hit testing only; never enables a disabled control or injects an upgrade action. */
final class SafeTierGuardClient {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>(), ACTIONS = new ArrayList<>();
    private static final List<ItemStack> EXPECTED = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>();
    private static Map<String, Object> before;
    private static String stage = "", previousStage = "";
    private static int ticks, stageTicks, transferStep, originalQuote, originalSubmittedQuote, unchangedTicks;
    private static boolean identityChecked, configured, readySent, attempted, evidenceSent, finished;

    static void install() {
        NeoForge.EVENT_BUS.addListener(SafeTierGuardClient::tick);
        NeoForge.EVENT_BUS.addListener(SafeTierGuardClient::prepareFrame);
        NeoForge.EVENT_BUS.addListener(SafeTierGuardClient::frame);
    }
    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            require(++ticks < 8000, "Safe-tier native fixture timed out");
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
            require(mc.getSingleplayerServer() == null, "Requires the approved actual multiplayer fixture");
            if (!configured) {
                mc.options.guiScale().set(2); mc.options.fov().set(60); mc.options.bobView().set(false);
                mc.options.pauseOnLostFocus = false; mc.options.hideGui = false; mc.resizeDisplay(); configured = true;
            }
            if (before != null && !stage.equals("DISCONNECT")) verifyUnchanged(mc);
            if (stage.equals("WAIT_CLIENT") && !readySent && mc.player.tickCount >= 30 && mc.screen == null) {
                control("ready"); readySent = true;
            } else if (stage.equals("OPEN")) {
                if (mc.screen != null) return;
                double dx = .5 - mc.player.getX(), dz = 3.5 - mc.player.getZ(), dy = 240.5 - mc.player.getEyeY();
                mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
                mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
                mc.player.setYHeadRot(mc.player.getYRot());
                if (stageTicks > 12 && stageTicks % 15 == 0 && mc.hitResult instanceof BlockHitResult hit
                        && hit.getBlockPos().equals(new BlockPos(0, 240, 3))) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    ACTIONS.add(Map.of("action", "use-key-open-station", "clientTick", ticks));
                }
            } else if (stage.equals("LOAD")) {
                if (!(mc.screen instanceof ForgeScreen screen) || !(mc.player.containerMenu instanceof ForgeMenu menu)
                        || stageTicks % 6 != 0) return;
                if (transferStep < 10) {
                    int input = transferStep / 2; Slot selected = null;
                    if (transferStep % 2 == 0) {
                        require(menu.getCarried().isEmpty(), "Cursor was not empty before native pickup");
                        for (Slot slot : menu.slots)
                            if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == 9 + input) selected = slot;
                        require(selected != null && selected.hasItem(), "Missing approved fixture input " + input);
                    } else {
                        require(!menu.getCarried().isEmpty(), "Native slot pickup failed"); selected = menu.slots.get(input);
                    }
                    slotClick(mc, screen.getGuiLeft() + selected.x + 8, screen.getGuiTop() + selected.y + 8,
                            transferStep % 2 == 0 ? "pick-inventory-slot-" + (9 + input) : "place-forge-input-" + input);
                    transferStep++;
                } else if (menu.getCarried().isEmpty() && menu.inputs().getItem(4).getCount() == 2) control("inputs_loaded");
            } else if (stage.equals("PREVIEW") && stageTicks >= 10) {
                require(mc.screen instanceof ForgeScreen && mc.player.containerMenu instanceof ForgeMenu, "Actual forge screen is missing");
                var menu = (ForgeMenu) mc.player.containerMenu;
                require(menu.value(0) == 0 && menu.value(1) == 1 && menu.decimal(2) == 1 && menu.decimal(4) == 0
                        && menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 1 && menu.decimal(12) == .1,
                        "Native quote differs from documented +1 defaults");
                require(menu.value(10) == 0 && EnhancementEngine.availableXp(mc.player) == 0 && !enhance(mc).active,
                        "Unfunded native Enhance control must be disabled");
                if (before == null) {
                    originalQuote = menu.quoteRevision(); originalSubmittedQuote = submittedQuote((ForgeScreen) mc.screen);
                    require(originalQuote > 0 && originalSubmittedQuote == -1, "Unexpected prior enhancement submission");
                    for (int i = 0; i < 5; i++) EXPECTED.add(menu.inputs().getItem(i).copy());
                    before = snapshot(mc); REPORT.put("before", before); verifyUnchanged(mc);
                }
                if (CAPTURED.contains("safe-tier-insufficient-xp-before.png") && !attempted) {
                    var button = enhance(mc); require(button.visible && !button.active, "Do not bypass disabled native controls");
                    double x = button.getX() + button.getWidth() / 2.0, y = button.getY() + button.getHeight() / 2.0;
                    boolean handled = mc.screen.mouseClicked(x, y, 0); mc.screen.mouseReleased(x, y, 0);
                    attempted = true; verifyUnchanged(mc);
                    ACTIONS.add(Map.of("action", "native-click-disabled-Enhance", "clientTick", ticks,
                            "guiX", x, "guiY", y, "screenHandledClick", handled,
                            "buttonActiveBefore", false, "buttonActiveAfter", button.active,
                            "submittedQuoteBefore", originalSubmittedQuote, "submittedQuoteAfter", submittedQuote((ForgeScreen) mc.screen)));
                    control("disabled_click_attempted");
                }
            } else if (stage.equals("VERIFIED") && CAPTURED.contains("safe-tier-insufficient-xp-after.png") && !evidenceSent) {
                require(attempted && unchangedTicks > 0, "Missing native attempt or unchanged observation");
                REPORT.put("after", snapshot(mc)); REPORT.put("unchangedClientTicks", unchangedTicks);
                REPORT.put("nativeDisabledEnhanceClickCount", 1); REPORT.put("submittedEnhancementActions", 0);
                REPORT.put("nativeEntry", "Ordinary use key, ten screen slot clicks, then exactly one screen mouse click at disabled Enhance; no button callback or custom payload injection");
                control("evidence_captured"); evidenceSent = true;
            } else if (stage.equals("DISCONNECT")) finish(mc, null);
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void verifyUnchanged(Minecraft mc) throws Exception {
        require(mc.screen instanceof ForgeScreen && mc.player.containerMenu instanceof ForgeMenu, "Observation left native forge");
        var menu = (ForgeMenu) mc.player.containerMenu;
        for (int i = 0; i < 5; i++) require(ItemStack.matches(EXPECTED.get(i), menu.inputs().getItem(i)), "Client input changed " + i);
        require(menu.quoteRevision() == originalQuote && menu.value(15) == 0 && menu.value(10) == 0,
                "Unfunded click changed quote or action state");
        require(!enhance(mc).active && submittedQuote((ForgeScreen) mc.screen) == originalSubmittedQuote,
                "Disabled native control submitted an action");
        require(menu.getCarried().isEmpty() && EnhancementEngine.availableXp(mc.player) == 0, "Cursor or XP changed");
        require(before.equals(snapshot(mc)), "Full client observation changed"); unchangedTicks++;
    }
    private static Map<String, Object> snapshot(Minecraft mc) throws Exception {
        var menu = (ForgeMenu) mc.player.containerMenu;
        var result = new LinkedHashMap<String, Object>(); var hashes = new ArrayList<String>(); var counts = new ArrayList<Integer>();
        for (int i = 0; i < 5; i++) {
            var stack = menu.inputs().getItem(i); hashes.add(hash(stack.save(mc.level.registryAccess()).toString())); counts.add(stack.getCount());
        }
        result.put("inputSha256", hashes); result.put("inputCounts", counts);
        result.put("xpPoints", EnhancementEngine.availableXp(mc.player)); result.put("quoteRevision", menu.quoteRevision());
        result.put("tier", EnhancementData.level(menu.inputs().getItem(0)));
        result.put("attributeModifiers", CosmeticModeServer.modifiers(menu.inputs().getItem(0)));
        result.put("resultCode", menu.value(15)); result.put("canEnhance", menu.value(10));
        return result;
    }
    private static int submittedQuote(ForgeScreen screen) throws Exception {
        var field = ForgeScreen.class.getDeclaredField("submittedQuote"); field.setAccessible(true); return field.getInt(screen);
    }
    private static Button enhance(Minecraft mc) {
        for (var child : mc.screen.children())
            if (child instanceof Button button && button.getMessage().getString().equals("Enhance")) return button;
        throw new AssertionError("Missing actual Enhance button");
    }
    private static void slotClick(Minecraft mc, double x, double y, String action) {
        require(mc.screen.mouseClicked(x, y, 0), "Native slot click not handled: " + action); mc.screen.mouseReleased(x, y, 0);
        ACTIONS.add(Map.of("action", action, "clientTick", ticks, "guiX", x, "guiY", y));
    }
    private static void prepareFrame(RenderFrameEvent.Pre event) {
        if (finished || !configured) return;
        var mc = Minecraft.getInstance(); if (!(mc.screen instanceof ForgeScreen)) return;
        try {
            mc.getToasts().clear();
            var callback = mc.mouseHandler.getClass().getDeclaredMethod("onMove", long.class, double.class, double.class);
            callback.setAccessible(true); callback.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 20.0, 100.0);
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void frame(RenderFrameEvent.Post event) {
        if (finished || before == null || stageTicks < 10) return;
        var mc = Minecraft.getInstance(); if (!(mc.screen instanceof ForgeScreen)) return;
        try {
            if (stage.equals("PREVIEW") && !attempted)
                capture(mc, "safe-tier-insufficient-xp-before.png", "Native +0 to +1 100% quote costs 1 iron, 1 lapis and 1 XP point; all item inputs present, zero XP and disabled Enhance");
            else if (stage.equals("VERIFIED"))
                capture(mc, "safe-tier-insufficient-xp-after.png", "Same native screen after one unfunded Enhance click and 80 server observation ticks; weapon, input counts and XP unchanged");
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void capture(Minecraft mc, String name, String scope) throws Exception {
        if (CAPTURED.contains(name)) return; Files.createDirectories(OUT.resolve("screenshots"));
        try (NativeImage pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            require(pixels.getWidth() == 1280 && pixels.getHeight() == 800, "Unexpected framebuffer size");
            pixels.writeToFile(OUT.resolve("screenshots").resolve(name));
        }
        CAPTURED.add(name); IMAGES.add(Map.of("file", name, "scenario", scope, "phase", PHASE, "stage", stage, "guiScale", 2, "clientTick", ticks));
        System.out.println("SAFE_TIER_GUARD_CAPTURE " + name);
    }
    private static void control(String action) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", "safe-tier-insufficient-xp", "quoteRevision", originalQuote));
    }
    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return; finished = true; mc.options.keyUse.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL"); REPORT.put("nativeActions", ACTIONS); REPORT.put("screenshots", IMAGES);
        REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 framebuffer; no editing or compositing");
        REPORT.put("capturePreparation", "Disposable toasts cleared; existing native pointer callback keeps the cursor off-panel under Xvfb; production renderer unchanged");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null && mc.level != null) capture(mc, "failure.png", "Original diagnostic framebuffer at failure");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable safe-tier resource verification complete"));
        mc.stop();
    }
}
