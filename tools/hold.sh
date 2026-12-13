#!/system/bin/sh
# One owner observation. No firmware, broadcast, service or controller actions.
set -eu
umask 077
export PATH=/system/bin
[ "$(id -u)" = 0 ] && [ "$(id -Z)" = u:r:xsud:s0 ] || exit 1
[ "$(getprop ro.product.device)" = PocketFITElite ] || exit 2
[ "$(getprop ro.build.display.id)" = 01.00_20260409_private_user ] || exit 3
[ "$(stat -c %u:%a .)" = 0:700 ] || exit 4
[ "$(sha256sum hold | cut -c1-64)" = "$1" ] || exit 5
[ "$(stat -c %u:%a:%h hold)" = 0:700:1 ] || exit 6
mkdir once
powered() {
    dumpsys battery > battery
    grep -Eq '^ *(USB|AC) powered: true' battery &&
    grep -Eq '^ *scale: 100$' battery &&
    grep -Eq '^ *level: (100|[6-9][0-9])$' battery
}
off() {
    dumpsys display | grep -Eq '^ *mScreenState=OFF *$' &&
    dumpsys power | grep -Eq '^ *mWakefulness=(Dozing|Asleep) *$'
}
scan() {
    lsof > files 2>/dev/null || return 1
    grep -q PID files || return 1
    # Match character device aliases as well as the expected path.
    grep -E '(/dev/ttyHS1$|[[:space:]]CHR[[:space:]]+239,1[[:space:]])' files > matches || [ "$?" = 1 ] || return 1
    sed -E 's/^[^[:space:]]+[[:space:]]+([0-9]+)[[:space:]].*/\1/' matches > owners
    rm -f files
}
[ ! -e /data/local/konkr-mcu/active ] || exit 7
powered || exit 8
[ "$(stat -c %t:%T /dev/ttyHS1)" = ef:1 ] || exit 9
gw=$(pidof com.ayaneo.gamewindow)
scan && [ "$(cat owners)" = "$gw" ] || exit 10
echo BASELINE_GAMEWINDOW
child=
cleanup() {
    if [ -n "$child" ]; then
        kill "$child" 2>/dev/null || :
        wait "$child" 2>/dev/null || :
    fi
    input keyevent KEYCODE_WAKEUP || :
}
trap cleanup EXIT
input keyevent KEYCODE_SLEEP
sleep 3
for i in 1 2; do
    off && scan && [ ! -s owners ] || exit 11
done
powered && off && [ ! -e /data/local/konkr-mcu/active ] || exit 12
echo OFF_NO_OWNER
./hold > result &
child=$!
sleep 0.12
if ! grep -q '^READY EXCLUSIVE HOLD_ONLY$' result; then
    cat result
    exit 13
fi
echo HOLD_STARTED
scan && [ "$(cat owners)" = "$child" ] || exit 14
input keyevent KEYCODE_WAKEUP
samples=0
while kill -0 "$child" 2>/dev/null; do
    scan || exit 15
    if ! kill -0 "$child" 2>/dev/null; then break; fi
    if [ "$(cat owners)" != "$child" ]; then
        echo COMPETING_OR_LOST_OWNER
        exit 16
    fi
    samples=$((samples+1))
    sleep 0.1
done
rc=0
wait "$child" || rc=$?
child=
trap - EXIT
cat result
echo "OWNER_SAMPLES $samples"
[ "$samples" -ge 2 ] && [ "$rc" = 0 ] && grep -qx 'EXCLUSIVE RELEASED' result || exit 17
echo HOLD_RELEASED
for i in 1 2 3; do
    sleep 1
    scan || exit 18
    if [ "$(cat owners)" = "$gw" ] && [ "$(pidof com.ayaneo.gamewindow)" = "$gw" ]; then
        echo GAMEWINDOW_RETURNED
        exit 0
    fi
done
echo GAMEWINDOW_UNCONFIRMED
exit 19
