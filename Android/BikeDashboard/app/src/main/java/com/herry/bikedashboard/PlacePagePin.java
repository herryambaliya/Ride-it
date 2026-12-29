package com.herry.bikedashboard;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Imports an explicit pin from the user-visible Maps URL, not page content.
 * Match the original feature ID before using a browser-added coordinate pair. */
public final class PlacePagePin {
    private PlacePagePin() {}
    private static final String FEATURE = "0x[0-9a-fA-F]{1,16}:0x[0-9a-fA-F]{1,16}";
    private static final Pattern ID = Pattern.compile("!1s(" + FEATURE + ")(?=!|$)");
    private static final Pattern PIN = Pattern.compile(
        "!1s(" + FEATURE + ")!8m2!3d([+-]?[0-9]{1,3}(?:\\.[0-9]+)?)!4d([+-]?[0-9]{1,3}(?:\\.[0-9]+)?)(?=!|$)");

    private static URI place(String url) {
        if (!DestinationInput.allowed(url)) return null;
        try {
            URI u = URI.create(url);
            String p = u.getPath();
            return p != null && p.startsWith("/maps/place/") ? u : null;
        } catch (Exception e) { return null; }
    }

    private static String identity(URI u) {
        if (u == null) return null;
        Matcher m = ID.matcher(u.getPath());
        String id = null;
        while (m.find()) {
            String next = m.group(1).toLowerCase(Locale.ROOT);
            if (id != null && !id.equals(next)) return null;
            id = next;
        }
        return id;
    }

    /** Remove share tracking parameters. The place path already contains its identity. */
    public static String startLink(String url) {
        URI u = place(url);
        if (identity(u) == null) return null;
        return "https://" + u.getHost() + u.getRawPath();
    }

    /** Only accept the explicit !3d / !4d attached to the same feature ID.
     * Do not accept a camera centre, a different place, or conflicting pins. */
    public static DestinationInput.Result match(String original, String observed) {
        if (original == null || observed == null) return null;
        String requested = identity(place(original));
        URI u = place(observed);
        if (requested == null || !requested.equals(identity(u))) return null;
        Matcher m = PIN.matcher(u.getPath());
        DestinationInput.Result found = null;
        while (m.find()) {
            if (!requested.equals(m.group(1).toLowerCase(Locale.ROOT))) return null;
            DestinationInput.Result p = DestinationInput.parse(m.group(2) + "," + m.group(3));
            if (p == null || !p.coordinates) return null;
            if (found != null && (found.latitude != p.latitude || found.longitude != p.longitude)) return null;
            found = p;
        }
        DestinationInput.Result exact = DestinationInput.exactFromUrl(observed);
        return found != null && exact != null && found.latitude == exact.latitude &&
            found.longitude == exact.longitude ? found : null;
    }
}
