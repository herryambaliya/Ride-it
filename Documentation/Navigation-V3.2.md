# Ride-it V3.2 — navigation completion candidate

Baseline: v3.1-ridefix (live-tested by Herry). No new MCU, display, BLE UUID, Android dependency or API key. The sketch folder name stays unchanged to avoid duplicating Arduino sketches.

## Provider behavior
* Google mode: Google Maps navigation notifications and optional matching visible cards supply maneuver and journey values. Offline OSM road context is a **road-only** view, not Google's selected route. Google mode does not show the dedicated Route page.
* OsmAnd mode: the project's existing embedded routing engine supplies the actual current route, next turn, remaining distance/time and route geometry. An active, matched route position is needed. The route page exists only when at least one nonzero visible route segment is available, not during a synthetic test, route preview/reroute, loss of BLE/navigation updates or after cancellation.
* Mappls is not integrated. It offers useful independent routing APIs, but an independently computed route cannot be treated as Google's route. Adding a provider would add authentication, testing and terms review without solving access to the route selected in the separate Google Maps app.

## OLED pages
Existing automatic navigation screen: turn glyph + distance + minimal local context (when available). Large maneuver arrow if no geometry. With OsmAnd, route segments are thick and can be combined with matching thin road context.

Optional Route page: between ROAD and SPEED. The only geometry on this page is the **actual upcoming OsmAnd route**, using a matched projection and route vertices. Short press Next/Previous to reach it. The solid point marks the matched position, not phone compass. R UP means the planned route's direction, N UP means north-up. At 6 m/px, its 34-pixel-high viewport shows approximately 156 m ahead in route-up mode, with additional lateral space; useful for approaching junctions, not a full route overview. Geometry is clipped, capped to 12 segments, and may not contain distant turns. LEFT is the engine's remaining journey distance. Google mode, no geometry, synthetic test and inactive state skip this page in both directions. If geometry disappears while on the page, return to Navigation automatically.

## Stationary Google behavior
A verified stop requires two or more distinct fresh GPS time samples spanning at least 2 seconds, with low speed and acceptable accuracy. Extended hold is bounded to 5 minutes from source evidence; never preserve a live distance, ETA, remaining distance, NEAR or NOW after expiry. An old maneuver is labeled LAST and CHECK MAP. Movement, inaccurate/stale GPS, conflicting data, leaving route distance limits, loss of source or route cancellation disables the hold. It cannot fix every missing Maps event. A fresh Maps instruction restores normal guidance. Without precise location, the usual freshness policy applies. No estimated distance or timed turn command is fabricated.

The trip parser additionally recognizes a clean, exact distance + explicitly labeled arrival-time pair in the notification summary. Missing/ambiguous remaining distance stays unavailable. OsmAnd provides actual remaining distance through its route reader.

## Test before relying on the device
1. Build both source sets; upload firmware first, then install Android APK in place; existing app data and BLE UUIDs stay the same.
2. Run manual navigation bench tests and compare all turn types and near-turn behavior with previous tag.
3. With Google Maps selected, start a route at a safe stationary location. Verify road context may appear, but Route page is skipped. If a notification only reports arrival time, remaining must be blank. With a stale instruction and independently confirmed stop, LAST replaces distance (not NOW). A new message restores normal guidance. Ending the route clears it.
4. With OsmAnd selected and downloaded local map, choose a destination and press Start. Wait for the position to be matched to the route, enable the local map if desired, then short-press Next through ROAD to ROUTE. Compare the highlighted path and remaining distance to the phone. Check that the marker stays fixed near bottom while path moves, including a southbound segment and a bend.
5. Stop route, disable GPS, disconnect BLE, or reroute: check page disappears and stale instructions are not shown as live. Synthetic bench navigation must not show Route page.
6. On a short supervised ride use independent navigation; do not interact with the phone or buttons while moving. Check a stop at a junction, close turns, roundabout, merge and reroute. Inspect only once parked.

Host regression tests are included; not a substitute for Android build, ESP32 hardware flashing or road validation. Timing depends on Maps publishing instructions and valid GPS. Do not call this production or safety-certified navigation.

Sources: https://developer.mappls.com/mapping/routing-for-two-wheelers/
https://developer.mappls.com/documentation/sdk/android/
https://developers.google.com/maps/documentation/navigation/android-sdk/
https://osmand.net/docs/user/navigation/
