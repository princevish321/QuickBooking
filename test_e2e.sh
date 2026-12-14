#!/usr/bin/env bash
# QuickBooking Layer 3: Wireless ADB End-to-End Test Harness
# Usage: ./test_e2e.sh [--serial <serial>] [--apk <path>] [--wait <seconds>] [--help]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

MAIN_ACTIVITY="com.quickbooking.app.MainActivity"
PACKAGE_NAME="${E2E_PACKAGE:-com.quickbooking.app}"
COMPONENT="${PACKAGE_NAME}/${MAIN_ACTIVITY}"

DEFAULT_PRIMARY_APK="/sdcard/QuickBooking_updated.apk"
DEFAULT_FALLBACK_APK="${SCRIPT_DIR}/app/build/outputs/apk/debug/app-debug.apk"

ARTIFACTS_DIR="${SCRIPT_DIR}/e2e_artifacts"
LOGCAT_FILE="${ARTIFACTS_DIR}/logcat.txt"
RAW_LOGCAT_FILE="${ARTIFACTS_DIR}/logcat_raw.txt"
UI_DUMP_FILE="${ARTIFACTS_DIR}/ui_dump.xml"
REPORT_FILE="${ARTIFACTS_DIR}/qb_test_report.txt"
FAILURE_SCREENSHOT_LOCAL="${ARTIFACTS_DIR}/qb_failure.png"
FINAL_SCREENSHOT_LOCAL="${ARTIFACTS_DIR}/qb_final.png"

REMOTE_REPORT_PATH="/sdcard/Download/qb_test_report.txt"
REMOTE_UI_DUMP_PATH="/sdcard/Download/qb_ui_dump.xml"
REMOTE_FAILURE_SCREENSHOT="/sdcard/Download/qb_failure.png"
REMOTE_FINAL_SCREENSHOT="/sdcard/Download/qb_final.png"

LOGCAT_FILTER_REGEX='AndroidRuntime|FATAL EXCEPTION|chromium|CONSOLE|WebView|QuickBooking|com\.quickbooking\.app'
CHROMIUM_FATAL_REGEX='(chromium.*(FATAL|Check failed|AwBrowserTerminator|RenderProcessGone))|((FATAL|Check failed|AwBrowserTerminator|RenderProcessGone).*chromium)'
CRASH_DIALOG_REGEX='Application Error|Application Not Responding|keeps stopping|has stopped|isn'\''t responding'

TARGET_SERIAL="${ADB_SERIAL:-}"
APK_ARG=""
PACKAGE_ARG=""
WAIT_SECONDS=20

ADB_BIN=""
SERIAL=""
APK_PATH=""
LOGCAT_PID=""

log_info() {
    printf '[INFO] %s\n' "$*"
}

log_warn() {
    printf '[WARN] %s\n' "$*" >&2
}

log_error() {
    printf '[ERROR] %s\n' "$*" >&2
}

log_step() {
    printf '\n=== %s ===\n' "$*"
}

usage() {
    cat <<EOF
QuickBooking Wireless ADB End-to-End Test Harness

Usage:
  $(basename "$0") [options]

Options:
  --serial <serial>   ADB device serial to target (overrides ADB_SERIAL env var).
  --apk <path>        Path to APK to install.
                      Default: ${DEFAULT_PRIMARY_APK}
                      Fallback: ${DEFAULT_FALLBACK_APK}
  --package <id>      Android applicationId/package to target (default: com.quickbooking.app, matching the primary release APK).
                      Use com.quickbooking.app for the release build.
  --wait <seconds>    Observation duration in seconds after app launch (default: 20).
                      Use e.g. --wait 120 when performing a live WebView booking run.
  -h, --help          Show this help message and exit.

Environment Variables:
  ADB_SERIAL          Default target ADB serial if --serial is not specified.
  E2E_PACKAGE         Default package/applicationId if --package is not specified.

Artifacts written to:
  ${ARTIFACTS_DIR}/
    - logcat.txt          Filtered logcat (AndroidRuntime, FATAL EXCEPTION, chromium, CONSOLE, WebView, QuickBooking)
    - logcat_raw.txt      Full raw threadtime logcat captured during the run
    - ui_dump.xml         UIAutomator hierarchy dump
    - qb_test_report.txt  Device test report (when WebView booking flow ran)
    - qb_final.png        Final screen state verification screenshot
    - qb_failure.png      Screenshot captured on crash / error / missing UI
EOF
}

stop_logcat() {
    if [[ -n "${LOGCAT_PID:-}" ]]; then
        if kill -0 "$LOGCAT_PID" 2>/dev/null; then
            kill "$LOGCAT_PID" 2>/dev/null || true
            wait "$LOGCAT_PID" 2>/dev/null || true
        fi
        LOGCAT_PID=""
    fi
    refresh_filtered_logcat
}

cleanup() {
    local exit_code=$?
    stop_logcat
    exit "$exit_code"
}

trap 'exit 130' INT
trap 'exit 143' TERM
trap cleanup EXIT

parse_args() {
    while [[ $# -gt 0 ]]; do
        case "$1" in
            --serial)
                if [[ $# -lt 2 || -z "${2:-}" ]]; then
                    log_error "--serial requires a value."
                    usage
                    exit 2
                fi
                TARGET_SERIAL="$2"
                shift 2
                ;;
            --apk)
                if [[ $# -lt 2 || -z "${2:-}" ]]; then
                    log_error "--apk requires a value."
                    usage
                    exit 2
                fi
                APK_ARG="$2"
                shift 2
                ;;
            --package)
                if [[ $# -lt 2 || -z "${2:-}" ]]; then
                    log_error "--package requires a value (Android applicationId)."
                    usage
                    exit 2
                fi
                PACKAGE_ARG="$2"
                shift 2
                ;;
            --wait)
                if [[ $# -lt 2 || -z "${2:-}" ]]; then
                    log_error "--wait requires a numeric value (seconds)."
                    usage
                    exit 2
                fi
                if ! [[ "$2" =~ ^[0-9]+$ ]]; then
                    log_error "--wait requires a non-negative integer (seconds), got: $2"
                    usage
                    exit 2
                fi
                WAIT_SECONDS="$2"
                shift 2
                ;;
            -h|--help)
                usage
                exit 0
                ;;
            *)
                log_error "Unknown argument: $1"
                usage
                exit 2
                ;;
        esac
    done

    if [[ -n "${PACKAGE_ARG}" ]]; then
        PACKAGE_NAME="${PACKAGE_ARG}"
    fi
    if [[ -z "${PACKAGE_NAME}" ]]; then
        log_error "Package name must not be empty."
        exit 2
    fi
    if ! [[ "${PACKAGE_NAME}" =~ ^[A-Za-z0-9_.]+$ ]]; then
        log_error "Invalid package name '${PACKAGE_NAME}'. Expected [A-Za-z0-9_.]+"
        exit 2
    fi
    COMPONENT="${PACKAGE_NAME}/${MAIN_ACTIVITY}"

    if ! [[ "$WAIT_SECONDS" =~ ^[0-9]+$ ]]; then
        log_error "--wait must be a non-negative integer, got: '${WAIT_SECONDS}'"
        exit 2
    fi
}

locate_adb() {
    local candidate=""
    candidate="$(command -v adb 2>/dev/null || true)"
    if [[ -n "$candidate" && -x "$candidate" ]]; then
        ADB_BIN="$candidate"
        return 0
    fi

    for candidate in \
        "/data/user/0/ai.antigem/files/usr/bin/adb" \
        "${HOME}/android-sdk/platform-tools/adb"; do
        if [[ -x "$candidate" ]]; then
            ADB_BIN="$candidate"
            return 0
        fi
    done

    log_error "adb binary not found."
    printf '%s\n' \
        "Checked:" \
        "  - PATH (command -v adb)" \
        "  - /data/user/0/ai.antigem/files/usr/bin/adb" \
        "  - ${HOME}/android-sdk/platform-tools/adb" \
        "" \
        "Install hint (do not auto-install without confirmation):" \
        "  Termux:      pkg install android-tools" \
        "  Android SDK: install platform-tools and add it to PATH" >&2
    exit 1
}

print_wireless_adb_help() {
    printf '%s\n' \
        "" \
        "To connect over Wireless Debugging:" \
        "  1. Enable Developer Options -> Wireless debugging on the phone." \
        "  2. Pair (if not yet paired):" \
        "       adb pair <ip>:<pair-port> <pairing-code>" \
        "  3. Connect:" \
        "       adb connect <ip>:<port>" >&2
}

select_adb_device() {
    local raw_devices=""
    local line=""
    local serial=""
    local state=""
    local rest=""
    local -a ready_serials=()
    local -a nonready_entries=()
    local -a wireless_serials=()

    if ! raw_devices="$("$ADB_BIN" devices -l 2>&1)"; then
        log_error "Failed to run '${ADB_BIN} devices -l': ${raw_devices}"
        exit 1
    fi

    while IFS= read -r line; do
        line="${line%$'\r'}"
        [[ -z "$line" ]] && continue
        [[ "$line" == "List of devices attached"* ]] && continue
        [[ "$line" == "* "* ]] && continue

        read -r serial state rest <<< "$line"
        [[ -z "$serial" || -z "$state" ]] && continue

        if [[ "$state" == "device" ]]; then
            ready_serials+=("$serial")
        else
            nonready_entries+=("${serial} (${state})")
        fi
    done <<< "$raw_devices"

    if [[ -n "$TARGET_SERIAL" ]]; then
        local found=0
        if [[ ${#ready_serials[@]} -gt 0 ]]; then
            for serial in "${ready_serials[@]}"; do
                if [[ "$serial" == "$TARGET_SERIAL" ]]; then
                    found=1
                    break
                fi
            done
        fi

        if [[ "$found" -eq 1 ]]; then
            SERIAL="$TARGET_SERIAL"
            log_info "Using explicitly requested ADB serial: ${SERIAL}"
            return 0
        fi

        log_error "Requested ADB serial '${TARGET_SERIAL}' is not online in 'device' state."
        if [[ ${#ready_serials[@]} -gt 0 ]]; then
            log_info "Online 'device' serials: ${ready_serials[*]}"
        fi
        if [[ ${#nonready_entries[@]} -gt 0 ]]; then
            log_warn "Non-ready ADB entries: ${nonready_entries[*]}"
        fi
        print_wireless_adb_help
        exit 1
    fi

    if [[ ${#ready_serials[@]} -eq 0 ]]; then
        if [[ ${#nonready_entries[@]} -gt 0 ]]; then
            log_error "No online ADB devices in 'device' state. Found only: ${nonready_entries[*]}"
        else
            log_error "No ADB devices attached."
        fi
        print_wireless_adb_help
        exit 1
    fi

    if [[ ${#ready_serials[@]} -eq 1 ]]; then
        SERIAL="${ready_serials[0]}"
        log_info "Using single available ADB serial: ${SERIAL}"
        return 0
    fi

    log_info "Multiple ADB devices detected: ${ready_serials[*]}"
    for serial in "${ready_serials[@]}"; do
        if [[ "$serial" =~ ^(localhost|[0-9]{1,3}(\.[0-9]{1,3}){3}):[0-9]+$ ]]; then
            wireless_serials+=("$serial")
        fi
    done

    if [[ ${#wireless_serials[@]} -ge 1 ]]; then
        SERIAL="${wireless_serials[0]}"
        log_info "Preferring wireless TCP transport serial: ${SERIAL}"
        log_info "Override with --serial <serial> or ADB_SERIAL=<serial> if you want a different device."
        return 0
    fi

    log_error "Multiple non-wireless ADB devices detected and no wireless TCP serial found."
    log_error "Available serials: ${ready_serials[*]}"
    log_error "Please specify one via --serial <serial> or ADB_SERIAL=<serial>."
    exit 1
}

resolve_apk_path() {
    if [[ -n "$APK_ARG" ]]; then
        if [[ ! -f "$APK_ARG" ]]; then
            log_error "Specified APK not found: ${APK_ARG}"
            exit 1
        fi
        APK_PATH="$APK_ARG"
    elif [[ -f "$DEFAULT_PRIMARY_APK" ]]; then
        APK_PATH="$DEFAULT_PRIMARY_APK"
    elif [[ -f "$DEFAULT_FALLBACK_APK" ]]; then
        APK_PATH="$DEFAULT_FALLBACK_APK"
        log_info "Primary APK (${DEFAULT_PRIMARY_APK}) not found; using fallback APK."
    else
        log_error "No APK found to install."
        log_error "Checked:"
        log_error "  - ${DEFAULT_PRIMARY_APK}"
        log_error "  - ${DEFAULT_FALLBACK_APK}"
        log_error "Build the debug APK first or pass --apk <path>."
        exit 1
    fi
    log_info "APK selected: ${APK_PATH}"
}

refresh_filtered_logcat() {
    if [[ -f "$RAW_LOGCAT_FILE" ]]; then
        grep -E "$LOGCAT_FILTER_REGEX" "$RAW_LOGCAT_FILE" > "$LOGCAT_FILE" 2>/dev/null || : > "$LOGCAT_FILE"
    fi
}

capture_screenshot() {
    local remote_path="$1"
    local local_path="$2"
    local label="$3"

    if "$ADB_BIN" -s "$SERIAL" shell screencap -p "$remote_path" >/dev/null 2>&1; then
        if "$ADB_BIN" -s "$SERIAL" pull "$remote_path" "$local_path" >/dev/null 2>&1 && [[ -s "$local_path" ]]; then
            log_info "Captured ${label} screenshot: ${local_path}"
            return 0
        fi
    fi
    log_warn "Could not capture/pull ${label} screenshot (${remote_path})."
    return 1
}

dump_ui_hierarchy() {
    local attempt=1
    local dump_out=""
    : > "$UI_DUMP_FILE"

    while [[ $attempt -le 2 ]]; do
        dump_out="$("$ADB_BIN" -s "$SERIAL" shell uiautomator dump "$REMOTE_UI_DUMP_PATH" 2>&1 | tr -d '\r' || true)"
        if grep -Eqi 'UI hierchary dumped to|UI hierarchy dumped to' <<< "$dump_out"; then
            if "$ADB_BIN" -s "$SERIAL" pull "$REMOTE_UI_DUMP_PATH" "$UI_DUMP_FILE" >/dev/null 2>&1 && [[ -s "$UI_DUMP_FILE" ]]; then
                return 0
            fi
        fi
        if [[ $attempt -eq 1 ]]; then
            sleep 1
        fi
        attempt=$((attempt + 1))
    done

    # Fallback: attempt pull even if output string differed across ROMs
    if "$ADB_BIN" -s "$SERIAL" pull "$REMOTE_UI_DUMP_PATH" "$UI_DUMP_FILE" >/dev/null 2>&1 && [[ -s "$UI_DUMP_FILE" ]]; then
        return 0
    fi

    log_warn "uiautomator dump did not produce a hierarchy file (last output: ${dump_out:-none})."
    return 1
}

check_window_crash_or_anr() {
    local win_info=""
    win_info="$("$ADB_BIN" -s "$SERIAL" shell dumpsys window 2>/dev/null | tr -d '\r' | grep -E 'mCurrentFocus|mFocusedApp|Application Error|Application Not Responding' || true)"
    if grep -Eqi "$CRASH_DIALOG_REGEX" <<< "$win_info"; then
        printf '%s\n' "$win_info"
        return 0
    fi
    return 1
}

main() {
    parse_args "$@"

    log_step "Step 0 — ADB binary & device check"
    locate_adb
    log_info "Using adb: ${ADB_BIN}"
    select_adb_device

    log_step "Step 1 — Clean previous report & Install APK"
    resolve_apk_path

    mkdir -p "$ARTIFACTS_DIR"
    rm -f \
        "$LOGCAT_FILE" \
        "$RAW_LOGCAT_FILE" \
        "$UI_DUMP_FILE" \
        "$REPORT_FILE" \
        "$FAILURE_SCREENSHOT_LOCAL" \
        "$FINAL_SCREENSHOT_LOCAL"

    "$ADB_BIN" -s "$SERIAL" shell "rm -f '$REMOTE_REPORT_PATH' '$REMOTE_UI_DUMP_PATH' '$REMOTE_FAILURE_SCREENSHOT' '$REMOTE_FINAL_SCREENSHOT'" >/dev/null 2>&1 || true

    log_info "Installing APK onto ${SERIAL}..."
    local install_out=""
    local install_rc=0
    install_out="$("$ADB_BIN" -s "$SERIAL" install -r -d "$APK_PATH" 2>&1 | tr -d '\r')" || install_rc=$?
    printf '%s\n' "$install_out"
    if [[ "$install_rc" -ne 0 ]] || ! grep -q 'Success' <<< "$install_out"; then
        log_error "APK installation failed."
        if grep -q 'INSTALL_FAILED_UPDATE_INCOMPATIBLE' <<< "$install_out"; then
            log_error "Signature mismatch detected; try: ${ADB_BIN} -s ${SERIAL} uninstall ${PACKAGE_NAME}"
        fi
        exit 1
    fi

    log_step "Step 2 — Clear logcat, launch app & monitor crashes/WebView errors"
    "$ADB_BIN" -s "$SERIAL" shell am force-stop "$PACKAGE_NAME" >/dev/null 2>&1 || true
    "$ADB_BIN" -s "$SERIAL" logcat -c

    : > "$RAW_LOGCAT_FILE"
    : > "$LOGCAT_FILE"
    "$ADB_BIN" -s "$SERIAL" logcat -v threadtime > "$RAW_LOGCAT_FILE" 2>&1 &
    LOGCAT_PID=$!
    log_info "Started background logcat monitor (PID: ${LOGCAT_PID}) -> ${LOGCAT_FILE}"

    log_info "Launching ${COMPONENT}..."
    local launch_out=""
    local launch_rc=0
    launch_out="$("$ADB_BIN" -s "$SERIAL" shell am start -W -n "$COMPONENT" 2>&1 | tr -d '\r')" || launch_rc=$?
    printf '%s\n' "$launch_out"
    if [[ "$launch_rc" -ne 0 ]] || grep -Eqi 'Error:|Exception|does not exist|unable to resolve' <<< "$launch_out"; then
        log_error "Failed to launch ${COMPONENT}."
        capture_screenshot "$REMOTE_FAILURE_SCREENSHOT" "$FAILURE_SCREENSHOT_LOCAL" "launch failure" || true
        exit 1
    fi

    local fatal_exception_found=0
    local chromium_fatal_found=0
    local crash_or_anr_found=0
    local failure_captured=0
    local -a failure_reasons=()

    local elapsed=0
    local remaining=0
    local step_wait=0
    local pid_val=""
    local win_crash=""

    log_info "Observing app health for ${WAIT_SECONDS}s (polling every 3s)..."
    while true; do
        if [[ "$WAIT_SECONDS" -eq 0 ]]; then
            sleep 1
        elif [[ "$elapsed" -lt "$WAIT_SECONDS" ]]; then
            remaining=$((WAIT_SECONDS - elapsed))
            step_wait=3
            if [[ "$remaining" -lt 3 ]]; then
                step_wait="$remaining"
            fi
            sleep "$step_wait"
            elapsed=$((elapsed + step_wait))
        else
            break
        fi

        refresh_filtered_logcat

        if grep -q 'FATAL EXCEPTION' "$LOGCAT_FILE" 2>/dev/null; then
            fatal_exception_found=1
            failure_reasons+=("FATAL EXCEPTION detected in logcat during observation (${elapsed}s)")
            log_error "FATAL EXCEPTION detected in logcat!"
        fi

        if grep -Eqi "$CHROMIUM_FATAL_REGEX" "$LOGCAT_FILE" 2>/dev/null; then
            chromium_fatal_found=1
            failure_reasons+=("Chromium fatal error detected in logcat during observation (${elapsed}s)")
            log_error "Chromium fatal error detected in logcat!"
        fi

        if grep -Eq "Fatal signal .*${PACKAGE_NAME}|Process ${PACKAGE_NAME} .* has died" "$RAW_LOGCAT_FILE" 2>/dev/null; then
            crash_or_anr_found=1
            failure_reasons+=("Native crash / unexpected process death for ${PACKAGE_NAME} in logcat (${elapsed}s)")
            log_error "Native crash or unexpected process death detected in logcat!"
        fi

        if win_crash="$(check_window_crash_or_anr)"; then
            crash_or_anr_found=1
            failure_reasons+=("System crash/ANR dialog detected via dumpsys window (${elapsed}s)")
            log_error "Crash/ANR window detected: ${win_crash}"
        fi

        pid_val="$("$ADB_BIN" -s "$SERIAL" shell "pidof '$PACKAGE_NAME' 2>/dev/null || echo __NO_PID__" 2>/dev/null | tr -d '\r\n' || true)"
        pid_val="${pid_val#"${pid_val%%[![:space:]]*}"}"
        pid_val="${pid_val%"${pid_val##*[![:space:]]}"}"
        if [[ "$pid_val" == "__NO_PID__" ]]; then
            sleep 1
            pid_val="$("$ADB_BIN" -s "$SERIAL" shell "pidof '$PACKAGE_NAME' 2>/dev/null || echo __NO_PID__" 2>/dev/null | tr -d '\r\n' || true)"
            pid_val="${pid_val#"${pid_val%%[![:space:]]*}"}"
            pid_val="${pid_val%"${pid_val##*[![:space:]]}"}"
            if [[ "$pid_val" == "__NO_PID__" ]]; then
                crash_or_anr_found=1
                failure_reasons+=("Process ${PACKAGE_NAME} is no longer running at ${elapsed}s")
                log_error "Process ${PACKAGE_NAME} exited unexpectedly!"
            fi
        elif [[ -z "$pid_val" ]]; then
            log_warn "ADB connection probe for pidof returned empty at ${elapsed}s (skipping process-exit conclusion)."
        fi

        if [[ "$fatal_exception_found" -eq 1 || "$chromium_fatal_found" -eq 1 || "$crash_or_anr_found" -eq 1 ]]; then
            if dump_ui_hierarchy; then
                log_info "Captured crash-state UI dump: ${UI_DUMP_FILE}"
            fi
            if capture_screenshot "$REMOTE_FAILURE_SCREENSHOT" "$FAILURE_SCREENSHOT_LOCAL" "crash/failure"; then
                failure_captured=1
            fi
            break
        fi

        if [[ "$WAIT_SECONDS" -eq 0 ]]; then
            break
        fi
    done

    log_step "Step 3 — Verify UI state (uiautomator dump) & capture verification screenshot"
    local missing_foreground_ui=0

    if [[ "$failure_captured" -eq 0 ]]; then
        local ui_ok=0 attempt focus_line=""
        for attempt in 1 2 3; do
            if dump_ui_hierarchy; then
                log_info "Saved UI hierarchy dump: ${UI_DUMP_FILE} (attempt ${attempt})"
                if grep -Eqi "$CRASH_DIALOG_REGEX" "$UI_DUMP_FILE" 2>/dev/null; then
                    crash_or_anr_found=1
                    missing_foreground_ui=1
                    failure_reasons+=("Crash/ANR dialog text found in ui_dump.xml")
                    log_error "Crash/ANR dialog detected in ${UI_DUMP_FILE}!"
                    break
                elif grep -q "package=\"${PACKAGE_NAME}\"" "$UI_DUMP_FILE" 2>/dev/null; then
                    log_info "Foreground UI verified: ${PACKAGE_NAME} is active in ui_dump.xml."
                    ui_ok=1
                    break
                fi
            fi
            if [[ "$attempt" -lt 3 ]]; then
                log_warn "Foreground UI not confirmed yet (attempt ${attempt}); re-launching and retrying dump..."
                "$ADB_BIN" -s "$SERIAL" shell am start -n "$COMPONENT" >/dev/null 2>&1 || true
                sleep 2
            fi
        done
        if [[ "$ui_ok" -eq 0 && "$crash_or_anr_found" -eq 0 ]]; then
            focus_line="$("$ADB_BIN" -s "$SERIAL" shell dumpsys window 2>/dev/null | tr -d '\r' | grep -E 'mCurrentFocus|mFocusedApp' || true)"
            if grep -q "$PACKAGE_NAME" <<< "$focus_line" && ! grep -Eqi "$CRASH_DIALOG_REGEX" <<< "$focus_line"; then
                log_warn "uiautomator dump did not show ${PACKAGE_NAME}, but dumpsys window confirms focus."
            else
                missing_foreground_ui=1
                failure_reasons+=("${PACKAGE_NAME} not found in foreground UI hierarchy (ui_dump.xml)")
                log_error "${PACKAGE_NAME} does NOT appear as a foreground package in ${UI_DUMP_FILE}!"
                log_error "Could not verify foreground UI for ${PACKAGE_NAME} (focus: ${focus_line:-unknown})."
            fi
        fi
    else
        missing_foreground_ui=1
    fi

    capture_screenshot "$REMOTE_FINAL_SCREENSHOT" "$FINAL_SCREENSHOT_LOCAL" "final state" || true

    if [[ "$missing_foreground_ui" -eq 1 && "$failure_captured" -eq 0 ]]; then
        capture_screenshot "$REMOTE_FAILURE_SCREENSHOT" "$FAILURE_SCREENSHOT_LOCAL" "failure" || true
        failure_captured=1
    fi

    log_step "Step 4 — Pull & summarize ${REMOTE_REPORT_PATH}"
    stop_logcat

    # Final check on logcat after stopping monitor
    if [[ "$fatal_exception_found" -eq 0 ]] && grep -q 'FATAL EXCEPTION' "$LOGCAT_FILE" 2>/dev/null; then
        fatal_exception_found=1
        failure_reasons+=("FATAL EXCEPTION detected in final logcat")
    fi
    if [[ "$chromium_fatal_found" -eq 0 ]] && grep -Eqi "$CHROMIUM_FATAL_REGEX" "$LOGCAT_FILE" 2>/dev/null; then
        chromium_fatal_found=1
        failure_reasons+=("Chromium fatal error detected in final logcat")
    fi

    local report_present=0
    local report_ls_out=""
    local report_fail_count=0
    local report_pass_count=0

    # Brief pause to let any pending report flush complete
    sleep 1
    report_ls_out="$("$ADB_BIN" -s "$SERIAL" shell "ls -la '$REMOTE_REPORT_PATH'" 2>&1 | tr -d '\r' || true)"
    if [[ -n "$report_ls_out" ]] && ! grep -qi 'No such file or directory' <<< "$report_ls_out"; then
        log_info "Remote report found: ${report_ls_out}"
        if "$ADB_BIN" -s "$SERIAL" pull "$REMOTE_REPORT_PATH" "$REPORT_FILE" >/dev/null 2>&1 && [[ -f "$REPORT_FILE" ]]; then
            report_present=1
            printf '\n--- Contents of %s ---\n' "$REPORT_FILE"
            cat "$REPORT_FILE"
            printf '\n--- End of report ---\n'

            report_pass_count="$(grep -Ec '(^|[^[:alnum:]_])PASS([^[:alnum:]_]|$)' "$REPORT_FILE" 2>/dev/null || true)"
            report_fail_count="$(grep -Ec '(^|[^[:alnum:]_])(FAIL|FAILED)([^[:alnum:]_]|$)' "$REPORT_FILE" 2>/dev/null || true)"
            report_pass_count="${report_pass_count:-0}"
            report_fail_count="${report_fail_count:-0}"

            if [[ "$report_fail_count" -gt 0 ]]; then
                failure_reasons+=("qb_test_report.txt contains ${report_fail_count} FAIL stage/line(s)")
            fi
        else
            log_warn "Remote report listed but could not be pulled to ${REPORT_FILE}."
        fi
    else
        log_info "No WebView test report at ${REMOTE_REPORT_PATH} (expected if 'Book Now' was not triggered during this run)."
    fi

    if [[ "$failure_captured" -eq 0 && "$report_fail_count" -gt 0 ]]; then
        capture_screenshot "$REMOTE_FAILURE_SCREENSHOT" "$FAILURE_SCREENSHOT_LOCAL" "report failure" || true
        failure_captured=1
    fi

    log_step "E2E Summary"
    local log_error_count=0
    local console_error_count=0
    log_error_count="$(grep -Ec 'FATAL EXCEPTION|AndroidRuntime|chromium.*(ERROR|FATAL)' "$LOGCAT_FILE" 2>/dev/null || true)"
    console_error_count="$(grep -Ec 'CONSOLE' "$LOGCAT_FILE" 2>/dev/null || true)"
    log_error_count="${log_error_count:-0}"
    console_error_count="${console_error_count:-0}"

    log_info "Target Serial : ${SERIAL}"
    log_info "Package       : ${PACKAGE_NAME}"
    log_info "Artifacts Dir : ${ARTIFACTS_DIR}"
    log_info "Logcat Errors : ${log_error_count} matching crash/error lines (CONSOLE lines: ${console_error_count})"

    if [[ -s "$LOGCAT_FILE" ]]; then
        local err_preview=""
        err_preview="$(grep -E 'FATAL EXCEPTION|AndroidRuntime|chromium.*(ERROR|FATAL)|CONSOLE' "$LOGCAT_FILE" | head -n 20 || true)"
        if [[ -n "$err_preview" ]]; then
            printf '\n--- Logcat Error / Console Highlights (up to 20 lines) ---\n%s\n' "$err_preview"
        fi
    fi

    if [[ "$report_present" -eq 1 ]]; then
        log_info "Report Stages : PASS=${report_pass_count}, FAIL=${report_fail_count}"
        if [[ "$report_fail_count" -gt 0 ]]; then
            printf '\n--- Failed Report Lines ---\n'
            grep -En '(^|[^[:alnum:]_])(FAIL|FAILED)([^[:alnum:]_]|$)' "$REPORT_FILE" || true
        fi
    fi

    local has_failure=0
    if [[ "$fatal_exception_found" -eq 1 || "$chromium_fatal_found" -eq 1 || "$crash_or_anr_found" -eq 1 || "$missing_foreground_ui" -eq 1 || "$report_fail_count" -gt 0 ]]; then
        has_failure=1
    fi

    printf '\n'
    if [[ "$has_failure" -eq 1 ]]; then
        log_error "VERDICT: E2E_REPORT_FAIL"
        for reason in "${failure_reasons[@]}"; do
            log_error "  - ${reason}"
        done
        exit 1
    fi

    if [[ "$report_present" -eq 1 ]]; then
        log_info "VERDICT: E2E_REPORT_PASS (all report stages passed, foreground UI verified, no fatal errors)"
        exit 0
    fi

    log_info "VERDICT: APP_LAUNCH_OK (no WebView run triggered yet)"
    log_info "Cold launch & foreground UI check passed. For full WebView report verification, pass e.g. --wait 120 and trigger 'Book Now'."
    exit 0
}

main "$@"
