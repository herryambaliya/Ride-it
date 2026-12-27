# Architecture

    Navigation provider
        | Google Maps notification + optional visible information
        | OsmAnd in-process route reader
        v
    Android DashboardService / provider state
        + phone GPS, time and ride statistics
        + LocalRoadReader (nearby OSM roads)
        v
    V3Protocol + V31Transport / local-map framing
        v BLE
    ESP32 V3Receiver + LocalMapReceiver
        v
    OLED renderer and screen buttons

The display is a thin client: the phone computes or reads navigation and sends
compact data. The controller validates, commits and renders snapshots.

## Main source locations

Inside Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard/:

- MainActivity.kt — dashboard UI, settings and diagnostics.
- BikeApplication.kt — application integration and V31_RIDE_BOOT marker.
- DashboardService.kt — foreground service, navigation selection and sending.
- BleManager.kt — connection and write handling.
- GoogleMapsSource.kt — navigation source, validity and near-turn evidence.
- GpsTracker.kt — GPS and statistics.
- OsmAndRouteReader.kt — OsmAnd route state.
- LocalRoadReader.kt — local roads.
- v3/ — parsing, geometry, transport, state and protocol models.

Firmware/OLED/BikeDashboard_V3_1_RideFix/ contains the .ino and receiver headers.
Keep all three files together; Arduino sketch name must match the folder.

## Data boundaries

Google's turn instructions and the OSM local roads are separate. A highlighted
route can only be called the selected route when the active provider supplies
matching route coordinates. Do not combine conflicting routes from different
providers. Future Mappls mode must be optional, attributed, validated and
compatible with provider terms before integration.
