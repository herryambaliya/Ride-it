package com.herry.bikedashboard;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/** No network: test the existing redirect and exact-coordinate pipeline
 * used by both OsmAnd and the Valhalla panel. */
public final class DestinationLinkTests {
    private static int count;
    static void eq(Object actual,Object expected) {
        count++;
        if(!Objects.equals(actual,expected))throw new AssertionError("Expected "+expected+", got "+actual);
    }
    public static void main(String[] args)throws Exception {
        AtomicInteger calls=new AtomicInteger();
        var direct=DestinationInput.resolveDetailed(DestinationInput.parse("https://www.google.com/maps/dir/?api=1&origin=21.0,72.0&destination=21.25,72.82"),uri->{calls.incrementAndGet();return null;});
        eq(direct.destination.query,"geo:21.25,72.82");eq(calls.get(),0);
        var shortLink=DestinationInput.parse("Shared location https://maps.app.goo.gl/fixture");
        var expanded=DestinationInput.resolveDetailed(shortLink,uri->{calls.incrementAndGet();return "https://www.google.com/maps/place/Example/@21.8,72.9,15z/data=!3d21.25!4d72.82";});
        eq(expanded.destination.query,"geo:21.25,72.82");eq(expanded.redirects,1);eq(calls.get(),1);
        eq(DestinationInput.resolveDetailed(shortLink,uri->null).destination,null);
        eq(DestinationInput.resolveDetailed(shortLink,uri->"https://example.com/maps?q=21.25,72.82").status,"UNSUPPORTED_REDIRECT");
        eq(DestinationInput.exactFromUrl("https://www.google.com/maps/@21.8,72.9,15z"),null);
        eq(DestinationInput.exactFromUrl("https://www.google.com/maps/dir/?api=1&origin=21.0,72.0&destination=Some+Place"),null);
        eq(DestinationInput.parse("21.25, 72.82").query,"geo:21.25,72.82");
        eq(DestinationInput.parse("123, 72"),null);
        eq(DestinationInput.parse("https://www.google.com/maps?q=21.25,72.82").query,"geo:21.25,72.82");
        eq(DestinationInput.parse("https://osmand.net/map?pin=21.25,72.82#14/21.8/72.9").query,"geo:21.25,72.82");
        eq(DestinationInput.parse("Example\nLocation: geo:21.25000,72.82000?z=17\nhttps://osmand.net/map?pin=21.25,72.82#17/21.25/72.82").query,"geo:21.25,72.82");
        eq(DestinationInput.parse("https://osmand.net/map#17/21.8/72.9"),null);
        eq(DestinationInput.parse("https://osmand.net/map?pin=21.25,72.82&pin=21.5,72.9"),null);
        eq(DestinationInput.parse("https://osmand.net.evil.example/map?pin=21.25,72.82"),null);
        eq(DestinationInput.parse("geo:0,0?q=21.25%2C72.82%28Cafe%29").query,"geo:21.25,72.82");
        eq(DestinationInput.parse("Location: geo:21.25,72.82?z=14").query,"geo:21.25,72.82");
        eq(DestinationInput.parse("geo:0,0?q=Some+Cafe"),null);
        eq(DestinationInput.parse("geo:21.25,72.82?q=21.5,72.9"),null);
        eq(DestinationInput.parse("https://osmand.net/map?pin=21.25,72.82 https://maps.app.goo.gl/fixture"),null);
        System.out.println("PASS "+count+" destination-link assertions (explicit pin, redirect simulation, origin/camera rejection, unsupported host).");
    }
}
