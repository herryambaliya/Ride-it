package com.herry.bikedashboard.v3;
import java.util.*;
import static com.herry.bikedashboard.v3.V3Protocol.*;
public class GoogleFeedTests {
    static int checks;
    static void eq(Object actual,Object expected){checks++;if(!Objects.equals(actual,expected))throw new AssertionError("Expected "+expected+" got "+actual);}
    static GoogleMapsFeed.Fields f(String t,String d,String c,String sub){return new GoogleMapsFeed.Fields(t,d,c,sub,"",List.of());}
    static Snapshot s(String t,String d,String c,String sub){return GoogleMapsFeed.parse(f(t,d,c,sub),List.of(),List.of()).snapshot;}
    public static void main(String[] args){
        eq(s("130 m · Turn left onto Road","", "130 m","Arrive 8:51 pm").maneuver,Maneuver.L);
        eq(s("130 m · Turn left onto Road","", "130 m","Arrive 8:51 pm").turnMeters,130);
        eq(s("130 m · Turn left onto Road","", "130 m","Arrive 8:51 pm").etaMinute,1251);
        eq(s("Turn right onto Main Road","","40 m","").turnMeters,40);
        eq(s("Turn right onto Main Road","40 m","","").turnMeters,40);
        eq(s("Turn right onto Main Road","","","").turnMeters,null);
        eq(s("Turn right onto Main Road","","Now","").immediate,true);
        eq(s("Turn right onto Main Road","","Now","").turnMeters,0);
        eq(s("0 m · Turn right onto Main Road","","","").turnMeters,0);
        eq(s("Turn right onto Main Road","Then turn left in 100 m","","").turnMeters,null);
        eq(s("Turn right onto Main Road","Then turn left in 100 m","","").next,Maneuver.L);
        eq(s("Turn right onto Main Road","","0.2 km","9 min · 2.4 km").remainingMeters,2400);
        eq(s("Turn right onto Main Road","","0.2 km","9 min · 2.4 km").remainingSeconds,540);
        eq(s("Turn right onto Main Road","","0.2 km","9 min (2.4 km)").remainingMeters,2400);
        eq(s("At the roundabout, take the 2nd exit","","150 m","").exit,"2");
        eq(s("At the roundabout, take the second exit","","150 m","").exit,"2");
        eq(s("At the roundabout, take the second exit","","150 m","").roundShape,Maneuver.UNKNOWN);
        eq(s("Merge onto highway","","70 m","").maneuver,Maneuver.M);
        eq(s("Keep left","","50 m","").maneuver,Maneuver.KL);
        eq(s("Head north","","","").heading,Heading.N);
        eq(s("Starting navigation…","","","").state,State.WAIT);
        eq(s("Rerouting","Turn right","","").state,State.REROUTE);
        eq(s("Waiting for GPS","","","").state,State.GPS);
        eq(s("You've arrived","","","").state,State.ARRIVED);
        eq(s("Unrecognized direction","","","").state,State.WAIT);
        eq(s("50 m · Turn right","", "70 m","").turnMeters,null);
        eq(s("Turn left","","100 ft","").turnMeters,30);
        eq(s("Turn right","","1,2 km","").turnMeters,1200);
        eq(s("Turn right","","1.2 km","2.4 km").remainingMeters,null);
        var f=f("Turn right onto Main Road","","","");
        var match=List.of(List.of("40 m","Turn right onto Main Road"));
        eq(GoogleMapsFeed.parse(f,match,List.of()).snapshot.turnMeters,40);
        eq(GoogleMapsFeed.parse(f,List.of(),match).source,"visible matching card");
        eq(GoogleMapsFeed.parse(f,List.of(),List.of(List.of("40 m","Turn right onto Different Road"))).snapshot.turnMeters,null);
        eq(GoogleMapsFeed.parse(f,List.of(),List.of(List.of("40 m","Turn right onto Main Road","Then turn left"))).snapshot.turnMeters,null);
        eq(GoogleMapsFeed.parse(f,List.of(),List.of(List.of("40 m","Turn right onto Main Road","20 m"))).snapshot.turnMeters,null);
        eq(GoogleMapsFeed.parse(f,List.of(),List.of(List.of("40 m","Turn right onto Main Road","10 min"))).snapshot.turnMeters,null);
        eq(GoogleMapsFeed.parse(f,List.of(),List.of(List.of("40 m","Turn right onto Main Road"),List.of("50 m","Turn right onto Main Road"))).snapshot.turnMeters,null);
        eq(GoogleMapsFeed.parse(f,List.of(),match).snapshot.preview,null);
        eq(GoogleMapsFeed.expired(s("Turn right","","50 m",""),13000,false),true);
        eq(GoogleMapsFeed.expired(s("Turn right","","2 km",""),80000,true),false);
        eq(GoogleMapsFeed.expired(s("Turn right","","Now",""),9000,true),true);
        eq(GoogleMapsFeed.expired(s("Turn right","","70 m",""),3000,false),false);
        // Fully encode snapshots with unchanged ESP32 protocol, including zero/missing distances.
        for(Snapshot a:List.of(s("Turn right","","Now",""),s("Turn right","","",""),s("At the roundabout, take the 2nd exit","","150 m",""),s("Head north","","",""),s("Rerouting","","",""))){
            eq(V31Transport.frames(a,5).isEmpty(),false);
        }
        System.out.println("PASS: "+checks+" Google navigation, distance evidence, stale state and V301 transport checks");
    }
}
