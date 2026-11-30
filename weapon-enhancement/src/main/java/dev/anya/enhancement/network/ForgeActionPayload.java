package dev.anya.enhancement.network;

import dev.anya.enhancement.EnhancementForge;
import dev.anya.enhancement.menu.ForgeMenu;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Protocol 1 carries only a menu identity, action, and opaque quote revision; never outcomes or prices. */
public record ForgeActionPayload(int containerId, int action, int quoteRevision) implements CustomPacketPayload {
    public static final Type<ForgeActionPayload> TYPE = new Type<>(EnhancementForge.id("forge_action"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ForgeActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ForgeActionPayload::containerId,
            ByteBufCodecs.VAR_INT, ForgeActionPayload::action,
            ByteBufCodecs.VAR_INT, ForgeActionPayload::quoteRevision,
            ForgeActionPayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, STREAM_CODEC, ForgeActionPayload::handle);
    }

    private static void handle(ForgeActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            if (!(player.containerMenu instanceof ForgeMenu menu) || menu.containerId != payload.containerId()) return;
            menu.handleQuotedAction(player, payload.action(), payload.quoteRevision());
        });
    }
}
