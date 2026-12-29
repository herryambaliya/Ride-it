#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
src=Android/BikeDashboard/app/src/main/java/com/herry/bikedashboard
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
java Tests/Host/CompileCore.java "$tmp" "$src/DestinationInput.java" "$src/CloudLinkResolver.java" "$src/PlacePagePin.java" Tests/Host/CloudLinkResolverTests.java Tests/Host/DestinationLinkTests.java Tests/Host/PlacePagePinTests.java
java -ea -cp "$tmp" com.herry.bikedashboard.CloudLinkResolverTests
java -ea -cp "$tmp" com.herry.bikedashboard.DestinationLinkTests
java -ea -cp "$tmp" com.herry.bikedashboard.PlacePagePinTests
node Tests/Host/cloud_resolver_test.js Services/LinkResolver/Code.gs
