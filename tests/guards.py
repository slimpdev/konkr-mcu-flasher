"""Exercise the actual shell guard functions with fake Android services, without root."""
from pathlib import Path
import subprocess

source = Path("assets/session.sh").read_text()
guards = source[source.index("hardware_ready()"):source.index('if [ ! -e "$base" ]')]
script = guards + r'''
set -eu
level_input=60
connected=true
stay=7
timeout=600000
isawake=Awake
dumpsys() {
    case "$1" in
      battery) printf 'USB powered: %s\nscale: 100\nlevel: %s\n' "$connected" "$level_input" ;;
      power) printf 'mWakefulness=%s\nmStayOn=true\n' "$isawake" ;;
    esac
}
settings() {
    case "$2/$3" in
      global/stay_on_while_plugged_in) var=stay ;;
      system/screen_off_timeout) var=timeout ;;
      *) exit 99 ;;
    esac
    case "$1" in
      get) if [ "$var" = stay ]; then echo "$stay"; else echo "$timeout"; fi ;;
      put) if [ "$var" = stay ]; then stay=$4; else timeout=$4; fi ;;
      delete) if [ "$var" = stay ]; then stay=null; else timeout=null; fi ;;
    esac
}
if hardware_ready; then exit 1; fi
power
awake
level_input=59
if power; then exit 2; fi
level_input=100
connected=false
if power; then exit 3; fi
isawake=Asleep
if awake; then exit 4; fi
restore global stay_on_while_plugged_in null
restore system screen_off_timeout 45000
[ "$stay" = null ] && [ "$timeout" = 45000 ] || exit 5
if restore system screen_off_timeout unknown; then exit 6; fi
[ "$timeout" = 45000 ]
'''
subprocess.run(["sh", "-c", script], check=True)
print("PASS power, sleep, saved settings and hardware interlock")


# Exercise the exact detached observer body with deterministic wakefulness and no device.
import tempfile
observer = Path("assets/rehearsal.sh").read_text()
for forbidden in ("/dev/tty", "input.bin", "engine", "settings put", "settings delete", "reboot", "authorize"):
    assert forbidden not in observer
worker = observer.split("toybox setsid /system/bin/sh -c '", 1)[1].split("' </dev/null", 1)[0]
for mode, expected in (("Asleep", "OBSERVED"), ("Dozing", "DOZE_OBSERVED"), ("Unknown", "INCOMPLETE")):
    with tempfile.TemporaryDirectory() as temp:
        mock = '''
sleep() { :; }
dumpsys() {
    if [ "$count" -lt 7 ]; then echo "mWakefulness=MODE"; else echo "mWakefulness=Awake"; fi
}
'''.replace("MODE", mode)
        subprocess.run(["sh", "-c", mock + worker], cwd=temp, check=True, timeout=10)
        assert (Path(temp)/"state").read_text().strip() == expected
        events=(Path(temp)/"events").read_text().splitlines()
        assert events[0]=="WAIT_SLEEP" and events[-1]==expected
        assert ("WAIT_WAKE" in events)==(mode!="Unknown")
print("PASS detached screen observer, Dozing vs Asleep and incomplete observations")
