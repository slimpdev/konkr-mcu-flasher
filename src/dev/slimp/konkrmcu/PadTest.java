package dev.slimp.konkrmcu;

/** No filtering. Bounds below are evidence requirements only, never applied to values. */
final class PadTest {
    static final String[] NAMES={"A","B","X","Y","LB","RB","L3","R3","Left","Up","Right","Down","Start","Select","LT","RT"};
    static final String[] AXES={"LX","LY","RX","RY","LT","RT","Hat X","Hat Y"};
    final float[] min=new float[8],max=new float[8],low=new float[8],high=new float[8],value=new float[8];
    final boolean[] down=new boolean[16],seen=new boolean[16],returned=new boolean[6];
    int samples, sweep, firstSpike=-1;
    float sweepPeak;
    boolean quiet;
    boolean mapped(int i) { return max[i]>min[i]; }
    float fraction(int i) { return mapped(i)?(value[i]-min[i])/(max[i]-min[i]):.5f; }
    boolean neutral(int i) {
        return mapped(i) && (i<4 ? Math.abs(fraction(i)-.5f)<=.04f : value[i]==min[i]);
    }
    boolean travel(int i) {
        if(samples==0 || !mapped(i)) return false;
        float tolerance=i<4?(max[i]-min[i])*.05f:0;
        return low[i]<=min[i]+tolerance && high[i]>=max[i]-tolerance;
    }
    void button(int i,boolean pressed) { down[i]=pressed; seen[i]|=pressed; }
    boolean lit(int i) {
        return down[i] || i==8 && value[6]<0 || i==10 && value[6]>0
            || i==9 && value[7]<0 || i==11 && value[7]>0;
    }
    void sample(float[] raw) {
        for(int i=0;i<8;i++) if(mapped(i)) {
            value[i]=raw[i];
            if(samples==0 || raw[i]<low[i]) low[i]=raw[i];
            if(samples==0 || raw[i]>high[i]) high[i]=raw[i];
        }
        samples++;
        for(int i=8;i<12;i++) seen[i]|=lit(i);
        for(int i=0;i<6;i++) if(travel(i) && neutral(i)) returned[i]=true;
        if(!quiet && mapped(2) && mapped(3) && mapped(4) && mapped(5)) {
            if(samples==1 || value[5]>sweepPeak) sweepPeak=value[5];
            if(!neutral(4) || !neutral(5)) {
                if(firstSpike<0) firstSpike=samples;
                return;
            }
            if(fraction(2)<.1f) sweep|=1;
            if(fraction(2)>.9f) sweep|=2;
            if(fraction(3)<.1f) sweep|=4;
            if(fraction(3)>.9f) sweep|=8;
            quiet=firstSpike<0 && sweep==15 && neutral(2) && neutral(3);
        }
    }
    String pending(boolean connected,boolean sessionAllowed) {
        if(!connected) return "Connect the built-in controller to begin.";
        if(!sessionAllowed) return "Confirmation is locked until the session is verified.";
        for(int i=0;i<6;i++) if(!mapped(i)) return "Missing Android axis for "+AXES[i]+".";
        if(firstSpike>=0) return "Trigger input during the stick check. Export the readings, then reset and retest.";
        if(!quiet) return "First rotate the right stick fully and release it. Leave LT and RT untouched.";
        for(int i=0;i<6;i++) if(!returned[i]) return i<4?"Move both sticks to every edge and release them.":
            "Fully press and release "+AXES[i]+". Check its full range.";
        for(int i=0;i<12;i++) if(!seen[i]) return "Press every button and D-pad direction. Next up is "+NAMES[i]+".";
        for(int i=0;i<6;i++) if(!neutral(i)) return "Release the sticks and triggers to confirm.";
        for(int i=0;i<16;i++) if(lit(i)) return "Release all buttons to confirm.";
        return "";
    }
}
