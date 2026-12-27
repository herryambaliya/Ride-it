#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
src=Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard/v3
tests=Tests/Host
firm=Firmware/OLED/BikeDashboard_V3_1_RideFix
if [[ ! -d "$src" ]]; then
  echo 'Import the current Android project first.' >&2
  exit 1
fi
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java "$tests/CompileCore.java" "$tmp" "$src/V3Protocol.java" "$src/V31Transport.java" "$src/RouteGeometry.java" "$src/GoogleMapsFeed.java" "$src/GoogleApproach.java" "$src/GoogleJourneyClock.java" "$src/LocalRoadGeometry.java" "$tests/GoogleFeedTests.java" "$tests/RideFixTests.java"
java -ea -cp "$tmp" com.herry.bikedashboard.v3.GoogleFeedTests
java -ea -cp "$tmp" com.herry.bikedashboard.v3.RideFixTests "$tmp/frames.txt"
g++ -std=c++17 -I "$tests/firmware" -I "$firm" "$tests/ride_render.cpp" -o "$tmp/ride_render"
"$tmp/ride_render" "$tmp/frames.txt"
