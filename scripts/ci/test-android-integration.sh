#!/usr/bin/env bash
set -euo pipefail

runner="$(dirname "$0")/android-integration.sh"

# ADB can report a failed instrumentation in stdout while exiting successfully.
adb() {
    case "$scenario:$*" in
        install-error:*install*) return 1 ;;
        *:*install*) return 0 ;;
        canceled:*'mode prints '*) echo 'INSTRUMENTATION_CODE: 0' ;;
        truncated:*'mode capture-pixels '*) echo 'INSTRUMENTATION_RESULT: result=OK capture-pixels' ;;
        crash:*'mode route-shortcut '*) printf '%s\n' 'INSTRUMENTATION_RESULT: shortMsg=Process crashed.' 'INSTRUMENTATION_CODE: 0' ;;
        wrong-mode:*'mode route-shortcut '*) printf '%s\n' 'INSTRUMENTATION_RESULT: result=OK prints' 'INSTRUMENTATION_CODE: -1' ;;
        empty-result:*'mode prints '*) echo 'INSTRUMENTATION_CODE: -1' ;;
        *:*'shell am instrument '*)
            local mode
            while [[ "$1" != mode ]]; do shift; done
            mode=$2
            printf 'INSTRUMENTATION_RESULT: result=OK %s\r\nINSTRUMENTATION_CODE: -1\r\n' "$mode"
            if [[ "$scenario" == disconnected ]]; then return 1; fi
            ;;
        *) return 1 ;;
    esac
}
export -f adb
export scenario=success
bash "$runner" > /dev/null
accepted_failure=0
for scenario in wrong-mode empty-result canceled truncated crash disconnected install-error; do
    if bash "$runner" > /dev/null 2>&1; then
        echo "FAIL: the Android check accepted $scenario" >&2
        accepted_failure=1
    fi
done
if (( accepted_failure )); then exit 1; fi
echo 'Android instrumentation status checks passed'
