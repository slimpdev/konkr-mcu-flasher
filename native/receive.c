/* Isolated receive-only instrument. No transport engine or authorization path. */
typedef unsigned long ul;
typedef unsigned char u8;
struct ts { long sec, ns; };
struct pollfd { int fd; short events, revents; };
#ifdef HOST_TEST
#include <unistd.h>
#include <sys/syscall.h>
#include <errno.h>
static long sc(long n,long a,long b,long c,long d,long e,long f) {
 long r=syscall(n,a,b,c,d,e,f); return r==-1?-errno:r;
}
#define N(x) SYS_##x
#else
#define N_fstat 80
#define N_read 63
#define N_write 64
#define N_openat 56
#define N_close 57
#define N_ioctl 29
#define N_ppoll 73
#define N_clock_gettime 113
#define N_socketpair 199
#define N_exit 93
#define N_clone 220
#define N_wait4 260
#define N_nanosleep 101
#define N(x) N_##x
static inline long sc(long n,long a,long b,long c,long d,long e,long f) {
 register long x8 asm("x8")=n;
 register long x0 asm("x0")=a; register long x1 asm("x1")=b;
 register long x2 asm("x2")=c; register long x3 asm("x3")=d;
 register long x4 asm("x4")=e; register long x5 asm("x5")=f;
 asm volatile("svc #0" : "+r"(x0) : "r"(x8),"r"(x1),"r"(x2),"r"(x3),"r"(x4),"r"(x5):"memory"); return x0;
}
#endif
static long now(void) { struct ts t; if(sc(N(clock_gettime),7,(long)&t,0,0,0,0)<0) return -1; return t.sec*1000+t.ns/1000000; }
static void closefd(int fd) { sc(N(close),fd,0,0,0,0,0); }

#ifdef HOST_TEST
#include <sys/stat.h>
static int regular(void) { struct stat s; return !fstat(1,&s) && S_ISREG(s.st_mode); }
#define LIMIT 650
#else
static int regular(void) {
    struct { ul dev,ino; unsigned mode; unsigned pad[35]; } s;
    return sc(N(fstat),1,(long)&s,0,0,0,0)==0 && (s.mode&0170000)==0100000;
}
#define LIMIT 35000
#endif
/* FD 1 must already be a regular file. It cannot alias the read-only UART. */
static void record(const char *p,ul n) {
    while(n) {
        long k=sc(N(write),1,(long)p,n,0,0,0);
        if(k==-4) continue;
        if(k<=0) sc(N(exit),9,0,0,0,0,0);
        p+=k; n-=k;
    }
}
#define LINE(s) record(s,sizeof(s)-1)
static void value(const char *label,ul n,unsigned v) {
    char field[9]; const char digits[]="0123456789abcdef";
    for(int k=7;k>=0;k--) { field[k]=digits[v&15];v>>=4; }
    field[8]='\n';
    record(label,n); record(field,9);
}
#define SHOW(s,v) value(s,sizeof(s)-1,v)
static int tx_count(int fd) {
    int counters[20]={0};
    /* TIOCGICOUNT is a query only. Some drivers do not expose counters. */
    if(sc(N(ioctl),fd,0x545d,(long)counters,0,0,0)<0) return -1;
    return counters[5];
}
#ifdef ENTRY_TEST
/* Match the flasher's read size, marker boundary and byte budget. No payload
 * logging. Keep a rolling suffix so split and overlapping prefixes work. */
static int listen_entry(int fd,long start,unsigned *total) {
    const char boot[]="firmware updata mode runing", normal[]="osKernel Start...\r\n";
    u8 window[32],buf[256];
    unsigned used=0;
    for(;;) {
        long t=now();
        if(t<start) return 31;
        long left=LIMIT-(t-start);
        if(left<=0) return 32;
        struct ts timeout={left/1000,(left%1000)*1000000};
        struct pollfd p={fd,1,0};
        long r=sc(N(ppoll),(long)&p,1,(long)&timeout,0,0,0);
        if(r==-4) continue;
        if(!r) return 32;
        if(r<0) return 33;
        if(!(p.revents&1)) return 34;
        long n=sc(N(read),fd,(long)buf,sizeof(buf),0,0,0);
        if(n==-4 || n==-11) continue;
        if(n<0) return 35;
        if(!n) return 36;
        *total+=n;
        if(*total>65536) return 37;
        for(int i=0;i<n;i++) {
            if(used==sizeof(window)) {
                for(unsigned j=1;j<used;j++) window[j-1]=window[j];
                used--;
            }
            window[used++]=buf[i];
            unsigned b=0,h=0;
            while(b<sizeof(boot)-1 && b<used && window[used-1-b]==boot[sizeof(boot)-2-b]) b++;
            while(h<sizeof(normal)-1 && h<used && window[used-1-h]==normal[sizeof(normal)-2-h]) h++;
            if(h==sizeof(normal)-1) return 38;
            if(b==sizeof(boot)-1) return i==n-1?30:39;
        }
        if(*total==65536) return 37;
    }
}
static void metric(const char *label,ul length,unsigned v) {
    char field[11]; int i=10; field[i]='\n';
    do { field[--i]='0'+v%10; v/=10; } while(v);
    record(label,length); record(field+i,11-i);
}
#define METRIC(label,v) metric(label,sizeof(label)-1,v)
#endif
static int receive(int fd) {
#ifdef ENTRY_TEST
    unsigned total=0;
    long start=now();
    if(start<0) return 31;
    LINE("WAIT_BOOT_MARKER\n");
    int rc=listen_entry(fd,start,&total);
    long end=now();
    METRIC("RX_BYTES ",total);
    if(end<start) return 31;
    METRIC("ELAPSED_MS ",(unsigned)(end-start));
    return rc;
#elif defined(OWNERSHIP_ONLY)
    /* No read, write, terminal configuration or bootloader protocol. */
    long start=now();
    if(start<0) return 4;
    LINE("READY EXCLUSIVE HOLD_ONLY\n");
    for(;;) {
        long t=now();
        if(t<start) return 4;
#ifdef HOST_TEST
        long left=LIMIT-(t-start);
#else
        long left=6000-(t-start);
#endif
        if(left<=0) return 0;
        struct ts timeout={0,50000000};
        long r=sc(N(ppoll),0,0,(long)&timeout,0,0,0);
        if(r<0 && r!=-4) return 4;
        int ex=-1;
        if(sc(N(ioctl),fd,0x80045440,(long)&ex,0,0,0)<0 || ex!=1) return 7;
    }
#else
    const char marker[]="firmware updata mode runing";
    const char normal[]="osKernel Start...\r\n";
    const char hex[]="0123456789abcdef";
    unsigned m=0,h=0,total=0;
    long start=now();
    if(start<0) return 4;
    LINE("READY EXCLUSIVE RX_ONLY\n");
    for(;;) {
        long t=now();
        if(t<start) return 4;
        long left=LIMIT-(t-start);
        if(left<=0) return 5;
        struct ts timeout={left/1000,(left%1000)*1000000};
        struct pollfd p={fd,1,0};
        long r=sc(N(ppoll),(long)&p,1,(long)&timeout,0,0,0);
        if(r==-4) continue;
        if(!r) return 5;
        if(r<0 || !(p.revents&1) || (p.revents&56)) return 4;
        u8 buf[128]; char line[260];
        long n=sc(N(read),fd,(long)buf,sizeof(buf),0,0,0);
        if(n==-4 || n==-11) continue;
        if(n<=0 || (total+=n)>65536) return 4;
        line[0]='R';line[1]='X';line[2]=' ';
        for(int i=0;i<n;i++) {
            line[3+i*2]=hex[buf[i]>>4];line[4+i*2]=hex[buf[i]&15];
        }
        line[3+n*2]='\n';record(line,4+n*2);
        for(int i=0;i<n;i++) {
            m=buf[i]==marker[m]?m+1:(buf[i]=='f');
            h=buf[i]==normal[h]?h+1:(buf[i]=='o');
            if(h==sizeof(normal)-1) return 6;
            if(m==sizeof(marker)-1) return i==n-1 ? 0 : 6;
        }
    }
#endif
}
static int run(const char *path) {
    if(!regular()) return 2;
#ifdef ENTRY_TEST
    u8 request;
    if(sc(N(read),0,(long)&request,1,0,0,0)!=1 || request!='R') {
        LINE("ENTRY PROBE REJECTED\n"); return 2;
    }
    LINE("ENTRY RX ONLY\n");
#endif
    int fd=sc(N(openat),-100,(long)path,0x80900,0,0,0);
    if(fd<3) {
#ifdef ENTRY_TEST
        LINE("OPEN FAILED\nUART_TX_BYTES 0\n");
#endif
        return 3;
    }
    int rc=3,ex=-1,initial=-1,final=-1;
    struct { unsigned in,out,ctl,local; u8 rest[64]; } term;
    if(sc(N(ioctl),fd,0x5401,(long)&term,0,0,0)<0) goto done;
    #ifndef ENTRY_TEST
    SHOW("IFLAG ",term.in); SHOW("OFLAG ",term.out);
    SHOW("CFLAG ",term.ctl); SHOW("LFLAG ",term.local);
    #endif
    if((term.in&0x1fe8) || (term.out&1) || (term.local&0x4b)) goto done;
#ifndef HOST_TEST
    if((term.ctl&0x800011ffU)!=0x10b2) goto done;
#endif
    if(sc(N(ioctl),fd,0x80045440,(long)&ex,0,0,0)<0 || ex ||
       sc(N(ioctl),fd,0x540c,0,0,0,0)<0) goto done;
    if(sc(N(ioctl),fd,0x80045440,(long)&ex,0,0,0)==0 && ex==1) {
        initial=tx_count(fd);
        rc=receive(fd);
        final=tx_count(fd);
        if(initial<0 || final<0) LINE("DRIVER_TX UNKNOWN\n");
        else if(initial!=final) { LINE("DRIVER_TX CHANGED\n"); rc=8; }
        else LINE("DRIVER_TX UNCHANGED\n");
    }
    if(sc(N(ioctl),fd,0x540d,0,0,0,0)<0) rc=7;
    else if(sc(N(ioctl),fd,0x80045440,(long)&ex,0,0,0)<0 || ex!=0) rc=7;
    else LINE("EXCLUSIVE RELEASED\n");
done:
    closefd(fd);
#ifdef ENTRY_TEST
    METRIC("ENTRY_RESULT ",rc);
#elif defined(OWNERSHIP_ONLY)
    if(!rc) LINE("HOLD COMPLETE\n");
#else
    if(!rc) LINE("BOOT_MARKER VERIFIED\n");
#endif
#ifndef ENTRY_TEST
    else if(rc==5) LINE("TIMEOUT\n");
    else LINE("INCONCLUSIVE\n");
    #endif
    LINE("UART_TX_BYTES 0\n");
    return rc;
}
#ifdef HOST_TEST
int main(int argc,char **argv) { return argc==2 ? run(argv[1]) : 2; }
#else
__attribute__((noreturn)) void _start(void) {
    sc(N(exit),run("/dev/ttyHS1"),0,0,0,0,0);for(;;){}
}
#endif
