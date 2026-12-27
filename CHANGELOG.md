# Changelog

Only meaningful releases go here. Use Git commits for smaller changes.

## V3.1 RideFix - stable working baseline
- Combined turn and local road view, course-up orientation in Google mode.
- Explicit NOW / short, evidence-based NEAR handling.
- Improved ETA, remaining-time and road name extraction.
- Host checks passed in development; the user subsequently reported live riding worked.
- Remaining trip distance and stop-related source expiry still need attention.

## Earlier milestones
- V1: ESP32 & OLED, BLE and manual navigation test.
- V2: physical buttons, clock/idle pages, Google Maps notification capture, improved transport and ride features.
- V3.0: OsmAnd navigation engine integration, route snapshots and diagnostics.
- V3.1: Google-first mode, OSM local geometry and consolidated ride fixes.

## Unreleased
- Repository cleanup and migration (no changes to navigation behavior).
- Diagnose stationary source timeout and remaining-distance availability.
- Explore structured Mappls routing/SDK in its own branch, subject to access.
- Colour TFT and additional smart dashboard features.
