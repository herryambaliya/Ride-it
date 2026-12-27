package com.herry.bikedashboard.v3;

import java.util.Arrays;
import static com.herry.bikedashboard.v3.V3Protocol.*;
/** Explicitly synthetic 75-second stationary regression sequence; never a route source. */
public final class BenchSequence {
    public static final int LENGTH_SECONDS = 75;
    private BenchSequence() {}
    private static Snapshot active(Maneuver m,Integer meters,String exit,Maneuver shape,Circulation circulation,boolean immediate) {
        Preview preview = new Preview(32,34,Arrays.asList(
            new Segment(4,46,32,34),new Segment(32,34,70,34),
            new Segment(70,34,70,16),new Segment(70,16,110,16)));
        return new Snapshot(State.ACTIVE,m,meters,8400,1080,890,exit,"Demo Ring Road",
            Maneuver.R,"Right lane",shape,circulation,Heading.UNKNOWN,immediate,true,preview);
    }
    public static Snapshot at(int sec) {
        if(sec<0||sec>=LENGTH_SECONDS)return Snapshot.status(State.IDLE,false);
        if(sec<5)return Snapshot.status(State.WAIT,true);
        if(sec<10)return new Snapshot(State.HEAD,Maneuver.UNKNOWN,null,null,null,null,null,null,
            Maneuver.UNKNOWN,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,Heading.N,false,true,null);
        if(sec<15)return active(Maneuver.L,130,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,false);
        if(sec<20)return active(Maneuver.L,50,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,false);
        if(sec<25)return active(Maneuver.L,40,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,false);
        if(sec<30)return active(Maneuver.L,0,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,true);
        if(sec<35)return active(Maneuver.MR,90,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,false);
        if(sec<40)return active(Maneuver.RB,40,"2",Maneuver.S,Circulation.CW,false);
        if(sec<45)return active(Maneuver.ER,200,"9A",Maneuver.UNKNOWN,Circulation.UNKNOWN,false);
        if(sec<50)return active(Maneuver.R,null,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,false);
        if(sec<55)return Snapshot.status(State.REROUTE,true);
        if(sec<60)return Snapshot.status(State.GPS,true);
        if(sec<65)return active(Maneuver.S,1500,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,false);
        if(sec<70)return Snapshot.status(State.SOURCE,true);
        return Snapshot.status(State.ARRIVED,true);
    }
}
