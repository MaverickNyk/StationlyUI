#!/usr/bin/env bash
#
# Stationly iOS device UI tests: build once, run any suite on the connected iPhone.
#
#   scripts/ios-uitest.sh smoke                     # one suite
#   scripts/ios-uitest.sh stations profile          # several, in order
#   scripts/ios-uitest.sh regression                # the release regression
#   scripts/ios-uitest.sh account --allow-sign-out  # signs the phone out
#   scripts/ios-uitest.sh --list                    # what suites exist
#
# Options:
#   --kotlin           rebuild the shared Kotlin framework first (~8 min). Needed
#                      after any Kotlin change, including a TestTags.kt edit.
#   --no-build         skip project preparation (~20 s instead of minutes). Swift
#                      changes are still compiled; Kotlin changes need --kotlin.
#   --only <Class[/testMethod]>   run just this (repeatable); suites are ignored.
#   --retry <n>        run a failing test up to n more times (flaky network).
#   --allow-sign-out   permit suites marked destructive (they sign out).
#   --device <udid>    a specific phone (default: the first paired iPhone).
#
# STAGING ONLY. The `iosApp UITests` scheme builds Debug Staging; there is no
# production option, on purpose. NEVER a simulator: see docs/IOS_UI_TESTS.md.
#
# Output: iosApp/build/uitest/<timestamp>/ with summary.txt, results.json,
# run.log, the result bundle (open in Xcode) and failures/ (screenshots and
# accessibility trees of failed tests). Exit 0 = all passed, 1 = tests failed,
# 2 = bad usage, 3 = the run broke (build, device, signing): read run.log.
#
# Everything is explained in docs/IOS_UI_TESTS.md.

set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/.."
ROOT="$PWD"
source "$ROOT/scripts/lib/ios-device.sh"

SCHEME="iosApp UITests"
CONFIG="Debug Staging"
DD="$ROOT/iosApp/build/DD"
SUITES_PY="$ROOT/scripts/uitest/suites.py"
LOCAL_CONF="$ROOT/iosApp/StationlyUITests/uitest.local"

SUITES=()
ONLY=()
BUILD=1
BUILD_KOTLIN=0
RETRY=0
ALLOW_SIGN_OUT=0
DEVICE_ID=""

usage() { awk 'NR>1 && /^#/ {sub(/^# ?/,""); print; next} NR>1 {exit}' "${BASH_SOURCE[0]}"; }

while [[ $# -gt 0 ]]; do
    case "$1" in
        --list)            echo "Suites (iosApp/StationlyUITests/suites.conf):"; python3 -I "$SUITES_PY" list; exit 0 ;;
        --kotlin)          BUILD_KOTLIN=1; shift ;;
        --no-build)        BUILD=0; shift ;;
        --only)            ONLY+=("$2"); shift 2 ;;
        --retry)           RETRY="$2"; shift 2 ;;
        --allow-sign-out)  ALLOW_SIGN_OUT=1; shift ;;
        --device)          DEVICE_ID="$2"; shift 2 ;;
        -h|--help)         usage; exit 0 ;;
        -*)                echo "unknown option: $1" >&2; exit 2 ;;
        *)                 SUITES+=("$1"); shift ;;
    esac
done

if [[ ${#SUITES[@]} -eq 0 && ${#ONLY[@]} -eq 0 ]]; then
    echo "error: name a suite (or --only Class/test). Suites:" >&2
    python3 -I "$SUITES_PY" list >&2
    exit 2
fi
if [[ $BUILD -eq 0 && $BUILD_KOTLIN -eq 1 ]]; then
    echo "error: --kotlin rebuilds, --no-build does not. Pick one." >&2; exit 2
fi
[[ "$RETRY" =~ ^[0-9]+$ ]] || { echo "error: --retry wants a number" >&2; exit 2; }

# ── 1. What to run ────────────────────────────────────────────────────────
TESTS=()
if [[ ${#ONLY[@]} -gt 0 ]]; then
    TESTS=("${ONLY[@]}")
    LABEL="only"
else
    while IFS= read -r cls; do [[ -n "$cls" ]] && TESTS+=("$cls"); done \
        < <(python3 -I "$SUITES_PY" resolve "${SUITES[@]}") || exit 2
    [[ ${#TESTS[@]} -gt 0 ]] || exit 2
    DESTRUCTIVE="$(python3 -I "$SUITES_PY" destructive "${SUITES[@]}")"
    if [[ -n "$DESTRUCTIVE" && $ALLOW_SIGN_OUT -eq 0 ]]; then
        echo "error: suite(s) '$DESTRUCTIVE' sign the phone out. Add --allow-sign-out to run them." >&2
        exit 2
    fi
    LABEL="$(IFS=-; echo "${SUITES[*]}")"
fi
echo "▸ Tests: ${TESTS[*]}"

# ── 2. Preflight ──────────────────────────────────────────────────────────
#
# The identifier contract first: a stale Swift copy would make tests look for
# elements under names the app no longer uses, and fail in confusing ways.
python3 -I "$ROOT/scripts/uitest/gen_a11y_ids.py" --check || exit 3

# 8 GB Macs: a Gradle daemon left running holds ~4 GB, and Xcode's build next to
# it swaps. Not fatal, so a warning.
if pgrep -f "GradleDaemon" >/dev/null 2>&1 && [[ $BUILD_KOTLIN -eq 0 ]]; then
    echo "  note: a Gradle daemon is running and holding memory. './gradlew --stop' frees it."
fi

# Configuration for the tests: uitest.local, then the shell (which wins).
# Each UITEST_X is handed over as TEST_RUNNER_UITEST_X; XCTest strips the
# prefix inside the test process. Values never appear in the logs.
if [[ -f "$LOCAL_CONF" ]]; then
    while IFS='=' read -r key value; do
        key="$(echo "$key" | tr -d '[:space:]')"
        [[ "$key" =~ ^UITEST_[A-Z0-9_]+$ ]] || continue
        if [[ -z "${!key:-}" ]]; then export "$key=$value"; fi
    done < <(grep -v '^\s*#' "$LOCAL_CONF")
fi
[[ $ALLOW_SIGN_OUT -eq 1 ]] && export UITEST_ALLOW_SIGN_OUT=1
for key in $(compgen -e | grep '^UITEST_' || true); do
    export "TEST_RUNNER_${key}=${!key}"
done

# ── 3. Device ─────────────────────────────────────────────────────────────
[[ -n "$DEVICE_ID" ]] || DEVICE_ID="$(stationly_find_iphone)"
if [[ -z "$DEVICE_ID" ]]; then
    echo "error: no paired iPhone. Plug it in, unlock it, trust this Mac; check 'xcrun devicectl list devices'." >&2
    exit 3
fi
echo "▸ Device: $DEVICE_ID (keep it unlocked and on the cable for the whole run)"

STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="$ROOT/iosApp/build/uitest/${STAMP}-${LABEL}"
mkdir -p "$OUT"
LOG="$OUT/run.log"
: > "$LOG"

# ── 4. Prepare ────────────────────────────────────────────────────────────
#
# Kotlin (when asked), project generation and package resolution. Skipped by
# --no-build; the test step below still compiles incrementally, so a Swift
# change is never silently left out (it costs ~10 s when nothing changed).
if [[ $BUILD -eq 1 ]]; then
    if [[ $BUILD_KOTLIN -eq 1 ]]; then
        echo "▸ Kotlin framework (slow)…"
        ./gradlew :composeApp:assembleComposeAppDebugXCFramework :composeApp:assembleIosArm64MainResources -q >>"$LOG" 2>&1 \
            || { echo "error: Kotlin build failed: $LOG" >&2; exit 3; }
    fi
    echo "▸ Preparing project…"
    stationly_prepare_project "$ROOT" "$SCHEME" "$DD" >>"$LOG" 2>&1 \
        || { echo "error: project generation / package resolution failed: $LOG" >&2; exit 3; }
fi
[[ -d "$ROOT/composeApp/build/XCFrameworks/debug/composeApp.xcframework" ]] \
    || { echo "error: no debug Kotlin framework yet. Run once with --kotlin." >&2; exit 3; }
# Always, even with --no-build: about a second, and the only way a NEW test file
# (or a project.yml change) gets into the project. Without it a new file is
# "cannot find X in scope" and nothing runs.
( cd "$ROOT/iosApp" && ./xcodegen.sh >>"$LOG" 2>&1 ) \
    || { echo "error: xcodegen failed: $LOG" >&2; exit 3; }

# ── 5. Build and run ──────────────────────────────────────────────────────
#
# `xcodebuild test`, NOT build-for-testing + test-without-building. The split
# is the textbook way to "build once, run many", and on this setup it fails
# every app launch with CoreDeviceError 10004 ("the process identifier of the
# launched application could not be determined"), measured 2026-11-30 on an
# iPhone 11 running iOS 27.2 with Xcode 26.6 (26.5 SDK). `xcodebuild test`
# launches the same binaries reliably, and its incremental build makes a
# repeat run cost ~22 s end to end, so nothing is lost by using it.
#
# The lock check is here, after any build: a phone left alone through a build
# of several minutes has often auto-locked by the time the tests start, and a
# locked phone fails every launch with that same misleading error.
if ! stationly_phone_unlocked "$DEVICE_ID"; then
    echo "error: the iPhone is locked. Unlock it, then: scripts/ios-uitest.sh ${SUITES[*]:-} --no-build" >&2
    echo "  (Settings → Display & Brightness → Auto-Lock → Never, while testing.)" >&2
    exit 3
fi
ONLY_ARGS=()
for t in "${TESTS[@]}"; do ONLY_ARGS+=("-only-testing:StationlyUITests/$t"); done
RETRY_ARGS=()
[[ "$RETRY" -gt 0 ]] && RETRY_ARGS=(-retry-tests-on-failure -test-iterations "$((RETRY + 1))")

BUNDLE="$OUT/result.xcresult"
echo "▸ Building (incremental) and running on the phone… (live: tail -f $LOG)"
set +e
xcodebuild test -project iosApp/iosApp.xcodeproj -scheme "$SCHEME" -configuration "$CONFIG" \
    -destination "id=$DEVICE_ID" -derivedDataPath "$DD" -allowProvisioningUpdates -skipPackageUpdates \
    -resultBundlePath "$BUNDLE" "${ONLY_ARGS[@]}" ${RETRY_ARGS[@]+"${RETRY_ARGS[@]}"} 2>&1 \
    | tee -a "$LOG" \
    | grep --line-buffered -E "^Test Case .*(passed|failed|skipped)|error: .*(locked|Locked|not connected|Developer Mode|UI Automation)|\*\* (BUILD|TEST BUILD) FAILED|^[^ ]+\.swift:[0-9]+:[0-9]+: error:" \
    | sed -E -u "s/^Test Case '-\[StationlyUITests\.([A-Za-z]+) ([A-Za-z0-9_]+)\]' /  \1.\2 /"
set -e

# ── 6. Report ─────────────────────────────────────────────────────────────
echo
STATUS=0
python3 -I "$ROOT/scripts/uitest/report.py" "$BUNDLE" "$OUT" || STATUS=$?
if [[ $STATUS -eq 3 ]] && grep -qE "error:|\*\* (TEST|BUILD) FAILED" "$LOG"; then
    echo "Build or run errors:"
    grep -E "^[^ ]+\.swift:[0-9]+:[0-9]+: error:|error: " "$LOG" | grep -v "^ *export " | head -10
fi
if [[ $STATUS -eq 3 ]] && grep -qiE "locked|passcode" "$LOG"; then
    echo "hint: the phone was locked. Unlock it (and keep it awake) and run again with --no-build."
fi
ln -sfn "$OUT" "$ROOT/iosApp/build/uitest/latest"
echo "Run folder: $OUT"
exit $STATUS
