package dev.unyielding.skullcheck;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import net.minecraft.SharedConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** A separate test mod. All Pokemon assets and renderers come from the actual distributable. */
@Mod(value = "uq_bundle_smoke", dist = Dist.CLIENT)
public final class SkullCheck {
    private record Specimen(String species, String folder, boolean shiny, double headY, double headZ, double radius) {
        String name() { return species + "-" + (shiny ? "shiny" : "normal"); }
        String command() { return "pokespawn " + species + " emo" + (shiny ? " shiny" : "") + " level=50"; }
    }
    private record View(String name, double angle, double elevation, double radiusMultiplier, double aimRise) { }
    private static final List<Specimen> SPECIMENS = List.of(
        new Specimen("ponyta", "0077_ponyta", false, 22.5 / 16, 11.7 / 16, 1.30),
        new Specimen("ponyta", "0077_ponyta", true, 22.5 / 16, 11.7 / 16, 1.30),
        new Specimen("rapidash", "0078_rapidash", false, 44.0 / 16, 18.8 / 16, 2.00),
        new Specimen("rapidash", "0078_rapidash", true, 44.0 / 16, 18.8 / 16, 2.00));
    private static final List<View> PRIMARY_VIEWS = List.of(
        new View("front", 0, 0, 1, 0), new View("oblique", Math.PI / 4, Math.toRadians(22), 1, 0),
        new View("left", Math.PI / 2, 0, 1, 0), new View("right", -Math.PI / 2, 0, 1, 0));
    private static final List<View> EXTRA_VIEWS = List.of(
        new View("top", 0, Math.toRadians(80), 1.65, 0.30),
        new View("rear-left-oblique", Math.toRadians(145), Math.toRadians(35), 1.65, 0.30),
        new View("rear-right-oblique", Math.toRadians(-145), Math.toRadians(35), 1.65, 0.30));
    private static final Path OUT = Path.of(System.getProperty("skull.receipts"));
    private static final String PHASE = System.getProperty("skull.phase");
    private static final List<View> VIEWS = "baseline".equals(PHASE) ? EXTRA_VIEWS
        : java.util.stream.Stream.concat(PRIMARY_VIEWS.stream(), EXTRA_VIEWS.stream()).toList();
    private static final Vec3 ORIGIN = new Vec3(0.5, 191, 0.5);
    private enum Stage { TITLE, WORLD, PREPARE, SPAWN, ENTITY, POSITION, SETTLE, CAPTURE, RELOAD, DONE }
    private Stage stage = Stage.TITLE;
    private int ticks;
    private int delay = 20;
    private int specimenIndex;
    private int viewIndex;
    private int frameDelay;
    private boolean reloaded;
    private volatile int entityId = -1;
    private volatile UUID pokemonUuid;
    private CompletableFuture<Void> pending;
    private CompletableFuture<Void> reload;
    private Vec3 targetEye;
    private float yaw;
    private float pitch;
    private JsonObject capture;
    private final JsonObject result = new JsonObject();
    private final JsonArray captures = new JsonArray();

    public SkullCheck() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::beforeFrame);
        NeoForge.EVENT_BUS.addListener(this::afterFrame);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }
    private static void require(boolean condition, String code) {
        if (!condition) throw new AssertionError(code);
    }
    private void step(Stage next, int wait) { stage = next; delay = wait; }
    private Specimen specimen() { return SPECIMENS.get(specimenIndex); }
    private PokemonEntity entity(Minecraft mc) {
        return mc.level != null && mc.level.getEntity(entityId) instanceof PokemonEntity found ? found : null;
    }

    private void tick(ClientTickEvent.Post event) {
        if (stage == Stage.DONE) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            require(++ticks < 9000, "CLIENT_STAGE_TIMEOUT");
            if (pending != null) {
                if (!pending.isDone()) return;
                pending.join();
                pending = null;
            }
            if (mc.getOverlay() != null || delay-- > 0) return;
            switch (stage) {
                case TITLE -> {
                    if (!(mc.screen instanceof TitleScreen)) return;
                    checkRuntime();
                    String world = "EmoSkullReview";
                    mc.createWorldOpenFlows().createFreshLevel(world,
                        new LevelSettings(world, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                            new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(122123L, false, false), WorldPresets::createNormalWorldDimensions, mc.screen);
                    step(Stage.WORLD, 20);
                }
                case WORLD -> {
                    if (mc.player == null || mc.level == null || mc.player.tickCount < 30) return;
                    mc.setScreen(null);
                    mc.options.hideGui = true;
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    mc.options.fov().set(40);
                    mc.options.bobView().set(false);
                    var server = mc.getSingleplayerServer();
                    var uuid = mc.player.getUUID();
                    pending = server.submit(() -> {
                        var player = server.getPlayerList().getPlayer(uuid);
                        var level = player.serverLevel();
                        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                        level.setDayTime(6000);
                        level.setWeatherParameters(100000, 0, false, false);
                        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++)
                            level.setBlockAndUpdate(new BlockPos(x, 190, z), Blocks.LIGHT_GRAY_CONCRETE.defaultBlockState());
                        player.setGameMode(GameType.SPECTATOR);
                        player.connection.teleport(0.5, 192, 5.0, 180F, 0F);
                    });
                    step(Stage.PREPARE, 20);
                }
                case PREPARE -> step(Stage.SPAWN, 0);
                case SPAWN -> spawn(mc);
                case ENTITY -> {
                    if (entity(mc) == null || !entity(mc).getAspects().contains("emo")) return;
                    viewIndex = 0;
                    step(Stage.POSITION, 15);
                }
                case POSITION -> position(mc);
                case SETTLE -> {
                    require(entity(mc) != null, "ENTITY_DISAPPEARED");
                    if (mc.screen != null) mc.setScreen(null);
                    if (mc.player.getEyePosition().distanceTo(targetEye) > 0.04) return;
                    capture = receipt(mc);
                    frameDelay = 6;
                    stage = Stage.CAPTURE;
                }
                case CAPTURE -> { }
                case RELOAD -> {
                    if (!reload.isDone()) return;
                    reload.join();
                    reloaded = true;
                    specimenIndex = 0;
                    result.addProperty("resource_reload_completed", true);
                    step(Stage.SPAWN, 20);
                }
            }
        } catch (Throwable failure) { fail(mc, failure); }
    }

    private void checkRuntime() {
        String minecraft = SharedConstants.getCurrentVersion().getName();
        String neoforge = ModList.get().getModContainerById("neoforge").orElseThrow().getModInfo().getVersion().toString();
        String cobblemon = ModList.get().getModContainerById("cobblemon").orElseThrow().getModInfo().getVersion().toString();
        require(minecraft.equals("1.21.1"), "MINECRAFT_PIN");
        require(neoforge.equals("21.1.249"), "NEOFORGE_PIN");
        require(cobblemon.startsWith("1.8.4"), "COBBLEMON_PIN");
        require(Runtime.version().feature() == 21, "JAVA_PIN");
        result.addProperty("phase", PHASE);
        result.addProperty("minecraft", minecraft);
        result.addProperty("neoforge", neoforge);
        result.addProperty("cobblemon", cobblemon);
        result.addProperty("java_major", Runtime.version().feature());
        result.addProperty("entry_point", "Ordinary /pokespawn command on the integrated synthetic-world server");
        result.addProperty("render_path", "Actual in-world PokemonEntity renderer and its live PokemonClientDelegate");
        result.addProperty("matching_controls", "Same seed, position, yaw, daylight, FOV, scale modifier 1, animation age 80, and camera matrix");
        result.addProperty("visual_review_required", true);
    }

    private void spawn(Minecraft mc) {
        Specimen spec = specimen();
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        entityId = -1;
        pending = server.submit(() -> {
            var player = server.getPlayerList().getPlayer(uuid);
            var level = player.serverLevel();
            for (var old : level.getAllEntities()) if (old instanceof PokemonEntity) old.discard();
            Set<UUID> before = new HashSet<>();
            for (var old : level.getAllEntities()) if (old instanceof PokemonEntity) before.add(old.getUUID());
            int count;
            try {
                count = server.getCommands().getDispatcher().execute(spec.command(),
                    player.createCommandSourceStack().withPosition(ORIGIN).withPermission(2));
            } catch (Exception failure) { throw new IllegalStateException("COMMAND_REJECTED", failure); }
            require(count == 1, "COMMAND_COUNT");
            PokemonEntity selected = null;
            for (var added : level.getAllEntities()) {
                if (added instanceof PokemonEntity pokemon && !before.contains(added.getUUID())) {
                    require(selected == null, "DUPLICATE_ENTITY");
                    selected = pokemon;
                }
            }
            require(selected != null, "COMMAND_DID_NOT_SPAWN");
            require(selected.getPokemon().getSpecies().getResourceIdentifier().equals(id(spec.species)), "WRONG_SPECIES");
            require(selected.getPokemon().getForm().getName().equalsIgnoreCase("Emo"), "WRONG_FORM");
            require(selected.getPokemon().getShiny() == spec.shiny, "WRONG_SHINY");
            selected.getPokemon().setScaleModifier(1F);
            selected.setNoAi(true);
            selected.setNoGravity(true);
            selected.getNavigation().stop();
            hold(selected);
            pokemonUuid = selected.getUUID();
            entityId = selected.getId();
        });
        step(Stage.ENTITY, 35);
    }

    private static void hold(PokemonEntity entity) {
        entity.setPos(ORIGIN.x, ORIGIN.y, ORIGIN.z);
        entity.setDeltaMovement(Vec3.ZERO);
        entity.setOnGround(true);
        entity.setYRot(0F);
        entity.yRotO = 0F;
        entity.setXRot(0F);
        entity.yBodyRot = entity.yBodyRotO = 0F;
        entity.yHeadRot = entity.yHeadRotO = 0F;
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (stage == Stage.DONE || pokemonUuid == null) return;
        var entity = event.getServer().overworld().getEntity(pokemonUuid);
        if (entity instanceof PokemonEntity pokemon) hold(pokemon);
    }

    private void position(Minecraft mc) {
        PokemonEntity entity = entity(mc);
        require(entity != null, "POSITION_ENTITY_MISSING");
        Specimen spec = specimen();
        View view = VIEWS.get(viewIndex);
        double scale = entity.getPokemon().getForm().getBaseScale() * entity.getPokemon().getEffectiveScale();
        require(scale > 0.1 && scale < 4, "SCALE_RANGE");
        Vec3 aim = ORIGIN.add(0, (spec.headY + view.aimRise) * scale, spec.headZ * scale);
        double radius = spec.radius * scale * view.radiusMultiplier;
        double horizontal = radius * Math.cos(view.elevation);
        targetEye = aim.add(Math.sin(view.angle) * horizontal, radius * Math.sin(view.elevation), Math.cos(view.angle) * horizontal);
        yaw = (float) Math.toDegrees(Math.atan2(aim.z - targetEye.z, aim.x - targetEye.x)) - 90F;
        pitch = (float) Math.toDegrees(view.elevation);
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        pending = server.submit(() -> {
            var player = server.getPlayerList().getPlayer(uuid);
            player.connection.teleport(targetEye.x, targetEye.y - player.getEyeHeight(), targetEye.z, yaw, pitch);
        });
        step(Stage.SETTLE, 18);
    }

    private JsonObject receipt(Minecraft mc) throws Exception {
        PokemonEntity entity = entity(mc);
        require(entity.getDelegate() instanceof PokemonClientDelegate, "WRONG_CLIENT_DELEGATE");
        var state = (PokemonClientDelegate) entity.getDelegate();
        Specimen spec = specimen();
        require(state.getCurrentAspects().contains("emo"), "DELEGATE_ASPECT");
        require(state.getCurrentAspects().contains("shiny") == spec.shiny, "DELEGATE_SHINY");
        var repo = VaryingModelRepository.INSTANCE;
        var variation = repo.getVariations().get(id(spec.species));
        require(variation != null, "MISSING_VARIATION_RESOLVER");
        var model = variation.getResolvedModel(state);
        var poser = variation.getResolvedPoser(state);
        var texture = variation.getResolvedTexture(state);
        require(model.equals(id(spec.species + "_emo.geo")), "WRONG_RESOLVED_MODEL");
        require(poser.equals(id(spec.species + "_emo")), "WRONG_RESOLVED_POSER");
        var expectedTexture = id("textures/pokemon/" + spec.folder + "/emo/" + spec.species + (spec.shiny ? "_shiny" : "") + ".png");
        require(texture.equals(expectedTexture), "WRONG_RESOLVED_TEXTURE");
        var renderer = mc.getEntityRenderDispatcher().getRenderer(entity);
        require(renderer.getTextureLocation(entity).equals(texture), "ENTITY_RENDERER_TEXTURE_DISAGREES");
        require(state.getCurrentModel() != null, "ENTITY_NOT_RENDERED");
        JsonObject entry = new JsonObject();
        entry.addProperty("file", spec.name() + "-" + VIEWS.get(viewIndex).name + "-" + (reloaded ? "reloaded" : "initial") + ".png");
        entry.addProperty("species", spec.species);
        entry.addProperty("shiny", spec.shiny);
        entry.addProperty("view", VIEWS.get(viewIndex).name);
        entry.addProperty("after_reload", reloaded);
        entry.addProperty("command", "/" + spec.command());
        entry.addProperty("form", entity.getPokemon().getForm().getName());
        entry.addProperty("resolved_model", model.toString());
        entry.addProperty("resolved_poser", poser.toString());
        entry.addProperty("resolved_texture", texture.toString());
        entry.addProperty("renderer", renderer.getClass().getName());
        entry.addProperty("native_pose", state.getCurrentPose());
        entry.addProperty("animation_age_ticks", 80);
        entry.addProperty("animation_seconds", state.getAnimationSeconds());
        entry.addProperty("effective_scale", entity.getPokemon().getEffectiveScale());
        entry.addProperty("form_base_scale", entity.getPokemon().getForm().getBaseScale());
        entry.addProperty("camera_x", targetEye.x);
        entry.addProperty("camera_y", targetEye.y);
        entry.addProperty("camera_z", targetEye.z);
        entry.addProperty("camera_yaw", yaw);
        entry.addProperty("camera_pitch", pitch);
        entry.addProperty("fov", 40);
        JsonArray aspects = new JsonArray();
        state.getCurrentAspects().stream().sorted().forEach(aspects::add);
        entry.add("native_aspects", aspects);
        var selectedLocations = new ArrayList<>(List.of(texture,
            id("bedrock/pokemon/models/" + spec.folder + "/" + spec.species + "_emo.geo.json"),
            id("bedrock/pokemon/posers/" + spec.species + "_emo.json"),
            id("bedrock/pokemon/resolvers/" + spec.folder + "/9_" + spec.species + "_emo.json")));
        JsonArray layers = new JsonArray();
        for (var layer : variation.getResolvedLayers(state)) {
            var layerTexture = layer.getTexture().invoke(state);
            JsonObject item = new JsonObject();
            item.addProperty("name", layer.getName());
            item.addProperty("emissive", layer.getEmissive());
            item.addProperty("texture", layerTexture.toString());
            layers.add(item);
            selectedLocations.add(layerTexture);
        }
        require(layers.size() == 1 && layers.get(0).getAsJsonObject().get("emissive").getAsBoolean(), "EMISSIVE_LAYER_COUNT");
        var expectedEmissive = id("textures/pokemon/" + spec.folder + "/emo/" + spec.species + "_emissive" + (spec.shiny ? "_shiny" : "") + ".png");
        require(layers.get(0).getAsJsonObject().get("texture").getAsString().equals(expectedEmissive.toString()), "WRONG_EMISSIVE_TEXTURE");
        entry.add("native_layers", layers);
        JsonArray resources = new JsonArray();
        for (ResourceLocation resource : selectedLocations) {
            var selected = mc.getResourceManager().getResourceOrThrow(resource);
            JsonObject item = new JsonObject();
            item.addProperty("resource", resource.toString());
            item.addProperty("source_pack", selected.sourcePackId());
            try (var stream = selected.open()) {
                item.addProperty("sha256", HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(stream.readAllBytes())));
            }
            resources.add(item);
        }
        entry.add("selected_resources", resources);
        return entry;
    }

    private void beforeFrame(RenderFrameEvent.Pre event) {
        if (stage == Stage.DONE) return;
        PokemonEntity entity = entity(Minecraft.getInstance());
        if (entity == null) return;
        // The same native standing animation sample in every matched capture.
        hold(entity);
        entity.tickCount = 80;
        if (entity.getDelegate() instanceof PokemonClientDelegate state) state.updateAge(80);
    }

    private void afterFrame(RenderFrameEvent.Post event) {
        if (stage != Stage.CAPTURE || frameDelay-- > 0) return;
        Minecraft mc = Minecraft.getInstance();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            capture = receipt(mc);
            String file = capture.get("file").getAsString();
            image.writeToFile(OUT.resolve(file));
            capture.addProperty("width", image.getWidth());
            capture.addProperty("height", image.getHeight());
            captures.add(capture);
            capture = null;
            if (++viewIndex < VIEWS.size()) step(Stage.POSITION, 0);
            else if (++specimenIndex < SPECIMENS.size()) step(Stage.SPAWN, 0);
            else if (!reloaded) {
                reload = mc.reloadResourcePacks();
                step(Stage.RELOAD, 0);
            } else {
                require(captures.size() == SPECIMENS.size() * VIEWS.size() * 2, "CAPTURE_MATRIX_INCOMPLETE");
                result.add("captures", captures);
                result.addProperty("capture_count", captures.size());
                result.addProperty("capture_set", "baseline".equals(PHASE) ? "additional_top_rear_views_only" : "all_seven_views_final_candidate");
                result.addProperty("status", "native_capture_complete_visual_review_required");
                Files.writeString(OUT.resolve("captured.json"), new GsonBuilder().setPrettyPrinting().create().toJson(result) + "\n");
                stage = Stage.DONE;
                mc.stop();
            }
        } catch (Throwable failure) { fail(mc, failure); }
    }

    private void fail(Minecraft mc, Throwable failure) {
        JsonObject safe = new JsonObject();
        safe.addProperty("phase", PHASE);
        safe.addProperty("stage", stage.name());
        safe.addProperty("captured_frames", captures.size());
        safe.addProperty("exception_type", failure.getClass().getName());
        JsonArray causes = new JsonArray();
        for (Throwable cursor = failure; cursor != null && causes.size() < 5; cursor = cursor.getCause()) {
            causes.add(cursor.getClass().getName());
            if (cursor instanceof AssertionError && cursor.getMessage() != null
                    && cursor.getMessage().matches("[A-Z_]{1,80}")) safe.addProperty("check", cursor.getMessage());
        }
        safe.add("cause_types", causes);
        stage = Stage.DONE;
        try { Files.writeString(OUT.resolve("failure.json"), new GsonBuilder().setPrettyPrinting().create().toJson(safe) + "\n"); }
        catch (Exception ignored) { }
        System.out.println("SKULL_CAPTURE_FAILURE " + safe);
        mc.stop();
    }
}
