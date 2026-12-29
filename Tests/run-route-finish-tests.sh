#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
src=Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard/v3
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java Tests/Host/CompileCore.java "$tmp" "$src/V3Protocol.java" "$src/RouteGeometry.java" "$src/ValhallaRoute.java" "$src/RouteChoices.java" "$src/ReroutePolicy.java" Tests/Host/RouteFinishTests.java
java -ea -cp "$tmp" com.herry.bikedashboard.v3.RouteFinishTests
