package dev.unyielding.menucheck;

import com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt;
import com.cobblemon.mod.common.client.gui.ProfileTransformType;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.render.models.blockbench.TexturedModel;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository;
import com.cobblemon.mod.common.entity.PoseType;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.joml.Quaternionf;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

@Mod(value = "uq_bundle_smoke", dist = Dist.CLIENT)
public final class MenuCheck {
    private record Horse(String species, String folder, String aspect, int parts) {
        String name() { return species + "_" + aspect; }
    }
    private static final List<Horse> HORSES = List.of(
        new Horse("ponyta", "0077_ponyta", "emo", 0), new Horse("rapidash", "0078_rapidash", "emo", 3),
        new Horse("glastrier", "0896_glastrier", "winged", 36), new Horse("spectrier", "0897_spectrier", "winged", 36));
    private static final Path OUT = Path.of(System.getProperty("menu.receipts"));
    private static final Path ORIGINAL = Path.of(System.getProperty("menu.original"));
    private final StringBuilder results = new StringBuilder();
    private enum Stage { TITLE, OPTIONS, BACK, RELOAD, WORLD, MODELS, MOUNT, FLY, FINISH, DONE }
    private int mountIndex = 2;
    private int ridingTicks;
    private boolean flew;
    private double ground;
    private CompletableFuture<Void> mounting;
    private java.util.UUID sentOut;

    private void mount(Minecraft mc) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        var horse = HORSES.get(mountIndex);
        mounting = server.submit(() -> {
            var player = server.getPlayerList().getPlayer(uuid);
            var previous = player.getVehicle();
            player.stopRiding();
            if (previous instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity oldMount)
                oldMount.getPokemon().recall();
            player.setGameMode(GameType.SURVIVAL);
            var level = player.serverLevel();
            var pos = player.blockPosition().atY(190);
            for (int x=-5; x<=5; x++) for (int z=-5; z<=5; z++)
                level.setBlockAndUpdate(pos.offset(x, -1, z), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            player.teleportTo(pos.getX()+.5, 190, pos.getZ()+.5);
            var props = com.cobblemon.mod.common.api.pokemon.PokemonProperties.Companion;
            var base = props.parse(horse.species).create();
            var air = com.cobblemon.mod.common.api.riding.RidingStyle.AIR;
            require(base.getForm().getRiding()==null || !base.getForm().getRiding().getBehaviours().containsKey(air), "Base horse gained flight");
            var pokemon = props.parse(horse.species + " winged").create();
            require(pokemon.getForm().getName().equalsIgnoreCase("Winged"), "Wrong form " + pokemon.getForm().getName());
            com.cobblemon.mod.common.Cobblemon.INSTANCE.getStorage().getParty(player).add(pokemon);
            var entity = pokemon.sendOut(level,player.position(),null, e -> kotlin.Unit.INSTANCE);
            sentOut=entity.getUUID();
            require(entity.getRideProp().getBehaviours().containsKey(air), "No native flight settings");
        });
    }
    private Stage stage = Stage.TITLE;
    private int delay = 12;
    private int captureFrames;
    private String capture;
    private CompletableFuture<Void> reload;
    private final boolean packMenu = Files.exists(OUT.resolve("pack-menu.txt"));

    public MenuCheck() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("cobblemon", path);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void record(String message) {
        results.append(message).append('\n');
        System.out.println("MENU CHECK: " + message);
    }

    private void step(Stage next) { stage = next; delay = 12; }

    private Button button(Screen screen, String key) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
            .filter(b -> b.visible && b.active && b.getMessage().getString().equals(Component.translatable(key).getString()))
            .findFirst().orElseThrow(() -> new AssertionError("Missing clickable " + key));
    }

    private void checkOriginal() throws Exception {
        for (Horse horse : HORSES) {
            String json = Files.readString(ORIGINAL.resolve(horse.name() + ".json"));
            try {
                // The convenience wrapper logs and returns null on bad input.
                // Use its actual Gson so the control can check the exact exception.
                TexturedModel.Companion.getGSON().fromJson(json, TexturedModel.class).create().bakeRoot();
                require(horse.parts == 0, "Original model unexpectedly baked: " + horse.name());
                record("Published " + horse.name() + " baked successfully");
            } catch (com.google.gson.JsonParseException ex) {
                String message = ex.toString();
                require(horse.parts > 0 && message.contains("Expected BEGIN_ARRAY") && message.contains(".uv"), message);
                record("Reproduced original parser rejection: " + horse.name());
            }
        }
    }

    private void checkRegistered() {
        var models = VaryingModelRepository.INSTANCE.getTexturedModels();
        for (Horse horse : HORSES) require(models.containsKey(id(horse.name()+".geo")), "Missing model " + horse.name());
    }

    private void checkAppearance(Minecraft mc, Horse horse, boolean shiny) throws Exception {
        var state = new FloatingState();
        state.setCurrentAspects(shiny ? Set.of(horse.aspect, "shiny") : Set.of(horse.aspect));
        var repo = VaryingModelRepository.INSTANCE;
        var model = repo.getPoser(id(horse.species), state);
        state.setCurrentModel(model);
        var texture = repo.getTexture(id(horse.species), state);
        require(texture.equals(id("textures/pokemon/" + horse.folder + "/" + horse.aspect + "/" +
                horse.species + (shiny ? "_shiny" : "") + ".png")), "Incorrect texture " + texture);
        mc.getResourceManager().getResourceOrThrow(texture);
        var poser = id("bedrock/pokemon/posers/" + horse.name() + ".json");
        try (var reader = mc.getResourceManager().getResourceOrThrow(poser).openAsReader()) {
            var poses = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("poses");
            for (String name : poses.keySet()) {
                var pose = model.getPoses().get(name);
                require(pose != null, "Missing pose " + name);
                require(pose.getTransformedParts().length == horse.parts, "Unexpected part count in " + horse.name());
                model.setDefault();
                for (var t : pose.getTransformedParts()) t.apply(state, 1F);
                if (horse.parts == 0) continue;
                for (var part : poses.getAsJsonObject(name).getAsJsonArray("transformedParts")) {
                    var spec = part.getAsJsonObject();
                    var bone = model.getPart(spec.get("part").getAsString());
                    var scale = spec.getAsJsonArray("scale");
                    require(Math.abs(scale.get(0).getAsFloat() - bone.xScale) < 0.0001F
                            && Math.abs(scale.get(1).getAsFloat() - bone.yScale) < 0.0001F
                            && Math.abs(scale.get(2).getAsFloat() - bone.zScale) < 0.0001F,
                            "Native mesh scale mismatch on " + horse.name() + "/" + spec);
                }
            }
            model.setDefault();
        }
        record("Resolved " + horse.name() + (shiny ? " shiny" : " normal") + " with its texture and three poses");
    }

    private void tick(ClientTickEvent.Post event) {
        if (stage == Stage.DONE || capture != null || delay-- > 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        try {
            switch (stage) {
                case TITLE -> {
                    if (!(mc.screen instanceof TitleScreen title)) return;
                    if (!packMenu) {
                        button(title, "menu.singleplayer");
                        button(title, "menu.options");
                    }
                    checkOriginal();
                    checkRegistered();
                    capture = "title-startup";
                    record("Reached title screen with all four baked models and accessible buttons");
                    step(Stage.OPTIONS);
                }
                case OPTIONS -> {
                    if (packMenu) {
                        // Location of mc_titlescreen_options_button in the shipped title layout.
                        var title = mc.screen;
                        title.mouseClicked(107, 261, 0);
                        title.mouseReleased(107, 261, 0);
                    } else {
                        button(mc.screen, "menu.options").onPress();
                    }
                    require(mc.screen.getClass().getSimpleName().equals("OptionsScreen"), "Options did not open");
                    capture = "options";
                    step(Stage.BACK);
                }
                case BACK -> {
                    mc.screen.onClose();
                    require(mc.screen instanceof TitleScreen, "Options did not return to title");
                    reload = mc.reloadResourcePacks();
                    step(Stage.RELOAD);
                }
                case RELOAD -> {
                    if (!reload.isDone()) return;
                    reload.join();
                    require(mc.screen instanceof TitleScreen, "Lost title after reload");
                    if (!packMenu) button(mc.screen, "menu.singleplayer");
                    checkRegistered();
                    capture = "title-reloaded";
                    record("Options opened, returned to title and an explicit resource reload completed");
                    step(Stage.WORLD);
                }
                case WORLD -> {
                    String name = "HorseMenuCheck";
                    mc.createWorldOpenFlows().createFreshLevel(name,
                        new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                          new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(122123L, false, false), WorldPresets::createNormalWorldDimensions, mc.screen);
                    step(Stage.MODELS);
                }
                case MODELS -> {
                    if (mc.player == null || mc.level == null || mc.player.tickCount < 25) return;
                    for (Horse horse : HORSES) {
                        checkAppearance(mc, horse, false);
                        checkAppearance(mc, horse, true);
                    }
                    mc.setScreen(null);
                    mount(mc);
                    step(Stage.MOUNT);
                }
                case MOUNT -> {
                    if (!mounting.isDone()) return;
                    mounting.join();
                    if (!(mc.player.getVehicle() instanceof com.cobblemon.mod.common.entity.pokemon.PokemonEntity entity)
                        || !entity.getUUID().equals(sentOut)) {
                        int attempt=++ridingTicks;
                        var server=mc.getSingleplayerServer();
                        var uuid=mc.player.getUUID();
                        mounting=server.submit(() -> {
                            var rider=server.getPlayerList().getPlayer(uuid);
                            var horse=(com.cobblemon.mod.common.entity.pokemon.PokemonEntity)rider.serverLevel().getEntity(sentOut);
                            require(horse!=null, "Sent-out horse disappeared");
                            if (rider.getVehicle()!=horse && horse.tickCount>=15 && horse.isRideableFor(rider))
                                require(horse.tryRidingPokemon(rider), "Ride interaction rejected");
                            require(attempt<150,"Mount timed out: seats="+horse.getSeats().size()+" owner="+(horse.getOwner()==rider)
                                +" distance="+horse.distanceTo(rider)+" beam="+horse.getBeamMode()+" controller="+horse.getRidingController()
                                +" platform="+horse.getPlatform()+" ground="+horse.onGround());
                        });
                        return;
                    }
                    record("Mounted owned Winged " + HORSES.get(mountIndex).species + " using Cobblemon's riding interaction");
                    ground=entity.getY(); ridingTicks=0; flew=false;
                    step(Stage.FLY);
                }
                case FLY -> {
                    if (mc.screen != null && mc.screen.getClass().getSimpleName().equals("TutorialScreen"))
                        mc.setScreen(null);
                    var entity=(com.cobblemon.mod.common.entity.pokemon.PokemonEntity)mc.player.getVehicle();
                    require(entity != null, "Rider dismounted");
                    int t=++ridingTicks;
                    var context=entity.getRidingController().getContext();
                    if (context!=null && context.getStyle()==com.cobblemon.mod.common.api.riding.RidingStyle.AIR) flew=true;
                    // Allow send-out and the transition to LAND to finish before double-tapping Jump.
                    int tap = (t - 25) % 35;
                    mc.options.keyJump.setDown(flew || t >= 25 && (tap == 3 || tap >= 6 && tap < 19));
                    if (flew && entity.getY()>ground+3) {
                        mc.options.keyJump.setDown(false);
                        record("Winged " + HORSES.get(mountIndex).species + " entered AIR and climbed " + (entity.getY()-ground) + " blocks with its rider");
                        ridingTicks=0;
                        if (++mountIndex < 4) { mount(mc); step(Stage.MOUNT); }
                        else { mc.setScreen(new Gallery()); step(Stage.FINISH); }
                    } else require(t<220, "Failed takeoff: AIR=" + flew + " dy=" + (entity.getY()-ground)
                            + " ground=" + entity.onGround() + " screen=" + mc.screen);
                }
                case FINISH -> {
                    capture = "variants";
                    stage = Stage.DONE;
                }
            }
        } catch (Throwable failure) { fail(mc, failure); }
    }

    private void frame(RenderFrameEvent.Post event) {
        if (capture == null) return;
        if (++captureFrames < 40) return;
        captureFrames = 0;
        Minecraft mc = Minecraft.getInstance();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(OUT.resolve(capture + ".png"));
            capture = null;
            if (stage == Stage.DONE) {
                record("Rendered four normal and four shiny variants in the native Cobblemon profile renderer");
                Files.writeString(OUT.resolve("passed.txt"), results.toString());
                mc.stop();
            }
        } catch (Throwable failure) { fail(mc, failure); }
    }

    private void fail(Minecraft mc, Throwable failure) {
        stage = Stage.DONE;
        capture = null;
        failure.printStackTrace();
        try { Files.writeString(OUT.resolve("failure.txt"), results + "\n" + failure); }
        catch (Exception ignored) { }
        mc.stop();
    }

    private static final class Gallery extends Screen {
        private final FloatingState[] states = new FloatingState[8];
        private Gallery() {
            super(Component.literal("Horse forms"));
            for (int i = 0; i < states.length; i++) {
                Horse horse = HORSES.get(i % 4);
                states[i] = new FloatingState();
                states[i].setCurrentAspects(i < 4 ? Set.of(horse.aspect) : Set.of(horse.aspect, "shiny"));
            }
        }
        @Override public void render(GuiGraphics graphics, int x, int y, float partial) {
            graphics.fill(0, 0, width, height, 0xff222734);
            graphics.flush();
            for (int i=0; i<states.length; i++) {
                Horse horse = HORSES.get(i % 4);
                var stack = graphics.pose();
                stack.pushPose();
                stack.translate((i % 4 + .5) * width / 4.0, (i / 4 + .81) * height / 2.0, 100);
                PokemonGuiUtilsKt.drawProfilePokemon(id(horse.species), stack, new Quaternionf().rotationY(-.85F),
                    PoseType.PROFILE, states[i], partial, 22F, ProfileTransformType.NONE,
                    false, false, 1F, 1F, 1F, 1F, 0F, 0F, 15);
                stack.popPose();
                graphics.flush();
            }
        }
    }
}
