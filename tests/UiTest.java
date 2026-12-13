package dev.slimp.konkrmcu;

import static dev.slimp.konkrmcu.Diagnostics.Status.*;
public final class UiTest {
    static int checks;
    static void test(boolean ok) {
        if(!ok) throw new AssertionError("UI check "+checks);
        checks++;
    }
    static PadTest setup() {
        PadTest p=new PadTest();
        for(int i=0;i<8;i++) {p.min[i]=(i==4||i==5)?0:-1;p.max[i]=1;}
        return p;
    }
    static void sticks(PadTest p) {
        p.sample(new float[8]);
        p.sample(new float[]{-1,-1,-1,-1,0,0,-1,-1});
        p.sample(new float[]{1,1,1,1,0,0,1,1});
        p.sample(new float[8]);
    }
    public static void main(String[] args) {
        test(Diagnostics.observed(false,false)==UNKNOWN);
        test(Diagnostics.observed(true,false)==FAIL);
        test(Diagnostics.observed(true,true)==PASS);
        test(Diagnostics.action(true,false)==ACTION);
        test(Diagnostics.action(false,true)==UNKNOWN);
        try {
            test(ExitFrame.unwrap("OK\nEND_abc=0\n","abc").equals("OK\n"));
        } catch(java.io.IOException e) { throw new AssertionError(e); }
        for(String bad:new String[]{"OK","OK\nEND_abc=1\n","OK\nEND_old=0\n","OK\nEND_abc=0\nmore","OK\nEND_abc=0\nEND_abc=0\n"}) {
            try { ExitFrame.unwrap(bad,"abc"); throw new AssertionError(); }
            catch(java.io.IOException expected) { test(true); }
        }
        PadTest p=setup();
        test(!p.pending(false,true).isEmpty());
        test(!p.pending(true,true).isEmpty());
        p.button(0,true);
        p.sample(new float[8]);
        test(!p.pending(true,true).isEmpty());
        sticks(p);
        test(p.quiet && !p.pending(true,true).isEmpty());
        for(int i=0;i<8;i++) { p.button(i,true); p.button(i,false); }
        p.sample(new float[]{0,0,0,0,1,.999f,0,0});
        p.sample(new float[8]);
        test(!p.pending(true,true).isEmpty());
        p.sample(new float[]{0,0,0,0,0,1,0,0});
        test(!p.pending(true,true).isEmpty());
        p.sample(new float[8]);
        test(p.pending(true,true).isEmpty());
        test(!p.pending(true,false).isEmpty());
        test(!p.pending(false,true).isEmpty());
        p.button(6,true);
        test(!p.pending(true,true).isEmpty());
        p=setup();
        p.sample(new float[]{0,0,0,0,0,.001f,0,0});
        sticks(p);
        test(p.firstSpike==1 && p.sweepPeak==.001f && !p.quiet && p.high[5]==.001f);
        test(!Session.read("RUNNING","",false,true,true).calibrationAllowed());
        test(!Session.read("FINISHED 0 FREE","",false,true,true).calibrationAllowed());
        System.out.println("PASS "+checks+" UI evidence checks");
    }
}
