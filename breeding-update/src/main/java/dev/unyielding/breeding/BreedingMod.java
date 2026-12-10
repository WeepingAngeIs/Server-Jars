package dev.unyielding.breeding;

import com.mojang.logging.LogUtils;
import dev.unyielding.breeding.command.EggCommands;
import dev.unyielding.breeding.egg.EggService;
import dev.unyielding.breeding.item.PokemonEggItem;
import dev.unyielding.breeding.pasture.PastureBreeding;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** An internal Unyielding module, packaged only in the separate breeding review JAR. */
@Mod(BreedingMod.ID)
public final class BreedingMod {
    public static final String ID = "unyieldingbreeding";
    public static final Logger LOGGER = LogUtils.getLogger();
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<PokemonEggItem> EGG = ITEMS.register("pokemon_egg",
            () -> new PokemonEggItem(new Item.Properties().stacksTo(1)));

    public BreedingMod(IEventBus modBus, ModContainer container) {
        ITEMS.register(modBus);
        container.registerConfig(ModConfig.Type.COMMON, BreedingConfig.SPEC, "unyielding-breeding-common.toml");
        modBus.addListener(PastureBreeding::register);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::started);
        NeoForge.EVENT_BUS.addListener(this::stopping);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::login);
    }

    private void commands(RegisterCommandsEvent e) { EggCommands.register(e.getDispatcher()); }
    private void started(ServerStartedEvent e) {
        EggService.start(e.getServer());
        PastureBreeding.start(e.getServer());
    }
    private void stopping(ServerStoppingEvent e) {
        PastureBreeding.stop(e.getServer());
        EggService.stop(e.getServer());
    }
    private void tick(ServerTickEvent.Post e) {
        PastureBreeding.tick(e.getServer());
        for (ServerPlayer p : e.getServer().getPlayerList().getPlayers()) EggService.get(e.getServer()).tickPlayer(p);
    }
    private void login(PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer p) EggService.get(p.getServer()).reconcile(p);
    }
}
