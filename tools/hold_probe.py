"""Explicitly supervised one-shot ownership probe. No automatic retries."""
from pathlib import Path
import hashlib, secrets, shlex, subprocess, sys, re


def adb(*args):
    return subprocess.check_output(["adb",*map(str,args)],timeout=45).decode().replace("\r","").strip()


def root(code):
    nonce=secrets.token_hex(12)
    framed="( "+code+" ); echo "+nonce+"=$?"
    out=adb("shell","/product/bin/xsu /system/bin/sh -c "+shlex.quote(shlex.quote(framed)))
    if not out.endswith(nonce+"=0"):
        raise RuntimeError("Probe stopped, do not repeat. Review output: "+out)
    return out[:out.rindex(nonce)].strip()


def report(result,digest):
    lines=result.splitlines()
    if not all(lines.count(k)==1 for k in ("BASELINE_GAMEWINDOW","OFF_NO_OWNER","HOLD_STARTED",
        "READY EXCLUSIVE HOLD_ONLY","EXCLUSIVE RELEASED","HOLD COMPLETE","UART_TX_BYTES 0",
        "HOLD_RELEASED","GAMEWINDOW_RETURNED")): raise ValueError("Missing or repeated evidence")
    tx=[k for k in lines if k.startswith("DRIVER_TX ")]
    samples=[k for k in lines if k.startswith("OWNER_SAMPLES ")]
    if len(samples)!=1 or int(samples[0].split()[1])<2: raise ValueError("No independent owner samples")
    if tx not in (["DRIVER_TX UNKNOWN"],["DRIVER_TX UNCHANGED"]): raise ValueError("Uncertain TX")
    return ("KONKR RX 1\nMODE HOLD\nSHA256 "+digest+"\nOWNER SOLE_SAMPLED\nRELEASE CONFIRMED\n"
            "GAMEWINDOW RETURNED\n"+tx[0]+"\nMARKER NOT_TESTED\n")


def main():
    if sys.argv[1:]!=["--approved-single-hold"]: raise SystemExit("Obtain separate owner approval first.")
    if adb("shell","getprop ro.product.device")!="PocketFITElite":raise SystemExit("Unsupported device")
    if not re.search(r"(?m)^\s*level: (100|[6-9][0-9])$",adb("shell","dumpsys battery")):
        raise SystemExit("Charge to 60% first")
    tag=secrets.token_hex(16)
    tmp="/data/local/tmp/hold-"+tag
    stage="/data/local/konkr-mcu/hold-"+tag
    hashes={}
    adb("shell","mkdir -m 700 "+tmp)
    try:
        for name,path in (("hold","build/hold"),("probe","tools/hold.sh")):
            hashes[name]=hashlib.sha256(Path(path).read_bytes()).hexdigest()
            adb("push",path,tmp+"/"+name)
        root("set -eu; umask 077; test $(stat -c %u:%a /data/local/konkr-mcu) = 0:700; "+
             "mkdir "+stage+"; cd "+stage+"; "+
             " ".join("cat "+tmp+"/"+n+" > "+n+"; test $(sha256sum "+n+" | cut -c1-64) = "+h+";"
                      for n,h in hashes.items())+" chmod 700 hold")
        result=root("cd "+stage+" && /system/bin/sh probe "+hashes["hold"])
        print(result)
        Path("build/hold-report.txt").write_text(report(result,hashes["hold"]),encoding="ascii",newline="\n")
    finally:
        adb("shell","rm -f "+tmp+"/hold "+tmp+"/probe; rmdir "+tmp)
        root("set -e; cd "+stage+"; rm -f probe hold battery files matches owners result; "+
             "if [ -d once ]; then rmdir once; fi; rmdir "+stage)


if __name__=="__main__": main()
