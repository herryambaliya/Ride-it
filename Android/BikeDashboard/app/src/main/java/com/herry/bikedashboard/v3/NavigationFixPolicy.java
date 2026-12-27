package com.herry.bikedashboard.v3;

/** Policy for live guidance, not ride-speed estimates. The accuracy limit matches
 * OsmAndLocationProvider.isPointAccurateForRouting in the supplied SDK (strictly <50m).
 * Never extend the 6-second freshness window or replay a stale position. */
public final class NavigationFixPolicy {
    public static final long MAX_AGE_MS = 6000;
    public static final float MAX_ACCURACY_M = 50f;
    private NavigationFixPolicy() {}

    public static String rejection(boolean precise, boolean enabled, boolean present,
                                   String provider, boolean simulated, boolean mock,
                                   boolean hasAccuracy, float accuracy, long ageMs) {
        if (!precise) return "PERMISSION";
        if (!enabled) return "LOCATION_OFF";
        if (!present) return "NO_FIX";
        if (mock || simulated) return "NOT_REAL";
        if (!"gps".equals(provider) && !"fused".equals(provider)) return "PROVIDER";
        if (!hasAccuracy || !Float.isFinite(accuracy) ||
                accuracy <= 0f || accuracy >= MAX_ACCURACY_M) return "ACCURACY";
        if (ageMs < 0 || ageMs > MAX_AGE_MS) return "STALE";
        return "OK";
    }

    /** A second feed is only a recovery path, not a second routing engine.
     * Don't inject a duplicate, a backwards fix or a new fix into a paused/preview/test route. */
    public static boolean shouldBridge(boolean following, boolean paused, boolean simulated,
                                       boolean engineAccepted, boolean rawAccepted,
                                       long rawWall, long engineWall,
                                       long rawElapsedNanos, long lastBridgedNanos) {
        return following && !paused && !simulated && !engineAccepted && rawAccepted
            && rawWall > 0 && rawWall > engineWall
            && rawElapsedNanos > 0 && rawElapsedNanos > lastBridgedNanos;
    }
}
