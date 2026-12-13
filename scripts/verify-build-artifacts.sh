#!/usr/bin/env bash
set -euo pipefail

root=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
build="$root/composeApp/build"
metadata="$root/composeApp/src/commonMain/kotlin/app/financialgps/AppInfo.kt"
version=$(sed -n 's/^.*VERSION_NAME = "\([^"]*\)".*$/\1/p' "$metadata")
code=$(sed -n 's/^.*VERSION_CODE = \([0-9]*\).*$/\1/p' "$metadata")
sdk_tools="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Set ANDROID_HOME or ANDROID_SDK_ROOT}}/build-tools/36.0.0"

test -n "$version"
test -n "$code"
debug="$build/outputs/apk/debug/composeApp-debug.apk"
release="$build/outputs/apk/release/composeApp-release-unsigned.apk"
for apk in "$debug" "$release"; do
    badging=$("$sdk_tools/aapt" dump badging "$apk")
    package=$(sed -n '/^package: /p' <<< "$badging")
    [[ "$package" == *"name='app.financialgps'"* ]]
    [[ "$package" == *"versionCode='$code'"* && "$package" == *"versionName='$version'"* ]]
    [[ "$package" == *"compileSdkVersion='36'"* ]]
    grep -Fxq "sdkVersion:'34'" <<< "$badging"
    grep -Fxq "targetSdkVersion:'36'" <<< "$badging"
    "$sdk_tools/zipalign" -c -P 16 4 "$apk"
done
"$sdk_tools/apksigner" verify "$debug"
unzip -tq "$build/outputs/bundle/release/composeApp-release.aab"

desktop="$build/compose/binaries/main/app/BudgetBuddy"
test -x "$desktop/bin/BudgetBuddy"
test -f "$desktop/lib/runtime/lib/server/libjvm.so"
test -n "$(find "$desktop/lib/app" -name "composeApp-jvm-$version-*.jar" -print -quit)"

web="$build/dist/wasmJs/productionExecutable"
grep -Fq "\"version\": \"$version\"" "$web/manifest.json"
grep -Fq "\"budgetbuddy-app-v$version\"" "$web/offline.js"
test -s "$web/index.html"
test -s "$web/composeApp.js"
test -n "$(find "$web" -maxdepth 1 -name '*.wasm' -size +0 -print -quit)"
printf 'Verified BudgetBuddy %s build %s APKs, AAB, Linux image, and Web distribution.\n' "$version" "$code"
