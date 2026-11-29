package dev.unyielding.bundlesmoke;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import dev.unyielding.quests.client.TeamScreen;

@EventBusSubscriber(modid = "uq_bundle_smoke", value = Dist.CLIENT)
public final class ClientChecks {
    private static String opened = "", sent = "";

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) throws Exception {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        String player = mc.player.getGameProfile().getName();
        Path request = BundleSmoke.control(player + ".request");
        if (!Files.exists(request)) return;
        String action = Files.readString(request);
        if (action.equals(sent) || action.isBlank()) return;
        try {
            String button = action.split(" ")[1];
            boolean invitation = button.equals("Accept") || button.equals("Decline");
            if (!action.equals(opened)) {
                mc.setScreen(new InventoryScreen(mc.player));
                if (!click(mc, "Teams", false)) throw new AssertionError("Inventory Teams button missing");
                if (!(mc.screen instanceof TeamScreen)) throw new AssertionError("Teams button did not open Teams");
                // Teams remembers the last tab, including Join after accepting an invite.
                if (!invitation && !click(mc, "Team", false)) throw new AssertionError("Team tab missing");
                opened = action;
            }
            if (button.equals("Create") && !type(mc, "Party name", "Garden")) return;
            if (button.equals("Invite") && !type(mc, "Player name", "Visitor")) return;
            if (invitation) click(mc, "Join (", true);
            if (!click(mc, button.equals("Create") ? "Create party" : button, false)) return;
            sent = action;
            Files.writeString(BundleSmoke.control(player + ".ack"), action);
        } catch (Throwable error) {
            BundleSmoke.fail(error);
        }
    }

    private static boolean click(Minecraft mc, String name, boolean prefix) {
        for (var child : mc.screen.children()) {
            if (child instanceof Button b && b.active && b.visible
                    && (prefix ? b.getMessage().getString().startsWith(name) : b.getMessage().getString().equals(name))) {
                b.onPress();
                return true;
            }
        }
        return false;
    }

    private static boolean type(Minecraft mc, String hint, String value) {
        for (var child : mc.screen.children()) {
            if (child instanceof EditBox box && box.getMessage().getString().equals(hint)) {
                box.setValue(value);
                return true;
            }
        }
        return false;
    }
}
