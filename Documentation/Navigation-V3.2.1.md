# Ride-it V3.2.1 — live ride corrective patch
Base: the exact V3.2 source shipped previously. No SDK, key, hardware or wire-format changes.

## Provider choice
Google Maps turns mode retains notification/visible-card navigation. It does NOT supply the actual Google route geometry. If the journey summary is missing, its remaining distance stays unknown. An estimate based on speed, ETA or straight-line GPS distance is not a route distance.

Actual route mode uses the existing embedded OsmAnd engine and downloaded OpenStreetMap data. It supplies one coherent route, real route distance, ETA, and the matched upcoming polyline. Select destination directly on the embedded map; a Google short link is optional and may have no accessible exact pin coordinates. The patch does not claim to resolve opaque short links. Do not run conflicting routes. Google Maps may still be used to find an exact pin and manually enter coordinates.

## Fixes
- Parse explicit straight/left/right relative roundabout directions, ordinals and separately supplied exit labels. Never infer exit direction from its number. Do not borrow a different or next maneuver. Unknown exit shows a generic roundabout/SEE MAP, not an invented exit.
- Compact map renderer now draws explicit relative roundabout arrows and retains exit number; full screen retains its circle and branch. The real-route/roads-only label remains visible.
- Catalogue included: all 66 documented SDK maneuver names, 33 existing display codes, representative tests and field priorities. The SDK is not integrated. Explicit ramp side variants added; sparse genuine route geometry can support a roundabout shape.
- Journey summary parser accepts an exact duration + distance + bare clock summary, including a dedicated grouped card. Exact labeled remaining distance remains supported. Missing values stay missing.
- An active Google notification with a short unparseable or expired publication can retain the previous maneuver explicitly as LAST/CHECK MAP (without live distance, ETA, NEAR, NOW or route geometry). A GPS-confirmed stationary stop permits up to five minutes from actual source evidence. When movement is not confirmed and GPS cannot confirm a stop, the bounded grace is 20 seconds past the ordinary expiry. Detected movement during a gap, conflicting evidence, explicit reroute/GPS/arrival/heading states, source removal, provider changes and route cancellation invalidate this cache. It is not live navigation.
- ESP32: if route packets go quiet longer than 9 seconds while the BLE data link is still alive, a previous active non-test maneuver becomes LAST only for at most 30 seconds from the last route packet. Link loss clears it immediately. A valid new route packet replaces it. No route page during this fallback.
- OsmAnd route geometry at current route index zero may now project a valid GPS fix onto the first actual segment, within 15 m. For a later index, the SDK projection is preferred; fallback is limited to its current segment. Unmatched/off-route data is not plotted.

## Test route and remaining distance first
1. With both V3.2.1 parts updated, connect the dashboard while parked; allow precise location and Bluetooth. Stop Google guidance before selecting Actual route mode.
2. In Ride-it choose Actual route -> Download regional offline map (download the map covering the intended route).
3. Open route map -> use the map's search or long-press the intended destination -> Directions -> select motorcycle profile -> press Start after previewing the correct destination. This avoids links entirely.
4. Wait for fresh accurate GPS and matched position. Current navigation should show LIVE OsmAnd route, remaining distance and route geometry ready. The OLED combined page shows the genuine path; the ROUTE page is only available for real matched route geometry. If this does not occur, capture OSMAND_GEOMETRY, NAV_SOURCE and NAV_STATUS diagnostics.
5. Check with an independent navigation reference and only inspect/interact while safely parked. Test offline with mobile data and Wi-Fi off (Bluetooth and location on), a roundabout, stop/start and cancellation before relying on it.
6. Separately select Google turns mode, enable notification access and optionally visible card access, open Maps and navigate. Check explicit roundabout directions and journey summaries where available. Route page is intentionally hidden. On an ambiguous roundabout, verify the phone rather than guessing an exit.

## Diagnostics
Before a parked test: adb logcat -c
After the test: adb logcat -d -v time -s BikeNavigation:I '*:S'
Look for GOOGLE_READ roundShape=..., exit=..., held=..., stopConfirmed=..., moving=..., gpsAvailable=...; OSMAND_GEOMETRY index=..., matched=..., segments=...; NAV_SOURCE and NAV_STATUS. ESP32 Serial Monitor (115200): V3 SNAPSHOT COMMITTED, ROUTE GAP, TIMEOUT, BLE SESSION. Save logs while parked and redact private information before sharing.

Host tests use pure Java and C++ Arduino mocks; Android Kotlin, SDK behavior, real hardware, BLE air link and actual ride remain to be tested on the target device.
