package com.herry.bikedashboard;
import java.util.concurrent.atomic.AtomicInteger;
public final class CloudLinkResolverTests {
    static int passed=0;
    static void check(boolean value){if(!value)throw new AssertionError("check "+(passed+1));passed++;}
    interface Trial {void run()throws Exception;}
    static void fail(String code,Trial trial)throws Exception{
        try{trial.run();throw new AssertionError("Expected "+code);}
        catch(CloudLinkResolver.Failure e){check(code.equals(e.code));}
    }
    public static void main(String[] args)throws Exception {
        String endpoint="https://script.google.com/macros/s/abcdefghijklmnop/exec";
        String token="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        String shortUrl="https://maps.app.goo.gl/TestLink123?g_st=aw";
        String full="https://www.google.com/maps/place/Fixture/@21.8,72.9,15z/data=!3d21.25!4d72.82";
        String echo="https://script.googleusercontent.com/macros/echo?user_content_key=example&lib=example";
        check(CloudLinkResolver.validEndpoint(endpoint));
        check(!CloudLinkResolver.validEndpoint(endpoint+"?evil=true"));
        check(!CloudLinkResolver.validEndpoint(endpoint.replace("script.google.com","script.google.com.evil.com")));
        check(!CloudLinkResolver.validEndpoint(endpoint.replace("/exec","/dev")));
        check(!CloudLinkResolver.validEndpoint(endpoint.replace("https","http")));
        check(CloudLinkResolver.validToken(token));
        check(!CloudLinkResolver.validToken("short"));
        check(CloudLinkResolver.isShortLink(shortUrl));
        check(!CloudLinkResolver.isShortLink(full));
        check(CloudLinkResolver.validResultUrl(echo));
        check(!CloudLinkResolver.validResultUrl("https://script.googleusercontent.com.evil.com/macros/echo?x=1"));
        check(!CloudLinkResolver.validResultUrl("https://accounts.google.com/signin"));
        check(!CloudLinkResolver.validResultUrl("https://script.googleusercontent.com/other?x=1"));
        AtomicInteger calls=new AtomicInteger();
        var result=CloudLinkResolver.resolve(endpoint,token,shortUrl,(url,body)->{
            if(calls.incrementAndGet()==1){
                check(url.equals(endpoint));check(body.startsWith("token="+token+"&link="));
                check(body.contains("%3F"));return new CloudLinkResolver.Reply(302,echo,null);
            }
            check(url.equals(echo));check(body==null); // no token in redirected request
            return new CloudLinkResolver.Reply(200,null,"RIDEIT1\nOK\n"+full);
        });
        check(calls.get()==2);check(result.url.equals(full));check(result.destination.query.equals("geo:21.25,72.82"));
        check(CloudLinkResolver.parseReply("RIDEIT1\nOK\nhttps://www.google.com/maps/@21.8,72.9,15z").destination==null);
        fail("BAD_RESPONSE",()->CloudLinkResolver.parseReply("<html>sign in</html>"));
        fail("BAD_EXPANDED_URL",()->CloudLinkResolver.parseReply("RIDEIT1\nOK\nhttps://evil.example/place"));
        fail("BAD_EXPANDED_URL",()->CloudLinkResolver.parseReply("RIDEIT1\nOK\n"+shortUrl));
        fail("UNAUTHORIZED",()->CloudLinkResolver.parseReply("RIDEIT1\nERR\nUNAUTHORIZED"));
        fail("DEPLOYMENT_REDIRECT",()->CloudLinkResolver.resolve(endpoint,token,shortUrl,(u,b)->new CloudLinkResolver.Reply(302,"https://evil.example",null)));
        fail("HTTP_403",()->CloudLinkResolver.resolve(endpoint,token,shortUrl,(u,b)->new CloudLinkResolver.Reply(403,null,null)));
        fail("CONFIG_INVALID",()->CloudLinkResolver.resolve(endpoint,"bad",shortUrl,(u,b)->{throw new AssertionError("network used");}));
        fail("SHORT_LINK_REQUIRED",()->CloudLinkResolver.resolve(endpoint,token,full,(u,b)->{throw new AssertionError("network used");}));
        System.out.println("PASS "+passed+" cloud resolver checks (transport redirect, private token, pin validation, failures).");
    }
}
