package dev.anya.enhancement.client;

/**
 * Pure, deterministic visual scheduling. This class deliberately has no client-game
 * dependencies so the tier boundaries, reduced mode and budgets can be exercised
 * by the hosted verification harness without starting a renderer.
 */
public final class EffectSchedule {
    public static final int MAX_PARTICLES_PER_WEAPON_PER_TICK = 24;
    public static final int HARD_GLOBAL_PARTICLES_PER_TICK = 64;

    public enum Mode { FULL, REDUCED, OFF }

    public record Frame(boolean shine, int motes, int sparks, int auraPoints, int arcPoints) {
        public int particles() { return motes + sparks + auraPoints + arcPoints; }
    }

    private static final Frame EMPTY = new Frame(false, 0, 0, 0, 0);

    private EffectSchedule() {}

    /** A seed offsets the cadence without consuming gameplay random numbers. */
    public static Frame frame(int tier, long tick, long seed, String style, Mode mode) {
        if (tier < 7 || mode == Mode.OFF) return EMPTY;
        boolean reduced = mode == Mode.REDUCED;
        int complexity = complexity(style);
        int shinePeriod = reduced ? 360 : 240;
        int shineWindow = reduced ? 6 : 10;
        int phase = phase(tick, seed, shinePeriod);
        boolean shine = phase < shineWindow;
        int motes = phase == 0 ? (reduced ? 1 : 1 + complexity) : 0;
        int sparks = tier >= 12 && phase(tick, seed, reduced ? 180 : 60) == 0
                ? (reduced ? 1 : 2 + complexity) : 0;
        int aura = tier >= 13 && phase(tick, seed, reduced ? 18 : 6) == 0
                ? (reduced ? 2 : 4 + 2 * complexity) : 0;
        int arcs = tier >= 13 && phase(tick, seed, reduced ? 72 : 24) == 0
                ? (reduced ? 7 : 10 + 4 * complexity) : 0;

        // Keep the recognisable arc first, then its aura; decorative bursts use
        // only the remaining budget when several cadences coincide.
        int available = MAX_PARTICLES_PER_WEAPON_PER_TICK - arcs;
        aura = Math.min(aura, available);
        available -= aura;
        sparks = Math.min(sparks, available);
        available -= sparks;
        motes = Math.min(motes, available);
        return new Frame(shine, motes, sparks, aura, arcs);
    }

    public static int complexity(String style) {
        if ("aurora".equals(style)) return 2;
        if ("starlight".equals(style)) return 1;
        return 0;
    }

    private static int phase(long tick, long seed, int period) {
        // Reduce each argument first: adding arbitrary persisted seeds to a
        // long world time must not overflow and shift the expected cadence.
        return (int) ((Math.floorMod(tick, period) + Math.floorMod(seed, period)) % period);
    }
}
