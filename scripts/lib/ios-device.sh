# Shared helpers for scripts that build for and talk to the connected iPhone.
# Sourced, not run:  source "$ROOT/scripts/lib/ios-device.sh"
#
# The same steps scripts/ios-dev.sh performs inline (and documents at length:
# read its notes before changing these). ios-dev.sh keeps its own copy for now
# so a change here cannot break the everyday install path; moving it onto this
# file is a mechanical follow-up.

# Print the UDID of the first paired iPhone, or nothing.
#
# devicectl's JSON, not its table and not xctrace: the table breaks on names
# with spaces and typographic apostrophes, a paired Apple Watch shares the
# list, and xctrace has reported a connected phone as offline. The UDID (not
# devicectl's own identifier) is what `xcodebuild -destination id=` wants.
stationly_find_iphone() {
    local base json
    base="$(mktemp -t stationly-devices)"; json="$base.json"
    xcrun devicectl list devices --json-output "$json" >/dev/null 2>&1 || true
    python3 -I - "$json" <<'PY'
import json, sys
try:
    devices = json.load(open(sys.argv[1]))["result"]["devices"]
except Exception:
    sys.exit(0)
for d in devices:
    hw = d.get("hardwareProperties", {})
    conn = d.get("connectionProperties", {})
    if hw.get("platform") != "iOS" or hw.get("deviceType") != "iPhone":
        continue
    if conn.get("pairingState") != "paired":
        continue
    print(hw.get("udid", ""))
    break
PY
    rm -f "$json" "$base"
}

# Regenerate the Xcode project, resolve Swift packages, and apply the two
# per-checkout package workarounds (nanopb's BUILD file on a case-insensitive
# disk; Firebase writing into its read-only checkout).
#   $1 = repo root, $2 = scheme, $3 = derived data path
stationly_prepare_project() {
    local root="$1" scheme="$2" dd="$3"
    ( cd "$root/iosApp" && ./xcodegen.sh >/dev/null )
    xcodebuild -project "$root/iosApp/iosApp.xcodeproj" -scheme "$scheme" \
        -derivedDataPath "$dd" -resolvePackageDependencies >/dev/null
    if [[ -d "$dd/SourcePackages/checkouts" ]]; then
        chmod -R u+w "$dd/SourcePackages/checkouts"
        find "$dd/SourcePackages/checkouts" -maxdepth 2 -iname BUILD -type f -delete
    fi
}

# Succeeds when the phone is unlocked. A locked phone makes XCUITest fail every
# launch with "the process identifier of the launched application could not be
# determined", which reads like a crash and is not one.
#   $1 = UDID
stationly_phone_unlocked() {
    local base json
    base="$(mktemp -t stationly-lock)"; json="$base.json"
    xcrun devicectl device info lockState --device "$1" --json-output "$json" >/dev/null 2>&1 || true
    python3 -I - "$json" <<'PY2'
import json, sys
try:
    r = json.load(open(sys.argv[1]))["result"]
except Exception:
    sys.exit(0)   # unknown: let the run try
sys.exit(1 if r.get("passcodeRequired") else 0)
PY2
    local rc=$?
    rm -f "$json" "$base"
    return $rc
}
