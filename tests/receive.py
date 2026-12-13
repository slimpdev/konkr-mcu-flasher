"""Only a private Linux PTY. Never resolves the target UART."""
import fcntl, os, pty, select, subprocess, tempfile, time, tty, termios
from pathlib import Path
with tempfile.TemporaryDirectory() as d:
    exe=Path(d)/"receive"
    subprocess.run(["cc","-DHOST_TEST","-Wall","-Werror","native/receive.c","-o",exe],check=True)
    for case,rc,data in [("boot",0,b"firmware updata mode runing"),("timeout",5,b"partial"),
                         ("normal",6,b"osKernel Start...\r\n"),("busy",3,b""),("echo",3,b"")]:
        master,slave=pty.openpty()
        if case!="echo": tty.setraw(slave)
        if case=="busy": fcntl.ioctl(slave,termios.TIOCEXCL)
        log=Path(d)/"events"
        with log.open("wb") as stream:
            with subprocess.Popen([exe,os.ttyname(slave)],stdout=stream) as proc:
                if data:
                    for _ in range(100):
                        if b"READY" in log.read_bytes():break
                        time.sleep(.003)
                    assert b"READY" in log.read_bytes()
                    for part in [data[:4],data[4:]]:
                        os.write(master,part)
                        time.sleep(.02)
                assert proc.wait(timeout=2)==rc,(case,log.read_bytes())
        assert not select.select([master],[],[],.03)[0]
        events=log.read_bytes()
        assert (b"BOOT_MARKER VERIFIED" in events)==(rc==0)
        assert b"".join(bytes.fromhex(x[3:].decode()) for x in events.splitlines() if x.startswith(b"RX "))==data
        os.close(master)
        os.close(slave)
        print("PASS PTY",case,"zero TX")
