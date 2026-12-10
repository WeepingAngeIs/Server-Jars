package dev.unyielding.breedingreview;

import com.cobblemon.mod.common.client.gui.pc.BoxStorageSlot;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import com.cobblemon.mod.common.client.gui.pc.StorageSlot;
import com.cobblemon.mod.common.client.gui.pasture.PasturePCGUIConfiguration;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.suggestion.Suggestions;
import dev.unyielding.breeding.egg.EggService;
import dev.unyielding.breeding.pasture.PastureBreeding;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Ordinary native screens, buttons, mouse clicks and chat input; never calls a breeding service action. */
@EventBusSubscriber(modid = ReviewCommon.ID, value = Dist.CLIENT)
public final class ClientChecks {
    private static final JsonArray ACTIONS = new JsonArray();
    private static final JsonArray CAPTURES = new JsonArray();
    private static JsonObject request, detail;
    private static String seen = "", capture, currentAction = "CONNECT";
    private static int ticks, begun, stage, pause;
    private static boolean barrier, captureDone, failed;
    private static CompletableFuture<Void> reload;
    private static long connectedAt = System.nanoTime();

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (failed) return;
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        try {
            if (mc.player == null || mc.level == null) {
                ReviewCommon.check(System.nanoTime() - connectedAt < 240_000_000_000L, "CLIENT_CONNECT_TIMEOUT");
                return;
            }
            if (mc.player.tickCount < 60 || capture != null) return;
            if (!Files.exists(ReviewCommon.CONTROL.resolve("client-ready.json"))) {
                var ready = new JsonObject();
                ready.addProperty("player", mc.player.getGameProfile().getName());
                ready.addProperty("uuid", mc.player.getUUID().toString());
                ready.addProperty("integrated_server", mc.hasSingleplayerServer());
                ReviewCommon.check(!mc.hasSingleplayerServer(), "DEDICATED_CONNECTION_REQUIRED");
                ReviewCommon.write(ReviewCommon.CONTROL.resolve("client-ready.json"), ready);
            }
            if (request == null) {
                Path file = ReviewCommon.CONTROL.resolve("request.json");
                if (!Files.exists(file)) return;
                JsonObject next = ReviewCommon.read(file);
                String token = ReviewCommon.string(next, "token");
                if (token.equals(seen)) return;
                seen = token;
                request = next;
                detail = new JsonObject();
                detail.addProperty("token", token);
                detail.addProperty("action", ReviewCommon.string(request, "action"));
                currentAction = ReviewCommon.string(request, "action");
                begun = ticks;
                stage = 0;
                pause = 0;
                barrier = false;
                captureDone = false;
                reload = null;
            }
            ReviewCommon.check(ticks - begun < 2400, "CLIENT_ACTION_TIMEOUT");
            if (pause-- > 0) return;
            if (!drive(mc)) return;
            if (!barrier) {
                PacketDistributor.sendToServer(new ReviewCommon.Barrier(seen));
                barrier = true;
                return;
            }
            if (!ReviewCommon.RECEIVED.contains(seen)) return;
            if (request.has("capture") && !captureDone) {
                capture = ReviewCommon.string(request, "capture");
                ReviewCommon.check(capture.matches("[a-z0-9-]{1,80}"), "CAPTURE_NAME");
                return;
            }
            detail.addProperty("status", "PASS");
            detail.addProperty("screen", mc.screen == null ? "world" : mc.screen.getClass().getName());
            detail.addProperty("elapsed_ticks", ticks - begun);
            ACTIONS.add(detail);
            ReviewCommon.write(ReviewCommon.CONTROL.resolve("ack.json"), detail);
            if (currentAction.equals("finish")) {
                var result = new JsonObject();
                result.addProperty("status", "PASS");
                result.addProperty("phase", ReviewCommon.PHASE);
                result.addProperty("native_dedicated_client", true);
                result.add("actions", ACTIONS);
                result.add("captures", CAPTURES);
                ReviewCommon.write(ReviewCommon.OUT.resolve("client.json"), result);
                request = null;
                failed = true;
                mc.stop();
                return;
            }
            request = null;
        } catch (Throwable failure) {
            fail(mc, failure);
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean drive(Minecraft mc) throws Exception {
        Screen screen = mc.screen;
        switch (currentAction) {
            case "open_block" -> {
                BlockPos target = new BlockPos(request.get("x").getAsInt(), request.get("y").getAsInt(), request.get("z").getAsInt());
                if (stage == 0) {
                    if (screen != null) screen.onClose();
                    look(mc, Vec3.atCenterOf(target));
                    stage = 1;
                    pause = 5;
                    return false;
                }
                if (stage == 1) {
                    ReviewCommon.check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(target), "NATIVE_BLOCK_RAY_TARGET");
                    KeyMapping.click(InputConstants.Type.MOUSE.getOrCreate(GLFW.GLFW_MOUSE_BUTTON_RIGHT));
                    stage = 2;
                    pause = 6;
                    return false;
                }
                if (screen == null) return false;
                ReviewCommon.check(screen.getClass().getSimpleName().equals(ReviewCommon.string(request, "screen")), "NATIVE_BLOCK_SCREEN");
                detail.addProperty("native_right_click", true);
                return true;
            }
            case "select_pc" -> {
                ReviewCommon.check(screen instanceof PCGUI, "NATIVE_PC_SCREEN");
                PCGUI pc = (PCGUI) screen;
                if (!pc.getStorage().getScreenLoaded()) return false;
                if (stage == 0) {
                    UUID selected = UUID.fromString(ReviewCommon.string(request, "pokemon"));
                    var slots = (List<BoxStorageSlot>) field(pc.getStorage(), "boxSlots");
                    var slot = slots.stream().filter(s -> s.getPokemon() != null && s.getPokemon().getUuid().equals(selected)).findFirst().orElseThrow();
                    click(screen, slot);
                    detail.addProperty("selected_pokemon", selected.toString());
                    stage = 1;
                    pause = 8;
                    return false;
                }
                return true;
            }
            case "button" -> {
                if (stage == 0) {
                    Button button = button(screen, ReviewCommon.string(request, "label"));
                    if (button == null || !button.active || !button.visible) return false;
                    detail.addProperty("label", button.getMessage().getString());
                    detail.addProperty("x", button.getX());
                    detail.addProperty("y", button.getY());
                    int repeat = request.has("repeat") ? request.get("repeat").getAsInt() : 1;
                    for (int i = 0; i < repeat; i++) click(screen, button);
                    stage = 1;
                    pause = 8;
                    return false;
                }
                return true;
            }
            case "pasture_request" -> {
                // Adversarial permission test only. Happy-path creation/collection always uses the visible native button.
                ReviewCommon.check(screen instanceof PCGUI && ((PCGUI) screen).getConfiguration() instanceof PasturePCGUIConfiguration, "NEGATIVE_NATIVE_PASTURE_LINK");
                if (stage == 0) {
                    var configuration = (PasturePCGUIConfiguration) ((PCGUI) screen).getConfiguration();
                    PacketDistributor.sendToServer(new PastureBreeding.Action(configuration.getPastureId().toString(), ReviewCommon.string(request, "operation")));
                    detail.addProperty("negative_production_payload", true);
                    stage = 1; pause = 8; return false;
                }
                return true;
            }
            case "preview_pokemon" -> {
                ReviewCommon.check(screen instanceof PCGUI, "PREVIEW_NATIVE_PC");
                PCGUI pc = (PCGUI) screen;
                if (!pc.getStorage().getScreenLoaded()) return false;
                if (stage == 0) {
                    UUID wanted = UUID.fromString(ReviewCommon.string(request, "pokemon"));
                    List<StorageSlot> slots = new ArrayList<>();
                    slots.addAll((List<StorageSlot>) field(pc.getStorage(), "boxSlots"));
                    slots.addAll((List<StorageSlot>) field(pc.getStorage(), "partySlots"));
                    StorageSlot slot = slots.stream().filter(s -> s.getPokemon() != null && s.getPokemon().getUuid().equals(wanted)).findFirst().orElseThrow();
                    click(screen, slot);
                    detail.addProperty("native_pokemon_uuid", wanted.toString());
                    stage = 1; pause = 8; return false;
                }
                return true;
            }
            case "inventory", "hover_egg" -> {
                if (currentAction.equals("inventory") && !(screen instanceof InventoryScreen)) {
                    if (screen != null) screen.onClose();
                    KeyMapping.click(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_E));
                    pause = 5;
                    return false;
                }
                ReviewCommon.check(screen instanceof AbstractContainerScreen<?>, "NATIVE_INVENTORY_SCREEN");
                Slot egg = eggSlot((AbstractContainerScreen<?>) screen, ReviewCommon.string(request, "egg"));
                if (egg == null) return false;
                hover(mc, (AbstractContainerScreen<?>) screen, egg);
                if (stage++ == 0) { pause = 10; return false; }
                ItemStack stack = egg.getItem();
                var display = EggService.display(stack).orElseThrow();
                ReviewCommon.check(stack.hasFoil() == display.shiny(), "EGG_NATIVE_GLINT_MATCHES_PAYLOAD");
                detail.add("display", ReviewCommon.JSON.toJsonTree(display));
                detail.addProperty("native_glint", stack.hasFoil());
                detail.addProperty("slot", egg.index);
                var lines = new JsonArray();
                stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL).forEach(c -> lines.add(c.getString()));
                detail.add("tooltip", lines);
                return true;
            }
            case "move_egg" -> {
                ReviewCommon.check(screen instanceof AbstractContainerScreen<?>, "MOVE_CONTAINER_SCREEN");
                var container = (AbstractContainerScreen<?>) screen;
                if (stage == 0) {
                    Slot source = eggSlot(container, ReviewCommon.string(request, "egg"));
                    ReviewCommon.check(source != null, "MOVE_SOURCE_EGG");
                    boolean toPlayer = request.get("to_player").getAsBoolean();
                    Slot destination = container.getMenu().slots.stream().filter(s -> s != source && !s.hasItem()
                            && s.mayPlace(source.getItem()) && (s.container == mc.player.getInventory()) == toPlayer
                            && (!toPlayer || s.getContainerSlot() < 36)).findFirst().orElseThrow();
                    clickSlot(container, source);
                    clickSlot(container, destination);
                    detail.addProperty("source_slot", source.index);
                    detail.addProperty("destination_slot", destination.index);
                    stage = 1;
                    pause = 8;
                    return false;
                }
                ReviewCommon.check(container.getMenu().getCarried().isEmpty(), "MOVE_CURSOR_CLEARED");
                return true;
            }
            case "resource_reload" -> {
                if (reload == null) { reload = mc.reloadResourcePacks(); return false; }
                if (!reload.isDone()) return false;
                reload.join();
                detail.addProperty("resource_reload_completed", true);
                return true;
            }
            case "chat", "complete" -> {
                if (currentAction.equals("complete") && stage >= 2) return true;
                if (stage == 0) {
                    if (screen != null) screen.onClose();
                    mc.setScreen(new ChatScreen(""));
                    for (char ch : ReviewCommon.string(request, "text").toCharArray()) mc.screen.charTyped(ch, 0);
                    stage = 1;
                    pause = 8;
                    return false;
                }
                if (currentAction.equals("chat")) {
                    if (stage == 1) {
                        ReviewCommon.check(screen instanceof ChatScreen, "NATIVE_CHAT_SCREEN");
                        screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                        stage = 2;
                        pause = 8;
                        return false;
                    }
                    detail.add("chat", chat(mc));
                    return true;
                }
                ReviewCommon.check(screen instanceof ChatScreen, "COMPLETION_CHAT_SCREEN");
                Object suggestions = field(screen, "commandSuggestions");
                var pending = (CompletableFuture<Suggestions>) field(suggestions, "pendingSuggestions");
                if (pending == null || !pending.isDone()) return false;
                List<String> values = pending.join().getList().stream().map(s -> s.getText()).toList();
                var list = new JsonArray(); values.forEach(list::add);
                detail.add("suggestions", list);
                if (request.has("contains")) for (var required : request.getAsJsonArray("contains"))
                    ReviewCommon.check(values.stream().anyMatch(v -> v.equals(required.getAsString()) || v.equals("cobblemon:" + required.getAsString())), "NATIVE_COMPLETION_EXPECTED");
                if (request.has("excludes")) for (var denied : request.getAsJsonArray("excludes"))
                    ReviewCommon.check(!values.contains(denied.getAsString()), "NATIVE_COMPLETION_EXCLUDES");
                if (stage == 1) { screen.keyPressed(GLFW.GLFW_KEY_TAB, 0, 0); stage = 2; pause = 3; return false; }
                return true;
            }
            case "close" -> {
                if (screen != null) screen.onClose();
                return true;
            }
            case "world" -> {
                if (screen != null) screen.onClose();
                if (request.has("aim_x")) look(mc, new Vec3(request.get("aim_x").getAsDouble(), request.get("aim_y").getAsDouble(), request.get("aim_z").getAsDouble()));
                if (stage++ == 0) { pause = 5; return false; }
                return true;
            }
            case "finish" -> { return true; }
            default -> throw new IllegalArgumentException("UNKNOWN_CLIENT_ACTION");
        }
    }

    private static void look(Minecraft mc, Vec3 target) {
        Vec3 delta = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, Math.sqrt(delta.x * delta.x + delta.z * delta.z))));
        mc.player.yRotO = mc.player.getYRot(); mc.player.xRotO = mc.player.getXRot();
    }
    private static Button button(Screen screen, String label) {
        if (screen == null) return null;
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.getMessage().getString().equals(label)).findFirst().orElse(null);
    }
    private static void click(Screen screen, AbstractWidget widget) {
        double x = widget.getX() + widget.getWidth() * .5, y = widget.getY() + widget.getHeight() * .5;
        point(Minecraft.getInstance(), x, y);
        ReviewCommon.check(screen.mouseClicked(x, y, 0), "NATIVE_MOUSE_CLICK_ACCEPTED");
        screen.mouseReleased(x, y, 0);
    }
    private static Slot eggSlot(AbstractContainerScreen<?> screen, String id) {
        return screen.getMenu().slots.stream().filter(s -> EggService.display(s.getItem())
                .map(d -> d.eggId().toString().equals(id)).orElse(false)).findFirst().orElse(null);
    }
    private static void hover(Minecraft mc, AbstractContainerScreen<?> screen, Slot slot) throws Exception {
        double x = (Integer) field(screen, "leftPos") + slot.x + 8;
        double y = (Integer) field(screen, "topPos") + slot.y + 8;
        point(mc, x, y);
        screen.mouseMoved(x, y);
    }
    private static void clickSlot(AbstractContainerScreen<?> screen, Slot slot) throws Exception {
        double x = (Integer) field(screen, "leftPos") + slot.x + 8;
        double y = (Integer) field(screen, "topPos") + slot.y + 8;
        point(Minecraft.getInstance(), x, y);
        ReviewCommon.check(screen.mouseClicked(x, y, 0), "NATIVE_INVENTORY_CLICK");
        screen.mouseReleased(x, y, 0);
    }
    private static void point(Minecraft mc, double x, double y) {
        var w = mc.getWindow();
        GLFW.glfwSetCursorPos(w.getWindow(), x * w.getScreenWidth() / w.getGuiScaledWidth(), y * w.getScreenHeight() / w.getGuiScaledHeight());
    }
    private static Object field(Object target, String name) throws Exception {
        for (Class<?> type = target.getClass(); type != null; type = type.getSuperclass()) {
            try { Field field = type.getDeclaredField(name); field.setAccessible(true); return field.get(target); }
            catch (NoSuchFieldException ignored) { }
        }
        throw new NoSuchFieldException(name);
    }
    private static JsonArray chat(Minecraft mc) throws Exception {
        var result = new JsonArray();
        var messages = (List<?>) field(mc.gui.getChat(), "allMessages");
        for (Object message : messages.subList(0, Math.min(messages.size(), 5))) {
            Object content = message.getClass().getMethod("content").invoke(message);
            result.add(((net.minecraft.network.chat.Component) content).getString());
        }
        return result;
    }
    @SubscribeEvent public static void frame(RenderFrameEvent.Post event) {
        if (capture == null || failed) return;
        Minecraft mc = Minecraft.getInstance();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            ReviewCommon.check(image.getWidth() == 1280 && image.getHeight() == 720, "SCREENSHOT_DIMENSIONS");
            image.writeToFile(ReviewCommon.OUT.resolve(capture + ".png"));
            var entry = new JsonObject();
            entry.addProperty("file", capture + ".png");
            entry.addProperty("action", currentAction);
            entry.addProperty("screen", mc.screen == null ? "world" : mc.screen.getClass().getName());
            CAPTURES.add(entry);
            capture = null;
            captureDone = true;
        } catch (Throwable failure) { fail(mc, failure); }
    }
    private static void fail(Minecraft mc, Throwable failure) {
        failed = true;
        ReviewCommon.failure("client", currentAction, failure);
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(ReviewCommon.OUT.resolve("failure.png")); }
        catch (Exception ignored) { }
        mc.stop();
    }
}
