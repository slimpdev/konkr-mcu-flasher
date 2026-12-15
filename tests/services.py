"""Mock Android services. No device, package control, root or serial I/O."""
from pathlib import Path
import tempfile
import subprocess
import shutil

source = Path("assets/session.sh").read_text()
guards = source[source.index("aya=com."):source.index("power() {")]
guards = guards.replace("/dev/ttyHS1", "/dev/null")
trial = source.split("  servicecheck)", 1)[1].split("  archive)", 1)[0]
assert all(x not in trial for x in ["./engine", "ttyHS1", "TIOCEXCL", "KEYCODE_POWER"])
assert 'servicecheck) exit 24' in Path("assets/bridge.sh").read_text()
assert 'servicecheck' not in Path("src/dev/slimp/konkrmcu/Backend.java").read_text()
mock = r"""
set -eu
export PATH=/usr/bin:/bin:$PATH
timeout() { shift; "$@"; }
sleep() { :; }
sync() { :; }
lsof() {
    echo 'COMMAND PID USER FD TYPE DEVICE'
    echo 'init 1 root 1 CHR 1,3'
    case "$sample" in
      own) echo 'game 42 system 3 CHR 239,1 0t0 123 /alias' ;;
      other) echo 'other 77 system 4 CHR 239,1 0t0 123 /alias' ;;
      path) echo 'other 77 system 4 CHR 1,1 /dev/ttyHS1' ;;
      err) return 1 ;;
    esac
}
ps() {
    echo init
    if [ "$restart" = yes ]; then echo com.ayaneo.gamewindow:remote; fi
}
sample=own
restart=no
owners_match 42
if uart_free; then exit 31; fi
for sample in other path err; do
    if quiet || owners_match 42; then exit 32; fi
done
sample=free
quiet
restart=yes
if quiet; then exit 33; fi
restart=no
power() { return 0; }
baseline() { [ ! -e broken ]; }
am() {
    echo "$*" >> am.log
    case "$*" in
      *force-stop*gamewindow*)
        case "$scenario" in
          partial) return 1 ;;
          restart) restart=yes ;;
          busy) sample=other ;;
          failed_restore) touch broken ;;
        esac ;;
    esac
}
input() { echo "$2" >> input.log; }
dumpsys() {
    case "$1" in
      display) echo 'mScreenState=OFF'; [ "$scenario" != truncated ] ;;
      power) if [ -e woke ]; then echo mWakefulness=Awake; else echo mWakefulness=Dozing; fi ;;
    esac
}
base=$PWD
dir=$base/session
token=test
scenario=$1
case check in
  check)
"""
bash = shutil.which("bash")
if Path("C:/Program Files/Git/bin/bash.exe").exists():
    bash = "C:/Program Files/Git/bin/bash.exe"
for case, expected in (("normal",0),("partial",21),("restart",21),("busy",21),("truncated",25),("failed_restore",22)):
    with tempfile.TemporaryDirectory() as tmp:
        result = subprocess.run([bash,"-s","--",case],input=guards+mock+trial+"esac\n",
                                cwd=tmp, capture_output=True,text=True)
        assert result.returncode==expected,(case,result.returncode,result.stdout,result.stderr[-700:])
        folder=Path(tmp)/"session"
        log=(folder/"am.log").read_text()
        assert log.count("force-stop")==2 and "NotificationService" in log and "MainActivity" in log
        assert (Path(tmp)/"active").exists()==(case=="failed_restore")
        assert (folder/"resume-pending").exists()==(case=="failed_restore")
        if not expected:
            assert result.stdout.count("OFF_FREE")==6 and "AWAKE_FREE" in result.stdout
        if expected==21:
            assert not (folder/"input.log").exists()
print("PASS service pause, respawn, competing owner, partial failure, display error and restoration lock")

# Exercise only the actual phase/release predicates on synthetic session files.
# No Android commands or UART I/O.
phase_setup = r"""
set -eu
export PATH=/usr/bin:/bin:$PATH
sync() { :; }
boot_id() { printf '%s\n' "$current_boot"; }
baseline() { [ "$sample" = vendor ]; }
quiet() { [ "$sample" = free ]; }
resume_services() { [ "$sample" != other ] || return 1; sample=vendor; }
first=00000000-0000-0000-0000-000000000001
second=00000000-0000-0000-0000-000000000002
current_boot=$first
printf '%s\n' "$first" > start-boot-id
echo FINISHED > state
echo 0 > exit_code
mkdir authorization-used
sample=free
"""
phase_mock = phase_setup + r"""
if finished_owner; then exit 41; fi
record_release
[ "$(finished_owner)" = FREE ]
if boot_changed; then exit 42; fi
sample=vendor
if finished_owner; then exit 43; fi
current_boot=$second
boot_changed
[ "$(finished_owner)" = RESTORED ]
sample=free
[ "$(finished_owner)" = FREE ]
sample=other
if finished_owner || finish_services; then exit 44; fi
sample=vendor
echo 1 > exit_code
if finished_owner; then exit 45; fi
echo 0 > exit_code
echo RUNNING > state
if finished_owner; then exit 46; fi
echo FINISHED > state
echo invalid > release-boot-id
if finished_owner; then exit 47; fi
printf '%s\n' "$first" > release-boot-id
rmdir authorization-used
if finished_owner; then exit 48; fi
mkdir authorization-used resume-pending
finish_services
[ ! -e resume-pending ] && [ "$(finished_owner)" = RESTORED ]
"""
with tempfile.TemporaryDirectory() as tmp:
    result=subprocess.run([bash,"-s"],input=guards+phase_mock,cwd=tmp,capture_output=True,text=True)
    assert result.returncode==0,(result.returncode,result.stdout,result.stderr[-700:])
print("PASS phase-aware baseline, recorded release, restart, restoration and uncertain session rejection")

# Execute the actual completion branch in a temporary directory. A failed
# restore must retain the active ticket even with an otherwise valid receipt.
complete = source.split("  complete)", 1)[1].split("  *) exit 18", 1)[0]
assert "./engine" not in complete and "force-stop" not in complete
setup = r"""
export PATH=/usr/bin:/bin:$PATH
base=$PWD
dir=$PWD
mkdir active resume-pending
echo 0 > stay
echo 2147483647 > timeout
echo test > active/ticket
restore() {
    echo "$*" >> restored
    [ "$1" != system ] || [ "$scenario" != power_error ]
}
scenario=$1
if [ "$scenario" != missing ]; then record_release; fi
if [ "$scenario" != same_boot ]; then current_boot=$second; fi
case "$scenario" in
    conflict) sample=other ;;
    interrupted) echo RUNNING > state ;;
    service_error) resume_services() { return 1; } ;;
    free) ;;
    *) sample=vendor ;;
esac
case complete in
  complete)
"""
for scenario, rc in (("normal",0),("free",0),("same_boot",17),("missing",17),
                     ("conflict",17),("interrupted",17),("power_error",1),("service_error",17)):
    with tempfile.TemporaryDirectory() as tmp:
        result = subprocess.run([bash,"-s","--",scenario],cwd=tmp,text=True,capture_output=True,
                                input=guards+phase_setup
                                +setup+complete+"esac\n")
        assert result.returncode==rc,(scenario,result.returncode,result.stdout,result.stderr[-500:])
        d=Path(tmp)
        assert (d/"closed/ticket").is_file()==(rc==0)
        assert (d/"active/ticket").is_file()==(rc!=0)
        assert ("CLOSED" in result.stdout)==(rc==0)
        if scenario in ("same_boot","missing","conflict","interrupted"):
            assert not (d/"restored").exists()
        if rc==0:
            assert (d/"restored").read_text().splitlines()==[
                "global stay_on_while_plugged_in 0","system screen_off_timeout 2147483647"]
print("PASS completion gate and ticket retention on interrupted power or service restoration")


# Drive the actual private-trial predicates with an artificial receipt and
# fake process metadata. No real device, tty, native engine or root commands.
trial_guards=source[source.index("hardware_ready()"):source.index('if [ ! -e "$base" ]')]
auth=source.split("  authorize)",1)[1].split("  complete)",1)[0]
trial_case=r"""
set -eu
export PATH=/usr/bin:/bin:$PATH
base=$PWD
target=stock
token=example
rx=$base/rx-fake
mkdir -p "$rx/closed" stock-trial-used
echo "fake rx" > "$rx/closed/ticket"
echo RX_MARKER > "$rx/state"
echo SERVICES_RESTORED > "$rx/services.log"
printf '%s\n' 'READY EXCLUSIVE RX_ONLY' 'DRIVER_TX UNCHANGED' 'EXCLUSIVE RELEASED' 'BOOT_MARKER VERIFIED' 'UART_TX_BYTES 0' > "$rx/events"
stat() {
    case "$*" in
      *events) echo 0:600:1 ;;
      *rx-fake) echo 0:700 ;;
      *exe) echo "$ino" ;;
      *engine) echo 1:42 ;;
      *) return 1 ;;
    esac
}
if hardware_ready; then exit 71; fi
trial=$(sha256sum "$rx/events" | cut -d' ' -f1)
hardware_ready
target=alpha6
if hardware_ready; then exit 72; fi
target=stock
echo changed >> "$rx/events"
if hardware_ready; then exit 73; fi
sed -i '$d' "$rx/events"
hardware_ready
dumpsys() { echo "mWakefulness=$mode"; }
display_off() { [ "$off" = yes ]; }
off=yes
for mode in Dozing Asleep; do screen_off; done
off=no
if screen_off; then exit 74; fi
off=yes
mode=Awake
if screen_off; then exit 75; fi
boot_id() { echo before; }
echo before > start-boot-id
echo example > stock-trial-used/ticket
echo 45 > pid
echo 46 > engine.pid
echo 77 > birth
echo RUNNING > state
printf '%s\n' 'STOCK V8 SHA256 VERIFIED' 'READY STOCK V8 UART' 'WAIT_BOOT_MARKER' 'BOOT_MARKER VERIFIED' 'WAIT_ARM' > run.log
power() { [ "$scenario" != power ]; }
awake() { [ "$scenario" != asleep ]; }
paused() { [ "$scenario" != restart ]; }
owners_match() { [ "$1" = 46 ] && [ "$scenario" != competitor ]; }
cut() {
    case "$*" in
      *"/proc/46/stat") echo 45 ;;
      *"/proc/45/stat") echo 77 ;;
      *) command cut "$@" ;;
    esac
}
ino=1:42
authorize_trial() {
    case authorize in
    authorize)
"""
trial_end=r"""
    esac
}
for scenario in competitor swapped restart power asleep prior missing; do
    ino=1:42
    case "$scenario" in
      swapped) ino=1:43 ;;
      prior) echo other > stock-trial-used/ticket ;;
      missing) echo example > stock-trial-used/ticket; echo PARTIAL >> run.log ;;
    esac
    if (authorize_trial); then exit 76; fi
    [ ! -e arm ] && [ ! -d authorization-used ] || exit 77
done
sed -i '$d' run.log
scenario=approved
authorize_trial
[ -f arm ] && [ -d authorization-used ] || exit 78
if (authorize_trial); then exit 79; fi
"""
with tempfile.TemporaryDirectory() as tmp:
    result=subprocess.run([bash,"-s"],cwd=tmp,text=True,capture_output=True,
                          input=trial_guards+trial_case+auth+trial_end)
    assert result.returncode==0,(result.returncode,result.stdout,result.stderr[-700:])
print("PASS stock-only receipt, OFF, owner identity, power, marker and single authorization")
