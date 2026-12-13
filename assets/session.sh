#!/system/bin/sh
# Invoked through xsu with a fixed verb and a locally generated ticket.
set -eu
umask 077
export PATH=/system/bin:/system/xbin
base=/data/local/konkr-mcu
verb=$1
token=$2
target=$3
case "$target" in
  alpha6) hash=23b688c47f481ba1128fb61a805c63d131a9853380eaef96dc46b8e81dad0ff3 ;;
  stock) hash=fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd ;;
  *) exit 2 ;;
esac
echo "$token" | grep -Eq '^[0-9a-f]{32}$' || exit 2
dir=$base/$token
[ "$(id -u)" = 0 ] && [ "$(id -Z)" = u:r:xsud:s0 ] || exit 3
[ "$(getprop ro.product.device)" = PocketFITElite ] &&
[ "$(getprop ro.product.model)" = 'Pocket FIT Elite' ] &&
[ "$(getprop ro.board.platform)" = sun ] &&
[ "$(getprop ro.soc.model)" = SM8750P ] &&
[ "$(getprop ro.product.cpu.abi)" = arm64-v8a ] &&
[ "$(getprop ro.build.display.id)" = 01.00_20260409_private_user ] || exit 4

hardware_ready() {
    # No validated physical B vs AB identifier or mobile hotkey sequence yet.
    # A cached version, board name or image hash cannot satisfy this check.
    return 1
}
verify() {
    [ "$(sha256sum "$1" | cut -d' ' -f1)" = "$2" ]
}
uart_free() {
    [ -c /dev/ttyHS1 ] && [ -r /dev/ttyHS1 ] && [ -w /dev/ttyHS1 ] || return 1
    owners=$(lsof 2>/dev/null) || return 1
    echo "$owners" | grep -q PID || return 1
    if echo "$owners" | grep -Fq /dev/ttyHS1; then return 1; fi
    return 0
}
power() {
    battery=$(dumpsys battery) || return 1
    echo "$battery" | grep -Eq '^[[:space:]]*(USB|AC) powered: true[[:space:]]*$' || return 1
    echo "$battery" | grep -Eq '^[[:space:]]*scale: 100[[:space:]]*$' || return 1
    level=$(echo "$battery" | sed -n 's/^[[:space:]]*level: \([0-9]*\)[[:space:]]*$/\1/p')
    [ "$level" -ge 60 ] && [ "$level" -le 100 ]
}
awake() {
    [ "$(settings get global stay_on_while_plugged_in)" = 7 ] &&
    [ "$(settings get system screen_off_timeout)" = 600000 ] || return 1
    info=$(dumpsys power) || return 1
    echo "$info" | grep -Eq '^[[:space:]]*mWakefulness=Awake[[:space:]]*$' &&
    echo "$info" | grep -Eq '^[[:space:]]*mStayOn=true[[:space:]]*$'
}
restore() {
    echo "$3" | grep -Eq '^(null|[0-9]+)$' || return 1
    if [ "$3" = null ]; then settings delete "$1" "$2" >/dev/null
    else settings put "$1" "$2" "$3"; fi
    [ "$(settings get "$1" "$2")" = "$3" ]
}
if [ ! -e "$base" ]; then mkdir -m 700 "$base"; fi
[ ! -L "$base" ] && [ "$(stat -c '%u:%a' "$base")" = 0:700 ] || exit 5

case "$verb" in
  archive)
    [ "$(cat "$dir/closed/ticket")" = "$token $target" ] || exit 7
    cat "$dir/run.log"
    exit 0 ;;
  fixture)
    [ ! -e "$base/active" ] && [ -f "$4/data" ] && [ "$(stat -c %s "$4/data")" = 58568 ] || exit 19
    verify "$4/helper" "$5"
    echo STAGED
    exit 0 ;;
  probe)
    if [ ! -e "$base/active" ]; then echo IDLE; else echo ACTIVE; fi
    if [ -c /dev/ttyHS1 ]; then echo UART; else echo UART_MISSING; fi
    if uart_free; then echo FREE; else echo NOT_FREE; fi
    if [ -r /data/system/aya/aya_firmware_local_version.conf ]; then echo CACHE; fi
    # Empty input must cause the packaged engine to exit before opening UART.
    mkdir "$dir"
    cd "$dir"
    echo DIRECTORY
    cat "$4/helper" > engine
    verify engine "$5"
    chmod 700 engine
    rc=0
    ./engine </dev/null > probe.log 2>&1 || rc=$?
    if [ -r probe.log ]; then echo JOURNAL; fi
    if [ "$rc" = 2 ] && grep -qx 'ERROR ALPHA 6 SHA256' probe.log; then echo HELPER; fi
    rm -f engine probe.log
    cd "$base"
    rmdir "$dir"
    exit 0 ;;
  prepare)
    hardware_ready && power && uart_free || exit 6
    [ ! -e "$dir" ] && [ ! -L "$dir" ] || exit 6
    mkdir "$base/active"
    printf '%s %s\n' "$token" "$target" > "$base/active/ticket"
    mkdir "$dir"
    cd "$dir"
    cat "$4/helper" > engine
    cat "$4/data" > input.bin
    cat "$4/task" > worker.sh
    verify engine "$5"
    verify worker.sh "$6"
    printf '%s\n' "$5" > engine.sha
    printf '%s\n' "$6" > worker.sha
    verify input.bin "$hash"
    chmod 700 engine
    settings get global stay_on_while_plugged_in > stay
    settings get system screen_off_timeout > timeout
    for f in stay timeout; do grep -Eq '^(null|[0-9]+)$' "$f"; done
    sync
    # Only the pre-launch owner may roll back a partial settings change.
    undo_before_launch() {
        restore global stay_on_while_plugged_in "$(cat stay)" || :
        restore system screen_off_timeout "$(cat timeout)" || :
        echo PREPARE_FAILED > state
    }
    trap undo_before_launch EXIT
    settings put global stay_on_while_plugged_in 7
    settings put system screen_off_timeout 600000
    awake
    echo PREPARING > state
    trap - EXIT
    toybox setsid /system/bin/sh "$dir/worker.sh" worker "$token" "$target" </dev/null >worker.log 2>&1 &
    for tick in 1 2 3 4 5; do
        if [ -s birth ] && kill -0 "$(cat pid)" 2>/dev/null; then break; fi
        sleep 1
    done
    [ -s birth ] && kill -0 "$(cat pid)" 2>/dev/null || exit 8
    echo STARTED
    exit 0 ;;
esac
[ "$(cat "$base/active/ticket")" = "$token $target" ] || exit 7
[ ! -L "$dir" ] && [ "$(stat -c %u:%a "$dir")" = 0:700 ] || exit 7
cd "$dir"
case "$verb" in
  worker)
    trap '' HUP
    [ "$(cat state)" = PREPARING ] && mkdir started || exit 8
    echo "$$" > pid
    cut -d" " -f22 /proc/$$/stat > birth
    before_engine_failure() {
        echo PREPARE_FAILED > state
        restore global stay_on_while_plugged_in "$(cat stay)" || :
        restore system screen_off_timeout "$(cat timeout)" || :
    }
    trap before_engine_failure EXIT
    # Candidate sequence only. A no-write console trial is required first.
    attempts=30
    until dumpsys power | grep -Eq '^[[:space:]]*mWakefulness=Asleep[[:space:]]*$'; do
        [ "$attempts" -gt 0 ] || exit 9
        attempts=$((attempts-1))
        sleep 1
    done
    sleep 5
    dumpsys power | grep -Eq '^[[:space:]]*mWakefulness=Asleep[[:space:]]*$'
    for app in com.ayaneo.settings com.ayaneo.gamewindow strace konkr-bpf stock_flash community_flash stock_v8_flash alpha3_flash alpha4_flash alpha5_flash alpha6_flash; do
        if pidof "$app" >/dev/null 2>&1; then exit 10; fi
    done
    hardware_ready && power && uart_free && [ ! -e arm ] || exit 11
    verify input.bin "$hash"
    verify engine "$(cat engine.sha)"
    verify worker.sh "$(cat worker.sha)"
    [ "$(stat -c %u:%a:%h engine)" = 0:700:1 ] &&
    [ "$(stat -c %u:%a:%h input.bin)" = 0:600:1 ] &&
    [ "$(stat -c %u:%a:%h worker.sh)" = 0:600:1 ] || exit 11
    trap - EXIT
    echo RUNNING > state
    rc=0
    ./engine <input.bin >run.log 2>&1 || rc=$?
    echo "EXIT_CODE $rc" >> run.log
    echo "$rc" > exit_code
    echo FINISHED > next
    mv next state ;;
  status)
    state=$(cat state)
    case "$state" in
      FINISHED)
        free=UNKNOWN
        if uart_free; then free=FREE; fi
        echo "FINISHED $(cat exit_code) $free" ;;
      RUNNING|PREPARING)
        [ -f pid ] && kill -0 "$(cat pid)" 2>/dev/null || exit 12
        [ "$(cut -d" " -f22 /proc/$(cat pid)/stat)" = "$(cat birth)" ] || exit 12
        echo "$state" ;;
      *) exit 13 ;;
    esac
    if [ -f run.log ]; then cat run.log; fi ;;
  authorize)
    hardware_ready && power && awake || exit 14
    [ "$(cat state)" = RUNNING ] && [ ! -e arm ] || exit 15
    [ -s birth ] && [ "$(cut -d" " -f22 /proc/$(cat pid)/stat)" = "$(cat birth)" ] || exit 15
    [ "$(tail -n 1 run.log)" = WAIT_ARM ] && grep -qx 'BOOT_MARKER VERIFIED' run.log || exit 16
    mkdir authorization-used
    (set -C; : > arm)
    echo AUTHORIZED ;;
  complete)
    [ "$(cat state)" = FINISHED ] && [ "$(cat exit_code)" = 0 ] && uart_free || exit 17
    [ ! -e closed ] && [ -d authorization-used ] || exit 17
    restore global stay_on_while_plugged_in "$(cat stay)"
    restore system screen_off_timeout "$(cat timeout)"
    mv "$base/active" "$dir/closed"
    echo CLOSED ;;
  *) exit 18 ;;
esac
