# Ride-it V3.3 — Navigation final integration candidate

Baseline: V3.3 DestinationStreet, branch feature/valhalla-navigation. Android and Apps Script only. Do not flash ESP32 again if it already runs RIDE-IT DESTINATION STREET READY. BLE UUIDs, protocol, geometry, routing, street view, near-turn handling and firmware remain unchanged.

## What the rider confirmed
- Android's Google short-link request timed out.
- The same short link expanded successfully with Google Apps Script.
- The expanded link calculated a route in existing Ride-it/Valhalla.
- Embedded offline search had no results, and old camera-centre picker returned irrelevant coordinates.

## New behaviour
- Explicit coordinates and exact expanded Google URLs remain local; no cloud request for these.
- A configured, user-owned Apps Script expands short links on demand, using a private token. If no resolver configured, direct resolution is unchanged. The optional direct button can test the old method. No automatic repeated cloud requests, no location streaming or GPS to this resolver.
- The Android client accepts the exact Google-hosted result redirect and switches to GET without sending the token again. The server accepts only Google Maps short links, follows at most four short-link redirects and returns only an allowlisted expanded URL. The app's existing strict coordinate parser still rejects map-camera-only/ambiguous results. It never navigates on a share alone.
- Offline search starts near a recent real phone GPS fix if available; logs the number of loaded files containing address/POI indexes. This does NOT guarantee that the desired POI exists in OpenStreetMap or a correct regional download. Use Google Maps search/share as the primary place-search path for wider coverage.
- Map selection: long-press an exact point or select an offline search result so the real pin context menu opens. Tap Use this pin and confirm the coordinates. This reads the context-menu pin, not the camera centre. If native UI cannot show the button, use the map pin's Share → Ride-it option. No fabricated fallback or silent routing.
- This is an acceptance candidate, not a hardware-certified final release. Native SDK UI and phone-to-deployment connectivity need device tests.

## Deploy your own resolver (one-time)
1. Open https://script.google.com/ and create a NEW project, e.g. Ride-it Link Resolver. Do not overwrite your successful test script.
2. Copy ALL code from Services/LinkResolver/Code.gs into its Code.gs editor. Save.
3. In PowerShell generate a private random token:
   `$token = ([guid]::NewGuid().ToString("N") + [guid]::NewGuid().ToString("N")); $token`
4. In Apps Script: Project Settings (gear) → Script properties → Add script property. Name: RIDEIT_TOKEN. Value: the generated token. Save. Do not put this key in Git, screenshots, or chat. The app will store it in Android app-private preferences; it can be disabled/forgotten and rotated. It is not your Google password.
5. Deploy → New deployment → type Web app. Execute as Me. For this mobile prototype, select Anyone (including unauthenticated access) if Google makes it available on your account. This makes the URL reachable without browser OAuth; the script requires the separate secret token before any Google Maps fetch. A publicly reachable endpoint may still consume quota from unauthorized invocations; this is a personal prototype, not a production public service. If account disallows this, stop; retain manual links rather than weaken account controls.
6. Click Deploy, authorize the requested external HTTP fetch permission in your own account and copy the web app URL ending /exec. Do NOT use /dev. No extra Sheets, Node.js runtime, paid Maps API, or laptop server needed.
7. Optional independent test with a PUBLIC landmark link using PowerShell in the same session:
   `$endpoint = Read-Host "Your /exec URL"`
   `$link = Read-Host "Public Google Maps short link"`
   `curl.exe -sS -L --max-time 40 --data-urlencode "token=$token" --data-urlencode "link=$link" "$endpoint"`
   Expect RIDEIT1, OK, and the expanded URL on separate lines. Do not use -X POST (Google ContentService redirects to a GET result). Never share the secret in a log. If the token doesn't exist in the session, enter it privately using Read-Host. Wait 3 seconds between requests. If error UNAUTHORIZED, verify script property and token. If a login HTML page or account redirect appears, confirm deployment access. If endpoint itself times out, try another network; the web-app deployment has not been tested yet.
8. Open Ride-it → Valhalla → Private Google link resolver → Configure my Apps Script. Paste endpoint + token; tap Save & enable. This explicitly authorizes sending only short destination URLs and the token when Resolve is tapped. To revoke: disable/forget in Ride-it, rotate script property or archive deployment.

## Device acceptance (parked first)
1. Connect the already-updated ESP32. Select Valhalla. Verify STREETS without active navigation; no firmware change. Download matching offline map, allow precise location.
2. Search a known PUBLIC landmark in Google Maps. Share to Ride-it → Resolve with my Apps Script → verify pin → Calculate route → Start. No manual expanded URL paste. The Android log should show DEST_CLOUD_REQUEST then DEST_CLOUD_RESULT exactPin=true. For no exact pin, inspect the expanded URL and use an exact coordinate. For deployment failures, the error code is visible; no token or URL logged.
3. Paste known full URL and coordinates; verify they do not call the cloud resolver. Test direct button if desired.
4. Open map picker. Note fresh GPS/map data. Long-press two known public points, then Use this pin. Verify returned coordinates against Google Maps / the selected pin. Do not accept inaccurate coordinates.
5. Try offline search for a known local POI. If no results, note DEST_MAP_MODE ... searchableFiles and freshGPS; download the correct offline region or use Google Maps search/share. No additional online geocoder is introduced.
6. Use a local route with clear turns/roundabout, test remaining distance, route map and combined road view, stationary behavior, off-route rerouting and stop navigation. Test outdoors with good GPS, without operating phone while riding.
7. Confirm STREETS after navigation stops. Commit and merge only after tests pass. Host tests cover the transport, exact pin rules, Google redirect and firmware regression; actual Android SDK and hardware tests are not done here.

## Deployment failure codes
- CONFIG_INVALID: wrong /exec URL or token format.
- UNAUTHORIZED: wrong or unset token.
- DEPLOYMENT_REDIRECT: web app access or URL incorrect (only Google's ContentService result redirect allowed).
- RATE_LIMIT/BUSY: wait and retry.
- NO_REDIRECT/NO_LOCATION/UNSUPPORTED_REDIRECT: Google did not return a supported redirect. Use known full URL/manual pin.
- BAD_RESPONSE/HTTP_*: service returned an error page/non-protocol response.
- SocketTimeoutException: phone could not reach deployment or wait for result; test with Wi-Fi/mobile data separately.
- DEST_CLOUD_RESULT exactPin=false: link expanded but no exact destination evidence, intentionally not routed automatically.
