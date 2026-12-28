package com.herry.bikedashboard.v3;

import java.util.*;
import java.util.regex.*;
import static com.herry.bikedashboard.v3.V3Protocol.*;

/** Conservative English Maps adapter. All direction and distance fields must
 * be present in the current navigation notification or a matching live card.
 * No route geometry is inferred from text. */
public final class GoogleMapsFeed {
    private GoogleMapsFeed() {}
    public static final String D="([0-9]+(?:[.,][0-9]+)?)\\s*(km|m|mi|ft|kilomet(?:er|re)s?|met(?:er|re)s?|miles?|feet)\\b";
    private static Pattern rx(String x){return Pattern.compile(x,Pattern.CASE_INSENSITIVE);}
    private static final Pattern DIST=rx("^"+D+"$"), PREFIX=rx("^(?:in\\s+)?"+D+"\\s*[·•–,:\\-]?\\s*"), SUFFIX=rx("\\bin\\s+"+D+"[.!]?$");
    private static final Pattern THEN=rx("(?:\\s*[·;]\\s*|\\s*,?\\s+)then\\s+");
    private static final Pattern HEADER=rx("^head (north[- ]?east|north[- ]?west|south[- ]?east|south[- ]?west|north|south|east|west|ne|nw|se|sw|n|s|e|w)\\b");
    private static final Pattern DURATION=rx("^(?:(\\d{1,3})\\s*(?:h|hr|hrs|hours?)\\b(?:\\s*(\\d{1,2})\\s*(?:m|min|mins|minutes?)\\b)?|(\\d{1,4})\\s*(?:min|mins|minutes?)\\b)$");
    private static final Pattern ETA=rx("\\b(?:arriv(?:e|al)(?: at)?|eta|estimated arrival(?: at)?)\\s*[: ]*([0-9]{1,2}):([0-9]{2})\\s*(am|pm)?\\b");
    public static class Fields {
        public final String title,text,critical,sub,summary;
        public final List<String> expanded;
        public Fields(String title,String text,String critical,String sub,String summary,List<String> expanded){
            this.title=norm(title);this.text=norm(text);this.critical=norm(critical);this.sub=norm(sub);this.summary=norm(summary);
            this.expanded=expanded==null?Collections.emptyList():expanded;
        }
    }
    public static class Reading {
        public final Snapshot snapshot; public final String instruction,source,reason; public final boolean distanceConflict; public final String targetRoad;
        public Reading(Snapshot s,String instruction,String source,String reason){this(s,instruction,source,reason,false,null);}
        public Reading(Snapshot s,String instruction,String source,String reason,boolean conflict,String targetRoad){this.snapshot=s;this.instruction=instruction;this.source=source;this.reason=reason;this.distanceConflict=conflict;this.targetRoad=targetRoad;}
    }
    public static String norm(String x){return x==null?"":x.replace('\u00a0',' ').replace('\u202f',' ').replace("\u200b","").replace("\u200e","").replace("\u200f","").replaceAll("\\s+"," ").trim();}
    private static String lower(String x){return norm(x).toLowerCase(Locale.ROOT);}
    private static String first(String x){return THEN.split(norm(x),2)[0];}
    private static final Pattern NOW_PREFIX=rx("^now\\b\\s*[·•,:–—-]?\\s*");
    private static final Pattern NOW_MANEUVER=rx("^((?:(?:turn|keep|bear|merge|exit|go|continue)\\s+(?:(?:slight(?:ly)?|sharp(?:ly)?|to the)\\s+)?(?:left|right|straight)|(?:make|take) (?:a )?u[- ]turn))\\s+now\\b(?=\\s*(?:$|[.,·•:]|onto\\b|on\\b|into\\b|towards?\\b|at\\b))");
    private static boolean nowOnly(String x){return rx("^(?:now|turn now|turn immediately|make the turn now)[.!·•:]?$").matcher(norm(x)).matches();}
    public static String criticalKind(String x){
        if(norm(x).isEmpty())return "EMPTY";
        if(nowOnly(x))return "NOW";
        if(match(DIST,x)!=null)return "DISTANCE";
        return "OTHER";
    }
    private static boolean explicitNow(String x){
        String t=first(x);return nowOnly(t)||NOW_PREFIX.matcher(t).find()||NOW_MANEUVER.matcher(t).find();
    }
    private static String stripTiming(String x){
        String t=first(x);t=PREFIX.matcher(t).replaceFirst("");t=SUFFIX.matcher(t).replaceFirst("");
        t=NOW_PREFIX.matcher(t).replaceFirst("");t=NOW_MANEUVER.matcher(t).replaceFirst("$1");
        return t.replaceFirst("[.!]+$","").trim();
    }
    public static String identity(String x){return lower(stripTiming(x));}
    private static boolean starts(String s,String... phrases){for(String p:phrases)if(s.equals(p)||s.startsWith(p+" ")||s.startsWith(p+",")||s.startsWith(p+"."))return true;return false;}
    private static String laneClause(String s){Matcher m=rx("^(?:use|keep to|stay in) (?:the )?(.{1,50}? lanes?)\\s+to\\s+(.+)$").matcher(s);return m.matches()?m.group(2):s;}
    public static Maneuver maneuver(String x){
        String s=laneClause(identity(x));
        if(rx("^(?:(?:go|continue|proceed) straight(?: ahead)? (?:through|at|across) (?:the )?(?:roundabout|traffic circle)|(?:turn|bear) (?:slightly |sharply )?(?:left|right) at (?:the )?(?:roundabout|traffic circle)|(?:take|use) (?:the )?(?:[0-9]{1,3}(?:st|nd|rd|th)?|first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth) exit (?:at|from|of|on) (?:the )?(?:roundabout|traffic circle))\\b").matcher(s).find()||starts(s,"roundabout","traffic circle","at the roundabout","at roundabout","enter the roundabout","enter roundabout","at the traffic circle","exit the roundabout","leave the roundabout","take the roundabout","go straight through the roundabout","continue straight through the roundabout","go straight at the roundabout","turn left at the roundabout","turn right at the roundabout") || rx("^take (?:the )?(?:\\d+(?:st|nd|rd|th)?|first|second|third|fourth|fifth|sixth) exit (?:at|from|of) (?:the )?roundabout\\b").matcher(s).find())return Maneuver.RB;
        // Side-specific motorway ramps/exits, including common "on the left"
        // and keep/turn ... to take the ramp variants. Sharpness is not encoded
        // for ramps on this version of the wire; retain the explicit side.
        Matcher ramp=rx("^(?:take|use|enter|exit) (?:the |a )?(?:(left|right) )?(?:(on[- ]?ramp|off[- ]?ramp|ramp|exit))(?: (?:on|to) (?:the )?(left|right))?(?:$|[ ,.]| onto\\b)").matcher(s);
        if(ramp.find()){
            String side=ramp.group(1)!=null?ramp.group(1):ramp.group(3);
            String type=lower(ramp.group(2));
            boolean off=type.startsWith("off")||type.equals("exit")||s.startsWith("exit ");
            if(side!=null)return off?("left".equalsIgnoreCase(side)?Maneuver.EL:Maneuver.ER):("left".equalsIgnoreCase(side)?Maneuver.RL:Maneuver.RR);
            // Let existing exact numbered-exit and generic ramp cases handle this.
        }
        Matcher directedRamp=rx("^(?:turn|keep|bear) (?:(?:slightly|sharply) )?(left|right) (?:to take|to use|onto) (?:the |a )?(on[- ]?ramp|off[- ]?ramp|ramp|exit)\\b").matcher(s);
        if(directedRamp.find()){
            boolean left=directedRamp.group(1).equalsIgnoreCase("left");
            boolean off=lower(directedRamp.group(2)).startsWith("off")||lower(directedRamp.group(2)).equals("exit");
            return off?(left?Maneuver.EL:Maneuver.ER):(left?Maneuver.RL:Maneuver.RR);
        }
        if(starts(s,"make a left u-turn","make a left u turn","u-turn left","u turn left"))return Maneuver.UL;
        if(starts(s,"make a right u-turn","make a right u turn","u-turn right","u turn right"))return Maneuver.UR;
        if(rx("^(?:(?:make|take) (?:a )?)?u[- ]turn\\b").matcher(s).find())return Maneuver.U;
        if(starts(s,"turn sharp left","turn sharply left","sharp left","make a sharp left"))return Maneuver.HL;
        if(starts(s,"turn sharp right","turn sharply right","sharp right","make a sharp right"))return Maneuver.HR;
        if(starts(s,"turn slightly left","turn slight left","slight left","bear left"))return Maneuver.SL;
        if(starts(s,"turn slightly right","turn slight right","slight right","bear right"))return Maneuver.SR;
        if(starts(s,"turn left","take a left","make a left"))return Maneuver.L;
        if(starts(s,"turn right","take a right","make a right"))return Maneuver.R;
        if(starts(s,"take the left fork","fork left","take left fork","take the fork on the left"))return Maneuver.FL;
        if(starts(s,"take the right fork","fork right","take right fork","take the fork on the right"))return Maneuver.FR;
        if(starts(s,"keep left","stay left","keep to the left"))return Maneuver.KL;
        if(starts(s,"keep right","stay right","keep to the right"))return Maneuver.KR;
        if(starts(s,"merge left","merge to the left"))return Maneuver.ML;
        if(starts(s,"merge right","merge to the right"))return Maneuver.MR;
        if(starts(s,"merge","join the motorway","join the highway"))return Maneuver.M;
        if(starts(s,"take the exit on the left","exit left","take the left exit"))return Maneuver.EL;
        if(starts(s,"take the exit on the right","exit right","take the right exit"))return Maneuver.ER;
        if(starts(s,"take the left ramp","take a left ramp","ramp left"))return Maneuver.RL;
        if(starts(s,"take the right ramp","take a right ramp","ramp right"))return Maneuver.RR;
        if(starts(s,"take exit","take the exit","exit onto","exit the highway","exit the motorway","take the off-ramp","take the off ramp"))return Maneuver.EX;
        if(starts(s,"take the ramp","take a ramp","take the on-ramp","take the on ramp","enter the highway","enter the motorway"))return Maneuver.RP;
        if(starts(s,"continue straight","go straight","proceed straight"))return Maneuver.S;
        if(starts(s,"take the flyover","use the flyover","continue over the flyover"))return Maneuver.FO;
        if(starts(s,"take the underpass","use the underpass","go through the underpass"))return Maneuver.UP;
        if(starts(s,"take the service road","use the service road","enter the service road"))return Maneuver.SV;
        if(starts(s,"continue on","continue onto","continue","stay on","follow"))return Maneuver.C;
        if(starts(s,"take the train ferry","take the ferry train"))return Maneuver.FT;
        if(starts(s,"take the ferry","board the ferry"))return Maneuver.FB;
        if(starts(s,"destination will be on the left","your destination will be on the left","destination is on the left"))return Maneuver.DL;
        if(starts(s,"destination will be on the right","your destination will be on the right","destination is on the right"))return Maneuver.DR;
        if(starts(s,"destination ahead","destination will be ahead"))return Maneuver.D;
        return Maneuver.UNKNOWN;
    }
    private static State state(String x){
        String s=identity(x);
        if(starts(s,"rerouting","recalculating","finding a better route"))return State.REROUTE;
        if(starts(s,"you have arrived","you've arrived","arrived at","arrived"))return State.ARRIVED;
        if(starts(s,"searching for gps","waiting for gps","gps signal lost","gps signal weak"))return State.GPS;
        if(starts(s,"starting navigation","starting navigation…","calculating route"))return State.WAIT;
        if(starts(s,"head"))return State.HEAD;
        return null;
    }
    private static Integer value(Matcher m){
        try {if(m==null)return null;String n=m.group(1),u=lower(m.group(2));
            if(n.matches("\\d{1,3},\\d{3}")&&(u.equals("m")||u.startsWith("met")))n=n.replace(",","");
            else n=n.replace(',','.');
            double v=Double.parseDouble(n)*(u.equals("km")||u.startsWith("kilo")?1000:u.equals("mi")||u.startsWith("mile")?1609.344:u.equals("ft")||u.equals("feet")?.3048:1);
            return Double.isFinite(v)&&v>=0&&v<=9999999?(int)Math.round(v):null;
        }catch(Exception ignored){return null;}
    }
    private static Integer match(Pattern p,String x){Matcher m=p.matcher(norm(x));return m.find()?value(m):null;}
    private static Integer embedded(String x){Integer n=match(PREFIX,first(x));return n==null?match(SUFFIX,first(x)):n;}
    private static Integer exclusive(Collection<Integer> nums){Set<Integer> v=new HashSet<>();for(Integer n:nums)if(n!=null)v.add(n);return v.size()==1?v.iterator().next():null;}
    private static Integer duration(String x){try{Matcher m=DURATION.matcher(norm(x));if(!m.matches())return null;return (m.group(1)!=null?Integer.parseInt(m.group(1))*60+(m.group(2)==null?0:Integer.parseInt(m.group(2))):Integer.parseInt(m.group(3)))*60;}catch(Exception e){return null;}}
    private static Integer eta(String x){Matcher m=ETA.matcher(norm(x));if(!m.find())return null;int h=Integer.parseInt(m.group(1)),min=Integer.parseInt(m.group(2));String p=m.group(3);if(p!=null){if(h<1||h>12)return null;h=h%12+("pm".equalsIgnoreCase(p)?12:0);}return h<24&&min<60?h*60+min:null;}
    private static final String ORDINAL="(?:[1-9][0-9]{0,2}(?:st|nd|rd|th)?|first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth)";
    private static String normalizedExit(String token){
        String v=lower(token).replaceFirst("(?<=\\d)(?:st|nd|rd|th)$","");
        String[] words={"first","second","third","fourth","fifth","sixth","seventh","eighth","ninth","tenth"};
        for(int i=0;i<words.length;i++)if(words[i].equals(v))return ""+(i+1);
        v=v.toUpperCase(Locale.ROOT);
        return v.matches("[1-9][0-9]{0,2}[A-Z]?")?v:null;
    }
    private static String exit(String x){
        Set<String> numbers=new HashSet<>();
        Matcher m=rx("\\b("+ORDINAL+")\\s+exit\\b|\\bexit\\s+(?:number\\s+|no\\.?\\s*)?([1-9][0-9]{0,2}[a-z]?)\\b").matcher(identity(x));
        while(m.find()){
            String v=normalizedExit(m.group(1)!=null?m.group(1):m.group(2));
            if(v!=null)numbers.add(v);
        }
        return numbers.size()==1?numbers.iterator().next():null;
    }
    /** Explicit relative direction only. Never infer straight from exit 2. */
    private static Maneuver roundShape(String instruction){
        String s=laneClause(identity(instruction));
        String circle="(?:the )?(?:roundabout|traffic circle)";
        String direction="(straight(?: ahead)?|slightly left|slightly right|sharply left|sharply right|left|right|u[- ]turn)";
        Matcher before=rx("^(?:(?:go|continue|proceed|turn|bear|take|make) (?:a )?)?"+direction+" (?:through|at|across|around|out of) "+circle+"\\b").matcher(s);
        Matcher after=rx("^(?:(?:at|enter|exit|leave) "+circle+"|"+circle+")[, :–—-]*(?:(?:and )?(?:go|continue|proceed|turn|bear|take|make) (?:a )?)?"+direction+"(?=$|[ ,.·;])").matcher(s);
        String d=before.find()?lower(before.group(1)):after.find()?lower(after.group(1)):null;
        if(d==null&&rx("^(?:(?:at|enter) "+circle+"[, :–—-]*)(?:take|use) (?:the )?"+ORDINAL+" exit straight ahead(?=$|[ ,.·;])").matcher(s).find())d="straight";
        if(d==null)return Maneuver.UNKNOWN;
        if(d.startsWith("straight"))return Maneuver.S;
        if(d.equals("left"))return Maneuver.L;if(d.equals("right"))return Maneuver.R;
        if(d.equals("slightly left"))return Maneuver.SL;if(d.equals("slightly right"))return Maneuver.SR;
        if(d.equals("sharply left"))return Maneuver.HL;if(d.equals("sharply right"))return Maneuver.HR;
        return d.equals("u-turn")||d.equals("u turn")?Maneuver.U:Maneuver.UNKNOWN;
    }
    private static Circulation roundCirculation(String instruction){
        String s=identity(instruction);
        Matcher m=rx("^(?:(?:enter|exit|leave) (?:the )?(?:roundabout|traffic circle)|(?:at )?(?:the )?(?:roundabout|traffic circle))[, :–—-]*(?:(?:travel|go|continue) )?(counter[- ]?clockwise|clockwise)\\b").matcher(s);
        if(!m.find())return Circulation.UNKNOWN;
        return lower(m.group(1)).startsWith("counter")?Circulation.CCW:Circulation.CW;
    }
    private static boolean standaloneExit(String x){
        return rx("^(?:(?:take|use) (?:the )?)?"+ORDINAL+" exit$|^(?:take (?:the )?)?exit (?:number )?[1-9][0-9]{0,2}[a-z]?$").matcher(identity(x)).matches();
    }
    private static Maneuver standaloneShape(String x){
        String d=identity(x);
        if(rx("^(?:(?:go|continue|proceed) )?straight(?: ahead)?$").matcher(d).matches())return Maneuver.S;
        if(d.equals("turn left")||d.equals("bear left"))return Maneuver.L;
        if(d.equals("turn right")||d.equals("bear right"))return Maneuver.R;
        return Maneuver.UNKNOWN;
    }
    private static class RoundDetails {
        final Set<String> exits=new HashSet<>();final Set<Maneuver> shapes=new HashSet<>();
        void add(String x,boolean complementary){
            String e=GoogleMapsFeed.exit(x);if(e!=null)exits.add(e);
            Maneuver shape=complementary?standaloneShape(x):roundShape(x);
            if(shape!=Maneuver.UNKNOWN)shapes.add(shape);
        }
        String exit(){return exits.size()==1?exits.iterator().next():null;}
        Maneuver shape(){return shapes.size()==1?shapes.iterator().next():Maneuver.UNKNOWN;}
    }
    private static RoundDetails roundDetails(String main,Fields f,List<List<String>> notificationCards,List<List<String>> screenCards){
        RoundDetails out=new RoundDetails();out.add(main,false);
        for(String x:Arrays.asList(f.title,f.text)){
            if(identity(x).equals(identity(main)))out.add(x,false);
            else if(!THEN.matcher(norm(x)).find()&&(standaloneExit(x)||
                (identity(main).matches("(?:(?:at|enter|exit|leave) )?(?:the )?(?:roundabout|traffic circle)")&&standaloneShape(x)!=Maneuver.UNKNOWN)))out.add(x,true);
        }
        for(List<List<String>> groups:Arrays.asList(notificationCards,screenCards))if(groups!=null)
            for(List<String> card:groups){
                if(card.size()<1||card.size()>6)continue;
                boolean matched=false,safe=true;
                for(String x:card){
                    if(THEN.matcher(norm(x)).find()||lower(x).startsWith("then ")){safe=false;break;}
                    if(identity(x).equals(identity(main))){matched=true;continue;}
                    if(maneuver(x)!=Maneuver.UNKNOWN&&!standaloneExit(x)){safe=false;break;}
                    if(duration(x)!=null||lower(x).contains("remaining")){safe=false;break;}
                }
                if(matched&&safe)for(String x:card)if(standaloneExit(x))out.add(x,true);
            }
        return out;
    }
    private static Heading heading(String x){Matcher m=HEADER.matcher(identity(x));if(!m.find())return Heading.UNKNOWN;String s=m.group(1).replace("-","").replace(" ","").replace("north","n").replace("south","s").replace("east","e").replace("west","w").toUpperCase(Locale.ROOT);try{return Heading.valueOf(s);}catch(Exception e){return Heading.UNKNOWN;}}
    /** Target road, not a claim about the current road. */
    public static String roadOf(String x){
        if(x==null)return null;
        Matcher m=rx("\\b(?:onto|into|towards?|continue on|stay on|merge onto)\\s+(.+)$").matcher(stripTiming(x));
        if(!m.find())return null;
        String r=m.group(1).replaceFirst("(?i)\\s+(?:now|in \\d+(?:[.,]\\d+)?\\s*(?:km|m))$","").trim();
        return r.isEmpty()?null:r;
    }
    private static Integer bareEta(String text){
        Matcher m=rx("^([0-9]{1,2}):([0-9]{2})(?:\\s*(am|pm))?$").matcher(norm(text));
        return m.matches()?eta("ETA "+norm(text)):null;
    }
    private static class Journey {
        Integer distance,seconds,arrival;
    }
    private static Journey journeyLine(String line,boolean summaryField){
        Journey j=new Journey();String s=norm(line);
        if(s.isEmpty()||lower(s).contains("route preview")||lower(s).startsWith("then "))return j;
        j.arrival=eta(s);
        // A navigation instruction's distance never becomes trip distance.
        if(maneuver(s)!=Maneuver.UNKNOWN||state(s)!=null||THEN.matcher(s).find())return j;
        Matcher distLabel=rx("(?:\\b(?:remaining distance|distance remaining|distance left|remaining|distance to destination)\\s*[: ]*"+D+"|"+D+"\\s*(?:remaining|left|to destination)\\b)").matcher(s);
        if(distLabel.find()){
            // There are two alternatives; parse the actual captured distance.
            Matcher d=rx(D).matcher(distLabel.group());if(d.find())j.distance=value(d);
        }
        Matcher timeLabel=rx("(?:\\b(?:remaining time|time remaining|time left|remaining|time to destination)\\s*[: ]*(\\d{1,3}\\s*(?:h|hr|hrs|hours?)\\b(?:\\s*\\d{1,2}\\s*(?:m|min|mins|minutes?)\\b)?|\\d{1,4}\\s*(?:min|mins|minutes?)\\b)|(\\d{1,3}\\s*(?:h|hr|hrs|hours?)\\b(?:\\s*\\d{1,2}\\s*(?:m|min|mins|minutes?)\\b)?|\\d{1,4}\\s*(?:min|mins|minutes?)\\b)\\s*(?:remaining|left|to destination)\\b)").matcher(s);
        if(timeLabel.find())j.seconds=duration(timeLabel.group(1)!=null?timeLabel.group(1):timeLabel.group(2));
        List<Integer> ds=new ArrayList<>(),ts=new ArrayList<>();
        int distanceParts=0, etaParts=0, timeParts=0; boolean clean=true; Integer bare=null;
        // Only an unmistakable pair of trip time + distance (or a labelled summary).
        for(String part:s.split("[·•|;]|,(?=\\s+)|\\s+\u2022\\s+")){
            Integer pd=match(DIST,part),pt=duration(part);
            ds.add(pd);ts.add(pt);
            String atom=norm(part);
            if(pd!=null)distanceParts++;
            else if(ETA.matcher(atom).matches()&&eta(atom)!=null)etaParts++;
            else if(pt!=null)timeParts++;
            else if(bareEta(atom)!=null){if(bare!=null&&!bare.equals(bareEta(atom)))clean=false;bare=bareEta(atom);}
            else if(!atom.isEmpty())clean=false;
        }
        Integer d=exclusive(ds),t=exclusive(ts);
        if(summaryField&&clean&&distanceParts==1&&etaParts==1&&j.distance==null)j.distance=d;
        if(d!=null&&t!=null){if(j.distance==null)j.distance=d;if(j.seconds==null)j.seconds=t;if(clean&&distanceParts==1&&timeParts==1&&j.arrival==null)j.arrival=bare;}
        Matcher pair=rx("^(\\d{1,3}\\s*(?:h|hr|hrs|hours?)\\b(?:\\s*\\d{1,2}\\s*(?:m|min|mins|minutes?)\\b)?|\\d{1,4}\\s*(?:min|mins|minutes?)\\b)\\s*\\(?\\s*("+D+")\\s*\\)?(?:\\s*[·•,]\\s*(?:arrive|eta).*)?$").matcher(s);
        if(pair.matches()){
            Integer sec=duration(pair.group(1)),m=match(DIST,pair.group(2));
            if(sec!=null&&m!=null){if(j.seconds==null)j.seconds=sec;if(j.distance==null)j.distance=m;}
        }
        if(summaryField&&j.seconds==null)j.seconds=duration(s);
        return j;
    }
    private static Journey collectJourney(Fields f,List<List<String>> notificationCards,List<List<String>> screenCards){
        List<Journey> primary=new ArrayList<>(),secondary=new ArrayList<>();
        for(String x:Arrays.asList(f.sub,f.summary))primary.add(journeyLine(x,true));
        primary.add(journeyLine(f.sub+" · "+f.summary,true));
        for(String x:Arrays.asList(f.text,f.title))secondary.add(journeyLine(x,false));
        for(String x:f.expanded)secondary.add(journeyLine(x,false));
        // A small, dedicated journey-summary card can contain two independent views.
        // Never consume a card that includes a maneuver, lane, or next preview.
        for(List<List<String>> groups:Arrays.asList(notificationCards,screenCards))if(groups!=null)
            for(List<String> card:groups){
                if(card.size()<1||card.size()>6)continue;
                boolean safe=true;
                for(String x:card)if(maneuver(x)!=Maneuver.UNKNOWN||state(x)!=null||THEN.matcher(norm(x)).find()||lower(x).contains("route preview")||lower(x).contains("lane")){safe=false;break;}
                if(safe)secondary.add(journeyLine(String.join(" · ",card),false));
            }
        Journey result=new Journey();
        for(List<Journey> list:Arrays.asList(primary,secondary)){
            List<Integer> d=new ArrayList<>(),t=new ArrayList<>(),a=new ArrayList<>();
            for(Journey q:list){d.add(q.distance);t.add(q.seconds);a.add(q.arrival);}
            if(result.distance==null)result.distance=exclusive(d);
            if(result.seconds==null)result.seconds=exclusive(t);
            if(result.arrival==null)result.arrival=exclusive(a);
        }
        return result;
    }
    private static Reading status(State s,String reason){return new Reading(Snapshot.status(s,false),null,"notification",reason);}
    /** Groups must be small visible card subtrees from the Google navigation
     * screen or its custom notification. Only match the identical current
     * maneuver, never another instruction, a summary, or a then-preview. */
    public static boolean matchingCardPresent(String current,List<List<String>> cards){
        if(current==null||cards==null||identity(current).isEmpty())return false;
        String key=identity(current);
        for(List<String> card:cards){
            if(card.size()<1||card.size()>6)continue;
            boolean matched=false,unsafe=false;
            for(String x:card){
                String n=norm(x),l=lower(n);
                if(l.startsWith("then ")||THEN.matcher(n).find()||duration(n)!=null||l.contains("remaining")||l.contains("route preview")){unsafe=true;break;}
                if(maneuver(n)!=Maneuver.UNKNOWN){if(!identity(n).equals(key)){unsafe=true;break;}matched=true;}
            }
            if(matched&&!unsafe)return true;
        }
        return false;
    }
    public static Integer matchingCardDistance(String current,List<List<String>> cards){
        if(current==null||cards==null)return null;
        String key=identity(current);List<Integer> found=new ArrayList<>();
        for(List<String> card:cards){
            if(card.size()<1||card.size()>6)continue;
            boolean matches=false,unsafe=false;List<Integer> d=new ArrayList<>();
            for(String t:card){String n=norm(t),l=lower(n);if(n.isEmpty())continue;
                if(l.startsWith("then ")||THEN.matcher(n).find()||duration(n)!=null||l.contains("remaining")||l.contains("route preview")){unsafe=true;break;}
                Maneuver type=maneuver(n);
                if(type!=Maneuver.UNKNOWN){if(!identity(n).equals(key)){unsafe=true;break;}matches=true;Integer v=embedded(n);if(v!=null)d.add(v);else if(explicitNow(n))d.add(0);}
                else {Integer v=match(DIST,n);if(v!=null)d.add(v);else if(nowOnly(n))d.add(0);}
            }
            if(matches&&!unsafe){Integer v=exclusive(d);if(v!=null)found.add(v);}
        }
        return exclusive(found);
    }
    public static Reading parse(Fields f,List<List<String>> notificationCards,List<List<String>> screenCards){
        // Status in primary fields wins: do not display a turn during reroute/GPS loss.
        for(String x:Arrays.asList(f.title,f.text)){
            State st=state(x);if(st!=null&&st!=State.HEAD)return status(st,"Google Maps "+st);
        }
        List<String> candidates=new ArrayList<>(Arrays.asList(f.title,f.text));for(String x:f.expanded)candidates.add(norm(x));
        String main=null,full=null;
        for(String x:candidates){if(x.isEmpty()||lower(x).startsWith("then "))continue;if(maneuver(x)!=Maneuver.UNKNOWN||state(x)!=null){main=first(x);full=x;break;}}
        if(main==null)return status(State.WAIT,"Maps navigation notification has no supported maneuver");
        State st=state(main);if(st==State.HEAD){Heading h=heading(main);if(h==Heading.UNKNOWN)return status(State.WAIT,"Heading target unavailable");
            return new Reading(new Snapshot(State.HEAD,Maneuver.UNKNOWN,null,null,null,null,null,null,Maneuver.UNKNOWN,null,Maneuver.UNKNOWN,Circulation.UNKNOWN,h,false,false,null),main,"notification","Heading only");}
        if(st!=null)return status(st,"Google Maps "+st);
        Maneuver man=maneuver(main); if(man==Maneuver.UNKNOWN)return status(State.WAIT,"Unsupported Maps maneuver");
        Integer critical=match(DIST,f.critical),inline=embedded(main),dist=critical!=null?critical:inline;
        String source="notification";
        boolean conflict=critical!=null&&inline!=null&&!critical.equals(inline);
        // Prefer unambiguous explicit current distance; never borrow a next-turn distance.
        if(conflict)dist=null;
        if(dist==null&&critical==null&&inline==null){
            List<Integer> repeated=new ArrayList<>();for(String x:candidates)if(identity(x).equals(identity(main)))repeated.add(embedded(x));
            dist=exclusive(repeated);
            if(dist==null&&full.equals(f.title))dist=match(DIST,f.text);
            if(dist==null&&full.equals(f.text))dist=match(DIST,f.title);
            if(dist==null){dist=matchingCardDistance(main,notificationCards);if(dist!=null)source="notification card";}
            if(dist==null){dist=matchingCardDistance(main,screenCards);if(dist!=null)source="visible matching card";}
        }
        boolean now=nowOnly(f.critical)||explicitNow(main)||
            ((full.equals(f.title)&&nowOnly(f.text))||(full.equals(f.text)&&nowOnly(f.title)));
        if(now&&dist!=null&&dist>0){conflict=true;dist=null;}
        if(now&&dist==null&&!conflict)dist=0;
        boolean immediate=dist!=null&&dist==0;
        Journey journey=collectJourney(f,notificationCards,screenCards);
        Integer left=journey.distance,seconds=journey.seconds,arrival=journey.arrival;
        if(left!=null&&dist!=null&&left<dist)left=null; // a trip cannot be shorter than the confirmed next turn
        String[] two=THEN.split(full,2); Maneuver next=two.length==2?maneuver(two[1]):Maneuver.UNKNOWN;
        if(next==Maneuver.UNKNOWN)for(String x:candidates)if(lower(x).startsWith("then ")){next=maneuver(x.substring(5));break;}
        String targetRoad=roadOf(main);
        // Explicit complementary road clause from the current notification.
        if(targetRoad==null){
            String other=full.equals(f.title)?f.text:full.equals(f.text)?f.title:"";
            if(starts(lower(other),"onto","into","toward","towards")&&!THEN.matcher(other).find())targetRoad=roadOf(other);
        }
        String r=targetRoad==null?null:"To "+targetRoad;
        Matcher lm=rx("^(?:use|keep to|stay in) (?:the )?(.{1,50}? lanes?)\\s+to\\s+.+$").matcher(identity(main));String lane=lm.matches()?lm.group(1):null;
        RoundDetails rd=man==Maneuver.RB?roundDetails(main,f,notificationCards,screenCards):null;
        String e=rd!=null?rd.exit():Arrays.asList(Maneuver.EX,Maneuver.EL,Maneuver.ER,Maneuver.RP,Maneuver.RL,Maneuver.RR).contains(man)?exit(main):null;
        Snapshot s=new Snapshot(State.ACTIVE,man,dist,left,seconds,arrival,e,r,next,lane,rd==null?Maneuver.UNKNOWN:rd.shape(),rd==null?Circulation.UNKNOWN:roundCirculation(main),Heading.UNKNOWN,immediate,false,null);
        return new Reading(s,main,source,conflict?"Conflicting distance evidence":dist==null?"Maneuver present; distance not exposed":"Live Maps instruction",conflict,targetRoad);
    }
    /** Age is the source publication age, not the polling/heartbeat age. */
    public static boolean expired(Snapshot s,long age,boolean stationaryConfirmed){
        if(age<0)return true;
        if(s.state!=State.ACTIVE&&s.state!=State.HEAD)return false;
        if(s.immediate)return age>8_000;
        if(s.turnMeters==null||s.turnMeters<=100)return age>(stationaryConfirmed?30_000:12_000);
        return age>(stationaryConfirmed?120_000:60_000);
    }
}
