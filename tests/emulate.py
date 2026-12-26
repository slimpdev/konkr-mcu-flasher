"""Run real packaged ELF bytes via Unicorn. ALL syscalls are synthetic, no forwarding."""
import struct,hashlib,io
from unicorn import Uc, UC_ARCH_ARM64, UC_MODE_ARM, UC_HOOK_INTR
from unicorn.arm64_const import UC_ARM64_REG_X0,UC_ARM64_REG_X8,UC_ARM64_REG_SP
from elftools.elf.elffile import ELFFile
from pathlib import Path
import sys
def require(ok, name):
    if not ok: raise AssertionError(name)
def pack_blocks(data):
    # Confirmed against all 1011 packets of the captured stock v9 update.
    for i,offset in enumerate(range(0,len(data),58)):
        payload=data[offset:offset+58]
        yield struct.pack('<HBBH',sum(payload)&0xffff,len(payload),2,i)+payload.ljust(58,b'\0')


def expected_ack(packet):
    return b'\0\0'+packet[2:6]+bytes(58)


QUIT_PACKET = bytes.fromhex('000000030000')+bytes(58)


BOOT=b'firmware updata mode runing'
NORMAL=b'osKernel Start...\r\n'
class Sandbox:
    def __init__(self,path,firmware,case,sim=False):
        self.elf=ELFFile(io.BytesIO(path.read_bytes()))
        self.case=case
        self.receive=path.name in ('receive','hold','entry-alpha6','entry-stock')
        self.hold=path.name=='hold'
        self.count_reads=0
        self.input=io.BytesIO((b'\0' if sim else b'')+firmware)
        self.writes=[]
        self.packets=list(pack_blocks(firmware))
        self.rx=bytearray(NORMAL if case=='wrongboot' else BOOT)
        if case=='limit': self.rx=bytearray(b'X'*65536)
        if case=='extra': self.rx.extend(b'X')
        if case=='partial_marker': self.rx=bytearray(BOOT[:-2])
        if case=='rx_timeout': self.rx.clear()
        self.out=bytearray()
        self.time=100
        self.armed=False
        self.locked=0
        self.opened=False
        self.exited=None
        u=self.u=Uc(UC_ARCH_ARM64,UC_MODE_ARM)
        check=self.elf.header
        require(check['e_machine']=='EM_AARCH64' and check['e_type']=='ET_EXEC','wrong ELF')
        u.mem_map(0x100000,0x500000)
        u.mem_map(0x800000,0x100000)
        u.reg_write(UC_ARM64_REG_SP,0x8fff00)
        for seg in self.elf.iter_segments():
            require(seg['p_type']!='PT_INTERP','not static')
            if seg['p_type']=='PT_LOAD':
                u.mem_write(seg['p_vaddr'],seg.data())
        u.hook_add(UC_HOOK_INTR,self.syscall)
        u.emu_start(check['e_entry'],0,count=40000000)
        require(self.exited is not None and not self.locked,'exit/release')
    def millis(self,p):
        s,t=struct.unpack('<QQ',self.u.mem_read(p,16))
        return 1000*s+t//1000000
    def syscall(self,u,intno,ctx):
        require(intno==2,'unknown interrupt')
        n=u.reg_read(UC_ARM64_REG_X8)
        a,b,c=[u.reg_read(UC_ARM64_REG_X0+i) for i in range(3)]
        r=0
        if n==93:
            self.exited=a
            u.emu_stop()
        elif n==80 and self.receive:
            assert a==1
            u.mem_write(b+16,struct.pack('<I',0o020000 if self.case=='ttylog' else 0o100600))
        elif n==113:u.mem_write(b,struct.pack('<QQ',self.time//1000,self.time%1000*1000000))
        elif n==101:self.time+=self.millis(a)
        elif n==56:
            path=bytes(u.mem_read(b,24)).split(b'\0')[0]
            if path==b'arm':
                if self.case=='noarm':r=-2
                else:self.armed=True;r=7
            else:
                require(path==b'/dev/ttyHS1' and not self.opened,'unexpected open')
                if self.receive: assert c==0x80900
                self.opened=True;r=4
        elif n==57:require(a in (4,7),'close')
        elif n==29:
            if self.receive: assert a==4 and b in (0x5401,0x545d,0x80045440,0x540c,0x540d)
            if b==0x5401:u.mem_write(c,struct.pack('<IIII',0x400 if self.case=="flow" else 0,0,0x10b2,8 if self.case=="echo" else 0)+bytes(20))
            elif b==0x545d and self.receive:
                self.count_reads+=1
                if self.case=="unknown":r=-25
                else:u.mem_write(c+20,struct.pack("<I",self.count_reads if self.case=="tx" else 7))
            elif b==0x80045440:u.mem_write(c,struct.pack('<I',self.locked or int(self.case=='busy')))
            elif b==0x540c:
                if self.receive: assert a==4
                self.locked=1
            elif b==0x540d:self.locked=0
            else:raise ValueError('ioctl')
        elif n==73 and self.hold:
            assert not a and not b and self.locked
            self.time+=self.millis(c)
        elif n==73:
            fd,ev,_=struct.unpack('<ihh',u.mem_read(a,8))
            require(fd==4 and self.locked,'poll')
            if self.case=='noise' and b'WAIT_ARM\n' in self.out:self.rx.extend(b'X')
            if self.case=='poll_error': r=-5
            elif self.case=='hangup': u.mem_write(a+6,struct.pack('<h',16));r=1
            elif ev==4 or self.rx:
                u.mem_write(a+6,struct.pack('<h',ev));r=1
            else:self.time+=self.millis(c)
        elif n==63:
            assert not self.hold
            if self.case=='read_error' and a==4:
                u.reg_write(UC_ARM64_REG_X0,(1<<64)-5);return
            if a==0:data=self.input.read(min(c,8192))
            else:
                require(a==4 and self.locked,'read')
                data=b'' if self.case=='eof' else bytes(self.rx[:min(c,256 if self.case=='limit' else 13)])
                del self.rx[:len(data)]
            r=len(data)
            if r:u.mem_write(b,data)
        elif n==64:
            data=bytes(u.mem_read(b,c));r=c
            if self.receive: assert a==1
            if a==1:self.out.extend(data)
            else:
                require(a==4 and self.locked and self.armed and self.time>=4200,'early/unlocked TX')
                i=len(self.writes)
                require(data==(self.packets[i] if i<1010 else QUIT_PACKET),'packet '+str(i))
                self.writes.append(data)
                if i==1010:
                    if self.case!='nostart':self.rx.extend(NORMAL)
                else:
                    ack=expected_ack(data)
                    if i==7:
                        if self.case=='duplicate':ack+=ack
                        if self.case=='partial':ack=ack[:17]
                        if self.case=='bad':ack=b'X'+ack[1:]
                        if self.case=='timeout':ack=b''
                    self.rx.extend(ack)
        elif n==199 and self.case=='sim_sha':r=-1
        else:raise ValueError('unexpected syscall '+str(n))
        u.reg_write(UC_ARM64_REG_X0,r&((1<<64)-1))


def check_entry_archive(t,path):
    import tempfile,subprocess,shutil
    source=Path('assets/session.sh').read_text()
    guards=source[source.index('hardware_ready()'):source.index('if [ ! -e "$base" ]')]
    with tempfile.TemporaryDirectory() as tmp:
        d=Path(tmp)
        for k,v in dict(operation='sample alpha6',state='FINISHED',pid='99999998',
                         **{'engine.start':'1','engine.pid':'99999999','entry.request':'R',
                            'engine.sha':hashlib.sha256(path.read_bytes()).hexdigest(),
                            'exit_code':str(t.exited)}).items():
            (d/k).write_text(v)
        shutil.copyfile(path,d/'engine')
        (d/'run.log').write_bytes(t.out+b'EXIT_CODE %d\n'%t.exited)
        subprocess.run([shutil.which('bash'),'-s'],cwd=d,text=True,check=True,input=guards+"""
set -eu
community=enabled
token=sample
target=alpha6
before_write || exit 91
echo FIRST_WRITE_ATTEMPT >> run.log
if before_write; then exit 92; fi
""")

def entry_tests():
    for name in ('entry-alpha6','entry-stock'):
        path=Path('build')/name
        t=Sandbox(path,b'','success')
        assert not t.opened and t.exited==2
        for case,code in [('success',30),('rx_timeout',32),('partial_marker',32),('poll_error',33),
                          ('hangup',34),('read_error',35),('eof',36),('wrongboot',38),('extra',39),
                          ('busy',3),('echo',3),('flow',3),('tx',8),('ttylog',2)]:
            t=Sandbox(path,b'R',case)
            assert not t.armed and not t.writes and t.exited==code,(case,t.exited,t.out)
            if code>=30 or code==3:
                check_entry_archive(t,path)
            if code>=30:
                assert b'UART_TX_BYTES 0' in t.out and b'DRIVER_TX UNCHANGED' in t.out
                assert b'ENTRY_RESULT '+str(code).encode()+b'\n' in t.out
    print('PASS entry helpers: read-only, empty probe, split marker, trailing data, normal startup, timeout, errors, TX and release')

def main():
    if '--entry' in sys.argv:
        return entry_tests()
    for case,code in [("success",0),("busy",3),("unknown",0),("tx",8),("flow",3),("echo",3)]:
        t=Sandbox(Path("build/hold"),b"",case)
        assert not t.writes and t.exited==code
        if code!=3: assert b"EXCLUSIVE RELEASED" in t.out
        if case=="unknown": assert b"DRIVER_TX UNKNOWN" in t.out
    print("PASS ARM64 ownership-only, no UART reads or writes, release and TX counter")
    for case,code in [('success',0),('busy',3),('wrongboot',6),('ttylog',2),('rx_timeout',5),('tx',8),('echo',3),('flow',3)]:
        t=Sandbox(Path('build/receive'),b'',case)
        assert not t.writes and t.exited==code and (b'BOOT_MARKER VERIFIED' in t.out)==(code==0)
    print('PASS ARM64 read-only open, FD audit, fragmented marker, busy, normal boot, unsafe log')
    for name,file in [('alpha6','dfu_update_b_kr02_v81_alpha6.bin'),('stock','dfu_update_b_kr02.bin')]:
        path=Path('build')/name
        data=(Path(sys.argv[1])/file).read_bytes() if len(sys.argv)>1 else bytes(58568)
        other='stock' if name=='alpha6' else 'alpha6'
        for invalid in [data[:-1],data+b'X',b'!'+data[1:],bytes(58568)]:
            t=Sandbox(path,invalid,'reject')
            require(not t.opened and not t.writes and t.exited==2,'image guard')
        print(name,'4 invalid inputs rejected before open')
        if len(sys.argv)==1: continue
        for case,reason in [('rx_timeout',32),('partial_marker',32),('poll_error',33),
                            ('hangup',34),('read_error',35),('eof',36),('limit',37),
                            ('wrongboot',38),('extra',39)]:
            t=Sandbox(path,data,case)
            require(t.exited==10 and not t.writes and not t.armed and
                    b'BOOT_RX %d '%reason in t.out,(case,t.out))
            if case=='rx_timeout': require(b'BOOT_RX 32 0 35000\n' in t.out,'deadline')
            print(name,case,'reason',reason,'no TX')
        require(Sandbox(Path('build')/other,data,'reject').exited==2,'cross-target guard')
        for case,code,count in [('success',0,1011),('busy',3,0),('wrongboot',10,0),('noarm',18,0),
                                ('noise',18,0),('partial',12,8),('bad',13,8),('timeout',12,8),
                                ('duplicate',13,9),('nostart',16,1011)]:
            t=Sandbox(path,data,case)
            print(name,case,t.exited,len(t.writes))
            require(t.exited==code and len(t.writes)==count,t.out[-450:])
            if not code: require(b'STARTUP_MARKER 1' in t.out and b'ACKS_VERIFIED 1010' in t.out,'success')
if __name__=='__main__': main()
