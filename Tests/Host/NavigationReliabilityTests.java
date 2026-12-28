package com.herry.bikedashboard.v3;
import static com.herry.bikedashboard.v3.V3Protocol.*;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
public class NavigationReliabilityTests {
 static int n;
 static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError("Expected "+b+" got "+a);}
 static Snapshot nav(String critical,String sub){return GoogleMapsFeed.parse(new GoogleMapsFeed.Fields("Turn right onto Main Road","",critical,sub,"",List.of()),List.of(),List.of()).snapshot;}
 static void sample(StationaryHold s,long t,float speed,float accuracy){s.observe(t,t,21,72,speed,accuracy,-1);}
 public static void main(String[] args)throws Exception{
  var raw=nav("50 m","Arrive 8:51 pm");
  StationaryHold s=new StationaryHold();
  sample(s,10000,0,5);sample(s,10000,0,5);eq(s.confirmed(12000),false);
  sample(s,12000,0,5);eq(s.confirmed(12000),true);
  eq(s.canHold(12000,20000,raw,10f,false),true);
  eq(s.canHold(12000,300001,raw,10f,false),false);
  eq(s.canHold(12000,20000,raw,45f,false),false);
  eq(s.canHold(12000,20000,raw,null,false),false);
  eq(s.canHold(12000,20000,raw,10f,true),false);
  eq(s.confirmed(16000),false);
  var held=StationaryHold.last(raw);
  eq(held.held,true);eq(held.immediate,false);eq(held.approaching,false);eq(held.turnMeters,null);eq(held.etaMinute,null);eq(held.remainingMeters,null);
  eq(payload(held)[7],(byte)8);eq(GoogleJourneyClock.complete(held,1000,2000),held);
  var now=StationaryHold.last(nav("Now","Arrive 8:51 pm"));eq(now.immediate,false);eq(now.turnMeters,null);
  sample(s,13000,2,5);eq(s.confirmed(13000),false);
  sample(s,14000,0,50);eq(s.confirmed(14000),false);
  sample(s,15000,0,5);sample(s,20000,0,5);eq(s.confirmed(20000),false);
  s.observe(22000,22000,21.0002,72,0,5,-1);eq(s.confirmed(22000),false);
  eq(nav("50 m","2.4 km · Arrive 8:51 pm").remainingMeters,2400);
  eq(nav("50 m","Arrive 8:51 pm").remainingMeters,null);
  eq(nav("50 m","2.4 km · Arrive 8:51 pm · traffic delay").remainingMeters,null);
  eq(nav("50 m","20 m · Arrive 8:51 pm").remainingMeters,null);
  var p=new RouteGeometry.Point(21,72);
  var south=new RouteGeometry.Point(20.9995,72);
  var turn=new RouteGeometry.Point(20.9995,71.9995);
  var ahead=List.of(south,turn);
  eq(RouteGeometry.onSegment(p,new RouteGeometry.Point(21.0005,72),south),true);
  eq(RouteGeometry.onSegment(new RouteGeometry.Point(21,72.01),p,south),false);
  eq(RouteGeometry.routeBearing(p,ahead),180);
  var prev=RouteGeometry.preview(p,ahead,180);
  eq(prev.y,40);eq(prev.segments.get(0).x1,64);eq(prev.segments.get(0).x2,64);eq(prev.segments.get(0).y2<40,true);
  eq(prev.segments.get(1).x2>64,true);
  var road=new LocalRoadGeometry.Builder(p,180);road.add(p.lat,p.lon,south.lat,south.lon,true);
  eq(road.roads().get(0).y2,prev.segments.get(0).y2);
  var live=new Snapshot(State.ACTIVE,Maneuver.R,50,2400,540,1251,null,"Main Road",Maneuver.S,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,Heading.UNKNOWN,false,false,prev);
  List<String> frames=new ArrayList<>();
  for(byte[] b:V31Transport.frames(live,1))frames.add(new String(b,StandardCharsets.US_ASCII));
  frames.add("#held");
  for(byte[] b:V31Transport.frames(held,2))frames.add(new String(b,StandardCharsets.US_ASCII));
  frames.add("#idle");
  for(byte[] b:V31Transport.frames(Snapshot.status(State.IDLE,false),3))frames.add(new String(b,StandardCharsets.US_ASCII));
  Files.write(Path.of(args[0]),frames);
  System.out.println("PASS "+n+" navigation reliability assertions (stationary safety, summary parsing, route geometry, wire flags).");
 }
}
