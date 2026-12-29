package com.herry.bikedashboard.v3;
import java.util.*;
import com.herry.bikedashboard.v3.RouteGeometry.Point;
import static com.herry.bikedashboard.v3.ValhallaRoute.*;

public final class RouteFinishTests {
    static int checks;
    static void ok(boolean yes,String label){checks++;if(!yes)throw new AssertionError(label);}
    static void eq(Object actual,Object expected){ok(Objects.equals(actual,expected),"Expected "+expected+" got "+actual);}
    static Point p(double east,double north){return new Point(21+north/111195.0,72+east/(111195.0*Math.cos(Math.toRadians(21))));}
    static ValhallaRoute route(Point... coords){
        List<Point> points=Arrays.asList(coords);
        double m=0;
        for(int i=1;i<points.size();i++)m+=distance(points.get(i-1),points.get(i));
        int last=points.size()-1;
        return new ValhallaRoute(points,List.of(new Step(1,0,last,m/8,"Start",null,null),
            new Step(4,last,last,0,"Arrived",null,null)),m,m/8,points.get(0),points.get(last));
    }
    static Match tick(Tracker t,Point pt,double acc,double speed,Double heading,long ms){
        return t.update(pt,acc,speed,heading,ms,ms);
    }
    public static void main(String[] args) {
        ReroutePolicy g=new ReroutePolicy();
        g.newTrip(true);
        eq(g.remaining(),4);
        ok(g.begin(1000,false),"initial request permitted");
        eq(g.remaining(),4);
        ok(!g.canStart(15999,true),"no rapid reroute");
        eq(g.waitMillis(1000),15000L);
        ok(g.begin(16000,true),"auto reroute at 15 s");
        eq(g.remaining(),3);
        ok(!g.begin(16000,true),"no duplicate request");
        eq(g.remaining(),3);
        g.failed(17000,false,0);
        eq(g.waitMillis(17000),30000L);
        ok(!g.canStart(46999,true),"network failure backoff");
        ok(g.begin(47000,true),"retry after failure on fresh off-route evidence");
        g.failed(48000,true,180000);
        eq(g.waitMillis(48000),180000L);
        ok(!g.canStart(167999,false),"429 backoff applies to manual requests");
        g.newTrip(false);
        eq(g.remaining(),0);
        ok(!g.canStart(228000,true),"opt-out disables automatic requests");
        ok(g.begin(228000,false),"manual request after cooldown");
        g.newTrip(true);
        ok(!g.canStart(228001,true),"new trip cannot bypass throttle");
        long now=243000;
        for(int i=0;i<4;i++,now+=15000){
            ok(g.begin(now,true),"bounded automatic attempt");
        }
        eq(g.remaining(),0);
        ok(!g.begin(now,true),"budget exhausted");
        ok(g.begin(now,false),"manual remains available");
        g.failed(now,true,0);
        eq(g.waitMillis(now),120000L);
        g.failed(now,true,Long.MAX_VALUE);
        ok(g.waitMillis(now)>120000,"large Retry-After does not overflow");
        eq(ReroutePolicy.initialMatchWindow(0),90.0);
        eq(ReroutePolicy.initialMatchWindow(10000),465.0);
        eq(ReroutePolicy.initialMatchWindow(300000),1500.0);

        ValhallaRoute main=route(p(0,0),p(0,100),p(0,300),p(0,600),p(0,1000));
        ValhallaRoute duplicate=route(p(0,0),p(0,100),p(0,300),p(0,600),p(0,1000));
        ValhallaRoute alt=route(p(0,0),p(100,0),p(100,600),p(0,1000));
        ValhallaRoute alt2=route(p(0,0),p(-100,0),p(-100,600),p(0,1000));
        ValhallaRoute wrong=route(p(0,0),p(0,200));
        List<ValhallaRoute> options=RouteChoices.validated(Arrays.asList(main,duplicate,null,wrong,alt,alt2));
        eq(options.size(),3);eq(options.get(0),main);eq(RouteChoices.select(options,1),alt);
        eq(RouteChoices.select(options,2),alt2);eq(RouteChoices.select(options,-1),null);
        eq(RouteChoices.select(options,3),null);
        eq(RouteChoices.validated(List.of(main,duplicate)).size(),1);
        try{RouteChoices.validated(List.of());throw new AssertionError("Empty route accepted");}catch(IllegalArgumentException expected){checks++;}
        try{options.clear();throw new AssertionError("Mutable choices");}catch(UnsupportedOperationException expected){checks++;}
        ok(alt.meters>main.meters,"correct selected distance");

        // The previous 65 m controller check failed a perfectly good late response.
        Tracker late=new Tracker(main,ReroutePolicy.initialMatchWindow(10000));
        Match matched=tick(late,p(0,320),7,12.0,0.0,10000);
        eq(matched.kind,Match.Kind.MATCHED);
        ok(Math.abs(matched.progress-320)<2,"reanchor to real traveled portion");
        eq(tick(late,p(0,335),7,12.0,0.0,11000).kind,Match.Kind.MATCHED);
        eq(tick(new Tracker(main),p(0,320),7,12.0,0.0,10000).kind,Match.Kind.UNCERTAIN);
        Tracker off=new Tracker(main,ReroutePolicy.initialMatchWindow(10000));
        eq(tick(off,p(150,320),7,12.0,0.0,10000).kind,Match.Kind.UNCERTAIN);
        eq(tick(off,p(150,332),7,12.0,0.0,11000).kind,Match.Kind.UNCERTAIN);
        eq(tick(off,p(150,344),7,12.0,0.0,12000).kind,Match.Kind.OFF_ROUTE);
        // Moderately close parallel diversion: count distinct, precise moving fixes.
        Tracker t=new Tracker(main);
        eq(tick(t,p(0,25),7,10.0,0.0,1000).kind,Match.Kind.MATCHED);
        eq(tick(t,p(28,36),7,10.0,0.0,2000).kind,Match.Kind.UNCERTAIN);
        eq(t.update(p(28,36),7,10.0,0.0,2000,3000).kind,Match.Kind.UNCERTAIN);
        eq(tick(t,p(28,46),7,10.0,0.0,3000).kind,Match.Kind.UNCERTAIN);
        eq(tick(t,p(28,56),7,10.0,0.0,4000).kind,Match.Kind.OFF_ROUTE);
        eq(tick(t,p(0,57),7,10.0,0.0,5000).kind,Match.Kind.MATCHED);
        Tracker noise=new Tracker(main);
        eq(tick(noise,p(0,25),7,0.0,null,1000).kind,Match.Kind.MATCHED);
        for(int i=2;i<=5;i++)ok(tick(noise,p(28,26),25,0.0,null,i*1000).kind!=Match.Kind.OFF_ROUTE,"no stationary noisy reroute");
        eq(noise.update(p(0,26),7,0.0,null,5000,12000).kind,Match.Kind.GPS);
        ValhallaRoute loop=route(p(0,0),p(0,100),p(6,100),p(6,0),p(100,0));
        eq(tick(new Tracker(loop,465),p(3,50),7,0.0,null,1000).kind,Match.Kind.UNCERTAIN);
        System.out.println("PASS "+checks+" route choice, cooldown, automatic budget, rate limit, late reroute matching and deviation checks.");
    }
}
