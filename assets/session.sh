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
    [ "$trial" != disabled ] && [ "$target" = stock ] || return 1
    for rx in "$base"/rx-*; do
        [ -d "$rx" ] && [ ! -L "$rx" ] && [ "$(stat -c %u:%a "$rx")" = 0:700 ] || continue
        [ "$(cat "$rx/closed/ticket")" = "$(basename "$rx" | cut -c4-) rx" ] &&
        [ "$(cat "$rx/state")" = RX_MARKER ] && [ ! -e "$rx/resume-pending" ] &&
        [ "$(stat -c %u:%a:%h "$rx/events")" = 0:600:1 ] && verify "$rx/events" "$trial" &&
        grep -qx 'READY EXCLUSIVE RX_ONLY' "$rx/events" &&
        grep -qx 'BOOT_MARKER VERIFIED' "$rx/events" &&
        grep -qx 'EXCLUSIVE RELEASED' "$rx/events" &&
        grep -qx 'DRIVER_TX UNCHANGED' "$rx/events" &&
        grep -qx 'UART_TX_BYTES 0' "$rx/events" &&
        grep -qx SERVICES_RESTORED "$rx/services.log" || continue
        return 0
    done
    return 1
}
trial=disabled
verify() {
    [ "$(sha256sum "$1" | cut -d' ' -f1)" = "$2" ]
}
aya=com.ayaneo.settings
gw=com.ayaneo.gamewindow
owners_match() {
    [ -c /dev/ttyHS1 ] && [ -r /dev/ttyHS1 ] && [ -w /dev/ttyHS1 ] || return 1
    # Stream the process table. A full snapshot can exceed Android argv limits.
    (set -o pipefail
    timeout 5 lsof 2>/dev/null | awk -v expected="$1" '
        NR==1 && /PID/ {header=1}
        /\/dev\/ttyHS1/ || /CHR[ \t]+239,1[ \t]/ {
            seen=1
            if ($2 != expected || expected=="none") bad=1
        }
        END {exit !(header && NR>1 && !bad && (seen || expected=="none"))}')
}
uart_free() { owners_match none; }
package_ready() {
    pkg=$(timeout 5 dumpsys package "$1") || return 1
    echo "$pkg" | grep -Fxq "    versionName=$2" &&
    echo "$pkg" | grep -Eq 'User 0: .*installed=true .*stopped=false .*enabled=0 '
}
baseline() {
    [ "$(am get-current-user)" = 0 ] &&
    package_ready "$aya" 1.1.109 && package_ready "$gw" 1.5.103 &&
    pidof "$aya" >/dev/null && gwpid=$(pidof "$gw") &&
    owners_match "$gwpid" || return 1
    services=$(dumpsys activity services "$gw") || return 1
    for component in WindowKeyEventService AyaAidlService NotificationService; do
        echo "$services" | grep -q "ServiceRecord.*\.$component " || return 1
    done
}
paused() {
    processes=$(ps -A -o NAME) || return 1
    echo "$processes" | grep -qx init || return 1
    if echo "$processes" | grep -Eq '^com\.ayaneo\.(settings|gamewindow)(:|$)'; then
        echo SERVICE_RESTART
        return 1
    fi
}
quiet() { paused && uart_free && paused; }
pause_services() {
    baseline && power || return 1
    mkdir resume-pending || return 1
    sync
    timeout 6 am force-stop --user 0 "$aya" &&
    timeout 6 am force-stop --user 0 "$gw" && quiet
}
resume_services() {
    [ -d resume-pending ] || return 0
    timeout 6 am startservice --user 0 -n "$gw/.service.NotificationService" >>services.log 2>&1 || :
    timeout 8 am start --user 0 -n "$aya/.ui.global.MainActivity" >>services.log 2>&1 || :
    for tick in 1 2 3 4 5; do
        sleep 1
        if baseline; then
            rmdir resume-pending || return 1
            echo SERVICES_RESTORED >> services.log
            return 0
        fi
    done
    echo RESTORE_UNCONFIRMED >> services.log
    return 1
}
# A normal vendor owner is valid only at preflight, or after a proven release
# and a subsequent Android boot. Never infer transfer completion from lsof alone.
boot_id() {
    value=$(cat /proc/sys/kernel/random/boot_id) || return 1
    echo "$value" | grep -Eq '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' || return 1
    printf '%s\n' "$value"
}
boot_changed() {
    current=$(boot_id) && original=$(cat start-boot-id) || return 1
    echo "$original" | grep -Eq '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' || return 1
    [ "$current" != "$original" ]
}
record_release() {
    [ -d authorization-used ] && [ ! -e release-boot-id ] &&
    current=$(boot_id) && original=$(cat start-boot-id) &&
    [ "$current" = "$original" ] && quiet >/dev/null || return 1
    printf '%s\n' "$current" > release-next && mv release-next release-boot-id && sync
}
finished_owner() {
    [ "$(cat state)" = FINISHED ] && [ "$(cat exit_code)" = 0 ] &&
    [ -d authorization-used ] && [ -s release-boot-id ] &&
    original=$(cat start-boot-id) && released=$(cat release-boot-id) &&
    current=$(boot_id) && [ "$original" = "$released" ] || return 1
    echo "$original" | grep -Eq '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' || return 1
    if [ "$current" != "$original" ] && baseline >/dev/null; then
        echo RESTORED
    elif quiet >/dev/null; then
        echo FREE
    else
        return 1
    fi
}
finish_services() {
    # A reboot may already have restored the exact vendor baseline.
    if baseline >/dev/null; then
        if [ -d resume-pending ]; then
            rmdir resume-pending || return 1
            echo SERVICES_RESTORED >> services.log
        fi
    else
        resume_services || return 1
    fi
    baseline >/dev/null
}
display_off() {
    (set -o pipefail
    dumpsys display | grep -E '^[[:space:]]*mScreenState=OFF[[:space:]]*$' >/dev/null)
}
power() {
    battery=$(dumpsys battery) || return 1
    echo "$battery" | grep -Eq '^[[:space:]]*(USB|AC) powered: true[[:space:]]*$' || return 1
    echo "$battery" | grep -Eq '^[[:space:]]*scale: 100[[:space:]]*$' || return 1
    level=$(echo "$battery" | sed -n 's/^[[:space:]]*level: \([0-9]*\)[[:space:]]*$/\1/p')
    [ "$level" -ge 60 ] && [ "$level" -le 100 ]
}
screen_off() {
    # The closed RX trial used display OFF. Also reject unknown power states.
    display_off && info=$(dumpsys power) &&
    echo "$info" | grep -Eq '^[[:space:]]*mWakefulness=(Asleep|Dozing)[[:space:]]*$'
}
engine_owner() {
    child=$(cat engine.pid) || return 1
    echo "$child" | grep -Eq '^[1-9][0-9]*$' || return 1
    expected=$(stat -c %d:%i engine) && [ -n "$expected" ] &&
    [ "$(stat -L -c %d:%i "/proc/$child/exe")" = "$expected" ] &&
    [ "$(cut -d" " -f4 "/proc/$child/stat")" = "$(cat pid)" ] &&
    paused && owners_match "$child" && paused &&
    [ "$(stat -L -c %d:%i "/proc/$child/exe")" = "$expected" ]
}
trial_session() {
    hardware_ready && [ "$(cat "$base/stock-trial-used/ticket")" = "$token" ] &&
    current=$(boot_id) && [ "$current" = "$(cat start-boot-id)" ]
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
  servicecheck)
    # Maintainer only. No UI entry point, engine, image or tty open.
    trap '' HUP
    power && baseline && [ ! -e "$dir" ] || exit 20
    mkdir "$dir"
    cd "$dir"
    mkdir "$base/active"
    finish_check() {
        result=$?
        trap - EXIT
        trap "" INT TERM
        if [ -f waking ]; then input keyevent KEYCODE_WAKEUP || :; fi
        if resume_services; then
            mv "$base/active" closed || exit 23
            echo "RESTORED result=$result"
        else
            echo RESTORE_UNCONFIRMED
            exit 22
        fi
        exit "$result"
    }
    trap finish_check EXIT
    trap "exit 27" INT TERM
    echo "$token servicecheck" > "$base/active/ticket"
    pause_services || exit 21
    echo PAUSED
    : > waking
    input keyevent KEYCODE_SLEEP
    sleep 2
    for tick in 1 2 3 4 5 6; do
        power && quiet || exit 24
        display_off || exit 25
        dumpsys power | grep 'mWakefulness=' || exit 25
        echo "OFF_FREE $tick"
        sleep 1
    done
    input keyevent KEYCODE_WAKEUP
    mv waking woke
    sleep 2
    quiet && (set -o pipefail; dumpsys power | grep -xE '[[:space:]]*mWakefulness=Awake[[:space:]]*' >/dev/null) || exit 26
    echo AWAKE_FREE
    exit 0 ;;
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
    if [ "$trial" != disabled ] && [ ! -e "$base/stock-trial-used" ] &&
       (target=stock; hardware_ready); then echo STOCK_TRIAL; fi
    if [ -c /dev/ttyHS1 ]; then echo UART; else echo UART_MISSING; fi
    if baseline >/dev/null; then echo UART_BASELINE; else echo UART_UNCONFIRMED; fi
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
    hardware_ready && power && baseline && [ ! -e "$base/stock-trial-used" ] || exit 6
    [ "$5" = fbb976de780654810c167a7273e71e92022c10db007acf129d82a4ab5583d7d2 ] || exit 6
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
    mkdir "$base/stock-trial-used"
    echo "$token" > "$base/stock-trial-used/ticket"
    boot_id > start-boot-id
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
        resume_services || echo RESTORE_UNCONFIRMED >> services.log
        echo PREPARE_FAILED > state
        restore global stay_on_while_plugged_in "$(cat stay)" || :
        restore system screen_off_timeout "$(cat timeout)" || :
    }
    trap before_engine_failure EXIT
    pause_services || exit 10
    echo WAIT_SCREEN > state
    attempts=30
    until screen_off; do
        quiet && power || exit 10
        [ "$attempts" -gt 0 ] || exit 9
        attempts=$((attempts-1))
        sleep 1
    done
    for tick in 1 2 3 4 5; do
        sleep 1
        quiet && power && screen_off || exit 9
    done
    screen_off || exit 9
    for app in com.ayaneo.settings com.ayaneo.gamewindow strace konkr-bpf stock_flash community_flash stock_v8_flash alpha3_flash alpha4_flash alpha5_flash alpha6_flash; do
        if pidof "$app" >/dev/null 2>&1; then exit 10; fi
    done
    trial_session && power && quiet && [ ! -e arm ] || exit 11
    verify input.bin "$hash"
    verify engine "$(cat engine.sha)"
    verify worker.sh "$(cat worker.sha)"
    [ "$(stat -c %u:%a:%h engine)" = 0:700:1 ] &&
    [ "$(stat -c %u:%a:%h input.bin)" = 0:600:1 ] &&
    [ "$(stat -c %u:%a:%h worker.sh)" = 0:600:1 ] || exit 11
    screen_off && quiet && power || exit 11
    cut -d. -f1 /proc/uptime > engine.start
    trap - EXIT
    echo RUNNING > state
    rc=0
    ./engine <input.bin >run.log 2>&1 &
    child=$!
    echo "$child" > engine.pid
    wait "$child" || rc=$?
    echo "EXIT_CODE $rc" >> run.log
    echo "$rc" > exit_code
    if [ "$rc" = 0 ]; then
        record_release || echo RELEASE_UNCONFIRMED >> services.log
    fi
    echo FINISHED > next
    mv next state ;;
  status)
    state=$(cat state)
    case "$state" in
      FINISHED)
        owner=$(finished_owner) || owner=UNKNOWN
        echo "FINISHED $(cat exit_code) $owner" ;;
      RUNNING|PREPARING|WAIT_SCREEN)
        [ -f pid ] && kill -0 "$(cat pid)" 2>/dev/null || exit 12
        [ "$(cut -d" " -f22 /proc/$(cat pid)/stat)" = "$(cat birth)" ] || exit 12
        if [ "$state" = RUNNING ] && [ -f engine.pid ] &&
           [ "$(tail -n 1 run.log)" = WAIT_BOOT_MARKER ] &&
           screen_off && power && engine_owner && screen_off &&
           [ "$(tail -n 1 run.log)" = WAIT_BOOT_MARKER ]; then
            age=$(($(cut -d. -f1 /proc/uptime)-$(cat engine.start)))
            if [ "$age" -ge 0 ] && [ "$age" -le 12 ]; then state=UART_READY; fi
        fi
        echo "$state" ;;
      *) exit 13 ;;
    esac
    if [ -f run.log ]; then cat run.log; fi ;;
  authorize)
    trial_session && power && awake && engine_owner || exit 14
    [ "$(cat state)" = RUNNING ] && [ ! -e arm ] || exit 15
    [ -s birth ] && [ "$(cut -d" " -f22 /proc/$(cat pid)/stat)" = "$(cat birth)" ] || exit 15
    [ "$(tail -n 1 run.log)" = WAIT_ARM ] && grep -qx 'BOOT_MARKER VERIFIED' run.log || exit 16
    [ "$(wc -l < run.log | tr -d ' ')" = 5 ] && power && awake || exit 16
    mkdir authorization-used
    (set -C; : > arm)
    echo AUTHORIZED ;;
  complete)
    boot_changed && finished_owner >/dev/null || exit 17
    [ ! -e closed ] && [ -d authorization-used ] || exit 17
    restore global stay_on_while_plugged_in "$(cat stay)"
    restore system screen_off_timeout "$(cat timeout)"
    finish_services || exit 17
    mv "$base/active" "$dir/closed"
    echo CLOSED ;;
  *) exit 18 ;;
esac
