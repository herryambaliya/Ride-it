package com.herry.bikedashboard.v3;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;

/** Provider-neutral immutable navigation snapshot and atomic BLE encoder.
 * No Android, GPS or OsmAnd API calls. Missing values stay missing.
 * The adapter must supply measured engine values, not parsed display strings. */
public final class V3Protocol {
    private V3Protocol() {}
    public static final int MARKER=0xB3, CHUNK=12, MAX_BODY=256, MAX_SEGMENTS=32;
    public enum State {
        IDLE, ACTIVE, REROUTE, GPS, ARRIVED, WAIT, STALE, SOURCE, HEAD
    }
    // Wire IDs are fixed: never reorder. UNKNOWN is not a straight arrow.
    public enum Maneuver {
        UNKNOWN, L,R,S,U,SL,SR,KL,KR,RB,M,D,EL,ER,C,HL,HR,UL,UR,FL,FR,ML,MR,RL,RR,EX,RP,FO,UP,SV,FB,FT,DL,DR
    }
    public enum Heading { UNKNOWN,N,NE,E,SE,S,SW,W,NW }
    public enum Circulation { UNKNOWN,CW,CCW }
    public static final class Segment {
        public final int x1,y1,x2,y2;
        public Segment(int x1,int y1,int x2,int y2) {
            check(x1>=0 && x1<=127 && x2>=0 && x2<=127 &&
                  y1>=14 && y1<=47 && y2>=14 && y2<=47,"map viewport");
            this.x1=x1;this.y1=y1;this.x2=x2;this.y2=y2;
        }
    }
    public static final class Preview {
        public final int x,y; public final List<Segment> segments;
        public Preview(int x,int y,List<Segment> segments) {
            check(x>=2&&x<=125&&y>=16&&y<=45,"map marker");
            check(segments!=null&&segments.size()>0&&segments.size()<=MAX_SEGMENTS,"map segments");
            this.x=x;this.y=y;this.segments=Collections.unmodifiableList(new ArrayList<>(segments));
            check(!this.segments.contains(null),"null segment");
        }
    }
    public static final class Snapshot {
        public final State state; public final Maneuver maneuver, next, roundShape;
        public final Heading heading; public final Circulation circulation;
        public final Integer turnMeters, remainingMeters, remainingSeconds, etaMinute;
        public final String exit, road, lane; public final boolean synthetic, immediate, approaching, held;
        public final Preview preview;
        /** etaMinute is local minutes after midnight, supplied from a timestamp in phone timezone. */
        public Snapshot(State state,Maneuver maneuver,Integer turnMeters,Integer remainingMeters,
                        Integer remainingSeconds,Integer etaMinute,String exit,String road,Maneuver next,
                        String lane,Maneuver roundShape,Circulation circulation,Heading heading,
                        boolean immediate,boolean synthetic,Preview preview) {
            this(state,maneuver,turnMeters,remainingMeters,remainingSeconds,etaMinute,exit,road,next,lane,roundShape,circulation,heading,immediate,synthetic,preview,false);
        }
        public Snapshot(State state,Maneuver maneuver,Integer turnMeters,Integer remainingMeters,
                        Integer remainingSeconds,Integer etaMinute,String exit,String road,Maneuver next,
                        String lane,Maneuver roundShape,Circulation circulation,Heading heading,
                        boolean immediate,boolean synthetic,Preview preview,boolean approaching) {
            this(state,maneuver,turnMeters,remainingMeters,remainingSeconds,etaMinute,exit,road,next,lane,roundShape,circulation,heading,immediate,synthetic,preview,approaching,false);
        }
        public Snapshot(State state,Maneuver maneuver,Integer turnMeters,Integer remainingMeters,
                        Integer remainingSeconds,Integer etaMinute,String exit,String road,Maneuver next,
                        String lane,Maneuver roundShape,Circulation circulation,Heading heading,
                        boolean immediate,boolean synthetic,Preview preview,boolean approaching,boolean held) {
            check(state!=null&&maneuver!=null&&next!=null&&roundShape!=null&&circulation!=null&&heading!=null,"null enum");
            range(turnMeters,9_999_999,"turn distance");
            range(remainingMeters,9_999_999,"remaining distance");
            range(remainingSeconds,5_999_940,"remaining seconds");
            range(etaMinute,1439,"ETA");
            check(exit==null||exit.matches("[1-9][0-9]{0,2}[A-Z]?"),"exit ID");
            check(exit==null||Arrays.asList(Maneuver.RB,Maneuver.EX,Maneuver.EL,Maneuver.ER,Maneuver.RP,Maneuver.RL,Maneuver.RR).contains(maneuver),"exit applicability");
            boolean active=state==State.ACTIVE;
            check(!active||maneuver!=Maneuver.UNKNOWN,"active requires known maneuver");
            check(active||maneuver==Maneuver.UNKNOWN,"non-active maneuver");
            check(active|| (turnMeters==null&&remainingMeters==null&&remainingSeconds==null&&etaMinute==null&&exit==null&&road==null&&lane==null&&next==Maneuver.UNKNOWN&&preview==null),"non-active route data");
            check(state==State.HEAD||heading==Heading.UNKNOWN,"heading applicability");
            check(maneuver==Maneuver.RB || (roundShape==Maneuver.UNKNOWN&&circulation==Circulation.UNKNOWN),"roundabout applicability");
            check(Arrays.asList(Maneuver.UNKNOWN,Maneuver.L,Maneuver.R,Maneuver.S,Maneuver.SL,Maneuver.SR,Maneuver.HL,Maneuver.HR,Maneuver.U).contains(roundShape),"roundabout shape");
            check(!immediate||(active&&Integer.valueOf(0).equals(turnMeters)),"immediate must be explicit and zero distance");
            this.state=state;this.maneuver=maneuver;this.turnMeters=turnMeters;this.remainingMeters=remainingMeters;
            this.remainingSeconds=remainingSeconds;this.etaMinute=etaMinute;this.exit=exit;
            this.road=displayText(road,15);this.next=next;this.lane=displayText(lane,15);
            this.roundShape=roundShape;this.circulation=circulation;this.heading=heading;
            check(!approaching||(active&&turnMeters==null&&!immediate),"near hint applicability");
            check(!held||(active&&!synthetic&&!immediate&&!approaching&&turnMeters==null&&remainingMeters==null&&remainingSeconds==null&&etaMinute==null&&preview==null&&next==Maneuver.UNKNOWN&&lane==null),"held instruction cannot carry live guidance");
            this.held=held;
            this.approaching=approaching;
            this.immediate=immediate;this.synthetic=synthetic;this.preview=preview;
        }
        public static Snapshot status(State state,boolean synthetic) {
            return new Snapshot(state,Maneuver.UNKNOWN,null,null,null,null,null,null,Maneuver.UNKNOWN,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,Heading.UNKNOWN,false,synthetic,null);
        }
    }
    private static void check(boolean ok,String message) { if(!ok)throw new IllegalArgumentException(message); }
    private static void range(Integer value,int max,String name) { check(value==null||value>=0&&value<=max,name); }
    // Renderer uses a classic ASCII font. Keep full original names in Android.
    public static String displayText(String text,int max) {
        if(text==null)return null;
        String s=java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}+","");
        StringBuilder b=new StringBuilder();
        for(int i=0;i<s.length();i++) { char c=s.charAt(i);b.append(c>=32&&c<=126?c:'?'); }
        s=b.toString().trim();
        if(s.isEmpty())return null;
        if(s.length()>max)s=s.substring(0,max-1)+"~";
        return s;
    }
    private static void u8(ByteArrayOutputStream b,int x){b.write(x&255);}
    private static void i32(ByteArrayOutputStream b,int x){for(int i=0;i<4;i++)u8(b,x>>>(8*i));}
    private static void i16(ByteArrayOutputStream b,int x){u8(b,x);u8(b,x>>>8);}
    private static void text(ByteArrayOutputStream b,String s){
        byte[] chars=s==null?new byte[0]:s.getBytes(StandardCharsets.US_ASCII);u8(b,chars.length);b.write(chars,0,chars.length);
    }
    public static byte[] payload(Snapshot s) {
        ByteArrayOutputStream b=new ByteArrayOutputStream();
        u8(b,3);u8(b,s.state.ordinal());u8(b,s.maneuver.ordinal());u8(b,s.next.ordinal());
        u8(b,s.roundShape.ordinal());u8(b,s.circulation.ordinal());u8(b,s.heading.ordinal());
        u8(b,(s.synthetic?1:0)|(s.immediate?2:0)|(s.approaching?4:0)|(s.held?8:0));
        i32(b,s.turnMeters==null?-1:s.turnMeters);i32(b,s.remainingMeters==null?-1:s.remainingMeters);
        i32(b,s.remainingSeconds==null?-1:s.remainingSeconds);i16(b,s.etaMinute==null?-1:s.etaMinute);
        text(b,s.exit);text(b,s.road);text(b,s.lane);
        if(s.preview==null)u8(b,0);
        else {
            u8(b,s.preview.segments.size());u8(b,s.preview.x);u8(b,s.preview.y);
            for(Segment seg:s.preview.segments){u8(b,seg.x1);u8(b,seg.y1);u8(b,seg.x2);u8(b,seg.y2);}
        }
        byte[] body=b.toByteArray(); CRC32 crc=new CRC32();crc.update(body);
        i32(b,(int)crc.getValue());
        byte[] result=b.toByteArray();check(result.length<=MAX_BODY,"payload size");return result;
    }
    /** 8-byte header + <=12 data bytes, so default BLE MTU 23 is sufficient.
     * Always queue a whole snapshot in order, do not overwrite a chunk by type. */
    public static List<byte[]> fragments(Snapshot s,int sequence) {
        return fragmentPayload(payload(s),sequence);
    }
    public static List<byte[]> fragmentPayload(byte[] bytes,int sequence) {
        check(bytes.length>4&&bytes.length<=MAX_BODY,"payload size");
        int count=(bytes.length+CHUNK-1)/CHUNK;
        List<byte[]> out=new ArrayList<>();
        for(int i=0;i<count;i++){
            ByteArrayOutputStream b=new ByteArrayOutputStream();
            u8(b,MARKER);u8(b,3);i32(b,sequence);u8(b,i);u8(b,count);
            int off=i*CHUNK;b.write(bytes,off,Math.min(CHUNK,bytes.length-off));out.add(b.toByteArray());
        }
        return Collections.unmodifiableList(out);
    }
}
