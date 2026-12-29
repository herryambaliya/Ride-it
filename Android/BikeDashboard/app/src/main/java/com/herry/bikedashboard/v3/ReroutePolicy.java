package com.herry.bikedashboard.v3;

/** One serialized request at a time (controller enforces in-flight lock).
 * Private, low-volume demo use: bounded attempts, no continuous GPS uploads. */
public final class ReroutePolicy {
    public static final int MAX_AUTOMATIC = 4;
    public static final long MIN_INTERVAL_MS = 15000L;
    public static final long FAILURE_BACKOFF_MS = 30000L;
    public static final long RATE_LIMIT_BACKOFF_MS = 120000L;
    private long nextAllowed = Long.MIN_VALUE;
    private int remaining;

    public void newTrip(boolean permitted) { remaining = permitted ? MAX_AUTOMATIC : 0; }
    public int remaining() { return remaining; }
    public long waitMillis(long now) { return nextAllowed <= now ? 0 : nextAllowed - now; }
    public boolean canStart(long now, boolean automatic) {
        return waitMillis(now)==0 && (!automatic || remaining>0);
    }
    public boolean begin(long now, boolean automatic) {
        if(!canStart(now,automatic))return false;
        if(automatic)remaining--;
        nextAllowed=now+MIN_INTERVAL_MS;
        return true;
    }
    /** Keep backoff even when a trip is stopped or replaced. */
    public void failed(long now, boolean rateLimited, long retryAfterMs) {
        long delay=Math.max(rateLimited?RATE_LIMIT_BACKOFF_MS:FAILURE_BACKOFF_MS,Math.max(0,retryAfterMs));
        long until=delay>Long.MAX_VALUE-now?Long.MAX_VALUE:now+delay;
        nextAllowed=Math.max(nextAllowed,until);
    }

    /** While a request was running the rider may have passed the old start.
     * Search a bounded prefix of the new route, not its entire length.
     * The route matcher still needs unique, fresh position/heading evidence. */
    public static double initialMatchWindow(long elapsedMs) {
        return Math.max(90,Math.min(1500,65+Math.max(0,elapsedMs)/1000.0*40));
    }
}
