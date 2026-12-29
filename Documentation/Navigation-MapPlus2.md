# Map+2 — focused follow-up to the live-tested Map+ checkpoint

Commit and push the working V3.3 Map+ source before applying this patch. Remain on feature/valhalla-navigation; do not merge main until the remaining real ride acceptance tests, particularly rerouting, pass.

## Changes
- Valhalla has a 30 m NEAR threshold (no false meter-level precision); NOW still requires a matched distance of 5 m or less and reported GPS accuracy of 10 m or better. Arrival is separate. This changes presentation, not GPS accuracy or route matching, and does not advance the maneuver on a timer.
- Changes between DISTANCE, NEAR and NOW trigger urgent V301 BLE snapshot delivery without changing the route/map revision. Original pacing and all route geometry, remaining distance, provider modes, BLE frame layout and UUIDs are preserved.
- STREETS is always accessible by the existing buttons. It displays only the local streets and position marker when valid. When there is no safe fresh frame it displays a waiting/phone-offline/test screen without map geometry or a fake marker. Route-only and combined map pages remain conditional as before. Enable the Real local road map layer, use precise GPS and download the region.
- Google short-link conversion is still dependent on Google network/redirect behaviour. The existing resolver remains unchanged; supported expanded URLs and coordinates still work without guessing a viewport or place ID. The detailed resolver trace is now included in the application's Copy logs output, and the Valhalla panel explains how to provide it. This is a diagnostic improvement, NOT a claim that opaque short links now convert.
- Firmware version banner RIDE-IT MAP+2 READY. No hardware changes.

## Test checklist
1. Build APK and upload sketch from the repository, with unchanged V3Receiver.h and LocalMapReceiver.h alongside. Confirm banner.
2. Verify all existing pages. Press next/back to STREETS with map disabled; page should remain accessible, show a waiting message, never show a stale pointer. Enable Real local road map, ensure regional data and precise GPS. STREETS should populate without active navigation; during navigation it must draw roads and pointer only, no route highlight.
3. Check a known local route. Above 30 m, show turn distance. At or below 30 m, display NEAR plus direction; only show NOW when the stricter evidence is satisfied. Complete the turn and verify next maneuver; do not force a turn early. Stop safely if guidance disagrees with the road.
4. Try a known public Google Maps link. Copy the visible failure status and logs containing LINK_HTTP/LINK_TIMEOUT/LINK_DNS/DEST_RESOLVE. If the link resolves only to a place name, use an exact coordinate import.
5. Wrong turn/rerouting is still unverified on the real bike. Do not intentionally take an unsafe maneuver. Use a safe planned deviation or observer, and review the logs after stopping. Public demo rate limits (one request per minute, max two automatic reroutes per ride) unchanged.
6. Review Git changes and push only on the feature branch.

Next: a phone-side route picker can request alternate Valhalla routes in a single route request (subject to service policy and available alternatives). Show distance and estimated time, let the user choose explicitly, then send that chosen geometry and maneuvers to ESP32. Place search and map pin selection are independent functionality. No unverified production backend or alternate routing implementation is included in Map+2.

Host tests: previous regression fixtures plus updated NEAR and permanent streets cases; no Android SDK or actual phone/firmware build in this workspace.
