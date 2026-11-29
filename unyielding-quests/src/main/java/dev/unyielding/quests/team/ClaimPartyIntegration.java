package dev.unyielding.quests.team;

import dev.unyielding.quests.UnyieldingQuests;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

@EventBusSubscriber(modid = UnyieldingQuests.MODID, bus = EventBusSubscriber.Bus.MOD)
public final class ClaimPartyIntegration {
    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded("openpartiesandclaims")) {
            event.enqueueWork(OpenPacTeams::listen);
        }
    }
}
