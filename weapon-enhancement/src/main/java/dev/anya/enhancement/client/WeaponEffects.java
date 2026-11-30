package dev.anya.enhancement.client;

import dev.anya.enhancement.core.EnhancementData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.particle.Particle;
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
    private static int maximumParticlesInTick;

    public record Diagnostics(long emittedParticles, long sparkParticles,
                              long auraParticles, long arcParticles, int maximumParticlesInTick) {}

    private record Palette(float r, float g, float b, float r2, float g2, float b2) {}
    private record Anchor(Vec3 base, Vec3 axis, Vec3 side, Vec3 cross) {}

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
        double spin = Math.floorMod(tick, 720) * 0.12 + Math.floorMod(seed, 628) / 100.0;

        // The arc is a sampled zigzag following the short weapon-side axis.
        // Rare variants add a brighter alternating branch without widening it
        // across the crosshair or increasing the per-weapon hard budget.
        for (int i = 0; i < frame.arcPoints() && remaining > 0; i++) {
            double along = i / (double) Math.max(1, frame.arcPoints() - 1);
            double zig = (i % 2 == 0 ? -1 : 1) * (0.026 + 0.016 * Math.sin(spin + i * 1.7));
            Vec3 at = anchor.base.add(anchor.axis.scale(along * 0.7))
                    .add(anchor.side.scale(zig)).add(anchor.cross.scale(0.018 * Math.cos(i * 2.3 + spin)));
            if (emit(mc, ParticleTypes.END_ROD, at, Vec3.ZERO, palette, i % 2 != 0, 0.48F, 6)) arcParticles++;
        }
        for (int i = 0; i < frame.auraPoints() && remaining > 0; i++) {
            double angle = spin + i * Math.PI * 2 / frame.auraPoints();
            double along = 0.18 + 0.42 * i / Math.max(1.0, frame.auraPoints() - 1.0);
            double radius = "aurora".equals(style) ? 0.105 : 0.08;
            Vec3 at = anchor.base.add(anchor.axis.scale(along))
                    .add(anchor.side.scale(Math.cos(angle) * radius))
                    .add(anchor.cross.scale(Math.sin(angle) * radius));
            if (emit(mc, ParticleTypes.END_ROD, at, Vec3.ZERO, palette, i % 2 != 0, 0.40F, 9)) auraParticles++;
        }
        for (int i = 0; i < frame.sparks() && remaining > 0; i++) {
            double angle = spin + i * 2.4;
            Vec3 at = anchor.base.add(anchor.axis.scale(0.3 + 0.08 * i));
            Vec3 motion = anchor.side.scale(Math.cos(angle) * 0.018)
                    .add(anchor.cross.scale(Math.sin(angle) * 0.018));
            if (emit(mc, ParticleTypes.ELECTRIC_SPARK, at, motion, palette, i % 2 != 0, 0.55F, 8)) sparkParticles++;
        }
        for (int i = 0; i < frame.motes() && remaining > 0; i++) {
            Vec3 at = anchor.base.add(anchor.axis.scale(0.2 + i * 0.12));
            emit(mc, ParticleTypes.END_ROD, at, new Vec3(0, 0.006, 0), palette,
                    i % 2 != 0, 0.30F, 8);
        }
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
        if (firstPerson) {
            base = player.getEyePosition().add(forward.scale(0.62))
                    .add(right.scale(sign * 0.30)).add(up.scale(-0.31));
            axis = up.scale(0.9).add(forward.scale(0.25)).add(right.scale(sign * 0.15)).normalize();
        } else {
            Vec3 horizontal = new Vec3(forward.x, 0, forward.z);
            if (horizontal.lengthSqr() < 0.001) horizontal = new Vec3(0, 0, 1);
            horizontal = horizontal.normalize();
            base = player.position().add(0, player.getBbHeight() * 0.57, 0)
                    .add(horizontal.scale(0.25)).add(right.scale(sign * 0.31));
            axis = WORLD_UP.scale(0.82).add(horizontal.scale(0.25)).normalize();
        }
        Vec3 side = axis.cross(forward);
        if (side.lengthSqr() < 0.001) side = right;
        side = side.normalize();
        return new Anchor(base, axis, side, axis.cross(side).normalize());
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
                arcParticles, maximumParticlesInTick);
    }
}
