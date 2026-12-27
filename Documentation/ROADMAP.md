# Roadmap

## First: preserve the V3.1 baseline
- Import exact locally working Android project.
- Build and confirm BLE and existing OLED render without uploading new code.
- Commit and tag v3.1-ridefix on main.

## Next: V3.2 navigation reliability
- Reproduce stopped-bike timeout; distinguish SOURCE/STALE/BLE route timeout.
- Keep stationarity evidence separate from navigation data age.
- Investigate actual source availability for remaining distance.
- Use authoritative route geometry for highlighting.
- Evaluate Mappls motorcycle routing/API/SDK on feature/mappls. Check access,
  permitted external-display projection, attribution and costs before integration.
- Preserve Google-first and OsmAnd modes until another provider is proven.

## Next: smart dashboard and TFT
- Music information and controls, call status, weather.
- Automatic reconnection and ride history polish.
- 2.8-inch SPI TFT or confirmed round display. Same ESP32 and BLE protocol.
- Permanent protected power, ignition behavior, mounting and weatherproofing.

Use main for tested code. Work in feature branches and merge only after tests.
Avoid V3.1.1, V3.1.2 etc. for every small change; use commits instead.
