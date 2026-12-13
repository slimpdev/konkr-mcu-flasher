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
