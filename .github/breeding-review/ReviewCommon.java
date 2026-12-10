package dev.unyielding.breedingreview;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Automation controls only. All gameplay actions still traverse the production client/server path. */
@Mod(ReviewCommon.ID)
public final class ReviewCommon {
    public static final String ID = "unyielding_breeding_review";
    public static final String PHASE = System.getenv("BREEDING_PHASE");
    public static final Path ROOT = Path.of(System.getProperty("breeding.review.root"));
    public static final Path OUT = ROOT.resolve(PHASE == null ? "invalid" : PHASE);
    public static final Path CONTROL = OUT.resolve("control");
    public static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    public static final Set<String> RECEIVED = ConcurrentHashMap.newKeySet();
    public static final Set<String> PROCESSED = ConcurrentHashMap.newKeySet();

    public ReviewCommon(IEventBus bus) throws Exception {
        check("true".equals(System.getenv("GITHUB_ACTIONS"))
                && "github-hosted".equals(System.getenv("RUNNER_ENVIRONMENT")), "HOSTED_ONLY");
        check(Set.of("first", "restart").contains(PHASE), "PHASE");
        Files.createDirectories(CONTROL);
        bus.addListener(this::network);
        new ServerChecks();
    }

    private void network(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("1");
        registrar.playToServer(Barrier.TYPE, Barrier.CODEC, (payload, context) -> {
            PROCESSED.add(payload.token());
            PacketDistributor.sendToPlayer((ServerPlayer) context.player(), new Receipt(payload.token()));
        });
        registrar.playToClient(Receipt.TYPE, Receipt.CODEC, (payload, context) -> RECEIVED.add(payload.token()));
    }

    public record Barrier(String token) implements CustomPacketPayload {
        public static final Type<Barrier> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ID, "barrier"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Barrier> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Barrier::token, Barrier::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }
    public record Receipt(String token) implements CustomPacketPayload {
        public static final Type<Receipt> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ID, "receipt"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Receipt> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8, Receipt::token, Receipt::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void check(boolean good, String code) {
        if (!good) throw new IllegalStateException(code);
    }
    public static void write(Path path, Object value) throws Exception {
        Files.createDirectories(path.getParent());
        Path temp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.writeString(temp, JSON.toJson(value) + "\n");
        Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }
    public static JsonObject read(Path path) throws Exception {
        return JSON.fromJson(Files.readString(path), JsonObject.class);
    }
    public static String string(JsonObject object, String key) { return object.get(key).getAsString(); }
    public static void failure(String side, String stage, Throwable cause) {
        var result = new JsonObject();
        result.addProperty("status", "FAIL");
        result.addProperty("phase", PHASE);
        result.addProperty("side", side);
        result.addProperty("stage", stage);
        result.addProperty("exception", cause.getClass().getName());
        String message = cause.getMessage();
        result.addProperty("check", message != null && message.matches("[A-Z][A-Z0-9_]{0,100}") ? message : "UNEXPECTED_EXCEPTION");
        try { write(OUT.resolve(side + ".json"), result); } catch (Exception ignored) { }
        System.err.println("BREEDING_REVIEW_FAILURE " + new Gson().toJson(result));
        cause.printStackTrace(); // Remains in a disposable local log, never an artifact.
    }
}
