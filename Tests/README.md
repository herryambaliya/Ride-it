# Tests

Host suite (optional; useful before protocol, parser or renderer changes):

    bash Tests/run-host-tests.sh

Run from the repository root on Linux/WSL with JDK 17+ and g++ (C++17 with a
POSIX host). The script compiles against the imported Android Java sources and
the included OLED firmware, using mock Arduino/Adafruit/FreeRTOS headers.
It runs 46 previous adapter assertions, 59 RideFix assertions, and exercises
the combined renderer and all 33 maneuver types. No Android SDK or ESP32 is
needed for these particular checks.

Tests/Results keeps the earlier development test records. An actual Android
Gradle build, Arduino compile, BLE timing, GPS quality and live riding behavior
are separate validation steps; the host mocks do not prove these.

Before a navigation release, bench test navigation, cancellation, stop,
GPS loss, BLE loss/reconnect, map fallback and buttons. Check remaining
journey information and near-turn updates on a familiar route, stopping
before interacting with the phone/dashboard.
