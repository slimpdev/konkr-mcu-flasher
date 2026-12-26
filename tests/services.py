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
settings_missing() { [ "$sample" = settings ]; }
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
sample=settings
[ "$(finished_owner)" = SETTINGS ]
sample=vendor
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
    settings) sample=settings ;;
    interrupted) echo RUNNING > state ;;
    service_error) resume_services() { return 1; } ;;
    free) ;;
    *) sample=vendor ;;
esac
case complete in
  complete)
"""
for scenario, rc in (("normal",0),("free",0),("same_boot",17),("missing",17),
                     ("settings",17),("conflict",17),("interrupted",17),("power_error",1),("service_error",17)):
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
cpu_held() {
    [ "$scenario" != missing_lock ] || return 1
    if [ "$scenario" = lost_lock ]; then
        [ ! -e checked ] || return 1
        touch checked
    fi
}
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
for scenario in competitor swapped restart power asleep missing_lock lost_lock prior missing; do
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

# Simulate a closed stock trial without any firmware or device access.
alpha_setup=r"""
prior=0123456789abcdef0123456789abcdef
echo "$prior" > stock-trial-used/ticket
mkdir -p "$prior/closed" "$prior/authorization-used" alpha6-trial-used
echo example > alpha6-trial-used/ticket
echo FINISHED > "$prior/state"
echo 0 > "$prior/exit_code"
echo before > "$prior/start-boot-id"
echo before > "$prior/release-boot-id"
echo SERVICES_RESTORED > "$prior/services.log"
: > "$prior/input.bin"
echo verified > "$prior/run.log"
stock_log=$(sha256sum "$prior/run.log" | cut -d' ' -f1)
if hardware_ready; then exit 81; fi
target=alpha6
if hardware_ready; then exit 82; fi
echo "$prior stock" > "$prior/closed/ticket"
hardware_ready
echo bad >> "$prior/run.log"
if hardware_ready; then exit 83; fi
echo verified > "$prior/run.log"
mkdir "$prior/resume-pending"
if hardware_ready; then exit 84; fi
rmdir "$prior/resume-pending"
hardware_ready
"""
alpha_case=trial_case.replace('echo example > stock-trial-used/ticket',alpha_setup).replace(
    '*events)', '*run.log|*events)').replace('*rx-fake)', '*0123456789abcdef|*rx-fake)').replace("STOCK V8","ALPHA 6")
import hashlib
alpha_guards=trial_guards.replace("fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd",hashlib.sha256(b"").hexdigest())
with tempfile.TemporaryDirectory() as tmp:
    result=subprocess.run([bash,"-s"],cwd=tmp,text=True,capture_output=True,
        input=alpha_guards+alpha_case+auth+trial_end.replace("stock-trial-used","alpha6-trial-used"))
    assert result.returncode==0,(result.returncode,result.stdout,result.stderr[-700:])
print("PASS Alpha 6 closed stock requirement, log integrity, restoration and one authorization")

# Run both community targets against a synthetic backup and distinct operation record.
community_setup=r"""
trial=disabled
community=enabled
mkdir active
echo "example $target" > active/ticket
echo "example $target" > operation
if hardware_ready; then exit 85; fi
: > original-v8
hardware_ready
echo damaged > original-v8
if hardware_ready; then exit 86; fi
: > original-v8
"""
for image,label in (("stock","STOCK V8"),("alpha6","ALPHA 6")):
    candidate=trial_case.replace('echo example > stock-trial-used/ticket',
        "target="+image+"\n"+community_setup).replace("*events)","*original-v8|*events)").replace("STOCK V8",label)
    end=trial_end.replace("echo other > stock-trial-used/ticket","echo other > operation").replace(
        "echo example > stock-trial-used/ticket",'echo "example $target" > operation')
    with tempfile.TemporaryDirectory() as tmp:
        result=subprocess.run([bash,"-s"],cwd=tmp,text=True,capture_output=True,
            input=alpha_guards+candidate+auth+end)
        assert result.returncode==0,(image,result.returncode,result.stdout,result.stderr[-700:])
print("PASS community backup digest, target binding and single authorization for both targets")

abort_mock=r"""
set -eu
base=$PWD
target=stock
token=example
mkdir active
echo "example stock" > active/ticket
echo 0 > stay
echo 2147483647 > timeout
restore() { [ "$sample" != power_error ]; }
finish_services() { [ "$sample" != service_error ]; }
for sample in power_error service_error; do
    if abort_preparation; then exit 90; fi
    [ -d active ] || exit 91
done
sample=normal
for mark in arm engine.start engine.pid authorization-used run.log; do
    touch "$mark"
    if abort_preparation; then exit 92; fi
    mv "$mark" "test-$mark"
done
abort_preparation
[ -f cancelled/ticket ] && [ ! -e active ] && [ "$(cat state)" = PREPARE_FAILED ]
"""
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run([bash,"-s"],cwd=tmp,text=True,check=True,input=trial_guards+abort_mock)
print("PASS only a proven pre-engine abort with restored settings can archive a cancellation")

# Execute the production close predicate and cleanup with synthetic files only.
failed_mock=r"""
set -eu
base=$PWD
community=enabled
token=sample
mkdir active
echo "$token $target" > active/ticket
cp active/ticket operation
echo 0 > stay
echo 60000 > timeout
echo PREPARE_FAILED > state
before_write
echo FINISHED > state
echo 99999990 > pid
echo 99999991 > engine.pid
echo 42 > engine.start
echo 10 > exit_code
printf '%s\n' "$label SHA256 VERIFIED" "READY $label UART" WAIT_BOOT_MARKER > head
printf '%s\n' 'BLOCKS_SENT 0' 'ACKS_VERIFIED 0' 'QUIT_SENT 0' 'STARTUP_MARKER 0' > tail
{ cat head tail; echo 'ENGINE_CODE 10'; echo 'EXIT_CODE 10'; } > run.log
before_write
reject() { if before_write; then exit 93; fi; }
for reason in 31 32 33 34 35 36 37 38 39; do
    { cat head; echo "BOOT_RX $reason 200 6200"; cat tail; echo 'ENGINE_CODE 10'; echo 'EXIT_CODE 10'; } > run.log
    before_write
done
for invalid in 'BOOT_RX 30 200 6200' 'BOOT_RX 32 2' 'FIRST_WRITE_ATTEMPT'; do
    { cat head; echo "$invalid"; cat tail; echo 'ENGINE_CODE 10'; echo 'EXIT_CODE 10'; } > run.log
    reject
done
echo 'FIRST_WRITE_ATTEMPT' >> run.log
reject
cat head > run.log
reject
echo 11 > exit_code
{ cat head; echo FIRST_WRITE_ATTEMPT; cat tail; echo 'ENGINE_CODE 11'; echo 'EXIT_CODE 11'; } > run.log
reject
echo 3 > exit_code
printf '%s\n' "$label SHA256 VERIFIED" "ERROR OPEN" "EXIT_CODE 3" > run.log
before_write
echo 18 > exit_code
{ cat head; echo 'BOOT_MARKER VERIFIED'; echo WAIT_ARM; } > waitlog
{ cat waitlog; echo ARM_TIMEOUT_OR_UNEXPECTED_RX; cat tail; echo 'ENGINE_CODE 18'; echo 'EXIT_CODE 18'; } > run.log
before_write
mkdir authorization-used
touch arm
reject
echo 17 > exit_code
{ cat waitlog; echo ARM_CONFIRMED; echo 'PREWRITE_COUNTDOWN 4'; cat tail; echo 'ENGINE_CODE 17'; echo 'EXIT_CODE 17'; } > run.log
before_write
uart_free() { [ "$sample" != uart ]; }
window_ready() { return 1; }
cpu_held() { return 1; }
restore() { [ "$sample" != power ]; }
finish_services() { [ "$sample" != services ]; }
for sample in uart power services; do
    if (close_failed); then exit 94; fi
    [ -f active/ticket ]
done
sample=ok
(close_failed)
[ -f failed/ticket ] && [ ! -e active ] && [ -s run.log ] || exit 95
"""
for target,label in [('stock','STOCK V8'),('alpha6','ALPHA 6')]:
    with tempfile.TemporaryDirectory() as tmp:
        subprocess.run([bash,"-s"],cwd=tmp,text=True,check=True,
                       input=trial_guards+f"target={target}\nlabel='{label}'\n"+failed_mock)
print("PASS both targets, failed preparation, timeouts, partial first write, cleanup failures and archive")

# Only temporary fixtures. Never execute the Android deletion command.
recovery_mock=r"""
set -eu
base=$PWD
community=enabled
token=0123456789abcdef0123456789abcdef
baseline() { return 0; }
stat() { case "$2" in %u:%a:%h) echo 0:600:1;; *) echo 0:700;; esac; }
[ "$(discover)" = IDLE ]
mkdir active "$token"
for target in stock alpha6; do
    echo "$token $target" > active/ticket
    echo "other $target" > "$token/operation"
    if (discover); then exit 80; fi
    cp active/ticket "$token/operation"
    [ "$(discover)" = "FOUND $token $target 0" ]
    if reset_allowed unused; then exit 81; fi
done
mkdir "$token/authorization-used"
touch "$token/arm"
[ "$(discover)" = "FOUND $token alpha6 1" ]
mv active/ticket "$token/orphan"
echo FINISHED > "$token/state"
echo 12 > "$token/exit_code"
echo FIRST_WRITE_ATTEMPT > "$token/run.log"
if reset_allowed unused; then exit 82; fi
mkdir "$token/closed"
mv "$token/orphan" "$token/closed/ticket"
if reset_allowed unused; then exit 83; fi
echo 0 > "$token/exit_code"
echo boot > "$token/release-boot-id"
echo 'EXIT_CODE 0' > "$token/run.log"
if reset_allowed unused; then exit 85; fi
printf '%s\n' 'ACKS_VERIFIED 1010' 'STARTUP_MARKER VERIFIED' 'QUIT_SENT 1' 'ENGINE_CODE 0' 'EXIT_CODE 0' > "$token/run.log"
reset_allowed unused
mkdir "$token/resume-pending"
if reset_allowed unused; then exit 84; fi
"""
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run([bash,"-s"],cwd=tmp,text=True,check=True,input=trial_guards+recovery_mock)
print("PASS discovery, target mismatch, orphan, interrupted operation and pending service reset guards")
