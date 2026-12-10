#!/usr/bin/env bash
set -euo pipefail

module_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo_dir=$(cd "$module_dir/../.." && pwd)
adb=adb
if [[ -n "${ANDROID_HOME:-}" ]]; then
    adb="$ANDROID_HOME/platform-tools/adb"
fi

if [[ -z "${ANDROID_SERIAL:-}" ]]; then
    ANDROID_SERIAL=$("$adb" devices | awk '$1 ~ /^emulator-/ && $2 == "device" {print $1}')
fi
if [[ ! "$ANDROID_SERIAL" =~ ^emulator-[0-9]+$ ]]; then
    printf 'Start a dedicated Android emulator and set ANDROID_SERIAL to its serial.\n' >&2
    exit 1
fi
export ANDROID_SERIAL

if [[ $("$adb" shell getprop sys.boot_completed | tr -d '\r') != 1 ]]; then
    printf 'Wait for %s to finish booting.\n' "$ANDROID_SERIAL" >&2
    exit 1
fi

mkdir -p "$repo_dir/target/mobile-autotests" "$repo_dir/.tools/fossify-notes"
run_dir=$(mktemp -d "$repo_dir/target/mobile-autotests/run.XXXXXX")
apk="$repo_dir/.tools/fossify-notes/notes-1.7.0.apk"
apk_url=https://github.com/FossifyOrg/Notes/releases/download/1.7.0/notes-13-foss-release.apk
apk_sha256=5a56e0e39cc488e1f3b947d3801006d3b7450ec73c67f03195c64c5fd3b6bced

"$adb" logcat -v threadtime -T 1 > "$run_dir/logcat.txt" 2>&1 &
logcat_pid=$!
apk_download=

finish() {
    local status=$?
    trap - EXIT
    if (( status != 0 )); then
        "$adb" exec-out screencap -p > "$run_dir/last-screen.png" || true
    fi
    kill "$logcat_pid" 2>/dev/null || true
    wait "$logcat_pid" 2>/dev/null || true
    if [[ -n "$apk_download" ]]; then
        rm -f "$apk_download"
    fi
    printf 'Run artifacts: %s\n' "$run_dir"
    exit "$status"
}
trap finish EXIT

verify_apk() {
    printf '%s  %s\n' "$apk_sha256" "$1" | shasum -a 256 -c -
}

if [[ ! -f "$apk" ]] || ! verify_apk "$apk"; then
    apk_download=$(mktemp "$repo_dir/.tools/fossify-notes/download.XXXXXX")
    curl --fail --location --silent --show-error --retry 3 "$apk_url" -o "$apk_download"
    verify_apk "$apk_download"
    mv -f "$apk_download" "$apk"
    apk_download=
fi

"$adb" install -r "$apk"
{
    printf 'Fossify Notes release: 1.7.0\nSHA-256: %s\nSerial: %s\n' "$apk_sha256" "$ANDROID_SERIAL"
    for property in ro.product.model ro.build.version.release ro.build.version.sdk ro.product.cpu.abi; do
        printf '%s=' "$property"
        "$adb" shell getprop "$property" | tr -d '\r'
    done
    "$adb" shell dumpsys package org.fossify.notes | awk '/versionCode=|versionName=/'
} > "$run_dir/environment.txt"

"$module_dir/gradlew" -p "$module_dir" --no-daemon --console=plain connectedDebugAndroidTest "$@" \
    2>&1 | tee "$run_dir/gradle.txt"
