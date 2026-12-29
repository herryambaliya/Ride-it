# Google Maps opaque place link fix

Scope: Android destination import only. Keep the existing Apps Script deployment, URL, token, Valhalla routing, OsmAnd offline maps, BLE protocol and ESP32 firmware.

## Why the link failed
Some Google Maps shares expand to a URL with `!1s0x...:0x...` feature ID but without numeric coordinates. A normal browser loads the place and may update its visible URL with `!8m2!3dLAT!4dLON`. The `@LAT,LON` field is the viewport, not the selected pin. The feature ID cannot be decoded into reliable coordinates.

## New flow
- Explicit coordinates or coordinate-bearing links use the existing path, without another request.
- An Apps Script expansion (or a direct redirect) with a supported opaque feature ID opens a visible Android WebView with the selected place. Direct long links work the same way.
- The app watches ONLY the browser URL. It enables **Use verified destination pin** when the URL contains the same original feature ID and its explicit pin coordinates. Verify the shown place before selecting the pin.
- The app closes the browser and fills the existing destination. Then Calculate route / Preview motorcycle route; do not calculate or start until you have confirmed the destination and road entrance.
- If Google does not update the embedded browser URL, select **Open in Chrome instead**. Paste the loaded address-bar URL (not the Share button link), or copy the selected pin's coordinates manually. Desktop site mode in Chrome can help if the mobile page never exposes a pin-bearing URL.
- Unsupported link formats, incorrect IDs, viewport-only URLs, and conflicting coordinates do not auto-route. Do not use camera centre or guess a location.

The user-visible browser is not a new routing engine. No server-side scraping, paid API, new token, or GPS request. The destination is looked up by Google Maps only when requested. No private URL, token or coordinates are logged by these changes. Google Maps may not expose the same URL in every Android WebView; the explicit Chrome and coordinate fallback is retained. There is no universal guarantee for opaque links.

## Acceptance (stationary)
1. Connect ESP32 and leave navigation stopped.
2. Select Valhalla. Resolve a known coordinate-bearing link; it must populate coordinates without showing the place browser.
3. Paste the previously failing long place-ID URL. Resolve. The place browser must show the correct destination. Wait for **Use verified destination pin** to enable, then select it. Calculate route and check route endpoint/entrance.
4. Repeat with a short Google share link through existing Apps Script. If it expands to a feature ID, the same place browser opens. If expansion already supplies coordinates, it resolves normally.
5. Cancel the dialog, go back, or choose Chrome. Confirm the dashboard stays connected and no route automatically starts.
6. Test manual coordinates, Google navigation mode, independent streets and existing route display as regressions. Recheck rerouting in a safe live test only after bench verification.

Host tests pass. The sample provided by the user was opened in Chrome and the browser-added feature ID and pin were observed and tested; published regression fixtures use synthetic names and coordinates. Android SDK/device build and actual Android WebView behavior must be verified on the user's phone; no device available here.
