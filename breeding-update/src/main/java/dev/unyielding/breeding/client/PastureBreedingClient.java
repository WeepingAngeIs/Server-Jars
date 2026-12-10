package dev.unyielding.breeding.client;

import com.cobblemon.mod.common.client.gui.pasture.PasturePCGUIConfiguration;
import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import dev.unyielding.breeding.BreedingMod;
import dev.unyielding.breeding.pasture.PastureBreeding;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.BelowOrAboveWidgetTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.gui.screens.inventory.tooltip.MenuTooltipPositioner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Adds breeding controls to Cobblemon's native pasture PC screen, preserving its selection widgets. */
@EventBusSubscriber(modid = BreedingMod.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PastureBreedingClient {
    private static final Map<Screen, Controls> CONTROLS = new WeakHashMap<>();
    private static boolean initialized;
    private static long ticks;
    private static Screen previousScreen;

    private static final class Controls {
        final UUID link;
        final Button breed, collect, pause;
        final int x, textY, textWidth;
        final boolean showStatus;
        CompoundTag state = new CompoundTag();
        String message = "Select two of your Pokemon using the normal pasture controls.";

        Controls(UUID link, Button breed, Button collect, Button pause, int x, int textY,
                 int textWidth, boolean showStatus) {
            this.link = link;
            this.breed = breed;
            this.collect = collect;
            this.pause = pause;
            this.x = x;
            this.textY = textY;
            this.textWidth = textWidth;
            this.showStatus = showStatus;
        }
    }

    private PastureBreedingClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) { event.enqueueWork(PastureBreedingClient::init); }

    public static void init() {
        if (initialized) return;
        initialized = true;
        NeoForge.EVENT_BUS.addListener(PastureBreedingClient::onInit);
        NeoForge.EVENT_BUS.addListener(PastureBreedingClient::onTick);
        NeoForge.EVENT_BUS.addListener(PastureBreedingClient::onRender);
        NeoForge.EVENT_BUS.addListener(PastureBreedingClient::onLogout);
    }

    private static void onInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PCGUI screen)
                || !(screen.getConfiguration() instanceof PasturePCGUIConfiguration configuration)) return;
        int panelLeft = (screen.width - PCGUI.BASE_WIDTH) / 2;
        int panelTop = (screen.height - PCGUI.BASE_HEIGHT) / 2;
        boolean spacious = panelTop >= 35;
        boolean side = !spacious && panelTop < 16 && panelLeft >= 36;
        int x = side ? panelLeft - 35 : Math.max(2, panelLeft);
        int y = spacious ? panelTop + PCGUI.BASE_HEIGHT + 3 : side ? panelTop + 3 : Math.max(1, panelTop - 15);
        int height = spacious || side ? 20 : 14;
        int breedWidth = side ? 32 : 108, collectWidth = side ? 32 : 108, pauseWidth = side ? 32 : 72;
        UUID link = configuration.getPastureId();
        Button breed = Button.builder(Component.literal(side ? "Pair" : "Breed pair"), button -> request(link, "start"))
                .bounds(x, y, breedWidth, height).build();
        Button collect = Button.builder(Component.literal(side ? "Egg" : "Collect egg"), button -> request(link, "collect"))
                .bounds(side ? x : x + breedWidth + 3, side ? y + 23 : y, collectWidth, height).build();
        Button pause = Button.builder(Component.literal(side ? "Stop" : "Pause"), button -> request(link, "pause"))
                .bounds(side ? x : x + breedWidth + collectWidth + 6, side ? y + 46 : y, pauseWidth, height).build();
        collect.active = false;
        pause.active = false;
        Controls controls = new Controls(link, breed, collect, pause, x, y + height + 3,
                Math.min(PCGUI.BASE_WIDTH, screen.width - x - 2), spacious);
        CONTROLS.put(screen, controls);
        updateTooltips(controls);
        event.addListener(breed);
        event.addListener(collect);
        event.addListener(pause);
        request(link, "query");
    }

    private static void onTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        ticks++;
        Screen screen = minecraft.screen;
        Controls controls = CONTROLS.get(screen);
        if (minecraft.player != null && controls != null && (screen != previousScreen || ticks % 20 == 0))
            request(controls.link, "query");
        previousScreen = screen;
    }

    private static void onRender(ScreenEvent.Render.Post event) {
        Controls controls = CONTROLS.get(event.getScreen());
        if (controls == null) return;
        Minecraft minecraft = Minecraft.getInstance();
        var font = minecraft.font;
        if (controls.showStatus) {
            String label = font.plainSubstrByWidth(controls.message, controls.textWidth);
            int color = java.util.Set.of("error", "unavailable").contains(controls.state.getString("stage")) ? 0xFFB5A0
                    : controls.state.getBoolean("ready") ? 0xB2F2BD : 0xE2E8F0;
            event.getGuiGraphics().drawString(font, label, controls.x, controls.textY, color, true);
        }

        // Native PC icons can occupy a higher depth than Screen's standard tooltip.
        // Repaint only our existing help at the same native position above those icons.
        // Keep the button's Tooltip for normal focus handling and narration.
        Button help = null;
        boolean keyboard = minecraft.getLastInputType().isKeyboard();
        for (Button button : new Button[]{controls.breed, controls.collect, controls.pause}) {
            if (!button.visible || button.getTooltip() == null) continue;
            if (button.isFocused() && keyboard) { help = button; break; }
            if (button.isHovered()) help = button;
        }
        if (help == null) return;
        ClientTooltipPositioner positioner = !help.isHovered() && help.isFocused() && keyboard
                ? new BelowOrAboveWidgetTooltipPositioner(help.getRectangle())
                : new MenuTooltipPositioner(help.getRectangle());
        var graphics = event.getGuiGraphics();
        graphics.flush();
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(0, 0, 2000);
            graphics.renderTooltip(font, help.getTooltip().toCharSequence(minecraft), positioner,
                    event.getMouseX(), event.getMouseY());
            graphics.flush();
        } finally {
            graphics.pose().popPose();
        }
    }

    private static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CONTROLS.clear();
        previousScreen = null;
        ticks = 0;
    }

    public static void receive(PastureBreeding.State payload) {
        Controls controls = CONTROLS.get(Minecraft.getInstance().screen);
        CompoundTag state = payload.data();
        if (controls == null || !controls.link.toString().equals(state.getString("linkId"))) return;
        controls.state = state.copy();
        controls.message = state.getString("message");
        boolean available = !state.getString("stage").equals("unavailable");
        // Invalid pairs may still be clicked to receive the server's precise eligibility explanation.
        controls.breed.active = available && !state.getBoolean("active") && !state.getBoolean("ready");
        controls.collect.active = available && state.getBoolean("ready");
        controls.pause.active = available && state.getBoolean("active");
        updateTooltips(controls);
    }

    private static void updateTooltips(Controls controls) {
        controls.breed.setTooltip(Tooltip.create(Component.literal("Breed pair\n" + controls.message
                + "\nParents stay in this pasture. Their held items do not affect offspring IVs.")));
        controls.collect.setTooltip(Tooltip.create(Component.literal("Collect egg\n" + controls.message
                + "\nThe egg goes into your inventory with its final saved hatchling.")));
        controls.pause.setTooltip(Tooltip.create(Component.literal("Pause breeding\nProgress is saved. Normal pasture controls remain available.")));
    }

    private static void request(UUID link, String action) {
        if (Minecraft.getInstance().getConnection() != null)
            PacketDistributor.sendToServer(new PastureBreeding.Action(link.toString(), action));
    }
}
