package com.herry.bikedashboard.v3;

/** The live integration implements this interface with a pinned engine build.
 * Emit on authoritative route updates, including genuinely fresh engine/location
 * samples with unchanged values. Timestamps must be monotonic and never renewed
 * solely by a poll of an unchanged cached snapshot. */
public interface NavigationProvider extends AutoCloseable {
    interface Listener {
        void onSnapshot(V3Protocol.Snapshot snapshot, long sourceElapsedMs);
        void onUnavailable(String reason);
    }
    void start(Listener listener) throws Exception;
    @Override void close();
}
