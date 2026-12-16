package dev.slimp.konkrmcu;

import android.content.*;
import android.graphics.*;
import android.hardware.input.InputManager;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import static android.view.MotionEvent.*;
import static android.view.KeyEvent.*;
import static dev.slimp.konkrmcu.PadTest.*;

public final class ControllerActivity extends Screen implements InputManager.InputDeviceListener {
    static final int[] KEYS={KEYCODE_BUTTON_A,KEYCODE_BUTTON_B,KEYCODE_BUTTON_X,KEYCODE_BUTTON_Y,
        KEYCODE_BUTTON_L1,KEYCODE_BUTTON_R1,KEYCODE_BUTTON_THUMBL,KEYCODE_BUTTON_THUMBR,
        KEYCODE_DPAD_LEFT,KEYCODE_DPAD_UP,KEYCODE_DPAD_RIGHT,KEYCODE_DPAD_DOWN,
        KEYCODE_BUTTON_START,KEYCODE_BUTTON_SELECT,KEYCODE_BUTTON_L2,KEYCODE_BUTTON_R2};
    final InputDevice.MotionRange[] range=new InputDevice.MotionRange[8];
    final float[] raw=new float[8];
    PadTest pad=new PadTest();
    int device=-1;
    Graph graph;
    Button confirm;
    TextView connection,hint;
    boolean allowed,saving;
    String export;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout header=wide?row(page):page;
        TextView title=text(header,"Controller test",26,WHITE);
        if(wide) stretch(title);
        connection=text(header,"",15,ACCENT);
        hint=text(page,"",15,TEXT);
        graph=new Graph();
        page.addView(graph,-1,dp(wide?260:312));
        LinearLayout tools=columns();
        Button reset=action(tools,"Reset test readings",false,v->reset());
        Button save=action(tools,"Export test results",false,v->{
            export=report();
            try { startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("text/plain")
                .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,"controller-test.txt"),1); }
            catch(ActivityNotFoundException e) { info("Export unavailable","No document provider found."); }
        });
        if(wide) for(Button b:new Button[]{reset,save}) {
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            lp.setMargins(dp(3),dp(8),dp(3),0);
            b.setLayoutParams(lp);
        }
        confirm=action(page,"I tested all controls and they work",true,v->{
            if(!eligible()) return;
            int id=device;
            saving=true;
            update();
            Backend.IO.execute(()->{
                try { backend.confirmController(id,true); runOnUiThread(this::finish); }
                catch(Exception e) { runOnUiThread(()->{
                    saving=false; allowed=false; update();
                    info("Check not saved","Verify the controller and reopen the test from the current session.");
                }); }
            });
        });
        action(page,"Back",false,v->finish());
        if(state!=null) export=state.getString("export");
        reset();
    }
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("export",export);
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK || data==null || data.getData()==null || export==null) return;
        try(OutputStream s=getContentResolver().openOutputStream(data.getData(),"wt")) {
            s.write(export.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            info("Test exported","Only axis ranges, readings and tested buttons were saved.");
        } catch(Exception e) { info("Export failed","Choose another writable location."); }
    }
    public void onInputDeviceAdded(int id) { if(device<0) reset(); }
    public void onInputDeviceChanged(int id) { if(id==device || device<0) reset(); }
    public void onInputDeviceRemoved(int id) { if(id==device) reset(); }
    void reset() {
        pad=new PadTest();
        Arrays.fill(range,null);
        InputDevice d=Backend.pad();
        device=d==null?-1:d.getId();
        if(d!=null) {
            int[][] map={{AXIS_X},{AXIS_Y},{AXIS_Z,AXIS_RX},{AXIS_RZ,AXIS_RY},
                {AXIS_LTRIGGER,AXIS_BRAKE},{AXIS_RTRIGGER,AXIS_GAS},{AXIS_HAT_X},{AXIS_HAT_Y}};
            for(int i=0;i<8;i++) for(int axis:map[i]) {
                InputDevice.MotionRange r=d.getMotionRange(axis,InputDevice.SOURCE_JOYSTICK);
                if(r!=null && r.getRange()>0) {
                    range[i]=r;
                    pad.min[i]=r.getMin();
                    pad.max[i]=r.getMax();
                    break;
                }
            }
        }
        connection.setText(d==null?"○  Disconnected":"●  Connected   ·   4001:0428");
        connection.setTextColor(d==null?AMBER:ACCENT);
        update();
    }
    boolean eligible() { return !saving && pad.pending(device>=0,allowed).isEmpty(); }
    void update() {
        String note=pad.pending(device>=0,allowed);
        if(note.isEmpty()) note="Full range and required buttons observed. Confirm only if the controller works normally.";
        if(!note.contentEquals(hint.getText())) hint.setText(note);
        hint.setTextColor(pad.firstSpike>=0?AMBER:ACCENT);
        hint.setTypeface(REGULAR,Typeface.BOLD);
        enable(confirm,eligible());
        graph.postInvalidateOnAnimation();
    }
    @Override protected void onPause() {
        allowed=false;
        update();
        getSystemService(InputManager.class).unregisterInputDeviceListener(this);
        super.onPause();
    }
    @Override protected void onResume() {
        super.onResume();
        getSystemService(InputManager.class).registerInputDeviceListener(this,null);
        InputDevice d=Backend.pad();
        if((d==null?-1:d.getId())!=device) reset();
        Backend.IO.execute(()->{
            boolean ok=backend.controllerAllowed();
            runOnUiThread(()->{if(!isDestroyed()){allowed=ok;update();}});
        });
    }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if(graph==null || device<0 || e.getDeviceId()!=device || !e.isFromSource(InputDevice.SOURCE_JOYSTICK)
            || e.getActionMasked()!=MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(e);
        for(int h=0;h<=e.getHistorySize();h++) {
            for(int i=0;i<8;i++) if(range[i]!=null) {
                int a=range[i].getAxis();
                raw[i]=h==e.getHistorySize()?e.getAxisValue(a):e.getHistoricalAxisValue(a,h);
            }
            pad.sample(raw);
        }
        update();
        return true;
    }
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if(device>=0 && e.getDeviceId()==device) for(int i=0;i<KEYS.length;i++) if(e.getKeyCode()==KEYS[i]) {
            pad.button(i,e.getAction()==KeyEvent.ACTION_DOWN);
            update();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
    String report() {
        StringBuilder s=new StringBuilder("KONKR controller test\nSamples "+pad.samples+"\n");
        for(int i=0;i<8;i++) {
            s.append(AXES[i]+" ");
            if(range[i]==null) s.append("Unavailable");
            else {
                s.append(axisToString(range[i].getAxis())+" range "+pad.min[i]+" to "+pad.max[i]);
                if(pad.samples>0) s.append(" observed "+pad.low[i]+" to "+pad.high[i]+" current "+pad.value[i]);
            }
            s.append('\n');
        }
        s.append("Right stick sweep complete "+pad.quiet+"\nFirst trigger sample during sweep "+pad.firstSpike);
        s.append("\nSweep RT peak "+(pad.samples>0 && pad.mapped(5)?Float.toString(pad.sweepPeak):"unavailable"));
        s.append("\nKeys observed");
        for(int i=0;i<KEYS.length;i++) if(pad.seen[i]) s.append(" "+NAMES[i]);
        s.append("\n"+pad.pending(device>=0,allowed)+"\n");
        return s.toString();
    }
    class Graph extends View {
        final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
        Graph(){ super(ControllerActivity.this); setBackground(outline(PANEL,LINE,14)); }
        void label(Canvas c,String s,float x,int y,int color) {
            paint.setColor(color);
            paint.setTextSize(sp(13));
            paint.setTypeface(MEDIUM);
            paint.setTextAlign(Paint.Align.CENTER);
            c.drawText(s,x,dp(y),paint);
        }
        String val(int i) { return range[i]==null || pad.samples==0?"—":String.format(Locale.US,"%.3f",pad.value[i]); }
        @Override protected void onDraw(Canvas c) {
            float w=getWidth();
            for(int i=0;i<2;i++) {
                float x=w*(1+2*i)/4, y=dp(55), r=dp(39);
                paint.setColor(SECONDARY);
                c.drawCircle(x,y,r,paint);
                paint.setColor(0xff506478);
                c.drawLine(x-r,y,x+r,y,paint);
                c.drawLine(x,y-r,x,y+r,paint);
                paint.setColor(ACCENT);
                if(pad.samples>0 && range[2*i]!=null && range[2*i+1]!=null) {
                    float dx=2*pad.fraction(2*i)-1,dy=2*pad.fraction(2*i+1)-1;
                    double radius=Math.max(1,Math.hypot(dx,dy));
                    c.drawCircle(x+(float)(dx*r/radius),y+(float)(dy*r/radius),dp(5),paint);
                }
                label(c,(i==0?"L  ":"R  ")+val(2*i)+"   "+val(2*i+1),x,112,WHITE);
                int t=4+i;
                float left=x-w*.21f,width=w*.42f;
                paint.setColor(SECONDARY);
                c.drawRoundRect(left,dp(125),left+width,dp(133),dp(4),dp(4),paint);
                if(range[t]!=null && pad.samples>0) {
                    paint.setColor(i==0?ACCENT:AMBER);
                    c.drawRoundRect(left,dp(125),left+width*pad.fraction(t),dp(133),dp(4),dp(4),paint);
                }
                label(c,AXES[t]+"  "+val(t),x,151,WHITE);
                label(c,"Peak  "+(pad.samples>0 && range[t]!=null?Float.toString(pad.high[t]):"—"),x,169,i==0?ACCENT:AMBER);
            }
            int cols=wide?8:4;
            for(int i=0;i<KEYS.length;i++) {
                float x=w*(i%cols+.5f)/cols;
                int y=194+(i/cols)*27;
                paint.setColor(pad.lit(i)?ACCENT:pad.seen[i]?0xff20413a:SECONDARY);
                c.drawRoundRect(x-w*.42f/cols,dp(y-16),x+w*.42f/cols,dp(y+6),dp(6),dp(6),paint);
                label(c,NAMES[i],x,y,pad.lit(i)?BG:pad.seen[i]?ACCENT:TEXT);
            }
            label(c,"Hat  "+val(6)+"   "+val(7)+"      ·      "+pad.samples+" samples",w/2,wide?246:299,TEXT);
        }
    }
}
