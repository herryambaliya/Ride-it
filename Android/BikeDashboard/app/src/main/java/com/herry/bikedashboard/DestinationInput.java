package com.herry.bikedashboard;

import java.math.BigDecimal;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.function.Consumer;
import java.util.concurrent.TimeUnit;
import java.net.URI;
import java.net.URLDecoder;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Imports user-selected exact destinations, never a camera center or origin. */
public final class DestinationInput {
    private DestinationInput() {}
    private static final String NUMBER="[+-]?(?:[0-9]{1,3}(?:\\.[0-9]+)?|\\.[0-9]+)";
    private static final Pattern COORDS=Pattern.compile(
        "^(?:geo:)?\\s*("+NUMBER+")\\s*,\\s*("+NUMBER+")$",Pattern.CASE_INSENSITIVE);
    private static final Pattern PIN=Pattern.compile("!3d("+NUMBER+")!4d("+NUMBER+")(?=!|$)");
    private static final Pattern HTTPS=Pattern.compile("https://[^\\s<>\\\"']+",Pattern.CASE_INSENSITIVE);
    private static final int MAX=4096, MAX_REDIRECTS=4;

    public static final class Result {
        public final String query;
        public final boolean coordinates;
        public final double latitude, longitude;
        Result(String query,boolean coordinates,double latitude,double longitude){
            this.query=query;this.coordinates=coordinates;this.latitude=latitude;this.longitude=longitude;
        }
    }

    private static Result point(String input) {
        if(input==null)return null;
        String clean=input.trim();
        if(clean.regionMatches(true,0,"loc:",0,4))clean=clean.substring(4).trim();
        Matcher m=COORDS.matcher(clean);
        if(!m.matches())return null;
        try {
            double lat=Double.parseDouble(m.group(1)),lon=Double.parseDouble(m.group(2));
            if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(lat)>90||Math.abs(lon)>180)return null;
            return new Result("geo:"+BigDecimal.valueOf(lat).stripTrailingZeros().toPlainString()+","+
                BigDecimal.valueOf(lon).stripTrailingZeros().toPlainString(),true,lat,lon);
        }catch(NumberFormatException e){return null;}
    }

    // OsmAnd's Share menu emits an explicit pin URL. Its #zoom/lat/lon
    // fragment is a viewport, not a destination.
    private static Result osmandPin(String link) {
        try {
            URI u=URI.create(link);
            if(!"https".equalsIgnoreCase(u.getScheme())||
                !"osmand.net".equalsIgnoreCase(u.getHost())||
                u.getRawUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443)||
                !"/map".equals(u.getPath())||u.getRawQuery()==null)return null;
            Result result=null;
            for(String pair:u.getRawQuery().split("&")){
                String[] kv=pair.split("=",2);
                if(!"pin".equals(decode(kv[0])))continue;
                if(kv.length!=2)return null;
                Result candidate=point(decode(kv[1]));
                if(candidate==null||(result!=null&&!same(result,candidate)))return null;
                result=candidate;
            }
            return result;
        }catch(Exception e){return null;}
    }

    // Android geo share: only explicit coordinates, no text geocoding or
    // implicit camera center. A q= coordinate is authoritative for geo:0,0.
    private static Result geoPin(String input) {
        try {
            String clean=input.trim();
            if(!clean.regionMatches(true,0,"geo:",0,4))return null;
            int q=clean.indexOf('?');
            if(q<0)return point(clean);
            Result base=point(clean.substring(0,q));
            if(base==null)return null;
            Result target=null;
            boolean sawQuery=false;
            for(String pair:clean.substring(q+1).split("&")){
                String[] kv=pair.split("=",2);
                if(!"q".equals(decode(kv[0])))continue;
                if(kv.length!=2||sawQuery)return null;
                sawQuery=true;
                String value=decode(kv[1]).trim();
                // RFC-style label after an exact pin, e.g. 21.25,72.82(Cafe).
                int label=value.indexOf('(');
                if(label>=0&&value.endsWith(")"))value=value.substring(0,label).trim();
                target=point(value);
                if(target==null)return null;
            }
            if(target!=null){
                if((base.latitude!=0||base.longitude!=0)&&!same(base,target))return null;
                return target;
            }
            return base.latitude!=0||base.longitude!=0?base:null;
        }catch(Exception e){return null;}
    }

    public static Result parse(String input) {
        if(input==null||input.length()>MAX)return null;
        Result p=point(input);
        if(p!=null)return p;
        Matcher links=HTTPS.matcher(input.trim());
        String found=null;
        Result localPin=null;
        while(links.find()){
            String link=links.group().replaceFirst("[),.;\\]}]+$","");
            Result osm=osmandPin(link);
            if(osm!=null){
                if(localPin!=null&&!same(localPin,osm))return null;
                localPin=osm;
            }
            if(!allowed(link))continue;
            if(found!=null&&!found.equals(link))return null;
            found=link;
        }
        // Prefer explicit OsmAnd share pin over its secondary rounded geo URI.
        // Never mix an OsmAnd pin with a separate Google destination.
        if(localPin!=null)return found==null?localPin:null;
        if(found!=null){
            Result exact=exactFromUrl(found);
            return exact!=null?exact:new Result(found,false,Double.NaN,Double.NaN);
        }
        // OsmAnd can share a geo URI on its own, or on a labelled line.
        Matcher geo=Pattern.compile("(?im)(?:^|\\s)(geo:[^\\r\\n]+)").matcher(input);
        Result geoResult=null;
        while(geo.find()){
            Result candidate=geoPin(geo.group(1));
            if(candidate==null||(geoResult!=null&&!same(geoResult,candidate)))return null;
            geoResult=candidate;
        }
        return geoResult;
    }
    static boolean allowed(String link){
        if(link==null||link.length()>MAX)return false;
        try {
            URI u=URI.create(link);
            if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||
                    u.getRawUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return false;
            String host=u.getHost().toLowerCase(Locale.ROOT);
            String path=u.getRawPath()==null?"":u.getRawPath();
            if(host.equals("maps.app.goo.gl"))return path.length()>1;
            if(host.equals("goo.gl"))return path.startsWith("/maps/");
            if(host.equals("maps.google.com")||host.equals("maps.google.co.in"))
                return path.equals("/")||path.isEmpty()||path.equals("/maps")||path.startsWith("/maps/");
            if(host.equals("www.google.com")||host.equals("google.com")||
                    host.equals("www.google.co.in")||host.equals("google.co.in"))
                return path.equals("/maps")||path.startsWith("/maps/");
            return false;
        } catch(IllegalArgumentException e){return false;}
    }
    private static boolean shortLink(URI uri){
        String h=uri.getHost().toLowerCase(Locale.ROOT);
        return h.equals("maps.app.goo.gl")||h.equals("goo.gl");
    }
    private static String decode(String s) throws Exception{
        return URLDecoder.decode(s,"UTF-8");
    }
    private static boolean same(Result a,Result b){
        return a.latitude==b.latitude&&a.longitude==b.longitude;
    }

    // Google Maps route links can encode ordered waypoints in length-delimited
    // data= groups. Parse the group boundaries: the origin's pin must NEVER
    // be mistaken for the destination's pin.
    private static final Pattern FIELD=Pattern.compile("([0-9]+)([a-zA-Z])(.*)");
    private static final class Field {
        final int id; final char type; final String value;
        final List<Field> children=new ArrayList<>();
        Field(int id,char type,String value){this.id=id;this.type=type;this.value=value;}
        boolean group(int number){return id==number&&type=='m';}
    }
    private static List<Field> fields(String[] tokens,int start,int end,int depth){
        if(depth>12||start<0||end>tokens.length||start>end)throw new IllegalArgumentException();
        List<Field> out=new ArrayList<>();
        for(int i=start;i<end;){
            Matcher m=FIELD.matcher(tokens[i++]);
            if(!m.matches())throw new IllegalArgumentException();
            Field field=new Field(Integer.parseInt(m.group(1)),m.group(2).charAt(0),m.group(3));
            if(field.type=='m'){
                if(!field.value.matches("[0-9]+"))throw new IllegalArgumentException();
                int count=Integer.parseInt(field.value);
                if(count>end-i)throw new IllegalArgumentException();
                field.children.addAll(fields(tokens,i,i+count,depth+1));
                i+=count;
            }
            out.add(field);
        }
        return out;
    }
    private static List<Field> groups(List<Field> fs,int id){
        List<Field> out=new ArrayList<>();
        for(Field f:fs)if(f.group(id))out.add(f);
        return out;
    }
    private static void findWaypointPins(Field f,List<Result> out){
        if(f.group(8)&&f.children.size()==2){
            Field a=f.children.get(0),b=f.children.get(1);
            if(a.id==3&&a.type=='d'&&b.id==4&&b.type=='d'){
                Result pin=point(a.value+","+b.value);
                if(pin==null)throw new IllegalArgumentException();
                out.add(pin);
            }
        }
        for(Field child:f.children)findWaypointPins(child,out);
    }
    private static Result routeDataPin(String data){
        if(data==null||!data.startsWith("!"))return null;
        String[] tokens=data.substring(1).split("!",-1);
        if(tokens.length>256)return null;
        List<Field> roots=fields(tokens,0,tokens.length,0);
        // Observed two-waypoint form: !4m...!4m...!1m<origin>!1m<destination>...
        // Restrict the selection to the second direct waypoint group.
        List<Field> candidates=new ArrayList<>();
        for(Field outer:groups(roots,4)){
            for(Field route:groups(outer.children,4)){
                List<Field> waypoints=groups(route.children,1);
                if(waypoints.size()==2)candidates.add(waypoints.get(1));
                else if(waypoints.size()>2)return null;
            }
        }
        if(candidates.size()!=1)return null;
        List<Result> pins=new ArrayList<>();
        findWaypointPins(candidates.get(0),pins);
        if(pins.isEmpty())return null;
        Result pin=pins.get(0);
        for(Result other:pins)if(!same(pin,other))return null;
        return pin;
    }
    private static Result routePathPin(URI uri) throws Exception {
        String raw=uri.getRawPath();
        if(raw==null||!raw.startsWith("/maps/dir/"))return null;
        String[] segments=raw.substring("/maps/dir/".length()).split("/",-1);
        List<String> stops=new ArrayList<>();
        String data=null;
        boolean suffix=false;
        for(int i=0;i<segments.length;i++){
            String segment=decode(segments[i]);
            if(segment.startsWith("data=")){
                if(data!=null)return null;
                data=segment.substring(5);
                suffix=true;
            }else if(segment.startsWith("@")){
                suffix=true; // viewport: never a destination
            }else if(segment.isEmpty()&&i==segments.length-1){
                continue;
            }else{
                if(suffix)return null;
                stops.add(segment);
            }
        }
        // Multi-stop routes are intentionally not imported as a single pin.
        if(stops.size()!=2||stops.get(1).trim().isEmpty())return null;
        Result explicit=point(stops.get(1));
        Result encoded=null;
        if(data!=null){
            try{encoded=routeDataPin(data);}catch(IllegalArgumentException e){return null;}
        }
        if(explicit!=null&&encoded!=null&&!same(explicit,encoded))return null;
        return explicit!=null?explicit:encoded;
    }

    // Explicit destination/search coordinates, place pins, or verified route endpoints.
    // Never infer an exact destination from @lat,lon, ll, origin, or a route viewport.
    static Result exactFromUrl(String link) {
        if(!allowed(link))return null;
        try {
            URI uri=URI.create(link);
            if(shortLink(uri))return null;
            String path=uri.getPath()==null?"":uri.getPath();
            boolean directions=path.equals("/maps/dir")||path.startsWith("/maps/dir/");
            String rawQuery=uri.getRawQuery();
            Result result=null;
            boolean hasDestinationKey=false;
            if(rawQuery!=null){
                for(String part:rawQuery.split("&")){
                    String[] pair=part.split("=",2);
                    if(pair.length!=2)continue;
                    String key=decode(pair[0]).toLowerCase(Locale.ROOT);
                    if(key.equals("destination")||key.equals("daddr"))hasDestinationKey=true;
                }
                for(String part:rawQuery.split("&")){
                    String[] pair=part.split("=",2);
                    if(pair.length!=2)continue;
                    String key=decode(pair[0]).toLowerCase(Locale.ROOT);
                    boolean useDestination=hasDestinationKey||directions;
                    if(useDestination?!(key.equals("destination")||key.equals("daddr"))
                        :!(key.equals("q")||key.equals("query")))continue;
                    Result p=point(decode(pair[1]));
                    if(p==null)continue;
                    if(result!=null&&!same(result,p))return null;
                    result=p;
                }
            }
            if(hasDestinationKey)return result;
            if(directions)return routePathPin(uri);
            for(String prefix:new String[]{"/maps/place/","/maps/search/"}){
                if(!path.startsWith(prefix))continue;
                Result p=point(path.substring(prefix.length()).split("/",2)[0]);
                if(p!=null){
                    if(result!=null&&!same(result,p))return null;
                    result=p;
                }
            }
            if(path.startsWith("/maps/place/")){
                Matcher m=PIN.matcher(path);
                while(m.find()){
                    Result p=point(m.group(1)+","+m.group(2));
                    if(p==null||result!=null&&!same(result,p))return null;
                    result=p;
                }
            }
            return result;
        }catch(Exception e){return null;}
    }
    /** Internal SDK route-preview URI, not a browser request.
     * No origin or auto-start parameter: OsmAnd uses current location and previews.
     */
    public static String routePreviewUri(Result destination){
        if(destination==null||!destination.coordinates)return null;
        Result checked=point(destination.query);
        if(checked==null||!same(checked,destination))return null;
        return "https://osmand.net/map/navigate?end="+checked.query.substring(4)
            +"&profile=motorcycle";
    }

    interface RedirectLookup { String next(URI uri) throws Exception; }

    public static final class Resolution {
        public final Result destination;
        public final String status;
        public final int redirects;
        public final String expandedUrl;
        Resolution(Result destination,String status,int redirects){
            this(destination,status,redirects,null);
        }
        Resolution(Result destination,String status,int redirects,String expandedUrl){
            this.destination=destination;this.status=status;this.redirects=redirects;
            this.expandedUrl=expandedUrl;
        }
    }
    // Runs on an I/O worker. Only HTTP redirects on allowlisted Maps URLs.
    // No HTML scraping, opaque identifiers, guessed camera coordinates or API key.
    public static Resolution resolveDetailed(Result input) throws Exception {
        return resolveWithTrace(input,ignored -> {});
    }
    public static Result resolve(Result input) throws Exception {
        return resolveDetailed(input).destination;
    }
    static Result resolve(Result input,RedirectLookup lookup) throws Exception{
        return resolveDetailed(input,lookup).destination;
    }
    static Resolution resolveDetailed(Result input,RedirectLookup lookup) throws Exception{
        if(input==null)return new Resolution(null,"INVALID_INPUT",0);
        if(input.coordinates)return new Resolution(input,"EXACT_COORDINATES",0);
        String link=input.query;
        java.util.HashSet<String> seen=new java.util.HashSet<>();
        for(int i=0;i<=MAX_REDIRECTS;i++){
            if(!allowed(link))return new Resolution(null,"UNSUPPORTED_REDIRECT",i);
            if(!seen.add(link))return new Resolution(null,"REDIRECT_LOOP",i);
            Result p=exactFromUrl(link);
            if(p!=null)return new Resolution(p,"EXACT_COORDINATES",i);
            URI u=URI.create(link);
            // A named place with opaque feature ID needs the user-visible Maps page.
            // Do not waste the transport deadline fetching its HTML.
            if(u.getPath()!=null&&u.getPath().startsWith("/maps/place/")&&
                u.getPath().matches("(?s).*!1s0x[0-9a-fA-F]{1,16}:0x[0-9a-fA-F]{1,16}(?:!.*|$)"))
                return new Resolution(null,"PLACE_PAGE_REQUIRED",i,link);
            if(i==MAX_REDIRECTS)return new Resolution(null,"REDIRECT_LIMIT",i);
            // An allowlisted long Maps URL can itself redirect to another Maps
            // URL. Only follow actual redirect headers; never fetch page content.
            String location=lookup.next(u);
            if(location==null||location.trim().isEmpty())
                return new Resolution(null,"NO_EXACT_COORDINATES",i);
            try {
                link=u.resolve(location.trim().replace(" ","%20")).toString();
            }catch(IllegalArgumentException e){
                return new Resolution(null,"MALFORMED_REDIRECT",i);
            }
        }
        return new Resolution(null,"REDIRECT_LIMIT",MAX_REDIRECTS);
    }
    public static final class HttpStatusException extends IOException {
        private static final long serialVersionUID=1L;
        public final int statusCode;
        HttpStatusException(int statusCode){super("HTTP "+statusCode);this.statusCode=statusCode;}
    }
    /** Retry bounded transport failures, not opaque place identifiers. Trace
     * host/phase only, never the short token, URL, coordinates or route. */
    public static Resolution resolveWithTrace(Result input, Consumer<String> trace) throws Exception {
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(40);
        return resolveDetailed(input, uri -> redirectWithRetry(uri, deadline, trace,
            u -> (HttpURLConnection)u.toURL().openConnection()));
    }

    public static final class LinkTransportException extends IOException {
        private static final long serialVersionUID=1L;
        public final String kind, host, phase;
        LinkTransportException(String kind,String host,String phase,Exception cause){
            super(kind+" at "+host+" ("+phase+")",cause);
            this.kind=kind;this.host=host;this.phase=phase;
        }
    }

    private static int waitMs(long deadline,int limit,URI uri,String phase) throws LinkTransportException {
        long millis=TimeUnit.NANOSECONDS.toMillis(deadline-System.nanoTime());
        if(millis<=0)throw new LinkTransportException("DEADLINE",uri.getHost(),phase,null);
        return (int)Math.max(1,Math.min(millis,limit));
    }

    // Separate the failed request stage and give a slow cellular connection a
    // second attempt. The caller keeps the coordinate path available regardless.
    interface ConnectionFactory { HttpURLConnection open(URI uri) throws IOException; }
    static String redirectWithRetry(URI uri,long deadline,Consumer<String> trace,ConnectionFactory connections) throws Exception {
        for(int attempt=1;attempt<=2;attempt++){
            String phase="CONNECT";
            HttpURLConnection c=null;
            try {
                c=connections.open(uri);
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(waitMs(deadline,attempt==1?8000:10000,uri,phase));
                c.setReadTimeout(waitMs(deadline,attempt==1?10000:14000,uri,phase));
                c.setRequestMethod("GET");
                c.setUseCaches(false);
                c.setRequestProperty("Accept","text/html,application/xhtml+xml,*/*;q=0.8");
                trace.accept("LINK_REQUEST host="+uri.getHost()+" attempt="+attempt);
                c.connect();
                phase="READ_HEADERS";
                c.setReadTimeout(waitMs(deadline,attempt==1?10000:14000,uri,phase));
                int status=c.getResponseCode();
                trace.accept("LINK_RESPONSE host="+uri.getHost()+" http="+status+" attempt="+attempt);
                if(status==301||status==302||status==303||status==307||status==308)
                    return c.getHeaderField("Location");
                if(status>=500&&status<=599&&attempt==1)continue;
                if(status>=400)throw new HttpStatusException(status);
                return null;
            } catch(SocketTimeoutException e) {
                trace.accept("LINK_TIMEOUT host="+uri.getHost()+" phase="+phase+" attempt="+attempt);
                if(attempt==2 || deadline-System.nanoTime()<=0)
                    throw new LinkTransportException("TIMEOUT",uri.getHost(),phase,e);
            } catch(UnknownHostException e) {
                trace.accept("LINK_DNS host="+uri.getHost()+" attempt="+attempt);
                if(attempt==2 || deadline-System.nanoTime()<=0)
                    throw new LinkTransportException("DNS",uri.getHost(),phase,e);
            } finally {
                if(c!=null)c.disconnect();
            }
        }
        throw new LinkTransportException("UNAVAILABLE",uri.getHost(),"REQUEST",null);
    }
}
