package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import com.mojang.blaze3d.platform.NativeImage;
import dev.anya.enhancement.client.ForgeScreen;
import dev.anya.enhancement.menu.ForgeMenu;
import dev.anya.enhancement.network.ForgeActionPayload;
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
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Real station use, native slot/button mouse entry, then one explicitly labelled duplicate packet. */
final class AffixedUpgradeClient {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>(), ACTIONS = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>();
    private static String stage = "", previousStage = "";
    private static int ticks, stageTicks, transferStep;
    private static boolean identityChecked, configured, readySent, finished, enhancePressed, replaySent, replySeen, replyReported;
    private static ForgeActionPayload consumedPayload;

    static void install() {
        NeoForge.EVENT_BUS.addListener(AffixedUpgradeClient::tick);
        NeoForge.EVENT_BUS.addListener(AffixedUpgradeClient::prepareFrame);
        NeoForge.EVENT_BUS.addListener(AffixedUpgradeClient::frame);
        NeoForge.EVENT_BUS.addListener(AffixedUpgradeClient::chatReceived);
    }

    private static void chatReceived(ClientChatReceivedEvent event) {
        if (replaySent && event.getMessage().getString().equals(
                "Forge contents or settings changed. Review the refreshed odds and costs before rolling.")) {
            replySeen = true;
            REPORT.put("duplicateRejectionReply", event.getMessage().getString());
        }
    }

    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            require(++ticks < 6000, "Affixed upgrade fixture exceeded five minutes");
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
            require(mc.getSingleplayerServer() == null, "Only the approved dedicated fixture is allowed");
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
            if (stage.equals("WAIT_CLIENT")) {
                if (mc.player.tickCount >= 30 && mc.screen == null && !readySent) {
                    control("ready"); readySent = true;
                }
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
                    int input = transferStep / 2;
                    Slot selected = null;
                    if (transferStep % 2 == 0) {
                        require(menu.getCarried().isEmpty(), "Cursor not empty before inventory pickup");
                        for (Slot slot : menu.slots)
                            if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == 9 + input) selected = slot;
                        require(selected != null && selected.hasItem(), "Missing controlled input " + input);
                    } else {
                        require(!menu.getCarried().isEmpty(), "Native inventory click did not pick up the stack");
                        selected = menu.slots.get(input);
                    }
                    click(mc, screen.getGuiLeft() + selected.x + 8, screen.getGuiTop() + selected.y + 8,
                            transferStep % 2 == 0 ? "pick-inventory-slot-" + (9 + input) : "place-forge-input-" + input);
                    transferStep++;
                } else if (menu.getCarried().isEmpty() && menu.inputs().getItem(4).getCount() == 2) control("inputs_loaded");
            } else if (stage.equals("PREVIEW")) {
                if (!(mc.screen instanceof ForgeScreen) || !(mc.player.containerMenu instanceof ForgeMenu menu)) return;
                if (enhancePressed) return;
                require(menu.value(0) == 0 && menu.value(1) == 1 && menu.decimal(2) == 1 && menu.decimal(4) == 0
                        && menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 1 && menu.decimal(12) == .1,
                        "Rendered client received an unexpected upgrade quote");
                if (CAPTURED.contains("affixed-forge-before-upgrade.png") && button(mc, "Enhance").active) {
                    consumedPayload = new ForgeActionPayload(menu.containerId, 0, menu.quoteRevision());
                    var button = button(mc, "Enhance");
                    click(mc, button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0, "Enhance");
                    enhancePressed = true;
                    REPORT.put("nativeUpgradeEntry", "PASS: normal use key, ten native slot mouse clicks, then one native Enhance button click");
                }
            } else if (stage.equals("UPGRADED")) {
                if (!(mc.screen instanceof ForgeScreen) || !(mc.player.containerMenu instanceof ForgeMenu menu)
                        || menu.value(0) != 1 || menu.inputs().getItem(1).getCount() != 63) return;
                require(menu.quoteRevision() != consumedPayload.quoteRevision(), "Successful operation did not consume its quote");
                if (CAPTURED.contains("affixed-forge-after-upgrade.png") && !replaySent) {
                    replaySent = true;
                    PacketDistributor.sendToServer(consumedPayload);
                    ACTIONS.add(Map.of("action", "replay-consumed-quote-through-real-network", "clientTick", ticks,
                            "containerId", consumedPayload.containerId(), "quoteRevision", consumedPayload.quoteRevision()));
                }
                if (replySeen && !replyReported) {
                    write(OUT.resolve("control.json"), Map.of("action", "replay_rejection_seen", "caseId", "already-affixed-upgrade",
                            "consumedQuote", consumedPayload.quoteRevision()));
                    replyReported = true;
                }
            } else if (stage.equals("REPLAY_VERIFIED") && CAPTURED.contains("affixed-weapon-after-replay.png")) {
                require(enhancePressed && replaySent && replySeen && replyReported, "Missing normal upgrade or actual duplicate rejection reply");
                REPORT.put("consumedQuoteReplay", "PASS: exactly one duplicate custom payload; actual server rejection message received; server retained weapon and charges for 80 ticks");
                control("evidence_captured");
            } else if (stage.equals("DISCONNECT")) finish(mc, null);
        } catch (Throwable failure) { finish(mc, failure); }
    }

    private static Button button(Minecraft mc, String label) {
        for (var child : mc.screen.children())
            if (child instanceof Button button && button.getMessage().getString().equals(label)) return button;
        throw new AssertionError("Missing native button " + label);
    }
    private static void click(Minecraft mc, double x, double y, String action) {
        require(mc.screen.mouseClicked(x, y, 0), "Native click not handled: " + action);
        mc.screen.mouseReleased(x, y, 0);
        ACTIONS.add(Map.of("action", action, "clientTick", ticks, "guiX", x, "guiY", y));
    }
    private static void prepareFrame(RenderFrameEvent.Pre event) {
        if (finished || !configured) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        try {
            mc.getToasts().clear();
            if (mc.screen instanceof ForgeScreen screen) {
                double x = 20, y = 100;
                if (stage.equals("REPLAY_VERIFIED")) {
                    Slot weapon = screen.getMenu().slots.get(0);
                    x = (screen.getGuiLeft() + weapon.x + 8) * mc.getWindow().getGuiScale();
                    y = (screen.getGuiTop() + weapon.y + 8) * mc.getWindow().getGuiScale();
                }
                var callback = mc.mouseHandler.getClass().getDeclaredMethod("onMove", long.class, double.class, double.class);
                callback.setAccessible(true);
                callback.invoke(mc.mouseHandler, mc.getWindow().getWindow(), x, y);
            }
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void frame(RenderFrameEvent.Post event) {
        if (finished || !configured || stageTicks < 10) return;
        var mc = Minecraft.getInstance();
        if (!(mc.screen instanceof ForgeScreen) || mc.player == null) return;
        try {
            if (stage.equals("PREVIEW") && !enhancePressed)
                capture(mc, "affixed-forge-before-upgrade.png", "Already-affixed damaged enchanted sword; native forge loaded, existing 100% +1 quote and original input counts");
            else if (stage.equals("UPGRADED") && mc.player.containerMenu instanceof ForgeMenu menu && menu.value(0) == 1)
                capture(mc, "affixed-forge-after-upgrade.png", "Native Enhance completed on the same affixed sword; +1 and one fewer iron, lapis and quartz");
            else if (stage.equals("REPLAY_VERIFIED"))
                capture(mc, "affixed-weapon-after-replay.png", "Native tooltip on the actual +1 affixed weapon after duplicate rejection and the 80-tick no-second-charge observation");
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
        IMAGES.add(Map.of("file", name, "scenario", scope, "phase", PHASE, "stage", stage, "guiScale", 2));
        System.out.println("AFFIXED_UPGRADE_CAPTURE " + name);
    }
    private static void control(String action) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", "already-affixed-upgrade"));
    }
    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return;
        finished = true; mc.options.keyUse.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL");
        REPORT.put("nativeActions", ACTIONS); REPORT.put("screenshots", IMAGES);
        REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 Minecraft framebuffer; no editing or compositing");
        REPORT.put("capturePreparation", "Disposable vanilla toast queue cleared; native MouseHandler.onMove positions pointer under Xvfb; production renderer unchanged");
        REPORT.put("scope", "One combined Apotheosis boundary through ordinary multiplayer forge input; controlled setup and aim; duplicate replay is explicitly injected after the one native Enhance click");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null && mc.level != null) capture(mc, "failure.png", "Original diagnostic framebuffer at failure");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable affixed upgrade verification complete"));
        mc.stop();
    }
}
