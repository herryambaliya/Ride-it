package com.herry.bikedashboard;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Optional owner-configured Apps Script resolver; no GPS, no other external hosts. */
public final class CloudLinkResolver {
    private CloudLinkResolver() {}
    static final int MAX_RESPONSE=8192;
    public static boolean validEndpoint(String endpoint) {
        return endpoint!=null&&endpoint.matches("https://script\\.google\\.com/macros/s/[A-Za-z0-9_-]{10,250}/exec");
    }
    public static boolean validToken(String token) {
        return token!=null&&token.matches("[A-Za-z0-9_-]{32,128}");
    }
    public static boolean isShortLink(String link) {
        if(!DestinationInput.allowed(link))return false;
        String host=URI.create(link).getHost().toLowerCase(Locale.ROOT);
        return host.equals("maps.app.goo.gl")||host.equals("goo.gl");
    }
    static boolean validResultUrl(String url) {
        try {
            URI u=URI.create(url);
            return "https".equals(u.getScheme())&&"script.googleusercontent.com".equals(u.getHost())
                &&u.getRawUserInfo()==null&&u.getPort()==-1&&"/macros/echo".equals(u.getRawPath())
                &&u.getRawQuery()!=null&&u.getRawFragment()==null;
        }catch(Exception e){return false;}
    }
    public static final class Failure extends IOException {
        private static final long serialVersionUID=1L;
        public final String code;
        Failure(String code){super(code);this.code=code;}
    }
    public static final class Expanded {
        public final String url;
        public final DestinationInput.Result destination;
        Expanded(String url,DestinationInput.Result destination){this.url=url;this.destination=destination;}
    }
    static Expanded parseReply(String reply)throws Failure {
        String[] lines=reply.replace("\r\n","\n").split("\n",-1);
        if(lines.length==4&&lines[3].isEmpty())lines=java.util.Arrays.copyOf(lines,3);
        if(lines.length!=3||!"RIDEIT1".equals(lines[0]))throw new Failure("BAD_RESPONSE");
        if("ERR".equals(lines[1])){
            String c=lines[2];
            if(!c.matches("[A-Z0-9_]{1,40}"))c="SERVER_ERROR";
            throw new Failure(c);
        }
        String longUrl=lines[2];
        if(!"OK".equals(lines[1])||!DestinationInput.allowed(longUrl)||isShortLink(longUrl))
            throw new Failure("BAD_EXPANDED_URL");
        DestinationInput.Result result=DestinationInput.exactFromUrl(longUrl);
        return new Expanded(longUrl,result);
    }
    interface Transport {
        Reply request(String url,String body)throws IOException;
    }
    static final class Reply {
        final int status;
        final String location,body;
        Reply(int status,String location,String body){this.status=status;this.location=location;this.body=body;}
    }
    static Expanded resolve(String endpoint,String token,String link,Transport transport)throws IOException {
        if(!validEndpoint(endpoint)||!validToken(token))throw new Failure("CONFIG_INVALID");
        if(!isShortLink(link))throw new Failure("SHORT_LINK_REQUIRED");
        String body="token="+URLEncoder.encode(token,StandardCharsets.UTF_8.name())+
            "&link="+URLEncoder.encode(link,StandardCharsets.UTF_8.name());
        Reply reply=transport.request(endpoint,body);
        // Apps Script ContentService returns a one-time result URL. Follow
        // only Google's known content host and switch to GET; never resend token.
        if(reply.status==302||reply.status==303){
            if(!validResultUrl(reply.location))throw new Failure("DEPLOYMENT_REDIRECT");
            reply=transport.request(reply.location,null);
        }
        if(reply.status!=200)throw new Failure("HTTP_"+reply.status);
        return parseReply(reply.body==null?"":reply.body);
    }
    public static Expanded resolve(String endpoint,String token,String link)throws IOException {
        return resolve(endpoint,token,link,CloudLinkResolver::request);
    }
    private static Reply request(String url,String body)throws IOException {
        HttpURLConnection c=(HttpURLConnection)URI.create(url).toURL().openConnection();
        try {
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(10000);
            c.setReadTimeout(15000);
            c.setRequestProperty("Accept","text/plain");
            if(body!=null){
                byte[] b=body.getBytes(StandardCharsets.UTF_8);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8");
                c.setFixedLengthStreamingMode(b.length);
                try(java.io.OutputStream out=c.getOutputStream()){out.write(b);}
            }
            int status=c.getResponseCode();
            if(status!=200)return new Reply(status,c.getHeaderField("Location"),null);
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){
                byte[] buf=new byte[1024]; int n;
                while((n=in.read(buf))!=-1){
                    if(out.size()+n>MAX_RESPONSE)throw new Failure("RESPONSE_TOO_LARGE");
                    out.write(buf,0,n);
                }
            }
            return new Reply(status,null,new String(out.toByteArray(),StandardCharsets.UTF_8));
        }finally{c.disconnect();}
    }
}
