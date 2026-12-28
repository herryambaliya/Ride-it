package com.herry.bikedashboard.v3;
import java.util.Calendar;
import static com.herry.bikedashboard.v3.V3Protocol.*;
/** Derive only time from an authoritative ETA (and vice versa). Never
 * estimate distance from pace/speed or infer a road. */
public final class GoogleJourneyClock {
 private GoogleJourneyClock(){}
 public static Snapshot complete(Snapshot s,long sourceWall,long nowWall){
  if(s.state!=State.ACTIVE||s.held)return s;
  Integer eta=s.etaMinute,seconds=s.remainingSeconds;
  if(eta==null&&seconds!=null&&seconds<=12*3600&&sourceWall>0&&nowWall-sourceWall>=0&&nowWall-sourceWall<=120_000){
   Calendar c=Calendar.getInstance();c.setTimeInMillis(sourceWall+seconds*1000L);
   eta=c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE);
  }else if(seconds==null&&eta!=null){
   Calendar c=Calendar.getInstance();c.setTimeInMillis(nowWall);
   int m=c.get(Calendar.HOUR_OF_DAY)*60+c.get(Calendar.MINUTE);
   int minutes=Math.floorMod(eta-m,1440);
   if(minutes<=12*60)seconds=minutes*60;
  }
  if(java.util.Objects.equals(eta,s.etaMinute)&&java.util.Objects.equals(seconds,s.remainingSeconds))return s;
  return new Snapshot(s.state,s.maneuver,s.turnMeters,s.remainingMeters,seconds,eta,s.exit,s.road,s.next,s.lane,s.roundShape,s.circulation,s.heading,s.immediate,s.synthetic,s.preview,s.approaching);
 }
}
