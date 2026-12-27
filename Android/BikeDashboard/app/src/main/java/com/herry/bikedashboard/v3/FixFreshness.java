package com.herry.bikedashboard.v3;

/** OsmAnd Location stores wall-clock fix time, not Android's elapsed realtime.
 * Convert age once on first seeing a newer fix. Repeated cached fixes don't
 * buy a new timeout, even if the wall clock moves backwards. */
public final class FixFreshness {
    private final long maxAge;
    private long fixWall=-1, sampleElapsed=-1;
    public FixFreshness(long maxAge) { if(maxAge<1000||maxAge>60000)throw new IllegalArgumentException();this.maxAge=maxAge; }
    public boolean observe(long fixTime,long nowWall,long nowElapsed) {
        if(fixTime<=0||nowElapsed<0||nowWall<fixTime)return false;
        long age=nowWall-fixTime;
        if(fixTime>fixWall) {
            if(age>maxAge||age>nowElapsed)return false;
            fixWall=fixTime;
            sampleElapsed=nowElapsed-age;
        }
        return fixTime==fixWall && sampleElapsed>=0 && nowElapsed>=sampleElapsed &&
            nowElapsed-sampleElapsed<=maxAge && age<=maxAge;
    }
    public void reset(){fixWall=-1;sampleElapsed=-1;}
}
