#!/system/bin/sh
# A missing runtime must never discard the only ownership record.
set -e
NP_DIR=/data/adb/netpilot
NP_APK="$NP_DIR/runtime/netpilot.apk"
NP_MAIN=dev.netpilot.service.RootSupervisor.RootSupervisorMain
umask 077
mkdir -p "$NP_DIR/run"
touch "$NP_DIR/run/stopped"
[ -s "$NP_APK" ] || {
    echo 'Runtime missing. Reinstall the guardian from the signed app to recover settings.'
    exit 5
}
CLASSPATH="$NP_APK" /system/bin/app_process /system/bin --nice-name=netpilot-cleanup "$NP_MAIN" --request-cleanup || {
    echo 'Restore incomplete. Retained NetPilot files.'
    exit 5
}
rm -f /data/adb/service.d/90-netpilot.sh
if [ -f /data/adb/modules/netpilot-guardian/module.prop ] && grep -q '^id=netpilot-guardian$' /data/adb/modules/netpilot-guardian/module.prop; then
    rm -rf /data/adb/modules/netpilot-guardian
fi
rm -rf /data/adb/netpilot
echo 'NetPilot guardian removed. Owned system changes restored.'
