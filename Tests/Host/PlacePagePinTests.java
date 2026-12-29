package com.herry.bikedashboard;
public final class PlacePagePinTests {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("case "+count);}
    public static void main(String[] args)throws Exception {
        // Synthetic regression fixture matching the tested opaque feature-ID format.
        String from="https://www.google.com/maps/place/Example+Public+Place/data=!4m2!3m1!1s0xabc1234567890123:0xdef1234567890123!18m1!1e1";
        // Same feature ID, explicit coordinates and a different viewport.
        String loaded="https://www.google.com/maps/place/Example+Public+Place/@21.0127890,72.0127890,17z/data=!3m1!4b1!4m6!3m5!1s0xabc1234567890123:0xdef1234567890123!8m2!3d21.0123456!4d72.0123456!16s%2Fg%2Fexample";
        check(DestinationInput.exactFromUrl(from)==null);
        check(PlacePagePin.startLink(from+"?utm_source=fixture").equals(from));
        check(PlacePagePin.match(from,from)==null);
        check(PlacePagePin.match(from,loaded).query.equals("geo:21.0123456,72.0123456"));
        check(PlacePagePin.match(from,loaded+"?entry=ttu").query.equals("geo:21.0123456,72.0123456"));
        check(PlacePagePin.match(from,loaded.replace("!8m2!3d21.0123456!4d72.0123456",""))==null);
        check(PlacePagePin.match(from,loaded.replace("0xdef1234567890123","0x1234"))==null);
        check(PlacePagePin.match(from,loaded.replace("www.google.com","www.google.com.evil.example"))==null);
        check(PlacePagePin.match(from,loaded.replace("https:","http:"))==null);
        check(PlacePagePin.match(from,loaded.replace("21.0123456","91.1"))==null);
        check(PlacePagePin.match(from,loaded+"!3d21.1!4d72.1")==null);
        check(PlacePagePin.match(from,loaded+"?q=21.1,72.1")==null); // malformed noncanonical pin
        check(PlacePagePin.startLink("https://www.google.com/maps/@21.1,72.1,17z")==null);
        check(PlacePagePin.startLink("https://www.google.com/maps/place/Foo/data=!1s0xa:0xb!1s0xc:0xd")==null);
        check(PlacePagePin.match(from,null)==null);
        var expanded=CloudLinkResolver.parseReply("RIDEIT1\nOK\n"+from);
        check(expanded.destination==null);
        check(PlacePagePin.match(expanded.url,loaded).query.equals("geo:21.0123456,72.0123456"));
        var shortLink=DestinationInput.parse("https://maps.app.goo.gl/Fixture");
        var direct=DestinationInput.resolveDetailed(shortLink,u->{
            if(!u.getHost().equals("maps.app.goo.gl"))throw new AssertionError("Fetched long place");
            return from;
        });
        check(direct.status.equals("PLACE_PAGE_REQUIRED"));
        check(direct.expandedUrl.equals(from));
        check(PlacePagePin.match(direct.expandedUrl,loaded).query.equals("geo:21.0123456,72.0123456"));
        System.out.println("PASS "+count+" place URL regression checks, including canonical browser URL format, cloud reply, mismatched feature ID and viewport rejection.");
    }
}
