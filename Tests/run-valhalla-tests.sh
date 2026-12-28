#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
src=Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard/v3
tests=Tests/Host
firm=Firmware/OLED/BikeDashboard_V3_1_RideFix
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java "$tests/CompileCore.java" "$tmp" "$src/V3Protocol.java" "$src/V31Transport.java" "$src/RouteGeometry.java" "$src/ValhallaRoute.java" "$src/LocalRoadGeometry.java" "$tests/ValhallaTests.java"
java -ea -cp "$tmp" com.herry.bikedashboard.v3.ValhallaTests "$tmp/frames.txt"
g++ -std=c++17 -I "$tests/firmware" -I "$firm" "$tests/valhalla_wire.cpp" -o "$tmp/valhalla_wire"
"$tmp/valhalla_wire" "$tmp/frames.txt"

# Test the pre-existing exact destination resolver (no live web requests).
java "$tests/CompileCore.java" "$tmp" "$(dirname "$src")/DestinationInput.java" "$tests/DestinationLinkTests.java"
java -ea -cp "$tmp" com.herry.bikedashboard.DestinationLinkTests
