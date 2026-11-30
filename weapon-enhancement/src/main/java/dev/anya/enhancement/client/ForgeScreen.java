package dev.anya.enhancement.client;

import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.menu.ForgeMenu;
import dev.anya.enhancement.network.ForgeActionPayload;
import net.neoforged.neoforge.network.PacketDistributor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = EnhancementForge.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class ForgeScreen extends AbstractContainerScreen<ForgeMenu> {
    private Button enhance, unlock, reroll, effects;
    private int submittedQuote = -1;
    private static final int TEXT = 0xffe8e3f8, MUTED = 0xffb8adc9, GOLD = 0xffffd5a1, PINK = 0xffffb7d8;
    public ForgeScreen(ForgeMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 270; imageHeight = 238;
        titleLabelX = 12; titleLabelY = 10;
        inventoryLabelX = 53; inventoryLabelY = 140;
    }
    @SubscribeEvent public static void register(RegisterMenuScreensEvent event) {
        event.register(EnhancementForge.FORGE_MENU.get(), ForgeScreen::new);
    }
    @Override protected void init() {
        super.init();
        enhance = addRenderableWidget(Button.builder(Component.literal("Enhance"), b -> send(0)).bounds(leftPos + 12, topPos + 117, 77, 20).build());
        unlock = addRenderableWidget(Button.builder(Component.literal("Unlock"), b -> send(1)).bounds(leftPos + 96, topPos + 117, 77, 20).build());
        reroll = addRenderableWidget(Button.builder(Component.literal("Reroll style"), b -> send(2)).bounds(leftPos + 180, topPos + 117, 78, 20).build());
        unlock.setTooltip(Tooltip.create(Component.literal("Consume the configured relic once for this weapon. Unlocks both +12 and +13; retained after a downgrade.")));
        String pool = dev.anya.enhancement.config.EnhancementConfig.styleWeights().stream()
                .map(w -> w.style()+": "+ForgeMenu.number(w.weight())+" weight").collect(java.util.stream.Collectors.joining(", "));
        reroll.setTooltip(Tooltip.create(Component.literal("Put a Style Prism in Catalyst. Costs 1 prism; no XP. Cosmetic only; the same style can roll again. Pool: "+pool)));
        effects = addRenderableWidget(Button.builder(Component.literal(ClientEffectsConfig.modeLabel()), b -> {
            ClientEffectsConfig.cycleMode(); b.setMessage(Component.literal(ClientEffectsConfig.modeLabel()));
        }).bounds(leftPos + 162, topPos + 7, 96, 16).build());
        effects.setTooltip(Tooltip.create(Component.literal("Local weapon effects: full, reduced, or off. Does not change gameplay.")));
    }
    private void send(int button) {
        if (minecraft == null || minecraft.player == null || menu.quoteRevision() <= 0
                || submittedQuote == menu.quoteRevision()) return;
        submittedQuote = menu.quoteRevision();
        enhance.active = unlock.active = reroll.active = false;
        PacketDistributor.sendToServer(new ForgeActionPayload(menu.containerId, button, submittedQuote));
    }
    @Override public void containerTick() {
        super.containerTick();
        boolean ready = menu.quoteRevision() > 0 && submittedQuote != menu.quoteRevision();
        enhance.active = ready && menu.value(10) == 1;
        unlock.active = ready && menu.value(18) == 1;
        reroll.active = ready && menu.value(19) == 1;
        unlock.setTooltip(Tooltip.create(Component.literal("Cost: 1 " + relicName()
                + " once for this weapon. Unlocks both +12 and +13; retained after a downgrade.")));
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
        if (mouseY >= topPos + 91 && mouseY <= topPos + 104 && mouseX >= leftPos + 10 && mouseX <= leftPos + 260) {
            double downgrade = menu.decimal(4);
            String text = downgrade == 0 ? "Failed attempts consume the listed cost and keep the weapon's level. The weapon is never destroyed."
                    : "On a failed attempt: " + percent(downgrade) + " chance to drop exactly one level. Overall downgrade chance: "
                    + java.math.BigDecimal.ONE.subtract(java.math.BigDecimal.valueOf(menu.decimal(2)))
                        .multiply(java.math.BigDecimal.valueOf(downgrade)).multiply(java.math.BigDecimal.valueOf(100))
                        .stripTrailingZeros().toPlainString() + "%. Weapon and unlock are retained.";
            graphics.renderTooltip(font, font.split(Component.literal(text), 240), mouseX, mouseY);
        }
    }
    @Override protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int x = leftPos, y = topPos;
        g.fill(x-1, y-1, x+imageWidth+1, y+imageHeight+1, 0xff9782bf);
        g.fillGradient(x, y, x+imageWidth, y+imageHeight, 0xff24203b, 0xff131a2d);
        g.fill(x+8, y+25, x+262, y+57, 0xff15192c);
        for (var slot : menu.slots) {
            g.fill(x+slot.x-1, y+slot.y-1, x+slot.x+17, y+slot.y+17, 0xff6e6487);
            g.fill(x+slot.x, y+slot.y, x+slot.x+16, y+slot.y+16, 0xff111526);
        }
    }
    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, "Enhancement Forge", 12, 11, TEXT, false);
        String[] labels = {"Weapon", "Material", "Lapis", "Catalyst", "Relic"};
        int[] centers = {34,84,134,184,234};
        for(int i=0;i<labels.length;i++) g.drawCenteredString(font, labels[i], centers[i], 26, MUTED);
        if (menu.value(17) == 0) {
            g.drawString(font, "Place one weapon in the forge.", 12, 61, TEXT, false);
            g.drawString(font, "Iron through +6; Fluorite from +7.", 12, 74, MUTED, false);
            g.drawString(font, "Every roll is decided by the server.", 12, 91, MUTED, false);
            g.drawString(font, "Costs use XP points, not XP levels.", 12, 104, MUTED, false);
        } else if (menu.value(0) >= 13) {
            g.drawString(font, "Maximum enhancement: +13", 12, 62, PINK, false);
            g.drawString(font, "Style: " + EnhancementData.style(menu.inputs().getItem(0)), 12, 79, TEXT, false);
            g.drawString(font, "Style rerolls never change your stats.", 12, 96, MUTED, false);
        } else {
            int target = menu.value(1);
            g.drawString(font, "+"+menu.value(0)+" > +"+target+"     Success: "+percent(menu.decimal(2)), 12, 60, TEXT, false);
            String material = target <= 6 ? "iron" : "Fluorite";
            g.drawString(font, "Cost: "+menu.value(6)+" "+material+", "+menu.value(7)+" lapis, "+menu.value(8)+" XP pts", 12, 71, GOLD, false);
            g.drawString(font, "Bonus at +"+target+": +"+ForgeMenu.number(menu.decimal(12))+" attack damage", 12, 82, TEXT, false);
            String failure = menu.decimal(4) > 0 ? "Failure: "+percent(menu.decimal(4))+" risk of -1 level" : "Failure: keep your level and weapon";
            g.drawString(font, failure, 12, 93, menu.decimal(4)>0 ? PINK : MUTED, false);
            String hint = menu.value(9)==1 ? "Unlock: 1 "+relicName()+" (once)"
                    : !menu.inputs().getItem(3).isEmpty() ? "Catalyst: 1 consumed per attempt."
                    : "Catalyst optional. Compatible pool: "+menu.value(11);
            g.drawString(font, hint, 12, 104, menu.value(9)==1 ? GOLD : MUTED, false);
        }
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, MUTED, false);
        String state = switch(menu.value(15)) {case 1->"Upgrade succeeded";case 2->"Roll failed; weapon kept";case 3->"Downgraded by one level";case 4->"Ascension unlocked";case 5->"Cosmetic rerolled";case 6->"Check items / XP";default->"";};
        if(!state.isEmpty()) g.drawString(font, state, 12, 228, MUTED, false);
    }
    private static String percent(double chance) {
        return java.math.BigDecimal.valueOf(chance).multiply(java.math.BigDecimal.valueOf(100)).stripTrailingZeros().toPlainString()+"%";
    }
    private static String relicName() {
        String id = dev.anya.enhancement.config.EnhancementConfig.unlockItemId();
        var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(id));
        return item == net.minecraft.world.item.Items.AIR ? id : item.getDescription().getString();
    }
}
