"""Check the tracked tree, local documentation links and the public patch description."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import xml.etree.ElementTree as ET

root = Path(__file__).resolve().parents[1]
tracked = set(subprocess.check_output(
    ["git", "ls-files", "-z"], cwd=root).decode().split("\0")) - {""}
for name in tracked:
    p = root / name
    if p.is_symlink() or p.stat().st_size > 250_000 or p.stat().st_size == 58_568:
        raise ValueError("Unexpected file type or size in " + name)
    guides = {
        "docs/screenshots/home.png": "47a93cec6364f405a6e1e6fde6c9ebbdaa27744fded51c41d2ada09300e8b1bb",
        "docs/screenshots/controller.png": "0cf7730c92576fd4ee9d45555dfae734baa8a0db701f84264d07cc03fecb87d9",
        "assets/calibration.png": "c88eaa593fbda997ed97a1c8e15763f49b4298dbb9167d3061e4132be01e5dd1",
        "assets/firmware-mode.png": "ce4ea20f6cc80494b8175d96e809d6c3b22691374695d9bcce7c24e678c36947",
    }
    if name in guides:
        assert hashlib.sha256(p.read_bytes()).hexdigest() == guides[name]
        continue
    if name == "assets/RobotoMono-Regular.ttf":
        assert hashlib.sha256(p.read_bytes()).hexdigest() == "af0bff7599c3df3831755c16e39b3c496df74b8c8d8a1161b14dc8461be17cb4"
        assert "assets/OFL.txt" in tracked
        continue
    text = p.read_text(encoding="utf-8")
    if "\0" in text or re.search(r"-----BEGIN [\w ]*PRIVATE KEY-----|github_pat_[\w]+|gh[pousr]_\w{20,}", text):
        raise ValueError("Binary data or possible credential in " + name)
    if name.startswith("src/") and re.search(r"[\u0400-\u04ff\ufffd]", text):
        raise ValueError("Check UI language and UTF-8 encoding in " + name)
    if p.suffix.lower() in {".apk", ".bin", ".log", ".jks", ".zip", ".keystore", ".p12", ".pem", ".key", ".elf"}:
        raise ValueError("Private or built file in index: " + name)
    if p.suffix == ".md":
        for href in re.findall(r"\]\(([^)]+)\)", text):
            if href.startswith(("https://", "#")):
                continue
            path = (p.parent / href.split("#")[0]).resolve().relative_to(root).as_posix()
            if path not in tracked and not any(f.startswith(path + "/") for f in tracked):
                raise ValueError("Invalid local link in " + name + " to " + href)

diagnostic = ET.parse(root / "diagnostic/AndroidManifest.xml").getroot()
assert diagnostic.get("package")=="dev.slimp.konkrrx" and not diagnostic.findall("uses-permission")
manifest = ET.parse(root / "AndroidManifest.xml").getroot()
assert not manifest.findall("uses-permission")
patch = json.loads((root / "patches/kr02-b-v8.1-alpha6.json").read_text())
java = (root / "src/dev/slimp/konkrmcu/FirmwarePatch.java").read_text()
shell = (root / "assets/session.sh").read_text()
engine = (root / "native/engine.c").read_text().lower()
assert str(patch["size"]) in java and patch["offset"] in java
for field in ("input_sha256", "output_sha256"):
    digest = patch[field]
    assert digest in java and digest in shell
    assert ",".join("0x"+digest[i:i+8] for i in range(0,64,8)) in engine
for label, op in (("before", "!="), ("after", "=")):
    for i, byte in enumerate(bytes.fromhex(patch[label])):
        index = "OFFSET" if i == 0 else "OFFSET + 1"
        assert f"[{index}] {op} 0x{byte:02x}" in java
if len(sys.argv) > 1:
    image = bytearray(Path(sys.argv[1]).read_bytes())
    assert len(image) == patch["size"] and hashlib.sha256(image).hexdigest() == patch["input_sha256"]
    start = int(patch["offset"], 16)
    assert image[start:start+2] == bytes.fromhex(patch["before"])
    image[start:start+2] = bytes.fromhex(patch["after"])
    assert hashlib.sha256(image).hexdigest() == patch["output_sha256"]
print("PASS tracked files, documentation, permissions and patch consistency")
