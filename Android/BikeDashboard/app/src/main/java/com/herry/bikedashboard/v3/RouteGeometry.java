package com.herry.bikedashboard.v3;

import java.util.ArrayList;
import java.util.List;
import static com.herry.bikedashboard.v3.V3Protocol.*;

/** Local north-up route geometry only; no tile scraping, no road guessing. */
public final class RouteGeometry {
    private RouteGeometry() {}
    public static final class Point {
        public final double lat,lon;
        public Point(double lat,double lon){this.lat=lat;this.lon=lon;}
        public boolean valid(){return Double.isFinite(lat)&&Double.isFinite(lon)&&Math.abs(lat)<=85&&Math.abs(lon)<=180;}
    }
    private static double longitudeDelta(double lon,double origin) { double d=lon-origin;return d>180?d-360:d< -180?d+360:d; }
    private static double[] delta(Point p,Point origin) {
        return new double[]{longitudeDelta(p.lon,origin.lon)*111320*Math.cos(Math.toRadians(origin.lat)),(p.lat-origin.lat)*110574};
    }
    private static double distance(Point a,Point b){double[] d=delta(a,b);return Math.hypot(d[0],d[1]);}
    private static double bearing(Point a,Point b){double[] d=delta(b,a);return Math.toDegrees(Math.atan2(d[0],d[1]));}
    private static double norm(double a){return ((a+180)%360+360)%360-180;}
    /** Use route points before the roundabout entry and after the exit.
     * Result is a coarse, geometry-derived relative direction, not exit number.
     * Do not infer it from exit number or driving side. */
    public static Maneuver roundShape(List<Point> points,int entry,int exit) {
        if(points==null||entry<=0||exit<entry||exit>=points.size()-1)return Maneuver.UNKNOWN;
        Point a=points.get(entry),b=points.get(exit);
        if(!a.valid()||!b.valid())return Maneuver.UNKNOWN;
        Point before=nearbyAlong(points,entry,-1,15),after=nearbyAlong(points,exit,1,15);
        if(before==null||after==null)return Maneuver.UNKNOWN;
        double d=norm(bearing(b,after)-bearing(before,a)),m=Math.abs(d);
        if(m<=25)return Maneuver.S;
        if(m>=155)return Maneuver.U;
        if(m<=65)return d<0?Maneuver.SL:Maneuver.SR;
        if(m<=115)return d<0?Maneuver.L:Maneuver.R;
        return d<0?Maneuver.HL:Maneuver.HR;
    }
    /** Interpolate within genuine adjacent segments so sparse route vertices
     * do not hide a known roundabout exit. Do not bridge missing vertices. */
    private static Point nearbyAlong(List<Point> points,int index,int step,double wanted){
        Point from=points.get(index);
        double left=wanted;
        for(int n=1;n<=70;n++){
            int i=index+n*step;
            if(i<0||i>=points.size())return null;
            Point to=points.get(i);
            if(to==null||!to.valid())return null;
            double d=distance(from,to);
            if(d>=left&&d>0){
                double t=left/d,lon=from.lon+t*longitudeDelta(to.lon,from.lon);
                if(lon>180)lon-=360;else if(lon< -180)lon+=360;
                return new Point(from.lat+t*(to.lat-from.lat),lon);
            }
            left-=d;from=to;
        }
        return null;
    }
    /** The point must be the engine's matched projection, followed by route vertices.
     * 6 metres/pixel; frame x=0..127, y=14..47; marker (64,31).
     * Clip each segment independently. Keep at most 12 visible segments, leaving
     * bandwidth for navigation fields. Never bridge a missing/clipped segment. */
    public static Preview preview(Point projection,List<Point> ahead) {
        return preview(projection,ahead,null);
    }
    /** True if the supplied projection lies close to the matched route segment. */
    public static boolean onSegment(Point p,Point a,Point b) {
        if(p==null||a==null||b==null||!p.valid()||!a.valid()||!b.valid())return false;
        double[] u=delta(a,p),v=delta(b,p);
        double dx=v[0]-u[0],dy=v[1]-u[1],len=dx*dx+dy*dy;
        double t=len==0?0:clamp(-(u[0]*dx+u[1]*dy)/len,0,1);
        return Math.hypot(u[0]+t*dx,u[1]+t*dy)<=8;
    }
    /** Snap only to the engine-selected segment within the specified
     * small tolerance, never search an unrelated road or alternate route. */
    public static Point projectOnSegment(Point p,Point a,Point b,double maxMeters){
        if(p==null||a==null||b==null||!p.valid()||!a.valid()||!b.valid()||!Double.isFinite(maxMeters)||maxMeters<0)return null;
        double[] u=delta(a,p),v=delta(b,p);
        double dx=v[0]-u[0],dy=v[1]-u[1],len=dx*dx+dy*dy;
        if(len<0.01)return null;
        double t=clamp(-(u[0]*dx+u[1]*dy)/len,0,1);
        if(Math.hypot(u[0]+t*dx,u[1]+t*dy)>maxMeters)return null;
        double lon=a.lon+t*longitudeDelta(b.lon,a.lon);
        if(lon>180)lon-=360;else if(lon< -180)lon+=360;
        return new Point(a.lat+t*(b.lat-a.lat),lon);
    }
    /** The next actual route segment points up. This is NOT a compass heading. */
    public static Integer routeBearing(Point projection,List<Point> ahead){
        if(projection==null||!projection.valid()||ahead==null)return null;
        Point from=projection;
        for(Point p:ahead){
            if(p==null||!p.valid())return null;
            if(distance(from,p)>=4)return Math.floorMod((int)Math.round(bearing(from,p)/10)*10,360);
        }
        return null;
    }
    public static Preview preview(Point projection,List<Point> ahead,Integer bearing){
        if(projection==null||!projection.valid()||ahead==null||ahead.isEmpty())return null;
        double angle=Math.toRadians(bearing==null?0:bearing);
        double c=Math.cos(angle),s=Math.sin(angle);
        int markerY=bearing==null?31:40;
        ArrayList<Segment> result=new ArrayList<>();
        double x=64,y=markerY,total=0;
        Point prev=projection;
        int count=0;
        for(Point p:ahead) {
            if(count++>=220||result.size()>=12||total>600||p==null||!p.valid())break;
            double step=distance(prev,p);
            if(!Double.isFinite(step))break;
            double[] q=delta(p,projection);double nx=64+(q[0]*c-q[1]*s)/6,ny=markerY-(q[0]*s+q[1]*c)/6;
            double[] clipped=clip(x,y,nx,ny);
            if(clipped!=null){
                int x1=(int)Math.round(clipped[0]),y1=(int)Math.round(clipped[1]),x2=(int)Math.round(clipped[2]),y2=(int)Math.round(clipped[3]);
                if(x1!=x2||y1!=y2)result.add(new Segment(x1,y1,x2,y2));
            }
            x=nx;y=ny;total+=step;prev=p;
        }
        return result.isEmpty()?null:new Preview(64,markerY,result);
    }
    private static double[] clip(double x,double y,double nx,double ny) {
        double dx=nx-x,dy=ny-y,t0=0,t1=1;
        double[] p={-dx,dx,-dy,dy},q={x,127-x,y-14,47-y};
        for(int i=0;i<4;i++){
            if(p[i]==0){if(q[i]<0)return null;}
            else {
                double r=q[i]/p[i];
                if(p[i]<0)t0=Math.max(t0,r);else t1=Math.min(t1,r);
                if(t0>t1)return null;
            }
        }
        return new double[]{clamp(x+t0*dx,0,127),clamp(y+t0*dy,14,47),clamp(x+t1*dx,0,127),clamp(y+t1*dy,14,47)};
    }
    private static double clamp(double n,double lo,double hi){return Math.max(lo,Math.min(hi,n));}
}
