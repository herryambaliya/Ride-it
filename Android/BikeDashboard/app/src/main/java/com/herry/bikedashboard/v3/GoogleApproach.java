package com.herry.bikedashboard.v3;
import java.util.Objects;
import static com.herry.bikedashboard.v3.V3Protocol.*;

/** Bounded hint after a confirmed close distance disappears. Never invents
 * zero distance or NOW. Each source timestamp is evidence only once. */
public final class GoogleApproach {
 private String key,identity;
 private Maneuver last=Maneuver.UNKNOWN;
 private long confirmedAt=Long.MIN_VALUE;
 private boolean close=false;
 public void reset(){key=null;identity=null;last=Maneuver.UNKNOWN;confirmedAt=Long.MIN_VALUE;close=false;}
 public Snapshot apply(String routeKey,String instruction,Snapshot s,long evidenceAt,long now,boolean conflict){
  if(s.state!=State.ACTIVE||s.synthetic||instruction==null){reset();return s;}
  String current=GoogleMapsFeed.identity(instruction);
  if(!Objects.equals(key,routeKey)||!Objects.equals(identity,current)||last!=s.maneuver){
   reset();key=routeKey;identity=current;last=s.maneuver;
  }
  if(s.turnMeters!=null){
   if(evidenceAt>=0&&evidenceAt>confirmedAt&&evidenceAt<=now){
    confirmedAt=evidenceAt;close=s.turnMeters>0&&s.turnMeters<=50&&!s.immediate;
   }
   if(s.immediate||s.turnMeters>50)close=false;
   return s;
  }
  if(conflict){close=false;return s;}
  boolean near=close&&evidenceAt>confirmedAt&&now>=confirmedAt&&now-confirmedAt<=7000&&now-evidenceAt<=4000;
  if(!near)return s;
  return new Snapshot(s.state,s.maneuver,null,s.remainingMeters,s.remainingSeconds,s.etaMinute,s.exit,s.road,s.next,s.lane,s.roundShape,s.circulation,s.heading,false,false,s.preview,true);
 }
}
