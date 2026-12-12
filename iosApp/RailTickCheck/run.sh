#!/bin/sh
# Runs the widget's National Rail rules (RailTick, RailDetail in
# StationlyWidget/AppGroupStorage.swift) against the cases Kotlin's
# RailCoreTest uses, on the Mac, with no device or simulator.
#
#   sh iosApp/RailTickCheck/run.sh
#
# The rail section is cut out of the real source between its MARK lines, so
# this checks the code that ships, not a copy. main.swift stubs only the two
# types it touches (DepartureRow, BoardTickPolicy).
set -e
here="$(cd "$(dirname "$0")" && pwd)"
out="$(mktemp -d)"
{ echo "import Foundation"; awk '/^\/\/ MARK: - National Rail/{f=1} /^\/\/ MARK: - BoardFeed/{f=0} f' "$here/../StationlyWidget/AppGroupStorage.swift"; } > "$out/rail.swift"
swiftc -o "$out/railtick" "$out/rail.swift" "$here/main.swift"
"$out/railtick"
