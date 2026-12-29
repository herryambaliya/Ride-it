package com.herry.bikedashboard.v3;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import static com.herry.bikedashboard.v3.V3Protocol.*;
import static com.herry.bikedashboard.v3.ValhallaRoute.*;
import com.herry.bikedashboard.v3.RouteGeometry.Point;

public class ValhallaTests {
 static int checks;
 static void ok(boolean x,String m){checks++;if(!x)throw new AssertionError(m);}
 static void eq(Object a,Object b){ok(Objects.equals(a,b),"expected "+b+" got "+a);}
 static void near(double a,double b,double tolerance){ok(Math.abs(a-b)<=tolerance,"expected "+b+" got "+a);}
 static void reject(Runnable f){checks++;try{f.run();throw new AssertionError("accepted invalid input");}catch(IllegalArgumentException expected){}}
 static Point p(double east,double north){return new Point(21+north/111195.0,72+east/(111195*Math.cos(Math.toRadians(21))));}
 static Step s(int t,int b,int e,double sec,String exit){return new Step(t,b,e,sec,"Fixture instruction "+t,"Fixture road",exit);}
 static ValhallaRoute create(List<Point> pts,List<Step> steps){
  double total=0,sec=0;for(int i=1;i<pts.size();i++)total+=distance(pts.get(i-1),pts.get(i));
  for(Step s:steps)sec+=s.seconds;
  return new ValhallaRoute(pts,steps,total,sec,pts.get(0),pts.get(pts.size()-1));
 }
 static Match fix(Tracker t,Point p,double speed,Double heading,long ms){
  return t.update(p,7,speed,heading,ms,ms);
 }
 static Snapshot snap(ValhallaRoute r,Match m) {
  Guidance g=r.guidance(m.progress);int turn=(int)Math.round(Math.max(1,g.targetMeters-m.progress));
  Integer bearing=RouteGeometry.routeBearing(m.point,r.ahead(m));
  Preview preview=RouteGeometry.preview(m.point,r.ahead(m),bearing);
  return new Snapshot(State.ACTIVE,g.maneuver,turn,(int)Math.round(r.meters-m.progress),(int)Math.round(r.remainingSeconds(m.progress)),721,
       g.exit,g.step.road,g.next,null,g.roundShape,Circulation.UNKNOWN,Heading.UNKNOWN,false,false,preview);
 }
 static void write(List<String> lines,Snapshot snap,int seq){for(byte[] b:V31Transport.frames(snap,seq))lines.add(new String(b,StandardCharsets.US_ASCII));}
 public static void main(String[] args)throws Exception {
  List<Point> decoded=decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@");
  near(decoded.get(0).lat,3.85,1e-8);near(decoded.get(2).lon,-12.6453,1e-8);
  for(String malformed:List.of("","?","~~","aa","\u0000"))reject(()->decode(malformed));
  Maneuver[] expected={Maneuver.UNKNOWN,Maneuver.S,Maneuver.SR,Maneuver.SL,Maneuver.D,Maneuver.DR,Maneuver.DL,
     Maneuver.S,Maneuver.S,Maneuver.SR,Maneuver.R,Maneuver.HR,Maneuver.UR,Maneuver.UL,Maneuver.HL,Maneuver.L,
     Maneuver.SL,Maneuver.RP,Maneuver.RR,Maneuver.RL,Maneuver.ER,Maneuver.EL,Maneuver.S,Maneuver.KR,Maneuver.KL,
     Maneuver.M,Maneuver.RB,Maneuver.RB,Maneuver.FB,Maneuver.FT};
  for(int i=0;i<expected.length;i++)eq(maneuver(i),expected[i]);
  eq(maneuver(37),Maneuver.MR);eq(maneuver(38),Maneuver.ML);eq(maneuver(40),Maneuver.UNKNOWN);eq(maneuver(999),Maneuver.UNKNOWN);
  var pts=List.of(p(0,0),p(0,40),p(0,100),p(-7,110),p(-7,120),p(0,130),p(0,150),p(0,200),p(50,200),p(100,200));
  var steps=List.of(s(1,0,2,20,null),s(26,2,5,12,"2"),s(27,5,7,14,null),s(10,7,9,20,null),s(4,9,9,0,null));
  ValhallaRoute r=create(pts,steps);
  reject(()->new ValhallaRoute(pts,steps,400000,100,pts.get(0),pts.get(9)));
  reject(()->new ValhallaRoute(pts,steps,r.engineMeters,100,p(500,0),pts.get(9)));
  reject(()->create(pts,List.of(s(1,0,2,20,null),s(26,3,15,20,"2"),s(4,9,9,0,null))));
  reject(()->create(pts,List.of(s(1,0,2,20,null),s(10,7,9,20,null))));
  Guidance g=r.guidance(10);
  eq(g.maneuver,Maneuver.RB);eq(g.roundShape,Maneuver.S);eq(g.exit,"2");eq(g.next,Maneuver.R);ok(!g.insideRoundabout,"outside roundabout");
  near(g.targetMeters,100,1);g=r.guidance(r.at(3)+3);
  ok(g.insideRoundabout,"inside roundabout");eq(g.maneuver,Maneuver.RB);eq(g.exit,"2");near(g.targetMeters,r.at(5),.01);
  eq(r.guidance(r.at(5)+20).maneuver,Maneuver.R);
  near(r.remainingSeconds(0),66,.01);near(r.remainingSeconds(r.meters),0,.01);
  ok(r.remainingSeconds(50)<r.remainingSeconds(0),"duration decreases");
  Tracker t=new Tracker(r);
  Match m=fix(t,p(0,0),0,null,1000);eq(m.kind,Match.Kind.MATCHED);near(m.progress,0,.01);
  m=fix(t,p(0,40),10,0.0,5000);eq(m.kind,Match.Kind.MATCHED);near(m.progress,40,1);
  Snapshot before=snap(r,m);eq(before.maneuver,Maneuver.RB);eq(before.turnMeters,60);eq(before.exit,"2");ok(before.preview!=null,"real preview");
  int remaining=before.remainingMeters;
  // Many independent stopped GPS fixes, well beyond old notification timeout.
  for(int i=1;i<=90;i++){
   m=fix(t,p((i%2==0?1:-1),40+(i%3)),0,null,5000+i*1000);
   eq(m.kind,Match.Kind.MATCHED);near(m.progress,40,1);
  }
  eq(snap(r,m).remainingMeters,remaining);
  m=t.update(p(0,40),7,0.0,null,95000,103000);eq(m.kind,Match.Kind.GPS);
  m=fix(t,p(0,95),8,0.0,106000);eq(m.kind,Match.Kind.MATCHED);
  ok(snap(r,m).turnMeters<=7,"near-turn distance remains known");
  // Do not count a cached sample repeatedly as new off-route evidence.
  m=fix(t,p(100,100),8,0.0,107000);eq(m.kind,Match.Kind.UNCERTAIN);
  for(int i=0;i<8;i++)eq(t.update(p(100,100),7,8.0,0.0,107000,107000+i*200).kind,Match.Kind.UNCERTAIN);
  eq(fix(t,p(100,105),8,0.0,108000).kind,Match.Kind.UNCERTAIN);
  eq(fix(t,p(100,110),8,0.0,109000).kind,Match.Kind.OFF_ROUTE);
  eq(fix(t,p(0,96),8,0.0,110000).kind,Match.Kind.MATCHED);
  eq(t.update(p(0,98),60,5.0,0.0,111000,111000).kind,Match.Kind.GPS);
  // Candidate ambiguity: nearly parallel segments with route offsets greater than 35 m.
  var loop=create(List.of(p(0,0),p(0,40),p(6,40),p(6,0),p(30,0)),
      List.of(s(1,0,1,10,null),s(13,1,3,10,null),s(15,3,4,10,null),s(4,4,4,0,null)));
  eq(fix(new Tracker(loop),p(3,5),0,null,1000).kind,Match.Kind.UNCERTAIN);
  // Direction-aware matching; actual wrong-way travel on selected road.
  Tracker wrong=new Tracker(r);
  eq(fix(wrong,p(0,50),8,0.0,1000).kind,Match.Kind.MATCHED);
  eq(fix(wrong,p(0,45),8,180.0,2000).kind,Match.Kind.UNCERTAIN);
  eq(fix(wrong,p(0,40),8,180.0,3000).kind,Match.Kind.UNCERTAIN);
  eq(fix(wrong,p(0,35),8,180.0,4000).kind,Match.Kind.OFF_ROUTE);
  var shortRoute=create(List.of(p(0,0),p(0,40),p(0,80)),List.of(s(1,0,2,12,null),s(4,2,2,0,null)));
  Tracker arrivals=new Tracker(shortRoute);
  eq(fix(arrivals,p(0,0),0,null,1000).kind,Match.Kind.MATCHED);
  eq(fix(arrivals,p(0,40),8,0.0,6000).kind,Match.Kind.MATCHED);
  eq(fix(arrivals,p(0,78),4,0.0,11000).kind,Match.Kind.MATCHED);
  eq(fix(arrivals,p(0,79),0,null,12000).kind,Match.Kind.ARRIVED);
  // Accuracy alone never promotes a near hint to NOW, and arrival is distinct.
  var th=turnHint(5,7,Maneuver.R);eq(th.meters,0);ok(th.immediate&&!th.approaching,"verified NOW");
  th=turnHint(5,13,Maneuver.R);eq(th.meters,null);ok(!th.immediate&&th.approaching,"imprecise near");
  th=turnHint(6,8,Maneuver.L);eq(th.meters,null);ok(th.approaching,"avoid 6m flicker");
  th=turnHint(16,30,Maneuver.R);eq(th.meters,null);ok(th.approaching&&!th.immediate,"early near without false NOW");
  th=turnHint(30,7,Maneuver.R);eq(th.meters,null);ok(th.approaching&&!th.immediate,"30m is NEAR, not NOW");
  th=turnHint(30.1,8,Maneuver.R);eq(th.meters,30);ok(!th.approaching&&!th.immediate,"outside 30m remains distance");
  th=turnHint(25,30,Maneuver.RB);eq(th.meters,null);ok(th.approaching&&!th.immediate,"roundabout approach");
  th=turnHint(0,22,Maneuver.R);eq(th.meters,null);ok(th.approaching&&!th.immediate,"no NOW with imprecise fix");
  th=turnHint(4,20,Maneuver.D);eq(th.meters,4);ok(!th.immediate&&!th.approaching,"arrival distinct");
  var paired=new ArrayList<>(steps);paired.set(1,s(26,2,5,12,null));paired.set(2,s(27,5,7,14,"2"));
  eq(create(pts,paired).guidance(10).exit,"2");
  paired.set(1,s(26,2,5,12,"1"));eq(create(pts,paired).guidance(10).exit,null);
  List<String> frames=new ArrayList<>();
  write(frames,before,1);frames.add("#active");
  write(frames,Snapshot.status(State.GPS,false),2);frames.add("#gps");
  write(frames,Snapshot.status(State.REROUTE,false),3);frames.add("#reroute");
  write(frames,Snapshot.status(State.IDLE,false),4);frames.add("#idle");
  // Standalone street view uses the same CRC-framed map channel, even while idle.
  List<Segment> roads=List.of(new Segment(64,40,64,14),new Segment(0,22,127,22));
  for(byte[] b:LocalRoadGeometry.frames(3,roads,List.of(),1))frames.add(new String(b,StandardCharsets.US_ASCII));
  frames.add("#idleStreet");
  write(frames,Snapshot.status(State.IDLE,false),5);frames.add("#idleHeartbeat");
  write(frames,Snapshot.status(State.SOURCE,false),6);frames.add("#nonNavStreet");
  write(frames,Snapshot.status(State.WAIT,false),7);frames.add("#nonNavStreet");
  write(frames,Snapshot.status(State.GPS,false),8);frames.add("#nonNavStreet");
  write(frames,Snapshot.status(State.IDLE,false),9);frames.add("#nonNavStreet");
  write(frames,before,10);frames.add("#newRoute");
  for(byte[] b:LocalRoadGeometry.frames(2,roads,before.preview.segments,2))frames.add(new String(b,StandardCharsets.US_ASCII));
  frames.add("#context");
  // New active snapshot contains different geometry. Context is coherent in
  // its own frame, but the primary page must never overlay mismatched roads.
  var nextPreview=new Preview(64,40,List.of(new Segment(64,40,69,20)));
  var later=new Snapshot(State.ACTIVE,Maneuver.RB,55,remaining,60,721,"2","Fixture road",Maneuver.R,null,Maneuver.S,Circulation.UNKNOWN,Heading.UNKNOWN,false,false,nextPreview);
  write(frames,later,11);frames.add("#mismatched");
  var hintSnap=new Snapshot(State.ACTIVE,Maneuver.RB,null,1000,60,721,"2","Fixture road",Maneuver.R,null,Maneuver.S,Circulation.UNKNOWN,Heading.UNKNOWN,false,false,nextPreview,true);
  write(frames,hintSnap,12);frames.add("#near");
  frames.add("#expire");
  write(frames,Snapshot.status(State.REROUTE,false),13);frames.add("#cleared");
  Files.write(Path.of(args[0]),frames);
  System.out.println("PASS "+checks+" Valhalla route/decode/maneuver, stationary, GPS loss, ambiguity, deviation, arrival, near/roundabout and wire checks.");
 }
}
