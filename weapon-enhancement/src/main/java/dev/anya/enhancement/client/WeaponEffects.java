package dev.anya.enhancement.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.anya.enhancement.core.EnhancementData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Entirely client-local, bounded accents at the held weapon. Uses vanilla particle
 * sprites and the vanilla glint shader; adds no light source, shader pack or combat
 * entity. All clients derive the style from the synchronized equipped item.
 */
@EventBusSubscriber(modid = "enhancementforge", value = Dist.CLIENT)
public final class WeaponEffects {
    private static final Vec3 WORLD_UP = new Vec3(0, 1, 0);
    private static int remaining;
    private static int emittedThisTick;
    private static long emittedParticles;
    private static long sparkParticles;
    private static long auraParticles;
    private static long arcParticles;
    private static long renderedArcSegments;
    private static int maximumParticlesInTick;
    private static final int ARC_LIFETIME = 6;
    private static final int MAX_ACTIVE_ARCS = 8;
    private static final int MAX_ARC_SEGMENTS_PER_FRAME = 96;
    private static final List<Arc> ARCS = new ArrayList<>();

    public record Diagnostics(long emittedParticles, long sparkParticles,
                              long auraParticles, long arcParticles, int maximumParticlesInTick,
                              long renderedArcSegments) {}

    private record Palette(float r, float g, float b, float r2, float g2, float b2) {}
    private record Anchor(Vec3 base, Vec3 axis, Vec3 side, Vec3 cross, double length, boolean firstPerson) {}
    private record Arc(Player player, InteractionHand hand, long start, long seed,
                       String style, int points, double phase) {}

    private WeaponEffects() {}

    /** Renderer mixin calls this only for an enhanced stack. Never mutates it. */
    public static boolean shine(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) return false;
        return EffectSchedule.frame(EnhancementData.level(stack), mc.level.getGameTime(),
                EnhancementData.cosmeticSeed(stack), EnhancementData.style(stack),
                ClientEffectsConfig.mode()).shine();
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || ClientEffectsConfig.mode() == EffectSchedule.Mode.OFF) ARCS.clear();
        else ARCS.removeIf(arc -> arc.player.level() != mc.level
                || mc.level.getGameTime() - arc.start >= ARC_LIFETIME);
        if (mc.player == null || mc.level == null || mc.isPaused() || mc.screen != null
                || ClientEffectsConfig.mode() == EffectSchedule.Mode.OFF) return;

        EffectSchedule.Mode mode = ClientEffectsConfig.mode();
        ParticleStatus vanillaParticles = mc.options.particles().get();
        if (vanillaParticles == ParticleStatus.MINIMAL) return;
        if (vanillaParticles == ParticleStatus.DECREASED) mode = EffectSchedule.Mode.REDUCED;
        remaining = Math.min(ClientEffectsConfig.particleBudget(),
                mode == EffectSchedule.Mode.REDUCED ? 12 : EffectSchedule.HARD_GLOBAL_PARTICLES_PER_TICK);
        emittedThisTick = 0;

        double maxDistance = ClientEffectsConfig.distance();
        List<Player> players = new ArrayList<>();
        for (Player player : mc.level.players()) {
            if (!player.isAlive() || player.isSpectator() || player.isInvisibleTo(mc.player)) continue;
            if (player.distanceToSqr(mc.player) > maxDistance * maxDistance) continue;
            if (player != mc.player && !mc.player.hasLineOfSight(player)) continue;
            players.add(player);
        }
        players.sort(Comparator.comparingDouble(p -> p == mc.player ? -1 : p.distanceToSqr(mc.player)));
        int visited = 0;
        for (Player player : players) {
            if (remaining <= 0 || visited++ >= ClientEffectsConfig.nearbyPlayers()) break;
            held(mc, player, InteractionHand.MAIN_HAND, mode);
            held(mc, player, InteractionHand.OFF_HAND, mode);
        }
        maximumParticlesInTick = Math.max(maximumParticlesInTick, emittedThisTick);
    }

    private static void held(Minecraft mc, Player player, InteractionHand hand, EffectSchedule.Mode mode) {
        if (remaining <= 0) return;
        if (player == mc.player && mc.options.hideGui && mc.options.getCameraType().isFirstPerson()) return;
        ItemStack stack = player.getItemInHand(hand);
        int tier = EnhancementData.level(stack);
        if (tier < 7) return;
        String style = EnhancementData.style(stack);
        long seed = EnhancementData.cosmeticSeed(stack);
        long tick = mc.level.getGameTime();
        EffectSchedule.Frame frame = EffectSchedule.frame(tier, tick, seed, style, mode);
        if (frame.particles() == 0) return;
        Anchor anchor = anchor(mc, player, hand);
        Palette palette = palette(style);
        float spriteScale = anchor.firstPerson ? 1.0F : 4.0F;
        double spin = Math.floorMod(tick, 720) * 0.12 + Math.floorMod(seed, 628) / 100.0;

        // Tiny pinpoints mark a genuinely connected thin line, rather than a
        // column of large billboard sprites close to the first-person camera.
        int arcPoints = Math.min(frame.arcPoints(), remaining);
        if (arcPoints >= 2) {
            ARCS.removeIf(arc -> arc.player == player && arc.hand == hand);
            if (ARCS.size() < MAX_ACTIVE_ARCS)
                ARCS.add(new Arc(player, hand, tick, seed, style, arcPoints, spin));
        }
        for (int i = 0; i < arcPoints && remaining > 0; i++) {
            Vec3 at = arcPoint(anchor, i, arcPoints, spin);
            if (emit(mc, ParticleTypes.END_ROD, at, Vec3.ZERO, palette, i % 2 != 0, 0.025F * spriteScale, ARC_LIFETIME)) arcParticles++;
        }
        for (int i = 0; i < frame.auraPoints() && remaining > 0; i++) {
            double angle = spin + i * Math.PI * 2 / frame.auraPoints();
            double along = anchor.length * (0.15 + 0.75 * i / Math.max(1.0, frame.auraPoints() - 1.0));
            double radius = ("aurora".equals(style) ? 0.040 : 0.030) * (anchor.firstPerson ? 1.0 : 2.0);
            Vec3 at = anchor.base.add(anchor.axis.scale(along))
                    .add(anchor.side.scale(Math.cos(angle) * radius))
                    .add(anchor.cross.scale(Math.sin(angle) * radius));
            if (emit(mc, ParticleTypes.END_ROD, at, Vec3.ZERO, palette, i % 2 != 0, 0.070F * spriteScale, 9)) auraParticles++;
        }
        for (int i = 0; i < frame.sparks() && remaining > 0; i++) {
            double angle = spin + i * 2.4;
            Vec3 at = anchor.base.add(anchor.axis.scale(anchor.length * (0.40 + 0.12 * i)));
            Vec3 motion = anchor.side.scale(Math.cos(angle) * 0.006)
                    .add(anchor.cross.scale(Math.sin(angle) * 0.006));
            if (emit(mc, ParticleTypes.ELECTRIC_SPARK, at, motion, palette, i % 2 != 0, 0.080F * spriteScale, 8)) sparkParticles++;
        }
        for (int i = 0; i < frame.motes() && remaining > 0; i++) {
            Vec3 at = anchor.base.add(anchor.axis.scale(anchor.length * (0.25 + i * 0.18)));
            emit(mc, ParticleTypes.END_ROD, at, new Vec3(0, 0.003, 0), palette,
                    i % 2 != 0, 0.040F * spriteScale, 8);
        }
    }

    @SubscribeEvent
    public static void drawArcs(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ARCS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.isPaused()
                || ClientEffectsConfig.mode() == EffectSchedule.Mode.OFF
                || mc.options.particles().get() == ParticleStatus.MINIMAL) return;
        boolean reduced = ClientEffectsConfig.mode() == EffectSchedule.Mode.REDUCED
                || mc.options.particles().get() == ParticleStatus.DECREASED;
        int remainingSegments = reduced ? 24 : MAX_ARC_SEGMENTS_PER_FRAME;
        long now = mc.level.getGameTime();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 eye = event.getCamera().getPosition();
        var buffers = mc.renderBuffers().bufferSource();
        var type = RenderType.lines();
        VertexConsumer vertices = buffers.getBuffer(type);
        PoseStack.Pose pose = event.getPoseStack().last();
        for (Arc arc : ARCS) {
            if (remainingSegments <= 0) break;
            Player player = arc.player;
            if (player.level() != mc.level || !player.isAlive() || player.isInvisibleTo(mc.player)
                    || player.isSpectator() || player.distanceToSqr(mc.player) > ClientEffectsConfig.distance() * ClientEffectsConfig.distance()) continue;
            if (player != mc.player && !mc.player.hasLineOfSight(player)) continue;
            if (player == mc.player && mc.options.hideGui && mc.options.getCameraType().isFirstPerson()) continue;
            ItemStack held = player.getItemInHand(arc.hand);
            if (EnhancementData.level(held) < 13 || EnhancementData.cosmeticSeed(held) != arc.seed
                    || !EnhancementData.style(held).equals(arc.style)) continue;
            double age = now - arc.start + partial;
            if (age < 0 || age >= ARC_LIFETIME) continue;
            Anchor anchor = anchor(mc, player, arc.hand);
            Palette palette = palette(arc.style);
            int points = Math.min(arc.points, reduced ? 7 : 18);
            float alpha = (float) (0.90 * (age < 4.0 ? 1.0 : (ARC_LIFETIME - age) / 2.0));
            Vec3 prior = arcPoint(anchor, 0, points, arc.phase).subtract(eye);
            for (int i = 1; i < points && remainingSegments > 0; i++, remainingSegments--) {
                Vec3 at = arcPoint(anchor, i, points, arc.phase).subtract(eye);
                line(vertices, pose, prior, at, palette, i % 2 != 0, alpha);
                renderedArcSegments++;
                prior = at;
            }
        }
        // Only flush our line layer; do not disturb unrelated buffered geometry.
        buffers.endBatch(type);
    }

    private static Vec3 arcPoint(Anchor anchor, int index, int count, double phase) {
        double along = index / (double) Math.max(1, count - 1);
        double zig = (index % 2 == 0 ? -1 : 1) * (0.010 + 0.006 * Math.sin(phase + index * 1.7));
        return anchor.base.add(anchor.axis.scale(along * anchor.length))
                .add(anchor.side.scale(zig)).add(anchor.cross.scale(0.006 * Math.cos(index * 2.3 + phase)));
    }

    private static void line(VertexConsumer out, PoseStack.Pose pose, Vec3 start, Vec3 end,
                             Palette color, boolean secondary, float alpha) {
        Vec3 normal = end.subtract(start).normalize();
        float red = 0.55F + 0.45F * (secondary ? color.r2 : color.r);
        float green = 0.55F + 0.45F * (secondary ? color.g2 : color.g);
        float blue = 0.55F + 0.45F * (secondary ? color.b2 : color.b);
        out.addVertex(pose.pose(), (float) start.x, (float) start.y, (float) start.z)
                .setColor(red, green, blue, alpha).setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
        out.addVertex(pose.pose(), (float) end.x, (float) end.y, (float) end.z)
                .setColor(red, green, blue, alpha).setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
    }

    /**
     * Hand-relative approximation supports arbitrary weapon models without
     * replacing their renderer. The glint itself follows the actual item mesh.
     */
    private static Anchor anchor(Minecraft mc, Player player, InteractionHand hand) {
        Vec3 forward = player.getViewVector(1.0F).normalize();
        Vec3 right = forward.cross(WORLD_UP);
        if (right.lengthSqr() < 0.001) right = new Vec3(1, 0, 0);
        right = right.normalize();
        Vec3 up = right.cross(forward).normalize();
        boolean rightHand = (hand == InteractionHand.MAIN_HAND)
                == (player.getMainArm() == HumanoidArm.RIGHT);
        double sign = rightHand ? 1 : -1;
        boolean firstPerson = player == mc.player && mc.getCameraEntity() == player
                && mc.options.getCameraType().isFirstPerson();
        Vec3 base;
        Vec3 axis;
        double length;
        if (firstPerson) {
            base = player.getEyePosition().add(forward.scale(0.72))
                    .add(right.scale(sign * 0.50)).add(up.scale(-0.36));
            axis = up.scale(0.92).add(forward.scale(0.05)).add(right.scale(sign * 0.36)).normalize();
            length = 0.46;
        } else {
            Vec3 horizontal = new Vec3(forward.x, 0, forward.z);
            if (horizontal.lengthSqr() < 0.001) horizontal = new Vec3(0, 0, 1);
            horizontal = horizontal.normalize();
            base = player.position().add(0, player.getBbHeight() * 0.50, 0)
                    .add(horizontal.scale(0.03)).add(right.scale(sign * 0.34));
            // The vanilla resting sword extends outward from the hand, rather
            // than vertically toward the holder's shoulder.
            axis = right.scale(sign * 0.94).add(horizontal.scale(0.18)).add(WORLD_UP.scale(-0.05)).normalize();
            length = 0.70;
        }
        Vec3 side = axis.cross(forward);
        if (side.lengthSqr() < 0.001) side = right;
        side = side.normalize();
        return new Anchor(base, axis, side, axis.cross(side).normalize(), length, firstPerson);
    }

    private static boolean emit(Minecraft mc, ParticleOptions type, Vec3 at, Vec3 motion,
                                Palette color, boolean secondary, float scale, int lifetime) {
        if (remaining <= 0) return false;
        // Count attempts too: a resource-pack particle provider cannot make the
        // code attempt an unbounded number of emissions by returning null.
        remaining--;
        Particle particle = mc.particleEngine.createParticle(type, at.x, at.y, at.z,
                motion.x, motion.y, motion.z);
        if (particle == null) return false;
        particle.setColor(secondary ? color.r2 : color.r,
                secondary ? color.g2 : color.g, secondary ? color.b2 : color.b);
        particle.scale(scale);
        particle.setLifetime(lifetime);
        emittedParticles++;
        emittedThisTick++;
        return true;
    }

    private static Palette palette(String style) {
        return switch (style) {
            case "rose" -> new Palette(1.0F, 0.69F, 0.81F, 1.0F, 0.91F, 0.95F);
            case "moonstone" -> new Palette(0.66F, 0.80F, 1.0F, 0.84F, 0.75F, 1.0F);
            case "starlight" -> new Palette(1.0F, 0.87F, 0.55F, 1.0F, 0.98F, 0.85F);
            case "aurora" -> new Palette(0.56F, 0.95F, 0.85F, 0.83F, 0.68F, 1.0F);
            default -> new Palette(0.88F, 0.95F, 1.0F, 1.0F, 0.96F, 0.91F);
        };
    }

    public static Diagnostics diagnostics() {
        return new Diagnostics(emittedParticles, sparkParticles, auraParticles,
                arcParticles, maximumParticlesInTick, renderedArcSegments);
    }
}
