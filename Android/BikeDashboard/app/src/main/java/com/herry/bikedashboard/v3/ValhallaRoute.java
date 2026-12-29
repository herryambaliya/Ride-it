package com.herry.bikedashboard.v3;

import java.util.*;
import static com.herry.bikedashboard.v3.V3Protocol.*;
import com.herry.bikedashboard.v3.RouteGeometry.Point;

/** Immutable route, independent of Android, HTTP and the BLE link.
 * The actual selected geometry remains the authority. No generic road is generated. */
public final class ValhallaRoute {
    public static final int MAX_POINTS=150000;
    public static final class Step {
        public final int type,begin,end;
        public final double seconds;
        public final String instruction,road,exit;
        public Step(int type,int begin,int end,double seconds,String instruction,String road,String exit) {
            this.type=type;this.begin=begin;this.end=end;this.seconds=seconds;
            this.instruction=instruction==null?"":instruction;this.road=road;
            this.exit=exit!=null&&exit.matches("[1-9][0-9]{0,2}[A-Z]?")?exit:null;
        }
    }
    public final List<Point> points;
    public final List<Step> steps;
    public final Point requestedStart,requestedEnd;
    public final double meters,engineMeters,engineSeconds,startSnap,endSnap;
    private final double[] cumulative;
    public ValhallaRoute(List<Point> shape,List<Step> steps,double engineMeters,double engineSeconds,
                         Point requestedStart,Point requestedEnd) {
        require(shape!=null&&shape.size()>=2&&shape.size()<=MAX_POINTS,"Invalid route geometry");
        require(steps!=null&&!steps.isEmpty()&&steps.size()<=20000,"No valid maneuvers");
        require(requestedStart!=null&&requestedStart.valid()&&requestedEnd!=null&&requestedEnd.valid(),"Invalid requested pins");
        require(Double.isFinite(engineMeters)&&engineMeters>0&&engineMeters<=2000000,"Invalid engine length");
        require(Double.isFinite(engineSeconds)&&engineSeconds>=0&&engineSeconds<=5999940,"Invalid engine duration");
        this.requestedStart=requestedStart;this.requestedEnd=requestedEnd;
        this.points=Collections.unmodifiableList(new ArrayList<>(shape));
        this.steps=Collections.unmodifiableList(new ArrayList<>(steps));
        cumulative=new double[shape.size()];
        for(int i=0;i<shape.size();i++) {
            require(shape.get(i)!=null&&shape.get(i).valid(),"Invalid route point");
            if(i>0)cumulative[i]=cumulative[i-1]+distance(shape.get(i-1),shape.get(i));
        }
        meters=cumulative[cumulative.length-1];
        this.engineMeters=engineMeters;this.engineSeconds=engineSeconds;
        require(meters>0&&meters<=2000000&&Math.abs(meters-engineMeters)<=Math.max(100,engineMeters*.15),"Route shape/length disagree");
        startSnap=distance(requestedStart,shape.get(0));endSnap=distance(requestedEnd,shape.get(shape.size()-1));
        require(startSnap<=65&&endSnap<=65,"Route snapped too far from a selected pin; choose a road entrance");
        int prev=-1;
        for(Step s:steps) {
            require(s!=null&&s.begin>=0&&s.begin>=prev&&s.end>=s.begin&&s.end<shape.size()&&Double.isFinite(s.seconds)&&s.seconds>=0&&s.seconds<=5999940,"Invalid maneuver indices/time");
            prev=s.begin;
        }
        Step first=steps.get(0),last=steps.get(steps.size()-1);
        require(first.begin==0&&first.type>=1&&first.type<=3,"Missing route start");
        require(last.type>=4&&last.type<=6&&last.begin==shape.size()-1,"Missing route destination");
    }
    static void require(boolean truth,String message) {if(!truth)throw new IllegalArgumentException(message);}
    public double at(int index){return cumulative[index];}
    public static double distance(Point a,Point b) {
        double x=Math.toRadians(b.lat-a.lat), y=Math.toRadians(Math.IEEEremainder(b.lon-a.lon,360));
        double v=Math.pow(Math.sin(x/2),2)+Math.cos(Math.toRadians(a.lat))*Math.cos(Math.toRadians(b.lat))*Math.pow(Math.sin(y/2),2);
        return 6371008.8*2*Math.asin(Math.sqrt(Math.max(0,Math.min(1,v))));
    }
    public static List<Point> decode(String text) {
        require(text!=null&&!text.isEmpty()&&text.length()<=8*1024*1024,"Empty/oversized shape");
        ArrayList<Point> points=new ArrayList<>();
        long[] coords={0,0};int i=0;
        while(i<text.length()){
            for(int d=0;d<2;d++){
                long value=0;int shift=0;
                for(;;){
                    require(i<text.length()&&shift<=30,"Truncated shape");
                    int n=text.charAt(i++)-63;
                    require(n>=0&&n<=63,"Invalid shape character");
                    value|=(long)(n&31)<<shift;
                    if(n<32)break;
                    shift+=5;
                }
                coords[d]+=(value&1)==0?value>>1:~(value>>1);
                require(Math.abs(coords[d])<=(d==0?85000000:180000000),"Polyline outside map bounds");
            }
            points.add(new Point(coords[0]/1e6,coords[1]/1e6));
            require(points.size()<=MAX_POINTS,"Too many route points");
        }
        require(points.size()>=2,"Missing route points");
        return points;
    }
    /** Valhalla directions.proto numeric maneuver types, not text heuristics. */
    public static Maneuver maneuver(int type) {
        switch(type){
            case 1:case 7:case 8:return Maneuver.S;
            case 2:case 9:return Maneuver.SR;
            case 3:case 16:return Maneuver.SL;
            case 4:return Maneuver.D;
            case 5:return Maneuver.DR;
            case 6:return Maneuver.DL;
            case 10:return Maneuver.R;
            case 11:return Maneuver.HR;
            case 12:return Maneuver.UR;
            case 13:return Maneuver.UL;
            case 14:return Maneuver.HL;
            case 15:return Maneuver.L;
            case 17:return Maneuver.RP;
            case 18:return Maneuver.RR;
            case 19:return Maneuver.RL;
            case 20:return Maneuver.ER;
            case 21:return Maneuver.EL;
            case 22:return Maneuver.S;
            case 23:return Maneuver.KR;
            case 24:return Maneuver.KL;
            case 25:return Maneuver.M;
            case 26:case 27:return Maneuver.RB;
            case 28:return Maneuver.FB;
            case 29:return Maneuver.FT;
            case 37:return Maneuver.MR;
            case 38:return Maneuver.ML;
            default:return Maneuver.UNKNOWN;
        }
    }
    public double remainingSeconds(double progress){
        if(progress>=meters)return 0;
        double sum=0,total=0;
        for(Step s:steps){
            total+=s.seconds;
            double start=at(s.begin),end=at(s.end);
            if(progress<=start)sum+=s.seconds;
            else if(progress<end&&end>start)sum+=s.seconds*(end-progress)/(end-start);
        }
        // Scale the maneuver estimates to the engine's trip estimate (rounding
        // may differ between per-step times and its summary). Fallback is labeled estimated.
        return total>0?Math.max(0,Math.min(engineSeconds,engineSeconds*sum/total)):
                engineSeconds*Math.max(0,1-progress/meters);
    }
    /** Active next maneuver. ROUNDABOUT enter remains active while traversing
     * the roundabout; target becomes the documented exit point after entry. */
    public static final class Guidance {
        public final Step step;
        public final Maneuver maneuver,next,roundShape;
        public final String exit;
        public final double targetMeters;
        public final boolean insideRoundabout;
        Guidance(Step step,Maneuver maneuver,Maneuver next,Maneuver roundShape,String exit,double targetMeters,boolean insideRoundabout){
            this.step=step;this.maneuver=maneuver;this.next=next;this.roundShape=roundShape;
            this.exit=exit;this.targetMeters=targetMeters;this.insideRoundabout=insideRoundabout;
        }
    }
    public Guidance guidance(double progress) {
        for(int i=1;i<steps.size();i++){
            Step s=steps.get(i);
            if(s.type==27&&i>0&&steps.get(i-1).type==26)continue;
            Maneuver m=maneuver(s.type);
            int exitIndex=s.end,nextIndex=i+1;
            if(s.type==26&&i+1<steps.size()&&steps.get(i+1).type==27){
                exitIndex=steps.get(i+1).begin;nextIndex=i+2;
            }
            double enter=at(s.begin),end=s.type==26?at(exitIndex):enter;
            if(m!=Maneuver.D&&m!=Maneuver.DR&&m!=Maneuver.DL&&progress>end+6)continue;
            boolean inside=s.type==26&&exitIndex>s.begin&&progress>enter+4;
            Maneuver shape=s.type==26?RouteGeometry.roundShape(points,s.begin,exitIndex):Maneuver.UNKNOWN;
            Maneuver following=nextIndex<steps.size()?maneuver(steps.get(nextIndex).type):Maneuver.UNKNOWN;
            String exit=EnumSet.of(Maneuver.RB,Maneuver.EX,Maneuver.EL,Maneuver.ER,Maneuver.RP,Maneuver.RL,Maneuver.RR).contains(m)?s.exit:null;
            if(s.type==26&&i+1<steps.size()&&steps.get(i+1).type==27){
                String explicit=steps.get(i+1).exit;
                if(exit==null)exit=explicit;
                else if(explicit!=null&&!exit.equals(explicit))exit=null;
            }
            return new Guidance(s,m,following,shape,exit,inside?end:enter,inside);
        }
        return null;
    }
    /** Distance display policy only: do not advance a maneuver or fabricate
     * NOW when GPS is imprecise. A near hint can coexist with valid route geometry. */
    public static final class TurnHint {
        public final Integer meters;
        public final boolean immediate,approaching;
        TurnHint(Integer meters,boolean immediate,boolean approaching){
            this.meters=meters;this.immediate=immediate;this.approaching=approaching;
        }
    }
    public static TurnHint turnHint(double meters,double accuracy,Maneuver maneuver){
        require(Double.isFinite(meters)&&meters>=0&&Double.isFinite(accuracy)&&accuracy>=0,"Invalid turn evidence");
        boolean arrival=maneuver==Maneuver.D||maneuver==Maneuver.DL||maneuver==Maneuver.DR;
        if(!arrival&&meters<=5&&accuracy<=10)return new TurnHint(0,true,false);
        // Give the rider an early, non-immediate approach hint, independent
        // of meter-level GPS jitter. Do not extrapolate or change maneuver.
        if(!arrival&&meters<=30)return new TurnHint(null,false,true);
        return new TurnHint(Math.max(1,(int)Math.round(meters)),false,false);
    }
    private static double clamp(double v,double lo,double hi){return Math.max(lo,Math.min(hi,v));}
    private static double[] delta(Point p,Point origin){
        return new double[]{Math.IEEEremainder(p.lon-origin.lon,360)*111195*Math.cos(Math.toRadians(origin.lat)),(p.lat-origin.lat)*111195};
    }
    private static double bearing(Point a,Point b){
        double[] p=delta(b,a);return (Math.toDegrees(Math.atan2(p[0],p[1]))+360)%360;
    }
    private static Point lerp(Point a,Point b,double t){
        double lon=a.lon+t*Math.IEEEremainder(b.lon-a.lon,360);
        if(lon>180)lon-=360;if(lon< -180)lon+=360;
        return new Point(a.lat+t*(b.lat-a.lat),lon);
    }
    private int segmentAt(double progress){
        int i=Arrays.binarySearch(cumulative,progress);
        if(i<0)i=-i-2;
        return Math.max(0,Math.min(points.size()-2,i));
    }
    public static final class Match {
        public enum Kind { MATCHED, UNCERTAIN, OFF_ROUTE, ARRIVED, GPS }
        public final Kind kind;
        public final double progress,distance;
        public final Point point;
        public final int segment;
        public final long fixMs;
        Match(Kind kind,double progress,double distance,Point point,int segment,long fixMs){
            this.kind=kind;this.progress=progress;this.distance=distance;this.point=point;this.segment=segment;this.fixMs=fixMs;
        }
    }
    private static final class Candidate {
        final int segment; final double progress,distance,score;final Point point;
        Candidate(int segment,double progress,double distance,double score,Point point){
            this.segment=segment;this.progress=progress;this.distance=distance;this.score=score;this.point=point;
        }
    }
    /** Conservative local route matcher. No claim of lane-level or flyover-level
     * accuracy. No extrapolation on stale fixes; ambiguity withholds guidance.
     * Only distinct monotonic real samples can count toward deviation/arrival. */
    public static final class Tracker {
        private final ValhallaRoute route;
        private final double initialWindow;
        private Match accepted,last;
        private Point previousFix;
        private long lastStamp=-1;
        private int offCount,arrivalCount;
        private long offFirst=-1;
        public Tracker(ValhallaRoute route){this(route,90);}
        public Tracker(ValhallaRoute route,double initialWindow){
            this.route=Objects.requireNonNull(route);
            require(Double.isFinite(initialWindow)&&initialWindow>=90&&initialWindow<=1500,"Invalid initial match window");
            this.initialWindow=initialWindow;
        }
        public Match update(Point fix,double accuracy,Double speed,Double heading,long stamp,long now) {
            if(fix==null||!fix.valid()||!Double.isFinite(accuracy)||accuracy<0||accuracy>35||stamp<0||now<stamp||now-stamp>6000)
                return new Match(Match.Kind.GPS,accepted==null?0:accepted.progress,Double.NaN,null,-1,stamp);
            if(stamp==lastStamp&&last!=null)return last;
            if(stamp<lastStamp)return new Match(Match.Kind.GPS,accepted==null?0:accepted.progress,Double.NaN,null,-1,stamp);
            double dt=lastStamp>=0?(stamp-lastStamp)/1000.0:1;
            lastStamp=stamp;
            boolean moving=speed!=null&&Double.isFinite(speed)&&speed>=3&&speed<=70;
            boolean stopped=speed!=null&&Double.isFinite(speed)&&speed>=0&&speed<=0.8;
            boolean useHeading=moving&&heading!=null&&Double.isFinite(heading)&&heading>=0&&heading<360;
            double prior=accepted==null?0:accepted.progress;
            double since=accepted==null?0:(stamp-accepted.fixMs)/1000.0;
            double advance=accepted==null?initialWindow:Math.min(350,Math.max(40,Math.min(70,speed==null||!Double.isFinite(speed)?25:Math.max(0,speed))*Math.max(dt,since)+35));
            double lo=accepted==null?0:Math.max(0,prior-16),hi=Math.min(route.meters,prior+advance);
            if(stopped&&accepted!=null&&previousFix!=null&&distance(fix,accepted.point)<=Math.max(12,accuracy+8)&&distance(fix,previousFix)<=12){
                previousFix=fix;offCount=0;offFirst=-1;
                boolean atEnd=route.meters-prior<=12&&accuracy<=18&&distance(fix,route.points.get(route.points.size()-1))<=18;
                arrivalCount=atEnd?arrivalCount+1:0;
                last=new Match(arrivalCount>=2?Match.Kind.ARRIVED:Match.Kind.MATCHED,prior,distance(fix,accepted.point),accepted.point,accepted.segment,stamp);accepted=last;
                return last;
            }
            previousFix=fix;
            List<Candidate> candidates=new ArrayList<>();
            double bestDistance=Double.POSITIVE_INFINITY;
            boolean nearOpposite=false;
            int from=route.segmentAt(lo),to=route.segmentAt(hi);
            for(int i=from;i<=to;i++){
                Point a=route.points.get(i),b=route.points.get(i+1);
                double length=route.at(i+1)-route.at(i);if(length<.05)continue;
                double[] u=delta(a,fix),v=delta(b,fix);
                double dx=v[0]-u[0],dy=v[1]-u[1],den=dx*dx+dy*dy;
                if(den<.0025)continue;
                double t=clamp(-(u[0]*dx+u[1]*dy)/den,Math.max(0,(lo-route.at(i))/length),Math.min(1,(hi-route.at(i))/length));
                double p=route.at(i)+t*length;
                double dist=Math.hypot(u[0]+dx*t,u[1]+dy*t);
                bestDistance=Math.min(bestDistance,dist);
                if(dist>Math.min(32,Math.max(15,accuracy+9)))continue;
                double angle=useHeading?Math.abs(Math.IEEEremainder(heading-bearing(a,b),360)):0;
                if(useHeading&&angle>80){if(angle>130)nearOpposite=true;continue;}
                double score=dist+angle*.10;
                if(accepted!=null)score+=Math.max(0,prior-p)*.3+Math.max(0,p-prior-(moving?speed:3)*Math.max(1,since)-15)*.15;
                candidates.add(new Candidate(i,p,dist,score,lerp(a,b,t)));
            }
            if(candidates.isEmpty()){
                arrivalCount=0;
                // Distance-only evidence or reliable heading contradicting route.
                // With accurate GPS and confirmed movement, a persistent 23–32 m
                // separation can be real deviation; poor fixes keep the old margin.
                double deviationThreshold=moving&&accuracy<=12?Math.max(23,accuracy*2+8):Math.max(40,accuracy*1.5+14);
                boolean clear=bestDistance>deviationThreshold||nearOpposite;
                if(clear){
                    if(offCount==0||stamp-offFirst>12000){offCount=1;offFirst=stamp;}else offCount++;
                    last=new Match(offCount>=3&&stamp-offFirst>=1800?Match.Kind.OFF_ROUTE:Match.Kind.UNCERTAIN,prior,bestDistance,null,-1,stamp);
                }else {offCount=0;offFirst=-1;last=new Match(Match.Kind.UNCERTAIN,prior,bestDistance,null,-1,stamp);}
                return last;
            }
            candidates.sort(Comparator.comparingDouble(p->p.score));
            Candidate best=candidates.get(0);
            for(Candidate other:candidates){
                if(Math.abs(other.progress-best.progress)>35&&other.score<=best.score+7){
                    offCount=0;offFirst=-1;arrivalCount=0;
                    last=new Match(Match.Kind.UNCERTAIN,prior,best.distance,null,-1,stamp);return last;
                }
            }
            offCount=0;offFirst=-1;
            double progress=Math.max(prior,best.progress);
            // Keep monotonic progress but do not jump a route with an implausible position.
            int seg=route.segmentAt(progress);
            double len=route.at(seg+1)-route.at(seg);
            Point p=lerp(route.points.get(seg),route.points.get(seg+1),len>.01?clamp((progress-route.at(seg))/len,0,1):0);
            boolean atEnd=route.meters-progress<=12&&accuracy<=18&&distance(fix,route.points.get(route.points.size()-1))<=18;
            arrivalCount=atEnd?arrivalCount+1:0;
            last=new Match(arrivalCount>=2?Match.Kind.ARRIVED:Match.Kind.MATCHED,progress,best.distance,p,seg,stamp);
            accepted=last;
            return last;
        }
    }
    public List<Point> ahead(Match m){
        if(m==null||m.point==null||m.segment<0||m.segment>=points.size()-1)return Collections.emptyList();
        return points.subList(m.segment+1,Math.min(points.size(),m.segment+221));
    }
}
