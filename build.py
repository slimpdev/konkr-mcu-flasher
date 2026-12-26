"""Build only test artifacts. Never stage firmware in the APK tree."""
import hashlib
import os
import re
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import zipfile
from importlib.metadata import version

os.chdir(Path(__file__).resolve().parent)
SDK = Path(os.environ.get("ANDROID_HOME", os.environ.get("ANDROID_SDK_ROOT", ".")))
BT = Path(os.environ.get("MCU_BUILD_TOOLS", SDK / "build-tools/35.0.0"))
JAR = SDK / "platforms/android-35/android.jar"
OUT = Path("build")
SRC = Path("src/dev/slimp/konkrmcu")
ENTRY = os.environ.get("MCU_ENTRY_TEST")=="1"
APK = OUT / ("KONKR-Entry-Test-0.1.1-alpha.apk" if ENTRY else "KONKR-MCU-Flasher-0.1.1-alpha.apk")


def run(*args):
    subprocess.run([str(x) for x in args], check=True)


def tool(name):
    return BT / (name + ((".bat" if name in ("apksigner", "d8") else ".exe") if os.name == "nt" else ""))


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def native(folder):
    assert version("ziglang") == "0.14.1"
    for name in ("alpha6", "stock", "receive", "hold"):
        entry = ENTRY and name in ("alpha6","stock")
        exe = folder / name
        zig = [sys.executable, "-m", "ziglang"]
        run(*zig, "cc", "-target", "aarch64-linux-gnu", "-mcpu=baseline", "-O2",
            "-g0", "-ffreestanding", "-fno-stack-protector", "-fno-sanitize=all",
            "-fno-builtin", "-fno-pic", "-fno-pie", "-nostdlib",
            *(["-DENTRY_TEST"] if entry else []),
            *(["-DRESTORE_STOCK"] if name=="stock" else []),
            *(["-DOWNERSHIP_ONLY"] if name=="hold" else []),
            "-c", "native/receive.c" if entry or name in ("receive","hold") else "native/engine.c", "-o", folder/"engine.o")
        run(*zig, "ld.lld", "-m", "aarch64elf", "-static", "-s", "-z",
            "max-page-size=65536", "-e", "_start", folder/"engine.o", "-o", exe)
        data = exe.read_bytes()
        if data[:6] != b"\x7fELF\x02\x01" or data[16:20] != b"\x02\x00\xb7\x00":
            raise ValueError("Expected a little-endian ARM64 executable")
        print(name, sha(exe))
        shutil.copyfile(exe, OUT/("entry-"+name if entry else name))


def audit(apk, folder):
    allowed = {"AndroidManifest.xml", "classes.dex", "resources.arsc", "res/drawable/icon.xml", "res/drawable/heart.xml",
               "assets/calibration.png", "assets/firmware-mode.png", "assets/alpha6", "assets/stock", "assets/receive", "assets/bridge.sh", "assets/session.sh", "assets/rehearsal.sh", "assets/OFL.txt", "assets/RobotoMono-Regular.ttf",
               "META-INF/MANIFEST.MF", "META-INF/TEST.SF", "META-INF/TEST.RSA"}
    with zipfile.ZipFile(apk) as z:
        if set(z.namelist()) - allowed or len(z.namelist()) != len(set(z.namelist())):
            raise ValueError("Unexpected APK entries: " + repr(set(z.namelist()) - allowed))
        for guide in ("assets/calibration.png", "assets/firmware-mode.png"):
            assert z.read(guide) == Path(guide).read_bytes()
        if z.read("assets/session.sh") != package_script("assets/session.sh").encode():
            raise ValueError("Wrong trial policy")
        for name in z.namelist():
            blob = z.read(name)
            if len(blob) == 58568 or b"\xa0\x58\x00\x20\x9d\xc1\x00\x08" in blob:
                raise ValueError("Possible firmware in " + name)
        for name in ("alpha6", "stock", "receive"):
            if z.read("assets/"+name) != (folder/name).read_bytes():
                raise ValueError("Helper mismatch")


def diagnostics(folder,key):
    package=Path("diagnostic")
    classes=folder/"diagnostic-classes"
    dex=folder/"diagnostic-dex"
    classes.mkdir()
    dex.mkdir()
    sources=[SRC/(n+".java") for n in ("Screen","ControllerActivity","PadTest")]
    javac=["javac","-encoding","UTF-8","--release","8","-Xlint:-options"]
    run(*javac,"-d",folder/"tests",package/"Evidence.java",package/"EvidenceTest.java")
    run("java","-ea","-cp",folder/"tests","dev.slimp.konkrmcu.EvidenceTest")
    run(*javac,"-classpath",JAR,"-d",classes,*sources,package/"MainActivity.java",package/"Backend.java",package/"Evidence.java")
    run(tool("d8"),"--min-api","26","--lib",JAR,"--output",dex,*classes.rglob("*.class"))
    raw,aligned=folder/"rx-raw.apk",folder/"rx-aligned.apk"
    run(tool("aapt2"),"link","-I",JAR,"--manifest",package/"AndroidManifest.xml","-o",raw,folder/"res.zip")
    with zipfile.ZipFile(raw,"a",compression=zipfile.ZIP_DEFLATED) as z:
        z.write(dex/"classes.dex","classes.dex")
        for path in ("assets/OFL.txt","assets/RobotoMono-Regular.ttf","assets/calibration.png","assets/firmware-mode.png"):
            z.write(path,path)
        for name in ("receive","hold"):
            z.write(folder/name,"assets/"+name)
    run(tool("zipalign"),"-f","-p","4",raw,aligned)
    apk=OUT/"KONKR-RX-Diagnostics-0.1.0-alpha.apk"
    run(tool("apksigner"),"sign","--ks",key,"--ks-key-alias","test","--ks-pass","pass:android",
        "--key-pass","pass:android","--out",apk,aligned)
    run(tool("apksigner"),"verify","--verbose",apk)
    with zipfile.ZipFile(apk) as z:
        allowed={"AndroidManifest.xml","res/drawable/icon.xml","res/drawable/heart.xml","resources.arsc",
                 "assets/receive","assets/hold","assets/OFL.txt","assets/RobotoMono-Regular.ttf","classes.dex",
                 "META-INF/MANIFEST.MF","META-INF/TEST.RSA","META-INF/TEST.SF"}
        assert len(z.namelist())==len(allowed) and set(z.namelist())==allowed
        for name in ("receive","hold"):
            assert z.read("assets/"+name)==(folder/name).read_bytes()
        for forbidden in (b"/product/bin/xsu",b"FirmwarePatch",b"/dev/tty",b"ProcessBuilder",b"sendBroadcast"):
            assert forbidden not in z.read("classes.dex")
    (OUT/"RX-SHA256SUMS").write_bytes(f"{sha(apk)}  {apk.name}\n".encode())
    print(sha(apk),apk)


def package_script(path):
    text=Path(path).read_text(encoding="utf8")
    receipt=os.environ.get("MCU_STOCK_TRIAL","")
    alpha=os.environ.get("MCU_ALPHA_TRIAL","")
    if path=="assets/session.sh" and os.environ.get("MCU_COMMUNITY"):
        if (os.environ["MCU_COMMUNITY"]!="1" or os.environ.get("CI") or receipt or alpha or
                len(sys.argv)!=6 or sys.flags.optimize or
                sha(Path(sys.argv[1]))!="fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd" or
                sha(Path(sys.argv[2]))!="23b688c47f481ba1128fb61a805c63d131a9853380eaef96dc46b8e81dad0ff3"):
            raise ValueError("Community candidate requires both verified images and three offline transcripts")
        # OfflineTest must already have parsed all three logs. Do not embed private receipts.
        assert text.count("community=disabled")==1
        if ENTRY:
            text=text.replace("entry=disabled","entry=enabled")
        return text.replace("community=disabled","community=enabled")
    if path=="assets/session.sh" and (receipt or alpha):
        if os.environ.get("CI") or not re.fullmatch("[0-9a-f]{64}",receipt):
            raise ValueError("Invalid local stock trial")
        if len(sys.argv)<2 or sha(Path(sys.argv[1]))!="fd48a4b0852e3f888874cf1acce4ca2cfd7225ad3b40581e144d69a6a9f1e3cd":
            raise ValueError("Verified private stock backup required")
        assert text.count("trial=disabled")==1
        text=text.replace("trial=disabled","trial="+receipt)
        if alpha:
            if len(sys.argv)<5 or sha(Path(sys.argv[4]))!=alpha:
                raise ValueError("Verified closed stock transcript required")
            assert text.count("stock_log=disabled")==1
            text=text.replace("stock_log=disabled","stock_log="+alpha)
    return text


def build(folder):
    tests, classes, dex = [folder/p for p in ("tests", "classes", "dex")]
    for p in (tests, classes, dex):
        p.mkdir()
    javac = ["javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:-options"]
    run(*javac, "-d", tests, *(SRC/(x+".java") for x in ("FirmwarePatch", "TransferReport", "Session", "StockImport", "Diagnostics", "PadTest", "ExitFrame")),
        *Path("tests").glob("*.java"))
    run("java", "-cp", tests, "OfflineTest", *sys.argv[1:])
    run("java", "-cp", tests, "SessionTest")
    run('java', '-cp', tests, 'ImportTest', *sys.argv[1:])
    run("java", "-cp", tests, "dev.slimp.konkrmcu.UiTest")
    native(folder)
    if ENTRY:
        if not (os.environ.get("MCU_COMMUNITY") and
                sha(folder/"alpha6")==sha(folder/"stock")=="3d0b6fe881a948b7925a2ee5ef7feda292cffc07bfb4ade70738e799902d3d9d"):
            raise ValueError("Both targets must contain only the audited entry receiver")
    elif os.environ.get("MCU_COMMUNITY"):
        if (sha(folder/"stock")!="1ebc1ffed675be8b3e2883fbbaadeb41c0ebd49d48b86bd75b51b4db0ac36dba" or
                sha(folder/"alpha6")!="f38181dd12f24a82f69849b32fa279be72d2172caaee86fc3c180c5bb214a75e"):
            raise ValueError("Unvalidated ARM64 helper")
    if os.environ.get("MCU_NATIVE_ONLY"):
        return
    run(*javac, "-classpath", JAR, "-d", classes, *SRC.glob("*.java"))
    run(tool("d8"), "--min-api", "26", "--lib", JAR, "--output", dex, *classes.rglob("*.class"))
    run(tool("aapt2"), "compile", "--dir", "res", "-o", folder/"res.zip")
    raw, aligned = folder/"raw.apk", folder/"aligned.apk"
    run(tool("aapt2"), "link", "-I", JAR, "--manifest", "AndroidManifest.xml",
        "-o", raw, folder/"res.zip")
    with zipfile.ZipFile(raw, "a", compression=zipfile.ZIP_DEFLATED) as z:
        z.write(dex/"classes.dex", "classes.dex")
        for path in ("assets/OFL.txt","assets/RobotoMono-Regular.ttf","assets/calibration.png","assets/firmware-mode.png"):
            z.write(path,path)
        for script in ("assets/bridge.sh", "assets/session.sh", "assets/rehearsal.sh"):
            z.writestr(script, package_script(script))
        for name in ("alpha6", "stock", "receive"):
            z.write(folder/name, "assets/"+name)
    run(tool("zipalign"), "-f", "-p", "4", raw, aligned)
    key = Path(os.environ.get("MCU_TEST_KEY", OUT/"test.jks"))
    if not key.exists():
        run("keytool", "-genkeypair", "-keystore", key, "-storepass", "android", "-keypass",
            "android", "-alias", "test", "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "3650", "-dname", "CN=KONKR MCU Local Test", "-noprompt")
    run(tool("apksigner"), "sign", "--ks", key, "--ks-key-alias", "test",
        "--ks-pass", "pass:android", "--key-pass", "pass:android", "--out", APK, aligned)
    run(tool("apksigner"), "verify", "--verbose", APK)
    audit(APK, folder)
    (OUT/"SHA256SUMS").write_bytes(f"{sha(APK)}  {APK.name}\n".encode())
    print(sha(APK), APK)


if __name__ == "__main__":
    OUT.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUT) as tmp:
        build(Path(tmp))
