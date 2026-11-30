package dev.anya.enhancement;

import dev.anya.enhancement.client.ClientEffectsConfig;
import dev.anya.enhancement.config.EnhancementConfig;
import dev.anya.enhancement.core.EnhancementData;
import dev.anya.enhancement.menu.ForgeBlock;
import dev.anya.enhancement.menu.ForgeMenu;
import dev.anya.enhancement.network.ForgeActionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(EnhancementForge.MOD_ID)
public final class EnhancementForge {
    public static final String MOD_ID = "enhancementforge";
    public static final ResourceLocation DAMAGE_ID = id("enhancement_damage");
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(MOD_ID);
    public static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, MOD_ID);
    public static final DeferredBlock<ForgeBlock> FORGE_BLOCK = BLOCKS.register("enhancement_forge",
            () -> new ForgeBlock(BlockBehaviour.Properties.of().strength(3.5F).sound(SoundType.ANVIL)));
    public static final DeferredItem<BlockItem> FORGE_ITEM = ITEMS.register("enhancement_forge",
            () -> new BlockItem(FORGE_BLOCK.get(), new Item.Properties()));
    public static final DeferredItem<Item> FLUORITE = ITEMS.registerSimpleItem("fluorite");
    public static final DeferredItem<Item> STYLE_PRISM = ITEMS.registerSimpleItem("style_prism");
    public static final DeferredHolder<MenuType<?>, MenuType<ForgeMenu>> FORGE_MENU = MENUS.register("enhancement_forge",
            () -> new MenuType<>(ForgeMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public EnhancementForge(IEventBus bus, ModContainer container) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        MENUS.register(bus);
        bus.addListener(ForgeActionPayload::register);
        container.registerConfig(ModConfig.Type.SERVER, EnhancementConfig.SPEC);
        if (FMLEnvironment.dist == Dist.CLIENT) container.registerConfig(ModConfig.Type.CLIENT, ClientEffectsConfig.SPEC);
        bus.addListener(EnhancementForge::creativeContents);
        NeoForge.EVENT_BUS.addListener(EnhancementForge::attributes);
        NeoForge.EVENT_BUS.addListener(EnhancementForge::tooltip);
        NeoForge.EVENT_BUS.addListener(EnhancementForge::projectileDamage);
    }

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MOD_ID, path); }

    private static void creativeContents(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.FUNCTIONAL_BLOCKS) event.accept(FORGE_ITEM);
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {
            event.accept(FLUORITE);
            event.accept(STYLE_PRISM);
        }
    }

    private static void attributes(ItemAttributeModifierEvent event) {
        int level = EnhancementData.level(event.getItemStack());
        if (level <= 0) return;
        double damage = EnhancementConfig.tier(level).damageBonus();
        // A single stable identity replaces this mod's modifier only. Existing affixes survive.
        event.replaceModifier(Attributes.ATTACK_DAMAGE,
                new AttributeModifier(DAMAGE_ID, damage, AttributeModifier.Operation.ADD_VALUE),
                EquipmentSlotGroup.MAINHAND);
    }

    private static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        int level = EnhancementData.level(stack);
        if (level <= 0) return;
        event.getToolTip().add(Component.literal("Enhancement +" + level).withStyle(ChatFormatting.LIGHT_PURPLE));
        event.getToolTip().add(Component.literal("+" + ForgeMenu.number(EnhancementConfig.tier(level).damageBonus())
                + " attack damage (main hand)").withStyle(ChatFormatting.AQUA));
        if (!EnhancementData.style(stack).isEmpty())
            event.getToolTip().add(Component.literal("Cosmetic: " + EnhancementData.style(stack)).withStyle(ChatFormatting.GRAY));
        if (EnhancementData.unlocked(stack))
            event.getToolTip().add(Component.literal("Ascension unlocked for this weapon").withStyle(ChatFormatting.GOLD));
    }

    private static void projectileDamage(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide || !(event.getSource().getDirectEntity() instanceof AbstractArrow arrow)) return;
        // Arrows and thrown tridents retain the actual launch weapon. Never guess from the owner's current hand.
        var sourceWeapon = arrow.getWeaponItem();
        if (sourceWeapon == null || sourceWeapon.isEmpty()) return;
        int tier = EnhancementData.level(sourceWeapon);
        if (tier > 0) event.setAmount(event.getAmount() + (float)EnhancementConfig.tier(tier).damageBonus());
    }
}
