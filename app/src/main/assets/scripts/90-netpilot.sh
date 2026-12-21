#!/system/bin/sh
# Magisk service.d / module service.sh entry point. Only the child waits for framework readiness.
NP_DIR=/data/adb/netpilot
[ -r "$NP_DIR/start.sh" ] || exit 0
umask 077
mkdir -p "$NP_DIR/logs" || exit 2
(
    NP_WAIT=0
    while [ "$(getprop sys.boot_completed)" != "1" ] && [ "$NP_WAIT" -lt 36 ]; do
        sleep 5
        NP_WAIT=$((NP_WAIT + 1))
    done
    [ "$(getprop sys.boot_completed)" = "1" ] || { echo 'BOOT_FRAMEWORK_WAIT_EXPIRED'; exit 3; }
    # Only a successful inventory with a framework entry can indicate removal.
    # Confirm twice to allow the package manager to finish an in-place update.
    missing_package() {
        NP_LIST=$(pm list packages --user 0 2>/dev/null) || return 1
        printf '%s\n' "$NP_LIST" | grep -qx 'package:android' || return 1
        if printf '%s\n' "$NP_LIST" | grep -qx 'package:dev.netpilot'; then return 1; fi
        return 0
    }
    if missing_package; then
        sleep 10
        if missing_package; then
            /system/bin/sh "$NP_DIR/uninstall.sh"
            exit $?
        fi
    fi
    [ -f "$NP_DIR/boot.enabled" ] || exit 0
    [ ! -f "$NP_DIR/run/stopped" ] || exit 0
    /system/bin/sh "$NP_DIR/start.sh" --boot
) </dev/null >>"$NP_DIR/logs/launcher.log" 2>&1 &
exit 0
