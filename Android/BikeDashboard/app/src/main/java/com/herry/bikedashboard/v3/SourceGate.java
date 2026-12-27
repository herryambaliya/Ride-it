package com.herry.bikedashboard.v3;

/** Explicit monotonic freshness gate. No dead-reckoned or guessed route data. */
public final class SourceGate {
    private final long maximumAgeMs;
    private V3Protocol.Snapshot snapshot;
    private long sourceTime=-1;
    public SourceGate(long maximumAgeMs) {
        if(maximumAgeMs<1000 || maximumAgeMs>60000)throw new IllegalArgumentException("age range");
        this.maximumAgeMs=maximumAgeMs;
    }
    public synchronized boolean accept(V3Protocol.Snapshot value,long sourceElapsedMs,long nowElapsedMs) {
        if(value==null || sourceElapsedMs<0 || sourceElapsedMs>nowElapsedMs ||
           sourceElapsedMs<=sourceTime || nowElapsedMs-sourceElapsedMs>maximumAgeMs)return false;
        snapshot=value;sourceTime=sourceElapsedMs;return true;
    }
    public synchronized void invalidate(){snapshot=null;}
    public synchronized void newSession(){snapshot=null;sourceTime=-1;}
    public synchronized V3Protocol.Snapshot current(long nowElapsedMs) {
        if(snapshot==null)return V3Protocol.Snapshot.status(V3Protocol.State.SOURCE,false);
        if(nowElapsedMs<sourceTime || nowElapsedMs-sourceTime>maximumAgeMs)
            return V3Protocol.Snapshot.status(V3Protocol.State.STALE,snapshot.synthetic);
        return snapshot;
    }
}
