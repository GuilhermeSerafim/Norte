#!/usr/bin/env bash
set -euo pipefail

cd "$(dirname "$0")/../.."
outputs=android/build/outputs/apk
adb -e install -r "$outputs/debug/Norte-debug.apk"
adb -e install -r "$outputs/androidTest/debug/Norte-debug-androidTest.apk"

for mode in prints capture-pixels route-shortcut home-ui overlay-ui; do
    echo "Running Android instrumentation: $mode"
    adb -e shell am instrument -w -e mode "$mode" br.com.norte.android.test/br.com.norte.android.PublicCardCheck |
        awk -v mode="$mode" '
            { sub(/\r$/, ""); print; last = $0 }
            $0 == "INSTRUMENTATION_RESULT: result=OK " mode { passed = 1 }
            END { exit !(passed && last == "INSTRUMENTATION_CODE: -1") }'
done
