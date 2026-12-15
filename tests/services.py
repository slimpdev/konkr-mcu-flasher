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
phase_mock = r"""
set -eu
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
