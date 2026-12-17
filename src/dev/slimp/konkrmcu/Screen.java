package dev.slimp.konkrmcu;

import android.app.*;
import android.content.Context;
import android.content.res.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import java.util.Locale;

abstract class Screen extends Activity {
    static final int BG=0xff0c1016, PANEL=0xff151c25, WHITE=0xfff0f5fa, TEXT=0xffa4b3c5,
        ACCENT=0xff78e6bf, AMBER=0xffffc476, SECONDARY=0xff202c38, LINE=0xff2b3744,
        RED=0xffff8c90, GREEN=0xff78e6a1;
    static final Typeface REGULAR=Typeface.create("sans-serif",Typeface.NORMAL);
    static final Typeface MEDIUM=Typeface.create("sans-serif-medium",Typeface.NORMAL);
    Typeface mono;
    LinearLayout page;
    Backend backend;
    boolean wide;
    int dp(int px) { return Math.round(px*getResources().getDisplayMetrics().density); }
    float sp(int size) { return android.util.TypedValue.applyDimension(
        android.util.TypedValue.COMPLEX_UNIT_SP,size,getResources().getDisplayMetrics()); }

    @Override protected void attachBaseContext(Context base) {
        Configuration c=new Configuration(base.getResources().getConfiguration());
        c.setLocale(Locale.ENGLISH);
        c.setLayoutDirection(Locale.ENGLISH);
        super.attachBaseContext(base.createConfigurationContext(c));
    }
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        mono=Typeface.createFromAsset(getAssets(),"RobotoMono-Regular.ttf");
        Object retained=getLastNonConfigurationInstance();
        backend=retained instanceof Backend?(Backend)retained:new Backend(this);
        Configuration config=getResources().getConfiguration();
        wide=config.orientation==Configuration.ORIENTATION_LANDSCAPE && config.screenWidthDp>=600;
        ScrollView root=new ScrollView(this);
        root.setBackgroundColor(BG);
        root.setOnApplyWindowInsetsListener((view,insets)->{
            view.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),
                insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets.consumeSystemWindowInsets();
        });
        page=box();
        int gutter=dp(wide?18:10);
        page.setPadding(gutter,dp(6),gutter,dp(24));
        root.addView(page);
        setContentView(root);
    }
    @Override public Object onRetainNonConfigurationInstance() { return backend; }
    LinearLayout box() {
        LinearLayout l=new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }
    LinearLayout row(LinearLayout parent) {
        LinearLayout r=box();
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setBaselineAligned(false);
        parent.addView(r,-1,-2);
        return r;
    }
    LinearLayout columns() {
        LinearLayout r=row(page);
        r.setGravity(Gravity.TOP);
        if(!wide) r.setOrientation(LinearLayout.VERTICAL);
        return r;
    }
    void stretch(View v) { v.setLayoutParams(new LinearLayout.LayoutParams(0,-2,1)); }
    GradientDrawable shape(int color,int radius) {
        GradientDrawable g=new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }
    GradientDrawable outline(int color,int border,int radius) {
        GradientDrawable g=shape(color,radius);
        g.setStroke(dp(1),border);
        return g;
    }
    void divider(LinearLayout parent) {
        View line=new View(this);
        line.setBackgroundColor(LINE);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(1));
        lp.setMargins(0,dp(7),0,dp(7));
        parent.addView(line,lp);
    }
    LinearLayout card(LinearLayout parent) {
        LinearLayout c=box();
        c.setPadding(dp(16),dp(13),dp(16),dp(15));
        c.setBackground(outline(PANEL,0xff222d39,14));
        boolean split=parent.getOrientation()==LinearLayout.HORIZONTAL;
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(split?0:-1,-2,split?1:0);
        lp.setMargins(dp(6),dp(6),dp(6),dp(6));
        parent.addView(c,lp);
        return c;
    }
    TextView text(LinearLayout parent,String value,int size,int color) {
        TextView t=new TextView(this);
        t.setText(value);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(size==12?mono:size>=19?MEDIUM:REGULAR);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(sp(size>=15?4:3),1);
        t.setPadding(0,dp(4),0,dp(4));
        t.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        parent.addView(t);
        return t;
    }
    TextView field(LinearLayout parent,String label,String value) {
        LinearLayout r=row(parent);
        TextView key=text(r,label,15,TEXT);
        key.setLayoutParams(new LinearLayout.LayoutParams(Math.round(sp(108)),-2));
        TextView t=text(r,value,15,WHITE);
        stretch(t);
        return t;
    }
    TextView badge(LinearLayout p,String label) {
        TextView b=text(p,label,13,ACCENT);
        b.setBackground(shape(0xff183932,7));
        b.setTypeface(MEDIUM);
        b.setPadding(dp(10),dp(5),dp(10),dp(5));
        return b;
    }
    Button action(LinearLayout parent,String name,boolean primary,View.OnClickListener tap) {
        Button b=new Button(this);
        b.setText(name);
        b.setTypeface(MEDIUM);
        b.setTextSize(15);
        b.setLetterSpacing(0);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setMinimumHeight(dp(48));
        b.setMinHeight(dp(48));
        b.setMinimumWidth(0);
        b.setMinWidth(0);
        b.setPadding(dp(10),dp(8),dp(10),dp(8));
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},
            new int[]{0xff8594a6,primary?BG:WHITE}));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},outline(0xff171f28,LINE,10));
        states.addState(new int[]{android.R.attr.state_focused},outline(primary?ACCENT:SECONDARY,WHITE,10));
        states.addState(new int[]{},primary?shape(ACCENT,10):outline(SECONDARY,0xff334251,10));
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x4467ccff),states,null));
        b.setOnClickListener(tap);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);
        lp.topMargin=dp(8);
        parent.addView(b,lp);
        return b;
    }
    void enable(Button b,boolean on) { b.setEnabled(on); }
    void popup(String title,LinearLayout content,String ok,Runnable task,String dismiss) {
        popup(title,content,ok,task,dismiss,540);
    }
    void popup(String title,LinearLayout content,String ok,Runnable task,String dismiss,int maxWidth) {
        if(isFinishing() || isDestroyed()) return;
        Dialog d=new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout panel=box();
        panel.setBackground(outline(PANEL,LINE,16));
        panel.setPadding(dp(20),dp(14),dp(20),dp(16));
        text(panel,title,20,WHITE);
        divider(panel);
        ScrollView scroll=new ScrollView(this);
        scroll.addView(content);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,-2,1));
        LinearLayout buttons=row(panel);
        buttons.setBaselineAligned(false);
        buttons.setGravity(Gravity.BOTTOM);
        if(getResources().getConfiguration().screenWidthDp<430) buttons.setOrientation(LinearLayout.VERTICAL);
        if(dismiss!=null) {
            Button close=action(buttons,dismiss,false,v->d.dismiss());
            if(buttons.getOrientation()==LinearLayout.HORIZONTAL) {
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
                lp.setMargins(0,dp(8),dp(8),0);
                close.setLayoutParams(lp);
            }
        }
        Button apply=action(buttons,ok,true,v->{d.dismiss(); if(task!=null) task.run();});
        if(buttons.getOrientation()==LinearLayout.HORIZONTAL) {
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);
            lp.topMargin=dp(8);
            apply.setLayoutParams(lp);
        }
        d.setContentView(panel);
        Window w=d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setDimAmount(.65f);
        w.setLayout(Math.min(dp(maxWidth),dp(getResources().getConfiguration().screenWidthDp-32)),-2);
        d.show();
    }
    void info(String title,String message) {
        LinearLayout body=box();
        text(body,message,16,WHITE);
        popup(title,body,"Close",null,null);
    }
}
