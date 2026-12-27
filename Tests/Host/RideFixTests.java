package com.herry.bikedashboard.v3;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import static com.herry.bikedashboard.v3.V3Protocol.*;
public class RideFixTests {
 static int checks=0;
 static void eq(Object a,Object b){checks++;if(!Objects.equals(a,b))throw new AssertionError("Expected "+b+" got "+a);}
 static GoogleMapsFeed.Reading read(String title,String text,String critical,String sub,List<String> expanded,List<List<String>> cards){
  return GoogleMapsFeed.parse(new GoogleMapsFeed.Fields(title,text,critical,sub,"",expanded),cards,List.of());
 }
 static Snapshot nav(String title,String critical){return read(title,"",critical,"",List.of(),List.of()).snapshot;}
 public static void main(String[] args)throws Exception{
  for(String title:List.of("Now · Turn right onto Main Road","Now, turn right onto Main Road","Turn right now onto Main Road","Turn right now","Turn right in 0 m")){
   var s=nav(title,"");eq(s.maneuver,Maneuver.R);eq(s.turnMeters,0);eq(s.immediate,true);
  }
  eq(nav("Turn right onto Main Road","Turn now").immediate,true);
  eq(nav("Turn right onto Now Road","").immediate,false);
  eq(nav("Turn right onto Main Road","").turnMeters,null);
  var conflict=read("50 m · Turn right onto Main Road","","Now","",List.of(),List.of());
  eq(conflict.distanceConflict,true);eq(conflict.snapshot.immediate,false);
  eq(read("Turn right onto Main Road","","","",List.of(),List.of(List.of("Turn right onto Main Road","Now"))).snapshot.immediate,true);
  eq(GoogleMapsFeed.matchingCardPresent("Turn right onto Main Road",List.of(List.of("Turn right onto Main Road"))),true);
  eq(GoogleMapsFeed.matchingCardPresent("Turn right onto Main Road",List.of(List.of("Turn right onto Different Road"))),false);
  eq(GoogleMapsFeed.matchingCardPresent("Turn right onto Main Road",List.of(List.of("Turn right onto Main Road","Then turn left"))),false);
  GoogleApproach a=new GoogleApproach();String right="Turn right onto Main Road";
  eq(a.apply("route",right,nav(right,"50 m"),10000,10000,false).approaching,false);
  var near=a.apply("route",right,nav(right,""),11000,11000,false);
  eq(near.approaching,true);eq(near.turnMeters,null);eq(near.immediate,false);
  eq(a.apply("route",right,nav(right,""),11000,17100,false).approaching,false);
  eq(a.apply("route","Turn left onto Main Road",nav("Turn left onto Main Road",""),18000,18000,false).approaching,false);
  a.reset();a.apply("route",right,nav(right,"30 m"),20000,20000,false);
  eq(a.apply("route",right,nav(right,""),21000,21000,true).approaching,false);
  eq(a.apply("different",right,nav(right,""),22000,22000,false).approaching,false);
  var journey=read("130 m · Turn left onto Gopal Road","","130 m","9 min · 2.4 km · Arrive 8:51 pm",List.of(),List.of());
  eq(journey.snapshot.remainingMeters,2400);eq(journey.snapshot.remainingSeconds,540);eq(journey.snapshot.etaMinute,1251);
  eq(journey.targetRoad,"Gopal Road");eq(journey.snapshot.road,"To Gopal Road");
  var split=GoogleMapsFeed.parse(new GoogleMapsFeed.Fields("Turn right","","40 m","9 min","2.4 km",List.of()),List.of(),List.of());
  eq(split.snapshot.remainingMeters,2400);eq(split.snapshot.remainingSeconds,540);
  var separate=read("Turn left","onto Main Road","40 m","",List.of("9 min (2.4 km)","ETA: 8:51 pm"),List.of());
  eq(separate.targetRoad,"Main Road");eq(separate.snapshot.remainingMeters,2400);eq(separate.snapshot.remainingSeconds,540);eq(separate.snapshot.etaMinute,1251);
  var summary=read("Turn right","","50 m","Remaining distance: 3.2 km",List.of("Time left: 12 min"),List.of());
  eq(summary.snapshot.remainingMeters,3200);eq(summary.snapshot.remainingSeconds,720);
  var card=read("Turn right","","40 m","",List.of(),List.of(List.of("9 min","2.4 km","Arrive 8:51 pm")));
  eq(card.snapshot.remainingMeters,2400);eq(card.snapshot.remainingSeconds,540);eq(card.snapshot.etaMinute,1251);
  eq(read("Turn right","","100 m","",List.of(),List.of(List.of("Turn left","40 m","9 min"))).snapshot.remainingMeters,null);
  eq(read("Turn right","","100 m","9 min · 40 m",List.of(),List.of()).snapshot.remainingMeters,null);
  Calendar c=Calendar.getInstance();c.set(2026,11,27,20,45,0);c.set(Calendar.MILLISECOND,0);
  var eta=read("Turn right","","40 m","Arrive 8:51 pm",List.of(),List.of()).snapshot;
  eq(GoogleJourneyClock.complete(eta,c.getTimeInMillis(),c.getTimeInMillis()).remainingSeconds,360);
  var dur=read("Turn right","","40 m","9 min · 2.4 km",List.of(),List.of()).snapshot;
  eq(GoogleJourneyClock.complete(dur,c.getTimeInMillis(),c.getTimeInMillis()).etaMinute,20*60+54);
  // Course projection: a southbound road must go up when heading south.
  var center=new RouteGeometry.Point(21,72);
  var south=new LocalRoadGeometry.Builder(center,180);
  south.add(21,72,20.999,72,true);
  var seg=south.roads().get(0);eq(seg.x1,64);eq(seg.x2,64);eq(seg.y1,40);eq(seg.y2<40,true);
  var east=new LocalRoadGeometry.Builder(center,90);
  east.add(21,72,21,72.001,true);
  seg=east.roads().get(0);eq(seg.x1,64);eq(seg.x2,64);eq(seg.y2<40,true);
  // NEAR and heading-up are real wire values, not UI-only guesses.
  List<String> lines=new ArrayList<>();
  lines.add("#nav");
  for(byte[] b:V31Transport.frames(near,1))lines.add(new String(b,StandardCharsets.US_ASCII));
  lines.add("#map");
  for(byte[] b:LocalRoadGeometry.frames(3,south.roads(),List.of(),1))lines.add(new String(b,StandardCharsets.US_ASCII));
  Files.write(Path.of(args[0]),lines);
  System.out.println("PASS "+checks+" ride-fix assertions: NOW variants, NEAR expiry, conflicting turns, journey fields, course-up geometry and wire frames.");
 }
}
