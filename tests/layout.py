from pathlib import Path
import sys,struct
sys.path.insert(0,str(Path(__file__).resolve().parents[1]/"tools"))
from flash_layout import tables,compare

def vector(base):
    return struct.pack("<16I",0x20001000,*[base+0x101+4*i for i in range(15)])

a=vector(0x8000000)+bytes(0x8000-64)+vector(0x8008000)
assert [v[0] for v in tables(a)]==[0,0x8000]
assert not list(tables(bytes(64)))
assert not list(tables(vector(0x8000001)))
assert compare(a,a[-64:])[0]==0x8000
assert compare(a,vector(0x800c000))[0]==-1
assert compare(bytes(64),bytes(32))[1]==0
print("PASS vector scan, no false reset vector, inclusion and padding exclusion")

from hold_probe import report
sample="""BASELINE_GAMEWINDOW
OFF_NO_OWNER
HOLD_STARTED
READY EXCLUSIVE HOLD_ONLY
DRIVER_TX UNCHANGED
EXCLUSIVE RELEASED
HOLD COMPLETE
UART_TX_BYTES 0
OWNER_SAMPLES 4
HOLD_RELEASED
GAMEWINDOW_RETURNED"""
assert "SOLE_SAMPLED" in report(sample,"c"*64)
for bad in ("UNCHANGED","OWNER_SAMPLES 4","GAMEWINDOW_RETURNED","HOLD_RELEASED","UART_TX_BYTES 0"):
    try:report(sample.replace(bad,"CHANGED"),"c"*64)
    except ValueError:pass
    else: raise AssertionError(bad)
print("PASS ownership report requires release, owner samples and recovery evidence")

for event in ("GAMEWINDOW_UNCONFIRMED","GAMEWINDOW_RESTARTED","COMPETING_OR_LOST_OWNER","INCONCLUSIVE"):
    try: report(sample+"\n"+event,"c"*64)
    except ValueError: pass
    else: raise AssertionError("Conflicting recovery status accepted")

import subprocess
root=Path(__file__).resolve().parents[1]
blocked=subprocess.run([sys.executable,root/"tools/hold_probe.py","--approved-single-hold"],
                       capture_output=True,text=True,cwd=root)
assert blocked.returncode!=0 and "Hardware trial disabled" in blocked.stderr
commands=[line for line in (root/"tools/hold.sh").read_text().splitlines() if line and not line.startswith("#")]
assert len(commands)==2 and commands[0].startswith('echo "Hardware trial disabled') and commands[1]=="exit 20"
print("PASS conflicting recovery rejected, host and device wake probes retired")
