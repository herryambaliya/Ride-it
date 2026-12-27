package com.herry.bikedashboard.v3;

import java.util.*;
import java.io.ByteArrayOutputStream;
import java.util.zip.CRC32;
import static com.herry.bikedashboard.v3.V3Protocol.*;

/** Real street segment projection. No road inference or independent routing. */
public final class LocalRoadGeometry {
    private LocalRoadGeometry() {}
    public static final int MAX_ROADS=14,MAX_ROUTE=12;
    private static final double SCALE=6;
    public static final class Builder {
        private final RouteGeometry.Point center;
        private final double sin,cos;
        private final int markerY;
        private final int limit;
        private final Map<Integer,Candidate> unique=new HashMap<>();
        private static final class Candidate {
            final Segment segment;final double score;
            Candidate(Segment segment,double score){this.segment=segment;this.score=score;}
        }
        public Builder(RouteGeometry.Point center){this(center,null);}
        /** Bearing clockwise from true north; null = north-up. */
        public Builder(RouteGeometry.Point center,Integer bearing){
            if(center==null||!center.valid()||(bearing!=null&&(bearing<0||bearing>=360)))throw new IllegalArgumentException("center/bearing");
            this.center=center;double a=Math.toRadians(bearing==null?0:bearing);
            sin=Math.sin(a);cos=Math.cos(a);markerY=bearing==null?31:40;limit=bearing==null?MAX_ROADS:10;
        }
        private double[] delta(double lat,double lon) {
            double d=lon-center.lon;if(d>180)d-=360;if(d< -180)d+=360;
            double east=d*111320*Math.cos(Math.toRadians(center.lat)),north=(lat-center.lat)*110574;
            return new double[]{64+(east*cos-north*sin)/SCALE,markerY-(east*sin+north*cos)/SCALE};
        }
        public void add(double lat1,double lon1,double lat2,double lon2,boolean main) {
            if(!new RouteGeometry.Point(lat1,lon1).valid()||!new RouteGeometry.Point(lat2,lon2).valid())return;
            double[] a=delta(lat1,lon1),b=delta(lat2,lon2);
            double dx=b[0]-a[0],dy=b[1]-a[1],lo=0,hi=1;
            double[] p={-dx,dx,-dy,dy},q={a[0],127-a[0],a[1]-14,47-a[1]};
            for(int i=0;i<4;i++){
                if(p[i]==0){if(q[i]<0)return;}else{double r=q[i]/p[i];if(p[i]<0)lo=Math.max(lo,r);else hi=Math.min(hi,r);if(lo>hi)return;}
            }
            int x1=round(a[0]+dx*lo,0,127),y1=round(a[1]+dy*lo,14,47),x2=round(a[0]+dx*hi,0,127),y2=round(a[1]+dy*hi,14,47);
            if(x1==x2&&y1==y2)return;
            int aKey=(x1<<6)|y1,bKey=(x2<<6)|y2,key=(Math.min(aKey,bKey)<<13)|Math.max(aKey,bKey);
            double vx=x2-x1,vy=y2-y1,len=Math.hypot(vx,vy);
            double t=Math.max(0,Math.min(1,((64-x1)*vx+(markerY-y1)*vy)/(len*len)));
            double score=Math.hypot(x1+vx*t-64,y1+vy*t-markerY)-Math.min(12,len)*0.4-(main?4:0);
            Candidate old=unique.get(key);
            if(old==null||score<old.score)unique.put(key,new Candidate(new Segment(x1,y1,x2,y2),score));
        }
        public List<Segment> roads(){
            List<Map.Entry<Integer,Candidate>> c=new ArrayList<>(unique.entrySet());
            c.sort(Comparator.comparingDouble((Map.Entry<Integer,Candidate> e)->e.getValue().score).thenComparingInt(Map.Entry::getKey));
            List<Segment> result=new ArrayList<>();for(Map.Entry<Integer,Candidate> e:c){if(result.size()==limit)break;result.add(e.getValue().segment);}
            return result;
        }
    }
    private static int round(double x,int min,int max){return (int)Math.round(Math.max(min,Math.min(max,x)));}
    /** Separate CRC-protected channel, never modifies a navigation snapshot.
     * source 0=clear, 1=local streets + Google instruction only,
     * 2=OsmAnd streets and corresponding authoritative route segments; 3=Google streets course-up.
     */
    public static byte[] payload(int source,List<Segment> roads,List<Segment> route){
        if(source<0||source>3||roads.size()>MAX_ROADS||route.size()>MAX_ROUTE||(source==0&&(!roads.isEmpty()||!route.isEmpty()))||
           (source!=0&&roads.isEmpty())||(source!=2&&!route.isEmpty())||(source==2&&route.isEmpty()))throw new IllegalArgumentException("map fields");
        ByteArrayOutputStream b=new ByteArrayOutputStream();b.write(1);b.write(source);b.write(roads.size());b.write(route.size());
        for(Segment s:roads)put(b,s);for(Segment s:route)put(b,s);
        byte[] raw=b.toByteArray();CRC32 crc=new CRC32();crc.update(raw);long v=crc.getValue();for(int i=0;i<4;i++)b.write((int)(v>>>(8*i))&255);
        return b.toByteArray();
    }
    private static void put(ByteArrayOutputStream b,Segment s){b.write(s.x1);b.write(s.y1);b.write(s.x2);b.write(s.y2);}
    public static List<byte[]> frames(int source,List<Segment> roads,List<Segment> route,int sequence){
        List<byte[]> result=new ArrayList<>();
        for(byte[] old:V31Transport.encode(payload(source,roads,route),sequence)){byte[] copy=old.clone();copy[0]='^';result.add(copy);}
        return result;
    }
}
