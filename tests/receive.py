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

    # A prior descriptor survives TIOCEXCL. It must be audited independently.
    subprocess.run(["cc","-DHOST_TEST","-DOWNERSHIP_ONLY","-Wall","-Werror",
                    "native/receive.c","-o",exe],check=True)
    master,slave=pty.openpty()
    tty.setraw(slave)
    path=os.ttyname(slave)
    with log.open("wb") as stream:
        with subprocess.Popen([exe,path],stdout=stream) as proc:
            for _ in range(120):
                if b"READY" in log.read_bytes():break
                time.sleep(.002)
            assert b"READY" in log.read_bytes()
            assert os.fstat(slave).st_rdev==os.stat(path).st_rdev
            try:
                fd=os.open(path,os.O_RDONLY|os.O_NOCTTY|os.O_NONBLOCK)
            except OSError as err:
                import errno
                assert err.errno==errno.EBUSY
            else:
                os.close(fd)
                # A privileged Linux runner may be exempt. Do not silently pass.
                raise AssertionError("Unexpected second owner on unprivileged test runner")
            assert proc.wait(timeout=2)==0
    assert b"EXCLUSIVE RELEASED" in log.read_bytes()
    fd=os.open(path,os.O_RDONLY|os.O_NOCTTY|os.O_NONBLOCK)
    os.close(fd)
    assert not select.select([master],[],[],.03)[0]
    os.close(slave)
    os.close(master)
    print("PASS ownership-only PTY, old FD retained, new open busy, release and zero TX")
