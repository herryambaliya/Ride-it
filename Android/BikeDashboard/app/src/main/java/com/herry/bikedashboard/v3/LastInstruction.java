package com.herry.bikedashboard.v3;
import java.util.Objects;
import static com.herry.bikedashboard.v3.V3Protocol.*;
/** Historical maneuver only, never extends live guidance or creates geometry. */
public final class LastInstruction {
 private String key;private Snapshot prior;private long evidence=-1;
 public void reset(){key=null;prior=null;evidence=-1;}
 public void remember(String key,Snapshot s,long stamp,long now){
  if(s.state!=State.ACTIVE||s.synthetic||s.held||stamp<0||stamp>now)return;
  if(!Objects.equals(this.key,key))reset();
  if(stamp>=evidence){this.key=key;prior=s;evidence=stamp;}
 }
 public Snapshot fallback(String key,long now,boolean stopped,boolean moving,boolean beyond,boolean conflict){
  if(prior==null||!Objects.equals(this.key,key)||moving||beyond||conflict)return null;
  long age=now-evidence;
  long expiry=prior.immediate?8000:prior.turnMeters==null||prior.turnMeters<=100?12000:60000;
  if(age<0||age>(stopped?300000:expiry+20000))return null;
  return StationaryHold.last(prior);
 }
}
