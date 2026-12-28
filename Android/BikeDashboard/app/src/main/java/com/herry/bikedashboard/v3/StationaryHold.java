package com.herry.bikedashboard.v3;
import static com.herry.bikedashboard.v3.V3Protocol.*;
/** Only independent, fresh, accurate GPS fixes confirm a stop. A held
 * maneuver is explicitly historical, never a distance or turn-now command. */
public final class StationaryHold {
 private long first=-1,last=-1;
 private RouteGeometry.Point origin;
 public void reset(){first=last=-1;origin=null;}
 public void observe(long now,long fix, double lat,double lon,float speed,float accuracy,float speedAccuracy){
  RouteGeometry.Point p=new RouteGeometry.Point(lat,lon);
  if(fix<=0||now-fix<0||now-fix>3500||!p.valid()||!Float.isFinite(speed)||speed<0||speed>0.8f||
     !Float.isFinite(accuracy)||accuracy<0||accuracy>20||!Float.isFinite(speedAccuracy)||speedAccuracy>1.5f){reset();return;}
  if(fix==last)return;
  if(last<0||fix<last||fix-last>4000||distance(origin,p)>12){first=fix;origin=p;}
  last=fix;
 }
 private static double distance(RouteGeometry.Point a,RouteGeometry.Point b){
  if(a==null)return Double.POSITIVE_INFINITY;
  double dl=Math.IEEEremainder(b.lon-a.lon,360);
  return Math.hypot((b.lat-a.lat)*110574,dl*111320*Math.cos(Math.toRadians(a.lat)));
 }
 public boolean confirmed(long now){return first>=0&&last-first>=2000&&now>=last&&now-last<=3500;}
 public boolean canHold(long now,long age,Snapshot raw,Float traveled,boolean conflict){
  return confirmed(now)&&age>=0&&age<=300000&&raw.state==State.ACTIVE&&!raw.synthetic&&!conflict&&
    traveled!=null&&Float.isFinite(traveled)&&traveled>=0&&traveled<=Math.max(12,(raw.turnMeters==null?0:raw.turnMeters)-15);
 }
 public static Snapshot last(Snapshot s){
  return new Snapshot(State.ACTIVE,s.maneuver,null,null,null,null,s.exit,s.road,Maneuver.UNKNOWN,null,s.roundShape,s.circulation,Heading.UNKNOWN,false,false,null,false,true);
 }
}
