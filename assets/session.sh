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
    if [ "$community" = enabled ]; then
        [ "$trial" = disabled ] && [ "$stock_log" = disabled ] && backup_ready
        return $?
    fi
    [ "$trial" != disabled ] || return 1
    if [ "$stock_log" = disabled ]; then
        [ "$target" = stock ] || return 1
    else
        [ "$target" = alpha6 ] && stock_closed || return 1
    fi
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
stock_log=disabled
community=disabled
entry=disabled
entry_sha=3d0b6fe881a948b7925a2ee5ef7feda292cffc07bfb4ade70738e799902d3d9d
stock_digest=fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd
# This copy survives app updates. A backup is never an authorization ticket.
backup_ready() {
    backup=$base/original-v8
    if [ ! -e "$backup" ]; then
        # A completed supervised stock restore already has a separate protected copy.
        [ -f "$base/stock-trial-used/ticket" ] || return 1
        prior=$(cat "$base/stock-trial-used/ticket") || return 1
        echo "$prior" | grep -Eq '^[0-9a-f]{32}$' || return 1
        [ "$(cat "$base/$prior/closed/ticket")" = "$prior stock" ] || return 1
        backup=$base/$prior/input.bin
    fi
    [ -f "$backup" ] && [ ! -L "$backup" ] &&
    [ "$(stat -c %u:%a:%h "$backup")" = 0:600:1 ] && verify "$backup" "$stock_digest"
}
stock_closed() {
    prior=$(cat "$base/stock-trial-used/ticket") || return 1
    echo "$prior" | grep -Eq '^[0-9a-f]{32}$' || return 1
    prev=$base/$prior
    [ ! -L "$prev" ] && [ "$(stat -c %u:%a "$prev")" = 0:700 ] &&
    [ "$(cat "$prev/closed/ticket")" = "$prior stock" ] &&
    [ -d "$prev/authorization-used" ] && [ ! -e "$prev/resume-pending" ] &&
    [ "$(cat "$prev/state")" = FINISHED ] && [ "$(cat "$prev/exit_code")" = 0 ] &&
    [ -s "$prev/start-boot-id" ] && [ "$(cat "$prev/start-boot-id")" = "$(cat "$prev/release-boot-id")" ] &&
    [ "$(cat "$prev/services.log")" = SERVICES_RESTORED ] &&
    [ ! -L "$prev/run.log" ] && [ "$(stat -c %u:%a:%h "$prev/run.log")" = 0:600:1 ] &&
    verify "$prev/run.log" "$stock_log" &&
    verify "$prev/input.bin" fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd
}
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
window_ready() {
    [ "$(am get-current-user)" = 0 ] &&
    package_ready "$gw" 1.5.103 && gwpid=$(pidof "$gw") &&
    owners_match "$gwpid" || return 1
    services=$(dumpsys activity services "$gw") || return 1
    for component in WindowKeyEventService AyaAidlService NotificationService; do
        echo "$services" | grep -q "ServiceRecord.*\.$component " || return 1
    done
}
baseline() {
    package_ready "$aya" 1.1.109 && pidof "$aya" >/dev/null && window_ready
}
settings_missing() {
    ! pidof "$aya" >/dev/null && window_ready || return 1
    details=$(timeout 5 dumpsys package "$aya") || return 1
    echo "$details" | grep -Fxq '    versionName=1.1.109' &&
    echo "$details" | grep -Eq 'User 0: .*installed=true .*enabled=0 '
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
    elif [ "$current" != "$original" ] && settings_missing >/dev/null; then
        echo SETTINGS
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
    # Charge is mandatory on every power source. Reject simulated battery data.
    if echo "$battery" | grep -q 'UPDATES STOPPED'; then return 1; fi
    echo "$battery" | grep -Eq '^[[:space:]]*scale: 100[[:space:]]*$' || return 1
    level=$(echo "$battery" | sed -n 's/^[[:space:]]*level: \([0-9]*\)[[:space:]]*$/\1/p')
    [ -n "$level" ] && [ "$level" -ge 60 ] && [ "$level" -le 100 ]
}
# The detached worker owns a timed CPU lock, including the deliberate display-off
# interval. The kernel timeout is in ns. No activity or USB connection is needed.
cpu_held() {
    holder=$(cat pid) && echo "$holder" | grep -Eq '^[1-9][0-9]*$' &&
    grep -qw "konkr_mcu_$holder" /sys/power/wake_lock
}
hold_cpu() {
    [ "$(cat pid)" = "$$" ] &&
    echo "konkr_mcu_$$ 2400000000000" > /sys/power/wake_lock && cpu_held
}
release_cpu() {
    echo "konkr_mcu_$$" > /sys/power/wake_unlock && ! cpu_held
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
    hardware_ready || return 1
    if [ "$community" = enabled ]; then
        [ "$(cat "$base/active/ticket")" = "$token $target" ] &&
        [ "$(cat operation)" = "$token $target" ] || return 1
    else
        [ "$(cat "$base/$target-trial-used/ticket")" = "$token" ] || return 1
    fi
    current=$(boot_id) && [ "$current" = "$(cat start-boot-id)" ]
}
awake() {
    [ "$(settings get global stay_on_while_plugged_in)" = 7 ] &&
    [ "$(settings get system screen_off_timeout)" = 2400000 ] || return 1
    info=$(dumpsys power) || return 1
    echo "$info" | grep -Eq '^[[:space:]]*mWakefulness=Awake[[:space:]]*$' &&
    echo "$info" | grep -Eq '^[[:space:]]*mUserInactiveOverrideFromWindowManager=false[[:space:]]*$' &&
    echo "$info" | grep -Eq '^[[:space:]]*Screen off timeout: 2400000 ms[[:space:]]*$'
}
restore() {
    echo "$3" | grep -Eq '^(null|[0-9]+)$' || return 1
    if [ "$3" = null ]; then settings delete "$1" "$2" >/dev/null
    else settings put "$1" "$2" "$3"; fi
    [ "$(settings get "$1" "$2")" = "$3" ]
}
# Only the pre-engine EXIT traps can archive an attempt without a transfer.
# Never infer cancellation from a missing process or a failed xsu call.
abort_preparation() {
    [ ! -e engine.start ] && [ ! -e engine.pid ] && [ ! -e run.log ] &&
    [ ! -e authorization-used ] && [ ! -e arm ] && [ ! -e cancelled ] &&
    [ "$(cat "$base/active/ticket")" = "$token $target" ] || return 1
    echo PREPARE_FAILED > state || return 1
    failed=0
    restore global stay_on_while_plugged_in "$(cat stay)" || failed=1
    restore system screen_off_timeout "$(cat timeout)" || failed=1
    finish_services || failed=1
    [ "$failed" = 0 ] && [ ! -e resume-pending ] || return 1
    mv "$base/active" cancelled
}
# Match the entire native transcript, including the final newline. Zero ACKs
# alone cannot exclude a partial first write.
expected_failure() {
    case "$target" in stock) label='STOCK V8';; alpha6) label='ALPHA 6';; *) return 1;; esac
    if [ "$rc" = 2 ]; then
        echo "ERROR $label SHA256"
    else
        echo "$label SHA256 VERIFIED"
        if [ "$rc" = 3 ]; then
            echo "$failure"
        else
            echo "READY $label UART"
            echo WAIT_BOOT_MARKER
            if [ -n "$detail" ]; then echo "$detail"; fi
            if [ "$rc" != 10 ]; then
                echo 'BOOT_MARKER VERIFIED'
                echo WAIT_ARM
                if [ "$rc" = 18 ]; then
                    echo ARM_TIMEOUT_OR_UNEXPECTED_RX
                else
                    echo ARM_CONFIRMED
                    for n in 4 3 2 1; do
                        echo "PREWRITE_COUNTDOWN $n"
                        if [ "$n" = "$last" ]; then break; fi
                    done
                fi
            fi
            printf '%s\n' 'BLOCKS_SENT 0' 'ACKS_VERIFIED 0' 'QUIT_SENT 0' 'STARTUP_MARKER 0' "ENGINE_CODE $rc"
        fi
    fi
    echo "EXIT_CODE $rc"
}
before_write() {
    [ "$community" = enabled ] && [ "$(cat operation)" = "$token $target" ] || return 1
    if [ -e pid ]; then
        holder=$(cat pid) && echo "$holder" | grep -Eq '^[1-9][0-9]*$' &&
        [ ! -e "/proc/$holder" ] || return 1
    fi
    case "$(cat state)" in
        PREPARE_FAILED)
            [ ! -e engine.start ] && [ ! -e engine.pid ] && [ ! -e run.log ] &&
            [ ! -e authorization-used ] && [ ! -e arm ] && [ ! -e exit_code ]
            return $? ;;
        FINISHED) ;;
        *) return 1 ;;
    esac
    [ -s pid ] && [ -s engine.start ] && child=$(cat engine.pid) &&
    echo "$child" | grep -Eq '^[1-9][0-9]*$' && [ ! -e "/proc/$child" ] || return 1
    rc=$(cat exit_code) || return 1
    if [ -n "$entry_sha" ] && [ "$(cat engine.sha 2>/dev/null)" = "$entry_sha" ]; then
        [ ! -e arm ] && [ ! -e authorization-used ] &&
        verify engine "$entry_sha" && [ "$(cat entry.request)" = R ] || return 1
        case "$rc" in 3|3[0-9]) ;; *) return 1;; esac
        awk -v rc="$rc" '
            NR==1 && $0=="ENTRY RX ONLY" {next}
            NR==2 && rc==3 && ($0=="OPEN FAILED" || $0=="ENTRY_RESULT 3" || $0=="EXCLUSIVE RELEASED") {next}
            NR==3 && rc==3 && $0=="ENTRY_RESULT 3" {next}
            NR==2 && rc>=30 && $0=="WAIT_BOOT_MARKER" {next}
            NR==3 && rc>=30 && /^RX_BYTES [0-9]+$/ {next}
            NR==4 && rc>=30 && /^ELAPSED_MS [0-9]+$/ {next}
            NR==5 && rc>=30 && /^DRIVER_TX (UNCHANGED|UNKNOWN)$/ {next}
            NR==6 && rc>=30 && $0=="EXCLUSIVE RELEASED" {next}
            NR==7 && rc>=30 && $0=="ENTRY_RESULT " rc {next}
            $0=="UART_TX_BYTES 0" && ((rc==3 && (NR==3 || NR==4)) || (rc>=30 && NR==8)) {stop=NR; next}
            stop && NR==stop+1 && $0=="EXIT_CODE " rc {done=NR; next}
            {bad=1}
            END {exit (bad || !done || NR!=done)}' run.log
        return $?
    fi
    case "$rc" in
        2|3|10|18) [ ! -e arm ] && [ ! -e authorization-used ] || return 1 ;;
        17) [ -f arm ] && [ -d authorization-used ] || return 1 ;;
        *) return 1 ;;
    esac
    failure= last= detail=
    case "$rc" in
        10) # Older workers have no BOOT_RX record. Always match the full transcript.
            fourth=$(sed -n '4p' run.log) || return 1
            if [ "$fourth" != 'BLOCKS_SENT 0' ]; then
                echo "$fourth" | grep -Eq '^BOOT_RX 3[1-9] [0-9]{1,5} ([0-9]{1,10}|UNKNOWN)$' || return 1
                detail=$fourth
            fi ;;
        3) failure=$(sed -n '2p' run.log)
           case "$failure" in 'ERROR OPEN'|'ERROR TERMIOS'|'ERROR EXCLUSIVE'|'ERROR EXCLUSIVE VERIFY') ;; *) return 1;; esac ;;
        17) last=$(grep '^PREWRITE_COUNTDOWN ' run.log | tail -1 | cut -d' ' -f2)
            case "$last" in 1|2|3|4) ;; *) return 1;; esac ;;
    esac
    actual=$(sha256sum <run.log) && expected=$(expected_failure | sha256sum) &&
    [ -n "$actual" ] && [ "$actual" = "$expected" ]
}
close_failed() {
    mkdir closing || return 1
    trap 'rmdir closing' EXIT
    [ "$(cat "$base/active/ticket")" = "$token $target" ] && [ ! -e failed ] &&
    before_write && { uart_free || window_ready; } || return 1
    if [ -f pid ] && cpu_held; then
        echo "konkr_mcu_$holder" > /sys/power/wake_unlock && ! cpu_held || return 1
    fi
    restore global stay_on_while_plugged_in "$(cat stay)" &&
    restore system screen_off_timeout "$(cat timeout)" &&
    finish_services && [ ! -e resume-pending ] &&
    [ "$(cat "$base/active/ticket")" = "$token $target" ] &&
    mv "$base/active" failed
}
# Reattach only to a bound community ticket. Discovery cannot arm a worker.
discover() {
    [ -e "$base/active" ] || { echo IDLE; return 0; }
    [ ! -L "$base/active" ] && [ -f "$base/active/ticket" ] &&
    [ ! -L "$base/active/ticket" ] &&
    [ "$(stat -c %u:%a:%h "$base/active/ticket")" = 0:600:1 ] || return 1
    IFS=' ' read -r key kind extra < "$base/active/ticket" || return 1
    echo "$key" | grep -Eq '^[0-9a-f]{32}$' || return 1
    case "$kind" in stock|alpha6) ;; *) return 1 ;; esac
    [ "$(cat "$base/active/ticket")" = "$key $kind" ] &&
    [ ! -L "$base/$key" ] && [ "$(stat -c %u:%a "$base/$key")" = 0:700 ] &&
    cd "$base/$key" && [ "$(cat operation)" = "$key $kind" ] || return 1
    armed=0
    if [ -d authorization-used ] && [ -f arm ]; then armed=1; fi
    echo "FOUND $key $kind $armed"
}
# Never replay settings from a historical ticket.
archived() (
    cd "$1" || exit 1
    [ ! -e resume-pending ] || exit 1
    key=$(basename "$1")
    for end in closed failed cancelled; do
        [ -f "$end/ticket" ] || continue
        entry=$(cat "$end/ticket") || exit 1
        case "$entry" in
            "$key servicecheck") [ "$end" = closed ] && [ ! -e run.log ] && [ ! -e engine.start ] && [ ! -e arm ]; exit $? ;;
            "$key stock"|"$key alpha6") ;;
            *) exit 1;;
        esac
        case "$end" in
            closed) [ "$(cat state)" = FINISHED ] && [ "$(cat exit_code)" = 0 ] &&
                [ -d authorization-used ] && [ -s run.log ] && [ -s release-boot-id ] &&
                [ "$(tail -n 1 run.log)" = "EXIT_CODE 0" ] &&
                grep -qx 'ACKS_VERIFIED 1010' run.log && grep -qx 'STARTUP_MARKER VERIFIED' run.log &&
                grep -qx 'QUIT_SENT 1' run.log && grep -qx 'ENGINE_CODE 0' run.log || exit 1 ;;
            failed) token=$key; target=$(echo "$entry" | cut -d' ' -f2); before_write || exit 1 ;;
            cancelled) [ "$(cat state)" = PREPARE_FAILED ] && [ ! -e run.log ] &&
                [ ! -e engine.start ] && [ ! -e engine.pid ] &&
                [ ! -e arm ] && [ ! -e authorization-used ] || exit 1 ;;
        esac
        exit 0
    done
    exit 1
)
reset_allowed() {
    [ "$community" = enabled ] && [ -d "$base/active" ] &&
    [ ! -e "$base/active/ticket" ] || return 1
    for item in "$base"/*; do
        [ ! -L "$item" ] || return 1
        if [ -e "$item/run.log" ] || [ -e "$item/operation" ] || [ -e "$item/engine.start" ]; then
            basename "$item" | grep -Eq '^[0-9a-f]{32}$' && archived "$item" || return 1
            continue
        fi
        [ ! -L "$item" ] && [ ! -e "$item/resume-pending" ] || return 1
        case "$(basename "$item")" in
            active|original-v8|stock-trial-used|alpha6-trial-used) ;;
            call-*) [ "$item" = "$1" ] || return 1 ;;
            dry-*) case "$(cat "$item/state")" in OBSERVED|DOZE_OBSERVED|INCOMPLETE) ;; *) return 1;; esac ;;
            check-*) [ ! -e "$item/run.log" ] && [ ! -e "$item/operation" ] && [ ! -e "$item/engine.start" ] || return 1 ;;
            rx-*) [ -f "$item/closed/ticket" ] && [ ! -e "$item/run.log" ] || return 1 ;;
            *) archived "$item" || return 1 ;;
        esac
    done
    baseline >/dev/null
}
if [ ! -e "$base" ]; then mkdir -m 700 "$base"; fi
[ ! -L "$base" ] && [ "$(stat -c '%u:%a' "$base")" = 0:700 ] || exit 5

case "$verb" in
  discover)
    [ "$community" = enabled ] && discover || exit 25
    exit 0 ;;
  journals)
    [ "$community" = enabled ] || exit 25
    echo JOURNALS
    for log in "$base"/*/run.log; do
        [ -f "$log" ] || continue
        name=$(basename "$(dirname "$log")")
        echo "$name" | grep -Eq '^[0-9a-f]{32}$' || exit 25
        echo "$name"
    done
    exit 0 ;;
  journal)
    [ "$community" = enabled ] && [ ! -L "$dir" ] && [ ! -L "$dir/run.log" ] &&
    [ "$(stat -c %u:%a:%h "$dir/run.log")" = 0:600:1 ] || exit 25
    echo JOURNAL
    cat "$dir/run.log"
    exit 0 ;;
  original)
    [ "$community" = enabled ] && backup_ready || exit 25
    base64 "$backup"
    exit 0 ;;
  reset)
    [ "$base" = /data/local/konkr-mcu ] && [ "$community" = enabled ] || exit 25
    mkdir "$base/active" || exit 25
    trap 'rmdir "$base/active"' EXIT
    reset_allowed "$4" || exit 25
    for item in "$base"/*; do
        [ "$item" = "$4" ] || [ "$item" = "$base/active" ] || rm -rf "$item"
    done
    echo RESET
    exit 0 ;;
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
  backup)
    [ "$community" = enabled ] && [ "$target" = stock ] && [ ! -e "$base/active" ] || exit 19
    verify "$4/data" "$stock_digest" || exit 19
    if [ ! -e "$base/original-v8" ]; then
        mv -n "$4/data" "$base/original-v8" || exit 19
    fi
    backup_ready || exit 19
    echo BACKED_UP
    exit 0 ;;
  fixture)
    [ ! -e "$base/active" ] && [ -f "$4/data" ] && [ "$(stat -c %s "$4/data")" = 58568 ] || exit 19
    verify "$4/helper" "$5"
    echo STAGED
    exit 0 ;;
  probe)
    if [ ! -e "$base/active" ]; then echo IDLE; else echo ACTIVE; fi
    if [ "$community" = enabled ]; then
        echo COMMUNITY
        if backup_ready; then echo STOCK_BACKUP; fi
    elif [ "$stock_log" != disabled ]; then
        if [ ! -e "$base/alpha6-trial-used" ] && (target=alpha6; hardware_ready); then echo ALPHA_TRIAL; fi
    elif [ ! -e "$base/stock-trial-used" ] && (target=stock; hardware_ready); then echo STOCK_TRIAL; fi
    if [ -c /dev/ttyHS1 ]; then echo UART; else echo UART_MISSING; fi
    # This is advisory only. Keyguard state cannot confirm an MCU boot marker.
    case "$(timeout 3 locksettings get-disabled --user 0 2>/dev/null || :)" in
        true) echo LOCK_NONE ;;
        false) echo LOCK_ENABLED ;;
    esac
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
    if [ "$entry" = enabled ]; then
        if [ "$rc" = 2 ] && [ "$5" = "$entry_sha" ] && grep -qx 'ENTRY PROBE REJECTED' probe.log; then echo HELPER; fi
    elif [ "$rc" = 2 ] && grep -qx 'ERROR ALPHA 6 SHA256' probe.log; then echo HELPER; fi
    rm -f engine probe.log
    cd "$base"
    rmdir "$dir"
    exit 0 ;;
  prepare)
    hardware_ready && power && baseline || { echo PREFLIGHT_REJECTED; exit 0; }
    [ "$community" = enabled ] || [ ! -e "$base/$target-trial-used" ] || exit 6
    case "$entry:$target:$5" in
      enabled:alpha6:"$entry_sha") ;;
      disabled:stock:1ebc1ffed675be8b3e2883fbbaadeb41c0ebd49d48b86bd75b51b4db0ac36dba|disabled:alpha6:f38181dd12f24a82f69849b32fa279be72d2172caaee86fc3c180c5bb214a75e) ;;
      *) exit 6 ;;
    esac
    [ ! -e "$dir" ] && [ ! -L "$dir" ] || exit 6
    mkdir "$base/active"
    printf '%s %s\n' "$token" "$target" > "$base/active/ticket"
    mkdir "$dir"
    cd "$dir"
    # No settings changed and no worker launched during staging.
    trap 'echo PREPARE_FAILED > state && mv "$base/active" cancelled' EXIT
    cat "$4/helper" > engine
    cat "$4/data" > input.bin
    cat "$4/task" > worker.sh
    verify engine "$5"
    verify worker.sh "$6"
    printf '%s\n' "$5" > engine.sha
    printf '%s\n' "$6" > worker.sha
    verify input.bin "$hash"
    chmod 700 engine
    if [ "$community" = enabled ]; then
        (set -C; echo "$token $target" > operation)
    else
        mkdir "$base/$target-trial-used"
        echo "$token" > "$base/$target-trial-used/ticket"
    fi
    boot_id > start-boot-id
    settings get global stay_on_while_plugged_in > stay
    settings get system screen_off_timeout > timeout
    for f in stay timeout; do grep -Eq '^(null|[0-9]+)$' "$f"; done
    sync
    # Only the pre-launch owner may roll back a partial settings change.
    trap abort_preparation EXIT
    settings put global stay_on_while_plugged_in 7
    # Cover 1,010 per-block I/O deadlines, the boot sequence and manual approval.
    # Check Android's effective timeout as well as the requested setting.
    settings put system screen_off_timeout 2400000
    awake || { sleep 1; awake; }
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
[ ! -L "$dir" ] && [ "$(stat -c %u:%a "$dir")" = 0:700 ] || exit 7
cd "$dir"
if [ "$verb" = status ] && [ ! -e "$base/active" ] && [ -f failed/ticket ] &&
   [ "$(cat failed/ticket)" = "$token $target" ] && [ ! -e resume-pending ] && before_write; then
    if [ "$entry" = enabled ] && [ "$(cat exit_code 2>/dev/null)" = 30 ] &&
       [ "$(cat engine.sha)" = "$entry_sha" ] && grep -qx 'DRIVER_TX UNCHANGED' run.log; then
        echo CLOSED_ENTRY_MARKER
    elif [ -f exit_code ] && grep -Eq '^(10|17|18)$' exit_code; then
        echo CLOSED_BEFORE_WRITE
    else
        echo CLOSED_NO_WRITE
    fi
    exit 0
fi
if [ "$verb" = status ] && [ ! -e "$base/active" ] && [ -f cancelled/ticket ] &&
   [ "$(cat cancelled/ticket)" = "$token $target" ] && [ "$(cat state)" = PREPARE_FAILED ] &&
   [ ! -e resume-pending ] && [ ! -e authorization-used ] && [ ! -e arm ] &&
   [ ! -e engine.start ] && [ ! -e engine.pid ] && [ ! -e run.log ]; then
    echo CANCELLED_BEFORE_ENGINE
    exit 0
fi
if [ "$verb" = status ] && [ ! -e "$base/active" ] &&
   [ -f closed/ticket ] && [ "$(cat closed/ticket)" = "$token $target" ] &&
   [ ! -e resume-pending ] && boot_changed && [ "$(finished_owner)" = RESTORED ]; then
    echo CLOSED
    cat run.log
    exit 0
fi
[ "$(cat "$base/active/ticket")" = "$token $target" ] || exit 7
case "$verb" in
  restarted)
    if boot_changed; then echo RESTARTED; else echo SAME_OR_UNKNOWN; fi ;;
  cancel)
    close_failed || exit 19
    echo CLOSED_NO_WRITE ;;
  worker)
    trap '' HUP
    [ "$(cat state)" = PREPARING ] && mkdir started || exit 8
    echo "$$" > pid
    cut -d" " -f22 /proc/$$/stat > birth
    trap 'release_cpu || :; abort_preparation' EXIT
    hold_cpu && awake || exit 10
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
    screen_off && quiet && power && cpu_held || exit 11
    cut -d. -f1 /proc/uptime > engine.start
    trap 'release_cpu || :' EXIT
    echo RUNNING > state
    rc=0
    if [ "$entry" = enabled ]; then
        verify engine "$entry_sha" || exit 11
        (set -C; echo R > entry.request)
        ./engine <entry.request >run.log 2>&1 &
    else
        ./engine <input.bin >run.log 2>&1 &
    fi
    child=$!
    echo "$child" > engine.pid
    wait "$child" || rc=$?
    if release_cpu; then trap - EXIT; else echo CPU_RELEASE_UNCONFIRMED >> services.log; fi
    echo "EXIT_CODE $rc" >> run.log
    echo "$rc" > exit_code
    if [ "$rc" = 0 ]; then
        record_release || echo RELEASE_UNCONFIRMED >> services.log
    fi
    echo FINISHED > next
    mv next state ;;
  status)
    state=$(cat state)
    if before_write; then
        echo SAFE_TO_CLOSE
        if [ -f run.log ]; then cat run.log; fi
        exit 0
    fi
    case "$state" in
      FINISHED)
        owner=$(finished_owner) || owner=UNKNOWN
        echo "FINISHED $(cat exit_code) $owner" ;;
      RUNNING|PREPARING|WAIT_SCREEN)
        [ -f pid ] && kill -0 "$(cat pid)" 2>/dev/null || exit 12
        [ "$(cut -d" " -f22 /proc/$(cat pid)/stat)" = "$(cat birth)" ] || exit 12
        if [ "$state" = RUNNING ] && [ -f engine.pid ] &&
           [ "$(tail -n 1 run.log)" = WAIT_BOOT_MARKER ] &&
           screen_off && power && cpu_held && engine_owner && screen_off &&
           [ "$(tail -n 1 run.log)" = WAIT_BOOT_MARKER ]; then
            age=$(($(cut -d. -f1 /proc/uptime)-$(cat engine.start)))
            if [ "$age" -ge 0 ] && [ "$age" -le 12 ]; then state=UART_READY; fi
        fi
        echo "$state" ;;
      *) exit 13 ;;
    esac
    if [ -f run.log ]; then cat run.log; fi ;;
  authorize)
    [ "$entry" = disabled ] || exit 14
    trial_session && power && awake && cpu_held && engine_owner || exit 14
    [ "$(cat state)" = RUNNING ] && [ ! -e arm ] || exit 15
    [ -s birth ] && [ "$(cut -d" " -f22 /proc/$(cat pid)/stat)" = "$(cat birth)" ] || exit 15
    [ "$(tail -n 1 run.log)" = WAIT_ARM ] && grep -qx 'BOOT_MARKER VERIFIED' run.log || exit 16
    [ "$(wc -l < run.log | tr -d ' ')" = 5 ] && power && awake && cpu_held || exit 16
    mkdir authorization-used
    (set -C; : > arm)
    echo AUTHORIZED ;;
  complete)
    boot_changed && owner=$(finished_owner) || exit 17
    case "$owner" in FREE|RESTORED) ;; *) exit 17 ;; esac
    [ ! -e closed ] && [ -d authorization-used ] || exit 17
    restore global stay_on_while_plugged_in "$(cat stay)"
    restore system screen_off_timeout "$(cat timeout)"
    finish_services || exit 17
    mv "$base/active" "$dir/closed"
    echo CLOSED ;;
  *) exit 18 ;;
esac
