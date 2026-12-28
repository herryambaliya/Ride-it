package com.herry.bikedashboard.v3;
import java.util.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import static com.herry.bikedashboard.v3.V3Protocol.*;
public class RideCompletionTests {
 static int checks;
 static void eq(Object a,Object b){checks++;if(!Objects.equals(a,b))throw new AssertionError("Expected "+b+" got "+a);}
 static Snapshot read(String title,String text,String critical,String sub,List<List<String>> cards){
  return GoogleMapsFeed.parse(new GoogleMapsFeed.Fields(title,text,critical,sub,"",List.of()),cards,List.of()).snapshot;
 }
 static Snapshot r(String title,String text){return read(title,text,"80 m","",List.of());}
 public static void main(String[] args)throws Exception{
  // One representative notification for every implemented non-UNKNOWN wire maneuver.
  String[] examples={"Turn left","Turn right","Go straight","Make a U-turn","Turn slightly left","Turn slightly right","Keep left","Keep right","At the roundabout","Merge onto Main Road","Destination ahead","Take the exit on the left","Take the exit on the right","Continue on Main Road","Turn sharp left","Turn sharp right","Make a left U-turn","Make a right U-turn","Take the left fork","Take the right fork","Merge left","Merge right","Take the left ramp","Take the right ramp","Take exit 7","Take the ramp","Take the flyover","Take the underpass","Take the service road","Take the ferry","Take the train ferry","Destination will be on the left","Destination will be on the right"};
  eq(examples.length,Maneuver.values().length-1);
  for(int i=0;i<examples.length;i++)eq(r(examples[i],"").maneuver,Maneuver.values()[i+1]);
  eq(r("Take the on-ramp on the right","").maneuver,Maneuver.RR);
  eq(r("Keep left to take the off-ramp","").maneuver,Maneuver.EL);
  eq(r("Turn sharply right onto the on-ramp","").maneuver,Maneuver.RR);
  eq(r("Take the fork on the left","").maneuver,Maneuver.FL);
  eq(r("Enter the roundabout clockwise","").circulation,Circulation.CW);
  eq(r("At the roundabout, go counterclockwise","").circulation,Circulation.CCW);
  eq(r("At the roundabout, take the 2nd exit straight ahead","").roundShape,Maneuver.S);
  eq(r("At the roundabout, turn right","").roundShape,Maneuver.R);
  eq(r("At the roundabout, turn sharply left","").roundShape,Maneuver.HL);
  eq(r("At the roundabout, make a U-turn","").roundShape,Maneuver.U);
  eq(r("At the roundabout, turn slightly right","").roundShape,Maneuver.SR);
  // Geometry with sparse actual points (longer than the old 60 m gate).
  var sparse=List.of(new RouteGeometry.Point(20.998,72),new RouteGeometry.Point(21,72),new RouteGeometry.Point(21.0002,72),new RouteGeometry.Point(21.002,72));
  eq(RouteGeometry.roundShape(sparse,1,2),Maneuver.S);
  var sparseRight=List.of(new RouteGeometry.Point(20.998,72),new RouteGeometry.Point(21,72),new RouteGeometry.Point(21.0002,72),new RouteGeometry.Point(21.0002,72.002));
  eq(RouteGeometry.roundShape(sparseRight,1,2),Maneuver.R);
  for(String line:List.of("Go straight through the roundabout","At the roundabout, continue straight","Continue straight at the roundabout","Proceed straight across the traffic circle","At roundabout go straight ahead")){
   Snapshot s=r(line,"");eq(s.maneuver,Maneuver.RB);eq(s.roundShape,Maneuver.S);
  }
  Snapshot left=r("At the roundabout, turn left","");eq(left.roundShape,Maneuver.L);
  eq(r("Turn slightly right at the roundabout","").roundShape,Maneuver.SR);
  eq(r("At the roundabout, take the second exit","").exit,"2");
  eq(r("At the roundabout, take the second exit","").roundShape,Maneuver.UNKNOWN);
  eq(r("At the roundabout","Take the 3rd exit").exit,"3");
  eq(r("At the roundabout","Continue straight").roundShape,Maneuver.S);
  eq(r("At the roundabout","Then turn right").roundShape,Maneuver.UNKNOWN);
  eq(r("At the roundabout, take the first exit","Take the second exit").exit,null);
  eq(r("At the roundabout, take the second exit onto Straight Road","").roundShape,Maneuver.UNKNOWN);
  eq(r("At the roundabout, then turn left","").roundShape,Maneuver.UNKNOWN);
  eq(r("Take the 10th exit at the roundabout","").exit,"10");
  eq(read("At the roundabout","","80 m","",List.of(List.of("At the roundabout","2nd exit"))).exit,"2");
  eq(read("At the roundabout","","80 m","",List.of(List.of("At the roundabout","2nd exit","Then turn left"))).exit,null);
  eq(read("Turn right","","80 m","9 min · 2.4 km · 8:51 pm",List.of()).remainingMeters,2400);
  eq(read("Turn right","","80 m","9 min · 2.4 km · 8:51 pm",List.of()).etaMinute,1251);
  eq(read("Turn right","","80 m","8:51 pm",List.of()).remainingMeters,null);
  eq(read("Turn right","","80 m","",List.of(List.of("9 min","2.4 km","8:51 pm"))).remainingMeters,2400);
  eq(read("Turn right","","80 m","",List.of(List.of("9 min","2.4 km","8:51 pm","Turn left"))).remainingMeters,null);
  LastInstruction last=new LastInstruction();Snapshot raw=r("At the roundabout, continue straight","2nd exit");
  last.remember("a",raw,1000,1000);
  var held=last.fallback("a",45000,true,false,false,false);
  eq(held.held,true);eq(held.roundShape,Maneuver.S);eq(held.exit,"2");
  eq(held.turnMeters,null);eq(held.remainingMeters,null);eq(held.immediate,false);eq(held.approaching,false);
  eq(last.fallback("a",45000,false,false,false,false),null);
  eq(last.fallback("a",30000,false,false,false,false).held,true);
  eq(last.fallback("a",30000,true,true,false,false),null);
  eq(last.fallback("a",30000,true,false,true,false),null);
  eq(last.fallback("a",30000,true,false,false,true),null);
  eq(last.fallback("b",30000,true,false,false,false),null);
  eq(last.fallback("a",301001,true,false,false,false),null);
  last.reset();eq(last.fallback("a",30000,true,false,false,false),null);
  var a=new RouteGeometry.Point(21,72);var b=new RouteGeometry.Point(21.001,72);
  var p=RouteGeometry.projectOnSegment(new RouteGeometry.Point(21.0005,72.00005),a,b,15);
  eq(p!=null,true);eq(Math.abs(p.lon-72)<0.000001,true);
  eq(RouteGeometry.projectOnSegment(new RouteGeometry.Point(21.0005,72.001),a,b,15),null);
  eq(RouteGeometry.projectOnSegment(a,a,a,15),null);
  eq(RouteGeometry.preview(p,List.of(b),0)!=null,true);
  List<String> frames=new ArrayList<>();
  for(byte[] bytes:V31Transport.frames(raw,1))frames.add(new String(bytes,StandardCharsets.US_ASCII));
  frames.add("#held");for(byte[] bytes:V31Transport.frames(held,2))frames.add(new String(bytes,StandardCharsets.US_ASCII));
  frames.add("#idle");for(byte[] bytes:V31Transport.frames(Snapshot.status(State.IDLE,false),3))frames.add(new String(bytes,StandardCharsets.US_ASCII));
  Files.write(Path.of(args[0]),frames);
  System.out.println("PASS "+checks+" roundabout, summary card, historical fallback, route projection and wire checks.");
 }
}
