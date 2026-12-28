# Ride-it V3.3 — Valhalla private navigation pilot

## What changed
- Existing Google turn and OsmAnd actual-route modes remain unchanged as routing choices.
- Third mode: Valhalla motorcycle routing. The app sends a one-time route request using current precise GPS + explicitly entered destination coordinates; the selected route is drawn in the app before the rider presses Start.
- GPS progress on the selected geometry is calculated locally. The controller uses structured maneuver IDs, exit count, turn distance, route geometry, estimated remaining distance and time, ETA, arrival, and off-route handling. Roundabout direction is calculated from geometry, not inferred from exit number or driving side. Unsupported or ambiguous maneuvers are withheld.
- Opt-in online rerouting is capped at two automatic requests per trip, with at least 60 seconds between all requests. Manual recalculation is also throttled. The public endpoint is for PRIVATE TESTING, not a permanent production backend. It may fail or rate-limit. Do not redistribute a build using the public endpoint as a production service without coordinating with its operator.
- No continuous GPS streaming. Route stays in memory; stopping, changing provider, or killing the service discards it. An already-calculated route can be tracked without internet if GPS stays usable; new destinations and rerouting require internet. No native offline calculation yet.
- Existing V3.2.1 protocol/firmware unchanged. Actual route is still shown if OSM local road context is unavailable; when downloaded surrounding OSM roads are readable, the existing road layer may be shown together with the selected route.
- No new permissions, map SDK or Kotlin dependency. Retains current BLE, ride statistics/history, clock, two-button controls.
- Native routing abstraction is separated from the Android controller. Future Valhalla Mobile calculator can be implemented once ABI/Kotlin and regional graph tiles are verified.

## Scope and limitations
This is a prototype, not a certified safety navigation device. No promise of exact lane/flyover matching, traffic-aware ETA, correct directions in every Indian road situation, or fully offline routing. Always verify the phone view and road signs and never operate the UI while riding. For the initial moving test, use a passenger to observe or stop and check the display; do not rely on an unvalidated navigation source.
The current GPS matcher is deliberately conservative. Parallel roads, U-turn ambiguity, weak/stale GPS, unsupported maneuvers, or confirmed deviation may hide the route/arrow and indicate GPS, waiting, or reroute. That is intentional — wrong live directions are worse than temporarily unavailable ones. Remaining distance is an estimate along the selected route; ETA is based on engine travel-time estimates, not live traffic. The app's overview shows route shape, not a full street map. Road names are conditional on OSM data; no invented lanes, speed limits or traffic information.
Google Maps short-link HTTPS timeouts are independent of routing. Continue using user-selected exact coordinates. No new link-scraping or reverse-engineering attempt. Google Maps should not navigate simultaneously with Valhalla; routes may disagree. Stop Google navigation and stop any embedded OsmAnd navigation/preview before starting a Valhalla session.

## Install
Use the existing repository on branch feature/valhalla-navigation and the existing V3.2.1 OLED firmware. The package contains changed files only. See the top-level README in the download for the PowerShell commands. The installer checks source and firmware hashes, creates backups, builds APK, never pushes or installs automatically.
The APK is the same existing applicationId, debug signature and flavor; do not uninstall. Build failures should be fixed before installation. No changes to display wiring/ESP32. Do not flash a standalone .ino missing its headers.

## Acceptance test (stationary first)
1. Stop Google Maps and OsmAnd navigation, connect ESP32, allow precise location, wait outdoors for real GPS. Select Valhalla pilot.
2. Paste public road destination coordinates within a short ride. Enable automatic reroute only if you explicitly allow additional demo requests. Calculate → confirm network consent. The app should show actual shape, estimated distance/time, and endpoint snap distance.
3. Verify endpoint against the actual destination; do not start a route with an unexpected endpoint. Press Start. At rest, compare arrow, turn distance, ETA and remaining distance with app. OLED route page is available when position/geometry is valid. Turn off surrounding road layer for route-only test if necessary.
4. Wait two minutes stationary: fresh, precise GPS should keep the valid route while distance remains stable. Stale or weak GPS must show a warning, not extrapolate. Press Stop: arrow and route disappear. Verify switching back to Google and OsmAnd still works.
5. With the bike stopped or observer present, test one simple route; approach a turn, ensure distance decreases before the actual turn, then advances to next maneuver. No guessed NOW at 50 m. Verify remaining decreases on the route. Test one roundabout and a highway exit; check actual exit count and direction.
6. For off-route test, deliberately deviate only where safe and legal. Expect a reroute indication after repeated fresh samples. If opted in and cooldown allows, the app calculates a replacement route. Otherwise stop and press Recalculate. If response fails, no stale arrow should appear.
7. With an already calculated route and GPS outdoors, disable mobile data while preserving BLE/location, verify local tracking continues. Recalculate should fail clearly offline; this is not native offline routing. Restore connectivity. Verify arrival and idle.
8. Compare old Google mode and OsmAnd actual-route mode. Copy the app's navigation logs before clearing and review for private details. Expected logs: VALHALLA REQUEST, VALHALLA ROUTE_OK, VALHALLA START, V301 QUEUE. BLE ACK is not display confirmation; physically check OLED.

## Verification
Host Java tests: 273 Valhalla assertions, 235 existing regression assertions; C++ host mock renders same V3.2.1 firmware using Valhalla frames. Host tests use synthetic geometry and GPS, not a live motorcycle or actual Android build. The earlier Python route probe successfully rendered the user's local route, but this Android integration has not been built against Android SDK or tested on phone here.

References:
- https://valhalla.github.io/valhalla/api/route/api-reference/
- https://valhalla.github.io/valhalla/start/introduction/
- https://github.com/Rallista/valhalla-mobile
- https://www.openstreetmap.org/copyright

## Future independent mode (V4)
Use matching-version graph tiles built from regional OSM extracts; validate Valhalla Mobile on arm64 with the app's Gradle/Kotlin and native libraries. The current project uses Kotlin 2.1.20 and already packages OsmAnd native libraries. Valhalla Mobile 0.6.6 lists Kotlin stdlib 2.2.10; verify compatibility, ABI and shared C++ runtime, rather than blindly forcing a new dependency or suppressing native-library errors. Docker/WSL are laptop build tools only. No laptop needs to run while riding. Music, calls, weather and display migration remain distinct work after navigation acceptance; they require permission/protocol/display verification.
