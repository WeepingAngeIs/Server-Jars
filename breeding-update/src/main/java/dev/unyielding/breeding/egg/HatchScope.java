package dev.unyielding.breeding.egg;

/** Exact event capability, never inferred from client item data. */
public final class HatchScope {
    private static final ThreadLocal<Object> EVENT = new ThreadLocal<>();
    private HatchScope() {}

    public static boolean isFinalizedEvent(Object event) { return event != null && EVENT.get() == event; }

    static void event(Object event, Runnable action) {
        Object previous = EVENT.get();
        EVENT.set(event);
        try { action.run(); }
        finally { if (previous == null) EVENT.remove(); else EVENT.set(previous); }
    }
}
