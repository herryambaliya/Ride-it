# Ride-it

A low-cost ESP32 motorcycle companion display, developed by Herry Ambaliya.
Working baseline: V3.1 RideFix (user-reported live-ride validation).
Repository: https://github.com/herryambaliya/Ride-it

## Project layout

| Folder | Purpose |
| --- | --- |
| Android/BikeDashboard/ | Complete existing Android Studio project (import from your PC) |
| Firmware/OLED/ | Known working 128x64 OLED sketch and BLE receivers |
| Firmware/TFT/ | Reserved for the future 2.8-inch/round colour display |
| Hardware/ | Wiring and component notes |
| Documentation/ | Architecture, protocol overview, migration, roadmap and notices |
| Tests/ | Host regression checks and previous test records |
| Scripts/ | Non-destructive local Android import |

This starter is intentionally **not** another Android update. The local, tested
Android project is the source of truth. Import it using the instructions in
[Migration](Documentation/MIGRATION.md); do not use an older Android ZIP.

## Current working functionality

- ESP32 DevKit V1 and 1.3-inch SH1106G OLED, physical buttons.
- Android BLE navigation snapshots; time/date, connection and ride pages.
- Google Maps turns from notification/optional visible information.
- Actual nearby OSM street geometry, heading-up when GPS course is reliable.
- Combined navigation display (maneuver, distance and minimal road view).
- Explicit NOW and limited NEAR handling for near-turn instructions.
- OsmAnd engine integration and route mode retained.
- GPS statistics and ride-history functionality in the app.

## Known limitations / next work

- Remaining destination distance is not consistently exposed by Google Maps.
- A stopped ride can hit an instruction expiry; diagnose via source and BLE logs.
- Google mode does not know Google's exact selected route polyline.
- Mappls SDK evaluation is planned, not integrated or authorized yet.
- TFT UI, music, calls, weather and final bike power/mounting remain future work.

## Documentation

- [Migration and build](Documentation/MIGRATION.md)
- [Architecture and source locations](Documentation/ARCHITECTURE.md)
- [BLE interface](Documentation/BLE_PROTOCOL.md)
- [Hardware and wiring](Hardware/README.md)
- [Roadmap](Documentation/ROADMAP.md)
- [Third-party notes](Documentation/THIRD_PARTY.md)
- [Test instructions](Tests/README.md)

Keep the repository private until third-party licensing and source distribution
have been reviewed. Do not commit API keys, debug logs with location, signing
keys, offline map data, ride history, generated APKs or build caches.

This is an auxiliary prototype display, not a safety-certified navigation or
vehicle-control device. Follow road conditions and traffic signs; test the device
while parked before conducting any controlled ride test.
