package dev.anya.enhancement.gameplay;

import static dev.anya.enhancement.gameplay.FixtureIO.*;

import com.mojang.blaze3d.platform.NativeImage;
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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Native attack/use keys and station mouse input; never invokes damage or attack methods. */
final class AffixedCombatClient {
    private static final Map<String, Object> REPORT = new LinkedHashMap<>();
    private static final List<Map<String, Object>> IMAGES = new ArrayList<>(), ACTIONS = new ArrayList<>();
    private static final Set<String> CAPTURED = new HashSet<>(), ATTACKED = new HashSet<>(), REPORTED_HITS = new HashSet<>();
    private static String stage = "", previousStage = "", hitCase = "";
    private static int ticks, stageTicks, transferStep, retrievalStep, targetId = -1;
    private static boolean identityChecked, configured, readySent, finished, enhancePressed, retrieved;

    static void install() {
        NeoForge.EVENT_BUS.addListener(AffixedCombatClient::tick);
        NeoForge.EVENT_BUS.addListener(AffixedCombatClient::prepareFrame);
        NeoForge.EVENT_BUS.addListener(AffixedCombatClient::frame);
    }
    private static void tick(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            require(++ticks < 6000, "Affixed combat fixture exceeded five minutes");
            if (!identityChecked) {
                REPORT.put("provenance", provenance()); REPORT.put("startedAt", Instant.now().toString());
                var runtime = new LinkedHashMap<String, Object>(); REPORT.put("runtimeIdentity", runtime);
                VerificationRuntimeIdentity.verify(runtime, false); identityChecked = true;
            }
            var state = read(OUT.resolve("state.json")); stage = text(state, "stage");
            hitCase = text(state, "hitCase"); targetId = state.has("targetId") ? state.get("targetId").getAsInt() : -1;
            require(!stage.equals("FAIL"), "Server failed: " + text(state, "reason"));
            if (!stage.equals(previousStage)) { previousStage = stage; stageTicks = 0; }
            stageTicks++;
            if (mc.player == null || mc.level == null) return;
            require(mc.getSingleplayerServer() == null, "Only the approved dedicated fixture is allowed");
            if (!configured) {
                mc.options.guiScale().set(2); mc.options.fov().set(60); mc.options.bobView().set(false);
                mc.options.pauseOnLostFocus = false; mc.options.setCameraType(CameraType.FIRST_PERSON);
                mc.options.hideGui = false; mc.resizeDisplay(); configured = true;
            }
            if (stage.equals("WAIT_CLIENT")) {
                if (mc.player.tickCount >= 30 && mc.screen == null && !readySent) { control("ready"); readySent = true; }
            } else if (stage.equals("AIM")) {
                if (mc.screen != null || !(mc.level.getEntity(targetId) instanceof Cow cow)) return;
                aim(mc, cow.getX(), cow.getY() + .9, cow.getZ());
                if (stageTicks >= 40 && !ATTACKED.contains(hitCase) && mc.player.onGround()
                        && !mc.player.isSprinting() && mc.player.getAttackStrengthScale(.5F) >= .999F
                        && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == cow) {
                    AffixedCombatServer.requireActiveTier(mc.player);
                    int tier = hitCase.equals("before") ? 0 : 1;
                    require(EnhancementData.level(mc.player.getMainHandItem()) == tier, "Native client holds the wrong tier");
                    ATTACKED.add(hitCase);
                    KeyMapping.click(mc.options.keyAttack.getKey());
                    ACTIONS.add(Map.of("action", "native-attack-key", "phase", hitCase, "clientTick", ticks,
                            "tier", tier, "targetHealthBefore", cow.getHealth(), "fullyCharged", true,
                            "equippedAttackDamage", mc.player.getAttributeValue(Attributes.ATTACK_DAMAGE),
                            "activeWorldTier", AffixedCombatServer.tierState(mc.player)));
                }
            } else if (stage.equals("HIT") && CAPTURED.contains("affixed-combat-" + hitCase + "-hit.png") && !REPORTED_HITS.contains(hitCase)) {
                REPORTED_HITS.add(hitCase); control(hitCase + "_hit_captured");
            } else if (stage.equals("OPEN")) {
                if (mc.screen != null) return;
                aim(mc, 2.5, 240.5, 1.5);
                if (stageTicks > 12 && stageTicks % 15 == 0 && mc.hitResult instanceof BlockHitResult hit
                        && hit.getBlockPos().equals(new BlockPos(2, 240, 1))) {
                    KeyMapping.click(mc.options.keyUse.getKey());
                    ACTIONS.add(Map.of("action", "use-key-open-station", "clientTick", ticks));
                }
            } else if (stage.equals("LOAD")) {
                if (!(mc.screen instanceof ForgeScreen screen) || !(mc.player.containerMenu instanceof ForgeMenu menu) || stageTicks % 6 != 0) return;
                if (transferStep < 10) {
                    int input = transferStep / 2, inventory = input == 0 ? 0 : 8 + input;
                    Slot selected;
                    if (transferStep % 2 == 0) {
                        require(menu.getCarried().isEmpty(), "Cursor not empty before native inventory pickup");
                        selected = inventorySlot(mc, menu, inventory);
                        require(selected.hasItem(), "Missing controlled input " + input);
                    } else {
                        require(!menu.getCarried().isEmpty(), "Native inventory click did not pick up the stack");
                        selected = menu.slots.get(input);
                    }
                    click(mc, screen.getGuiLeft() + selected.x + 8, screen.getGuiTop() + selected.y + 8,
                            transferStep % 2 == 0 ? "pick-inventory-slot-" + inventory : "place-forge-input-" + input);
                    transferStep++;
                } else if (menu.getCarried().isEmpty() && menu.inputs().getItem(4).getCount() == 2) control("inputs_loaded");
            } else if (stage.equals("FORGE_READY")) {
                if (!(mc.screen instanceof ForgeScreen) || !(mc.player.containerMenu instanceof ForgeMenu menu) || enhancePressed) return;
                require(menu.value(0) == 0 && menu.value(1) == 1 && menu.decimal(2) == 1 && menu.decimal(4) == 0
                        && menu.value(6) == 1 && menu.value(7) == 1 && menu.value(8) == 1 && menu.decimal(12) == .1,
                        "Rendered client received an unexpected safe upgrade quote");
                if (CAPTURED.contains("affixed-combat-forge-before.png") && button(mc, "Enhance").active) {
                    var button = button(mc, "Enhance");
                    click(mc, button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0, "Enhance");
                    enhancePressed = true;
                }
            } else if (stage.equals("UPGRADED") && !retrieved) {
                if (!CAPTURED.contains("affixed-combat-forge-after.png") || stageTicks % 6 != 0) return;
                if (retrievalStep < 2) {
                    require(mc.screen instanceof ForgeScreen && mc.player.containerMenu instanceof ForgeMenu, "Station closed before native retrieval");
                    var screen = (ForgeScreen) mc.screen; var menu = (ForgeMenu) mc.player.containerMenu;
                    Slot selected = retrievalStep == 0 ? menu.slots.get(0) : inventorySlot(mc, menu, 0);
                    if (retrievalStep == 0) require(menu.getCarried().isEmpty() && EnhancementData.level(selected.getItem()) == 1, "Missing upgraded sword");
                    else require(!menu.getCarried().isEmpty() && !selected.hasItem(), "Native retrieval cursor or hotbar differs");
                    click(mc, screen.getGuiLeft() + selected.x + 8, screen.getGuiTop() + selected.y + 8,
                            retrievalStep == 0 ? "retrieve-upgraded-weapon" : "equip-upgraded-weapon");
                    retrievalStep++;
                } else if (retrievalStep == 2) {
                    require(mc.player.containerMenu.getCarried().isEmpty() && EnhancementData.level(mc.player.getMainHandItem()) == 1, "Native hotbar placement not synchronized");
                    require(mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "Native Escape was not handled");
                    ACTIONS.add(Map.of("action", "native-Escape", "clientTick", ticks)); retrievalStep++;
                } else if (mc.screen == null) {
                    require(EnhancementData.level(mc.player.getMainHandItem()) == 1, "Actual upgraded weapon not equipped after native close");
                    retrieved = true; control("weapon_retrieved");
                }
            } else if (stage.equals("DISCONNECT")) {
                require(ATTACKED.size() == 2 && REPORTED_HITS.size() == 2 && enhancePressed && retrieved, "Incomplete native gameplay path");
                finish(mc, null);
            }
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void aim(Minecraft mc, double x, double y, double z) {
        double dx = x - mc.player.getX(), dz = z - mc.player.getZ(), dy = y - mc.player.getEyeY();
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz))));
        mc.player.setYHeadRot(mc.player.getYRot());
    }
    private static Slot inventorySlot(Minecraft mc, ForgeMenu menu, int index) {
        for (Slot slot : menu.slots) if (slot.container == mc.player.getInventory() && slot.getContainerSlot() == index) return slot;
        throw new AssertionError("Missing native inventory slot " + index);
    }
    private static Button button(Minecraft mc, String label) {
        for (var child : mc.screen.children()) if (child instanceof Button button && button.getMessage().getString().equals(label)) return button;
        throw new AssertionError("Missing native button " + label);
    }
    private static void click(Minecraft mc, double x, double y, String action) {
        require(mc.screen.mouseClicked(x, y, 0), "Native click not handled: " + action);
        mc.screen.mouseReleased(x, y, 0); ACTIONS.add(Map.of("action", action, "clientTick", ticks, "guiX", x, "guiY", y));
    }
    private static void prepareFrame(RenderFrameEvent.Pre event) {
        if (finished || !configured) return;
        var mc = Minecraft.getInstance(); if (mc.player == null || mc.level == null) return;
        try {
            mc.getToasts().clear();
            if (mc.screen instanceof ForgeScreen screen) {
                Slot weapon = screen.getMenu().slots.get(0);
                double x = (screen.getGuiLeft() + weapon.x + 8) * mc.getWindow().getGuiScale();
                double y = (screen.getGuiTop() + weapon.y + 8) * mc.getWindow().getGuiScale();
                var callback = mc.mouseHandler.getClass().getDeclaredMethod("onMove", long.class, double.class, double.class);
                callback.setAccessible(true); callback.invoke(mc.mouseHandler, mc.getWindow().getWindow(), x, y);
            }
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void frame(RenderFrameEvent.Post event) {
        if (finished || !configured || stageTicks < 6) return;
        var mc = Minecraft.getInstance(); if (mc.player == null || mc.level == null) return;
        try {
            if (stage.equals("HIT") && mc.screen == null && mc.level.getEntity(targetId) instanceof Cow cow
                    && cow.getHealth() < 1000 && cow.getName().getString().startsWith(hitCase + " +")) {
                AffixedCombatServer.requireActiveTier(mc.player);
                REPORT.put(hitCase + "HitClientState", Map.of("activeWorldTier", AffixedCombatServer.tierState(mc.player),
                        "targetHealth", cow.getHealth(), "nativeTargetName", cow.getName().getString(),
                        "tier", EnhancementData.level(mc.player.getMainHandItem()),
                        "equippedAttackDamage", mc.player.getAttributeValue(Attributes.ATTACK_DAMAGE)));
                capture(mc, "affixed-combat-" + hitCase + "-hit.png", "Original normal Survival melee " + hitCase
                        + " safe upgrade; activated Haven; target entity name displays server-observed immediate physical-hit health");
            } else if (mc.screen instanceof ForgeScreen && mc.player.containerMenu instanceof ForgeMenu menu) {
                AffixedCombatServer.requireActiveTier(mc.player);
                if (stage.equals("FORGE_READY") && !enhancePressed)
                    capture(mc, "affixed-combat-forge-before.png", "Same unlocked Violent weapon after the before hit; native +0 to +1 quote and activated affix tooltip");
                else if (stage.equals("UPGRADED") && menu.value(0) == 1 && menu.inputs().getItem(1).getCount() == 63 && retrievalStep == 0)
                    capture(mc, "affixed-combat-forge-after.png", "One native Enhance click completed; +1 weapon and retained identified affix, before native retrieval for matched after hit");
            }
        } catch (Throwable failure) { finish(mc, failure); }
    }
    private static void capture(Minecraft mc, String name, String scope) throws Exception {
        if (CAPTURED.contains(name)) return; Files.createDirectories(OUT.resolve("screenshots"));
        try (NativeImage pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            require(pixels.getWidth() == 1280 && pixels.getHeight() == 800, "Unexpected framebuffer size");
            pixels.writeToFile(OUT.resolve("screenshots").resolve(name));
        }
        CAPTURED.add(name); IMAGES.add(Map.of("file", name, "scenario", scope, "phase", PHASE, "stage", stage, "guiScale", 2));
        System.out.println("AFFIXED_COMBAT_CAPTURE " + name);
    }
    private static void control(String action) throws Exception {
        write(OUT.resolve("control.json"), Map.of("action", action, "caseId", "activated-affixed-combat"));
    }
    private static void finish(Minecraft mc, Throwable failure) {
        if (finished) return; finished = true; mc.options.keyUse.setDown(false); mc.options.keyAttack.setDown(false);
        REPORT.put("status", failure == null ? "PASS" : "FAIL"); REPORT.put("nativeActions", ACTIONS); REPORT.put("screenshots", IMAGES);
        REPORT.put("finishedAt", Instant.now().toString());
        REPORT.put("captureMethod", "Original native 1280x800 Minecraft framebuffer; no editing or compositing");
        REPORT.put("capturePreparation", "Disposable vanilla toasts cleared; native MouseHandler.onMove positions pointer under Xvfb; original weapon tooltip and native entity health name; production renderer unchanged");
        REPORT.put("scope", "Two native attack-key hits around one native station +0 to +1 upgrade; setup and aim controlled; no direct attack/hurt invocation or injected upgrade payload");
        if (failure != null) { REPORT.put("failure", failure.toString()); failure.printStackTrace(); }
        try {
            if (failure != null && mc.level != null) capture(mc, "failure.png", "Original diagnostic framebuffer at failure");
            write(OUT.resolve("client-result.json"), REPORT);
            if (failure != null) write(OUT.resolve("control.json"), Map.of("action", "client_failed", "reason", failure.toString()));
        } catch (Exception secondary) { secondary.printStackTrace(); }
        if (mc.player != null) mc.player.connection.getConnection().disconnect(Component.literal("Disposable affixed combat verification complete"));
        mc.stop();
    }
}
