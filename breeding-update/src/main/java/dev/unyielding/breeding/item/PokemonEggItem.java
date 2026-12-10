package dev.unyielding.breeding.item;

import com.cobblemon.mod.common.api.pokemon.Natures;
import dev.unyielding.breeding.egg.EggService;
import dev.unyielding.breeding.egg.EggSummary;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/** A real unstackable inventory token. Hover and foil never instantiate or reroll a Pokemon. */
public final class PokemonEggItem extends Item {
    public PokemonEggItem(Properties properties) { super(properties); }

    @Override public boolean isFoil(ItemStack stack) {
        return EggService.display(stack).map(EggSummary::shiny).orElse(false);
    }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context,
                                          List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, context, lines, flag);
        EggService.display(stack).ifPresentOrElse(s -> {
            lines.add(Component.literal(s.name()).withStyle(ChatFormatting.WHITE));
            lines.add(Component.literal("Form: " + s.form()).withStyle(ChatFormatting.GRAY));
            ResourceLocation natureId = ResourceLocation.tryParse(s.nature());
            var nature = natureId == null ? null : Natures.getNature(natureId);
            Component natureName = nature == null ? Component.literal(s.nature()) : Component.translatable(nature.getDisplayName());
            lines.add(Component.literal("Nature: ").append(natureName).append("  Gender: " + s.gender())
                    .withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal("IVs  HP " + s.hp() + "  Atk " + s.attack() + "  Def " + s.defence()).withStyle(ChatFormatting.AQUA));
            lines.add(Component.literal("       SpA " + s.specialAttack() + "  SpD " + s.specialDefence() + "  Spe " + s.speed()).withStyle(ChatFormatting.AQUA));
            if (s.shiny()) lines.add(Component.literal("Shiny").withStyle(ChatFormatting.LIGHT_PURPLE));
            if (s.remainingTicks() > 0) {
                long seconds = (s.remainingTicks() + 19) / 20;
                lines.add(Component.literal("Hatches while carried: " + (seconds / 60) + "m " + (seconds % 60) + "s")
                        .withStyle(ChatFormatting.GRAY));
            } else lines.add(Component.literal("Ready to hatch").withStyle(ChatFormatting.GREEN));
        }, () -> lines.add(Component.literal("Uninitialized egg").withStyle(ChatFormatting.DARK_GRAY)));
    }
}
