#!/system/bin/sh
# Screen lifecycle only. No transport, firmware, authorization or settings operations.
set -eu
umask 077
export PATH=/system/bin:/system/xbin
base=/data/local/konkr-mcu
[ "$(id -u)" = 0 ] && [ "$(id -Z)" = u:r:xsud:s0 ] || exit 1
[ ! -L "$base" ] && [ "$(stat -c '%u:%a' "$base")" = 0:700 ] || exit 2
[ ! -e "$base/active" ] || exit 3
echo "$2" | grep -Eq '^[0-9a-f]{32}$' || exit 4
dir="$base/dry-$2"
case "$1" in
  receive)
    # No UI launch route. The release interlock is unconditional for this build.
    receive_approved() { return 1; }
    receive_approved || exit 20
    [ "$3" = receive ] || exit 21
    mkdir "$dir"
    cd "$dir"
    cat "$4/helper" > receive
    [ "$(sha256sum receive | cut -c1-64)" = "$5" ] || exit 21
    [ "$(stat -c %u:%a:%h receive)" = 0:600:1 ] || exit 22
    chmod 700 receive
    echo STARTING > state
    toybox setsid /system/bin/sh -c '
        set -eu
        trap "" HUP
        echo "$$" > pid
        echo RX_INCONCLUSIVE > next
        if [ ! -e ../active ] && lsof > owners 2>/dev/null &&
           grep -q PID owners && ! grep -Fq /dev/ttyHS1 owners; then
            echo RX_LISTENING > state
            if ./receive > events && grep -qx "BOOT_MARKER VERIFIED" events &&
               grep -qx "UART_TX_BYTES 0" events; then
                echo RX_MARKER > next
            fi
        fi
        mv next state
    ' </dev/null >worker.log 2>&1 &
    echo STARTING ;;
  start)
    mkdir "$dir"
    cd "$dir"
    echo STARTING > state
    toybox setsid /system/bin/sh -c '
        set -eu
        trap "" HUP
        echo "$$" > pid
        record() {
            echo "$1" > tmp
            mv tmp state
            echo "$1" >> events
        }
        record WAIT_SLEEP
        slept=0
        count=0
        dozed=0
        while [ "$count" -lt 90 ]; do
            [ ! -e ../active ] || break
            info=$(dumpsys power)
            if echo "$info" | grep -Eq "^[[:space:]]*mWakefulness=(Asleep|Dozing)[[:space:]]*$"; then
                if echo "$info" | grep -Eq "^[[:space:]]*mWakefulness=Dozing[[:space:]]*$"; then
                    dozed=1
                fi
                slept=$((slept+1))
                if [ "$slept" -eq 6 ]; then record WAIT_WAKE; fi
            elif echo "$info" | grep -Eq "^[[:space:]]*mWakefulness=Awake[[:space:]]*$"; then
                if [ "$slept" -ge 6 ]; then
                    if [ "$dozed" = 1 ]; then record DOZE_OBSERVED; else record OBSERVED; fi
                    exit 0
                fi
                slept=0
                dozed=0
            else
                slept=0
                dozed=0
            fi
            count=$((count+1))
            sleep 1
        done
        record INCOMPLETE
    ' </dev/null >worker.log 2>&1 &
    echo STARTING ;;
  status)
    cd "$dir"
    state=$(cat state)
    case "$state" in
      RX_LISTENING|WAIT_SLEEP|WAIT_WAKE) kill -0 "$(cat pid)" 2>/dev/null || exit 5 ;;
      RX_MARKER|RX_INCONCLUSIVE|OBSERVED|DOZE_OBSERVED|INCOMPLETE|STARTING) ;;
      *) exit 6 ;;
    esac
    echo "$state" ;;
  *) exit 7 ;;
esac
