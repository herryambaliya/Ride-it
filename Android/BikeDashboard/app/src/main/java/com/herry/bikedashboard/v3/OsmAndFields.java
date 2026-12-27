package com.herry.bikedashboard.v3;

import java.util.Locale;
import static com.herry.bikedashboard.v3.V3Protocol.*;

/** Translation of the actual uploaded OsmAnd TurnType wire constants.
 * No text matching and no invented road-class maneuvers.
 * Tests/check_upstream.sh checks the constants against the supplied source ZIP. */
public final class OsmAndFields {
    private OsmAndFields() {}
    public static Maneuver turn(int value) {
        switch (value) {
            case 1:return Maneuver.S; // C
            case 2:return Maneuver.L; // TL
            case 3:return Maneuver.SL; // TSLL
            case 4:return Maneuver.HL; // TSHL
            case 5:return Maneuver.R; // TR
            case 6:return Maneuver.SR; // TSLR
            case 7:return Maneuver.HR; // TSHR
            case 8:return Maneuver.KL;
            case 9:return Maneuver.KR;
            case 10:return Maneuver.UL; // TU
            case 11:return Maneuver.UR; // TRU
            case 13:case 14:return Maneuver.RB; // RNDB / RNLB
            default:return Maneuver.UNKNOWN; // OFFR or unsupported
        }
    }
    public static String exit(int type,int exitOut,String ref) {
        if(type==13||type==14)return exitOut>=1&&exitOut<=999?String.valueOf(exitOut):null;
        if(ref==null)return null;
        String clean=ref.trim().toUpperCase(Locale.ROOT);
        return clean.matches("[1-9][0-9]{0,2}[A-Z]?")?clean:null;
    }
    public static Maneuver withExit(Maneuver m,String exit) {
        if(exit==null||m==Maneuver.RB)return m;
        switch(m) {
            case L: case SL: case HL: case KL:return Maneuver.EL;
            case R: case SR: case HR: case KR:return Maneuver.ER;
            case S: case C:return Maneuver.EX;
            default:return m;
        }
    }
    public static Circulation circulation(int type) {
        // RoundaboutTurn.isClockwise feeds the left-side boolean to getExitTurn.
        if(type==14)return Circulation.CW;
        if(type==13)return Circulation.CCW;
        return Circulation.UNKNOWN;
    }
    public static Integer distance(int n) { return n>=0&&n<=9_999_999?n:null; }
    public static Integer seconds(int n) { return n>=0&&n<=5_999_940?n:null; }
    /** OsmAnd lanes: bit 0 indicates recommended lane, left-to-right array. */
    public static String lanes(int[] laneData) {
        if(laneData==null||laneData.length==0||laneData.length>32)return null;
        StringBuilder b=new StringBuilder();
        for(int i=0;i<laneData.length;i++)if((laneData[i]&1)!=0) {
            if(b.length()>0)b.append(',');
            b.append(i+1);
        }
        if(b.length()==0)return null;
        return b+"/"+laneData.length;
    }
    public static String label(Maneuver m) {
        switch(m) {
            case L:return "Turn left";case R:return "Turn right";
            case S:return "Continue straight";case SL:return "Slight left";case SR:return "Slight right";
            case HL:return "Sharp left";case HR:return "Sharp right";
            case KL:return "Keep left";case KR:return "Keep right";
            case UL:return "Left U-turn";case UR:return "Right U-turn";
            case RB:return "Roundabout";case EL:return "Exit left";case ER:return "Exit right";
            case EX:return "Take exit";case D:return "Destination ahead";default:return "No supported maneuver";
        }
    }
}
