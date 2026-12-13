#!/usr/bin/env sh
set -eu

root=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
module="$root/composeApp"
target=${1:-desktop}
case "$target" in
    desktop)
        output="$module/build/native-automation/desktop/common"
        ;;
    android)
        abi=${2:-arm64-v8a}
        : "${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the Android NDK directory}"
        output="$module/build/native-automation/android/$abi"
        set -- "-DCMAKE_TOOLCHAIN_FILE=$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake" \
            "-DANDROID_ABI=$abi" "-DANDROID_PLATFORM=android-24" "-DANDROID_STL=c++_static" \
            "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
        ;;
    *)
        printf 'Usage: %s desktop | android [ABI]\n' "$0" >&2
        exit 1
        ;;
esac
if [ "$target" = desktop ]; then set --; fi
for backend in llama whisper; do
    cache="$module/build/native-automation/cmake/$target/${abi:-local}/$backend"
    cmake -S "$module/src/syncJvmMain/cpp" -B "$cache" -DBACKEND="$backend" -DCMAKE_BUILD_TYPE=Release "$@"
    cmake --build "$cache" --config Release --parallel "${BUDGETBUDDY_BUILD_JOBS:-4}" --target "budgetbuddy_$backend"
    cmake --install "$cache" --config Release --prefix "$output" --component budgetbuddy-runtime
done
