# BLE interface overview (V3.1 RideFix)

Service UUID: 12345678-1234-1234-1234-123456789010
Characteristic UUID: 12345678-1234-1234-1234-123456789011

The Android app uses framed compact navigation snapshots through the GATT write
characteristic, plus separate low-priority local map and telemetry messages.
Transport checks include sequence, CRC, bounds and complete snapshot validation.
An incomplete snapshot must not replace the last validated one.

The exact format is defined by:
- Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard/v3/V3Protocol.java
- Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard/v3/V31Transport.java
- Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard/v3/LocalRoadGeometry.java
- Firmware/OLED/BikeDashboard_V3_1_RideFix/V3Receiver.h
- Firmware/OLED/BikeDashboard_V3_1_RideFix/LocalMapReceiver.h

RideFix added an approach hint (NEAR, bit 4) and a course-up local road source
(source 3). NOW is explicit source evidence. Unknown values stay unknown.
The firmware also retains legacy handling for earlier packets. Bluetooth link
health, navigation source age and GPS validity are independent. A GATT ACK
confirms a characteristic write, not necessarily that the screen committed it.

Known timeouts in the baseline: link 15 seconds, V3 route packets 9 seconds,
GPS telemetry 6.5 seconds. Google source freshness is a separate policy;
do not blindly increase all timeouts to keep displaying stale turns.

Do not change wire IDs, framing or enum ordinal meanings unless both ends are
updated and cross-language regression tests pass. No protocol change is included
in this folder migration.
