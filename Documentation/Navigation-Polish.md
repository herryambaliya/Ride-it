# Navigation polish: reroute, route choice and app lifecycle

## Scope
Android-only changed-files update based on the live-tested LinkFix. No change to firmware, BLE wire format, map rendering on ESP32, Google link resolution, Apps Script URL/token, or existing Valhalla endpoint.

### Rerouting
The previous controller required opt-in (checkbox off by default), allowed two automatic requests and required a full 60 s between any requests. A late corrected route went to PREVIEW if the rider had moved more than 65 m from its first vertex.

- Auto reroute is checked by default, still requires the route calculation consent dialog. The rider can uncheck it. Four automatic requests allowed for the private pilot; manual remains available afterward.
- Minimum interval is 15 s from the previous request start. This is a **local budget**, not a service-guaranteed response time. Three distinct, fresh GPS fixes over at least 1.8 s are still required for clear deviation. Accurate moving fixes can confirm a nearer deviation; poor/ambiguous/GPS-lost/stationary fixes are not treated as fresh clear turns.
- One request in flight per service controller; cancellation cannot immediately start another request while the blocking HTTP worker finishes. Do not resend blindly. Wait 30 s after a failed request, at least 120 s after HTTP 429, or longer if Retry-After specifies it.
- The corrected route automatically becomes the active tracking authority. A bounded prefix (90–1500 m depending on network elapsed time) is considered on first match. Real GPS and unambiguous geometry must still agree. No stale arrows are sent while recalculating or while uncertain. If a recalculation fails, resume matching the old route only using real position; if still off-route, honor cooldown and remaining automatic budget. No guarantee of immediate response from the public server.
- Initial planned routes still wait for the rider to verify, select and Start. No automatic navigation start from a shared link.

### Alternative routes
The initial request sends Valhalla `alternates: 2` for the two-point motorcycle route. Up to two distinct, valid alternate trips can be displayed beside the primary. Each option uses its own full shape, distance, time and maneuver list. Exact duplicate geometries and invalid alternate paths are excluded; if there is only one returned path, the app says so. No invented alternatives or extra HTTP calls for selecting a route. Reroutes ask for the primary only; no need to touch the phone while riding.

### App tasks
The installer updates ONLY MainActivity's two manifest attributes to `android:launchMode="singleTask"` and `android:documentLaunchMode="never"`, preserving the user's other manifest settings. Explicit external Google Maps and browser launches use NEW_TASK. Notification opens and internal map picker handoffs use NEW_TASK | CLEAR_TOP | SINGLE_TOP. The app can reuse the existing dashboard through onNewIntent. Google Maps and Chrome may remain separately visible in Android Recents: normal separate apps, not duplicate Ride-it instances. Do not force-close them.

## Bench/road acceptance
Before riding, use the same previously working GPS and BLE setup:
1. Calculate a two-point motorcycle route. Ensure the default automatic option is checked and explicitly confirm the request. Try a road pair with viable alternate paths; if only one is returned, this is not necessarily a bug.
2. Select another valid option while stopped, check the highlighted route and its distance/time, then Start selected route. Verify the dashboard follows that choice.
3. In the next safe test ride, deviate via a legal turn. Do not tap Recalculate while moving. Confirm OFF_ROUTE, a single automatic request after any displayed cooldown, then a corrected matched route without needing Start again. A request can take time; obey road signs. Test stopping and stationary GPS jitter. If internet fails, check backoff and no false stale turn.
4. While stationary, open Google Maps from Ride-it, share back, resolve/place verify, use Chrome fallback, return with Recents or launcher. Expect one Ride-it MainActivity (one task/dashboard); other app cards are normal. Test the offline pin picker and notification tap too. Existing duplicate tasks from an old APK may need to be dismissed once when stopped.
5. Confirm the original short and long Google links, independent streets page, dashboard buttons, route geometry, ETA, remaining distance and manual recalc remain functional.
6. If a failure remains, capture filtered BikeNavigation Logcat after reproducing.

Expected logs: VALHALLA REQUEST reroute=false automatic=false; VALHALLA ROUTE_OK options=N; VALHALLA ROUTE_SELECTED index=N; VALHALLA MATCH kind=OFF_ROUTE; VALHALLA REQUEST reroute=true automatic=true; VALHALLA ROUTE_OK; VALHALLA MATCH kind=MATCHED. For task launches: DASHBOARD_ACTIVITY_CREATED and DASHBOARD_ACTIVITY_REUSED task IDs. No location coordinates or token added to logs.

## Tests
Host suites: new RouteFinishTests, existing ValhallaTests/wire, existing cloud/link, previous navigation and firmware suites. See Tests/Results. Host checks do not prove Android lifecycle, Kotlin/Compose build, Android JSON deserialization, live public server alternate availability or real route timing. Android SDK and Windows PowerShell unavailable in the preparation environment; validate the guarded manifest edit and build locally.
The full public routing API and demo usage information: https://valhalla.github.io/valhalla/api/route/api-reference/ and https://valhalla.github.io/valhalla/start/introduction/.
