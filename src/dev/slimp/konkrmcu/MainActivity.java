package dev.slimp.konkrmcu;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import static dev.slimp.konkrmcu.Session.State.*;

public final class MainActivity extends Screen {
    static final int IMPORT=1, EXPORT=2, REVIEW=3, LOG=4, BACKUP=5;
    TextView root,compat,firmware,progress,summary;
    Button details,dry;
    String dryState="";
    boolean showResults;
    Button install,restore,alpha,backup,select,authorize,check,test;
    ProgressBar bar;
    Session live;
    boolean foreground, busy, prompted, submitted;
    final Handler timer=new Handler(Looper.getMainLooper());
    final Runnable monitor=()->refresh();

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        // Keep a hands-on diagnostic session visible while the app is in front.
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout header=row(page);
        header.setPadding(dp(6),0,dp(6),dp(4));
        ImageView mark=new ImageView(this);
        mark.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        header.addView(mark,dp(46),dp(46));
        LinearLayout brand=box();
        header.addView(brand);
        stretch(brand);
        brand.setPadding(dp(12),0,0,0);
        text(brand,"KONKR MCU Flasher",26,WHITE);
        String mode=backend.trialBuild()?"Stock v8 trial":"Diagnostic build";
        text(brand,"Community Edition   ·   v0.1.0-alpha"+(wide?"":"   ·   "+mode),13,TEXT);
        if(wide) badge(header,mode);
        LinearLayout row=columns();
        LinearLayout left=card(row), right=card(row);
        text(left,"Device",20,WHITE);
        divider(left);
        field(left,"Model",Build.MODEL);
        field(left,"SoC",Build.VERSION.SDK_INT>=31?Build.SOC_MODEL:"Unknown");
        field(left,"Installed MCU","Unknown");
        field(left,"Android build",Build.DISPLAY);
        root=field(left,"Root","Not checked");
        compat=field(left,"Compatibility","Not checked");
        check=action(left,"Check compatibility",false,v->{
            showResults=true;
            work(()->{
                backend.check();
                return "Checks complete. Review outstanding items before proceeding.";
            });
        });
        text(right,"Community firmware v8.1",20,WHITE);
        divider(right);
        LinearLayout version=row(right);
        badge(version,"Alpha 6");
        text(version,"   SPI stability fix",15,WHITE).setTypeface(MEDIUM);
        text(right,"Limits SPI busy waits to reduce false RT inputs. Tested on one Elite.",16,TEXT);
        firmware=text(right,"",13,TEXT);
        select=action(right,"Import original firmware",true,v->document(IMPORT,null));
        install=action(right,"Install community firmware",false,v->prepare(false));
        restore=action(right,"Restore original firmware",false,v->prepare(true));
        text(right,backend.trialBuild()?"One supervised stock restore only. Alpha 6 installation is locked.":"Writes locked. Diagnostic build.",13,AMBER);
        LinearLayout session=card(page);
        if(backend.active() || backend.dryActive()) {
            page.removeView(session);
            page.addView(session,1);
        }
        LinearLayout line=row(session);
        text(line,"Session",20,WHITE);
        summary=text(line,"",13,ACCENT);
        stretch(summary);
        summary.setGravity(Gravity.END);
        progress=text(session,b==null?"Check compatibility or import your original stock v8 file.":b.getString("message","No operation in progress."),15,TEXT);
        if((b==null || b.getBoolean("observing")) && !backend.dryResult().isEmpty() && !backend.active())
            progress.setText(dryMessage(backend.dryResult()));
        details=action(session,"View check results",false,v->results());
        bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1010);
        session.addView(bar);
        authorize=action(session,"Authorize physical write",true,v->confirm("Write "+target()+" now?",
            "The bootloader was detected. Release all buttons and keep external power connected. This can disable the controller. Authorization expires after 45 seconds.",
            "Write "+target(),this::authorizeOnce));
        LinearLayout tools=box();
        tools.setOrientation(row.getOrientation());
        page.addView(tools);
        LinearLayout input=card(tools), files=card(tools);
        text(input,"Controller",19,WHITE);
        test=action(input,"Test controller",false,v->controller());
        action(input,"Controller calibration",false,v->calibration(false));
        dry=action(input,"Screen-off dry run",false,v->rehearse());
        action(input,"Recovery guide",false,v->recovery());
        action(input,"About",false,v->about());
        text(files,"Local files",19,WHITE);
        alpha=action(files,"Export verified Alpha 6",false,v->document(EXPORT,"dfu_update_b_kr02_v81_alpha6.bin"));
        backup=action(files,"Back up original stock v8",false,v->document(BACKUP,"dfu_update_b_kr02.bin"));
        action(files,"Check a saved transfer log",false,v->document(REVIEW,null));
        action(files,"View / export logs",false,v->logs());
        support(page);
        render();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("observing",backend.dryActive() || busy && !dryState.isEmpty());
        if(!backend.active() && !busy) out.putString("message",progress.getText().toString());
    }

    String target() { return backend.restore()?"stock v8":"Alpha 6"; }
    void render() {
        boolean active=backend.active(), verified=backend.verified();
        boolean ok=!busy && !active && verified && backend.checks.blockers().isEmpty();
        boolean rehearsing=backend.dryActive();
        if(rehearsing || (active && live!=null && (live.state==WAIT_SCREEN || live.state==UART_READY))) getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        ok=ok && !rehearsing;
        root.setText(backend.checks.root?"Verified via xsu":backend.diagnostics.root.label);
        compat.setText(ok?"Ready":active?"Session open":backend.diagnostics.checked?"Blocked":"Not checked");
        compat.setTextColor(ok?GREEN:backend.diagnostics.checked?AMBER:TEXT);
        summary.setText(active?"In progress":rehearsing?"Dry run":busy?"Checking…":backend.diagnostics.checked?"Checks complete":"Idle");
        details.setVisibility(backend.diagnostics.checked && !active?View.VISIBLE:View.GONE);
        firmware.setText(verified?"Stock v8 saved  ·  Both SHA-256 checks passed":"Stock v8 required  ·  Select a binary or vendor ZIP");
        firmware.setTextColor(verified?GREEN:TEXT);
        enable(dry,!active && !rehearsing && !busy);
        enable(check,!active && !busy && !rehearsing);
        enable(select,!active && !busy && !rehearsing);
        enable(alpha,verified && !active && !busy);
        enable(backup,verified && !active && !busy);
        enable(install,false);
        enable(restore,ok && backend.checks.mobileValidated);
        enable(test,!rehearsing && !busy && (!active || live!=null && live.calibrationAllowed()));
        bar.setVisibility(active?View.VISIBLE:View.GONE);
        authorize.setVisibility(active && live!=null && live.state==WAITING_FOR_WRITE_AUTHORIZATION?View.VISIBLE:View.GONE);
        enable(authorize,!submitted);
        if(active) {
            String message="Session status unknown. "+Backend.WARNING;
            if(live!=null) {
                bar.setProgress(live.count);
                message=target()+" \u2022 "+live.state.name().toLowerCase(java.util.Locale.ENGLISH).replace('_',' ')+"\n"
                    +live.count+" / 1010 blocks acknowledged  \u2022  "+(live.count*100/1010)+"%\n";
                if(live.calibrationAllowed()) message+="Check the controller before completing this session.";
                else if(live.state==TRANSFER_CONFIRMED) message+="Transfer confirmed without Flash readback. UART released. Verify restart and test the controller. Keep power connected.";
                else if(live.state==PREPARING) message+="Keep the screen on. Preparing services. Do not press any shortcut.";
                else if(live.state==WAIT_SCREEN) message+="Turn the screen off now. Wait for the double beep. No beep means stop.";
                else if(live.state==UART_READY || live.state==WAITING_FOR_BOOTLOADER)
                    message+="Use Navigation only after the double beep. Never repeat the shortcut.";
                else if(live.state==WAITING_FOR_WRITE_AUTHORIZATION)
                    message+="Bootloader detected. Release all controls. Confirm within 45 seconds. Keep USB connected.";
                else message+=Backend.WARNING;
            }
            progress.setText(message);
        }
    }

    @Override protected void onResume() { super.onResume(); foreground=true; refresh(); }
    @Override protected void onPause() { foreground=false; if(!backend.active()) timer.removeCallbacks(monitor); super.onPause(); }

    void refresh() {
        timer.removeCallbacks(monitor);
        if((!foreground && !backend.active()) || busy) return;
        if(backend.dryActive() && !backend.active()) {
            busy=true;
            Backend.IO.execute(()->{
                try { dryState=backend.rehearsal(false); }
                catch(Exception e) { dryState="UNKNOWN"; }
                if(backend.dryActive() && backend.dryExpired()) { backend.expireDry(); dryState="INCOMPLETE"; }
                runOnUiThread(()->{
                    busy=false;
                    // The observer can finish while the keyguard covers this Activity.
                    if(isDestroyed()) return;
                    progress.setText(dryMessage(dryState));
                    render();
                    if(foreground && backend.dryActive()) timer.postDelayed(monitor,1800);
                });
            });
            return;
        }
        if(!backend.active()) {
            if(live!=null) progress.setText("Controller check complete. Original power settings restored.");
            live=null;
            render();
            return;
        }
        busy=true;
        Backend.IO.execute(()->{
            Session result;
            try { result=backend.status(); } catch(Exception e) { result=null; }
            Session current=result;
            runOnUiThread(()->{
                busy=false;
                if(isDestroyed()) return;
                live=current;
                if(current!=null && current.state==UART_READY) backend.signalReady();
                if(!foreground) {
                    if(current==null || current.state==PREPARING || current.state==WAIT_SCREEN ||
                        current.state==WAITING_FOR_BOOTLOADER || current.state==UART_READY)
                        timer.postDelayed(monitor,700);
                    return;
                }
                render();
                if(current!=null && current.calibrationAllowed()) {
                    if(!prompted) { prompted=true; calibration(true); }
                } else timer.postDelayed(monitor,current==null?3500:900);
            });
        });
    }

    void authorizeOnce() {
        if(submitted || !foreground || live==null || live.state!=WAITING_FOR_WRITE_AUTHORIZATION) return;
        submitted=true;
        enable(authorize,false);
        // Serialize behind any in-flight status read. The backend revalidates the
        // live ticket and the root worker enforces its original 45 second limit.
        Backend.IO.execute(()->{
            boolean accepted;
            try { backend.authorize(); accepted=true; }
            catch(Exception e) { accepted=false; }
            boolean acknowledged=accepted;
            runOnUiThread(()->{
                if(isDestroyed()) return;
                if(!acknowledged && foreground)
                    info("Authorization unconfirmed",Backend.WARNING+" Check the current session.");
                if(!busy) refresh();
            });
        });
    }

    void work(Callable<String> task) {
        if(busy) return;
        busy=true;
        progress.setText("Checking local data...");
        render();
        Backend.IO.execute(()->{
            String result;
            boolean failed=false;
            try { result=task.call(); }
            catch(Exception e) { failed=true; result=backend.active()?Backend.WARNING:
                "Operation failed. Check file access and use the exact KR02 B stock v8 image. No automatic retry."; }
            String message=result;
            boolean error=failed;
            runOnUiThread(()->{
                busy=false;
                if(isDestroyed()) return;
                progress.setText(message);
                if(backend.active() && live==null && foreground) {
                    recreate();
                    return;
                }
                refresh();
                if(!foreground) return;
                if(error) info("Operation failed",message);
                else if(showResults) results();
                else if(!backend.active() && !backend.dryActive()) info("Local operation",message);
                showResults=false;
            });
        });
    }

    void confirm(String title,String message,String yes,Runnable apply) {
        LinearLayout body=box();
        text(body,message,16,AMBER);
        popup(title,body,yes,apply,"Decline");
    }
    void prepare(boolean stock) {
        String name=stock?"original stock v8":"community Alpha 6";
        confirm("Prepare "+name+"?","One attempt. Keep USB connected and media audio audible. Wait for the screen-off prompt. Only after the double beep, hold Navigation above the left stick for 2 seconds, press Power once and release Navigation 3 seconds later. No beep means stop. You must confirm again before writing. A failed transfer can disable the controller.",
            "Prepare",()->work(()->{backend.prepare(stock); return "Preparation requested."; }));
    }

    void controller() { startActivity(new Intent(this,ControllerActivity.class)); }
    void calibration(boolean required) {
        if(backend.dryActive() || backend.active() && (live==null || !live.calibrationAllowed()) || Backend.pad()==null) {
            info("Controller calibration","Wait for a confirmed restart and a responsive controller. Never reset calibration during an update or when the bootloader state is uncertain.");
            return;
        }
        if(!required) {
            confirm("Controller calibration","Continue only if the controller has started normally, responds to input and no MCU update or recovery is in progress.",
                "Controller is running",()->calibration(true));
            return;
        }
        LinearLayout body=box();
        text(body,"Test both sticks, buttons and LT / RT. Only if the range is wrong or a control fails, hold all four buttons together.",16,WHITE);
        text(body,"Tap the guide to enlarge it.",14,ACCENT);
        body.addView(new ButtonMap(this,false));
        LinearLayout keys=row(body);
        keys.setPadding(0,dp(12),0,dp(12));
        for(String name:new String[]{"LB","RB","D-pad Left","B"}) {
            TextView key=text(keys,name,15,ACCENT);
            key.setGravity(Gravity.CENTER);
            key.setTypeface(MEDIUM);
            key.setBackground(outline(SECONDARY,0xff496560,9));
            key.setMinHeight(dp(44));
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,name.startsWith("D")?2:1);
            lp.setMargins(dp(3),0,dp(3),0);
            key.setLayoutParams(lp);
        }
        text(body,"Check full travel and release again. Skip the reset if everything works.",15,TEXT);
        popup("Controller calibration",body,"Test controller",this::controller,"Later");
    }

    void results() {
        LinearLayout body=box();
        for(Diagnostics.Item item:backend.diagnostics.rows) {
            LinearLayout r=row(body);
            TextView name=text(r,item.name,15,WHITE);
            stretch(name);
            int color=item.status==Diagnostics.Status.PASS?GREEN:item.status==Diagnostics.Status.FAIL?RED:
                item.status==Diagnostics.Status.ACTION?AMBER:TEXT;
            text(r,item.status.mark+"  "+item.status.label,13,color).setTypeface(MEDIUM);
            if(!item.note.isEmpty()) text(body,item.note,13,TEXT);
            divider(body);
        }
        popup("Compatibility checks",body,"Close",null,null);
    }

    void recovery() {
        LinearLayout body=box();
        text(body,Backend.WARNING,16,AMBER);
        text(body,"If an operation is interrupted, reopen the same session and save its journal. Contact the maintainer and AYANEO before changing anything.",16,WHITE);
        text(body,"Stock restore requires a working controller and a known state. Vendor recovery is not guaranteed.",15,TEXT);
        text(body,"Bootloader controls  /  Reference only",17,WHITE);
        text(body,"Never enter firmware mode outside a supervised session. Wait for the ready signal.",15,AMBER);
        text(body,"Navigation is above the left stick. Tap the guide to enlarge it.",14,ACCENT);
        body.addView(new ButtonMap(this,true));
        popup("Recovery guide",body,"Close",null,null);
    }

    String dryMessage(String state) {
        switch(state) {
            case "RX_LISTENING": return "Receive only. Waiting for the controller. No write permission.";
            case "RX_MARKER": return "Boot marker observed. No commands sent. Keep power connected and follow the agreed recovery plan.";
            case "RX_INCONCLUSIVE": return "Receive test inconclusive. Keep power connected. Do not retry or reboot.";
            case "WAIT_SLEEP": return "Dry run only. Let the screen sleep for at least 8 seconds, then wake it normally. Do not use any controller shortcut.";
            case "WAIT_WAKE": return "Sleep observed. Waiting for normal wake.";
            case "DOZE_OBSERVED": return "Dozing and wake observed. Deep sleep was not verified. No UART access or bootloader entry.";
            case "OBSERVED": return "Sleep and wake observed by the detached worker. No UART access. Bootloader entry remains untested.";
            case "INCOMPLETE": return "Dry run incomplete. No bootloader or firmware action was requested.";
            default: return "Waiting for dry-run status. Do not enter the bootloader.";
        }
    }

    void rehearse() {
        if(!backend.checks.root || !backend.checks.helper || !backend.checks.idle) {
            info("Screen-off dry run","Check compatibility first. The rehearsal requires verified APK root, helper access and no open session.");
            return;
        }
        confirm("Start a screen-off dry run?","Keep external power connected with at least 60% charge. This checks only whether a detached observer survives sleep and wake. Do not hold any controller button or enter the bootloader.",
            "Start dry run",()->work(()->{
                try { return dryMessage(backend.rehearsal(true)); }
                catch(Exception e) { return "Dry run unavailable. Check root access, power and previous sessions."; }
            }));
    }

    void document(int request,String name) {
        Intent i=new Intent(name==null?Intent.ACTION_OPEN_DOCUMENT:Intent.ACTION_CREATE_DOCUMENT)
            .setType(name==null?"*/*":request==LOG?"text/plain":"application/octet-stream")
            .addCategory(Intent.CATEGORY_OPENABLE);
        if(name!=null) i.putExtra(Intent.EXTRA_TITLE,name);
        try { startActivityForResult(i,request); }
        catch(ActivityNotFoundException e) { info("Files unavailable","No document provider found."); }
    }
    @Override protected void onActivityResult(int request,int result,Intent data) {
        super.onActivityResult(request,result,data);
        if(result!=RESULT_OK || data==null || data.getData()==null) return;
        Uri uri=data.getData();
        work(()->{
            if(request==IMPORT) {
                backend.save(StockImport.read(getContentResolver().openInputStream(uri)));
                backend.diagnostics=new Diagnostics();
                backend.checks=new Session.Checks();
                return "Original saved. Alpha 6 verified locally. MCU unchanged.";
            }
            if(request==REVIEW) {
                String s=new String(Backend.read(getContentResolver().openInputStream(uri),512*1024),StandardCharsets.UTF_8);
                boolean valid=TransferReport.valid(s) || TransferReport.parse(s,true).complete;
                return valid?"Saved log has 1010 ordered ACKs and startup. No Flash readback or current device verification.":
                    "Unconfirmed log. Do not retry or reboot based on this file.";
            }
            byte[] out=request==LOG?backend.log().getBytes(StandardCharsets.UTF_8):backend.image(request==BACKUP);
            try(OutputStream stream=getContentResolver().openOutputStream(uri,"wt")) { stream.write(out); }
            return "Export saved to your selected location.";
        });
    }

    void logs() {
        Backend.IO.execute(()->{
            try {
                String s=backend.log();
                String excerpt=s.length()>2400?"Latest entries\n"+s.substring(s.length()-2400):s;
                runOnUiThread(()->{
                    if(!foreground) return;
                    LinearLayout body=box();
                    text(body,excerpt,12,WHITE).setTextIsSelectable(true);
                    if(backend.verified()) {
                        text(body,"Stock v8 SHA-256",13,TEXT);
                        text(body,FirmwarePatch.STOCK_SHA,12,WHITE).setTextIsSelectable(true);
                        text(body,"Alpha 6 SHA-256",13,TEXT);
                        text(body,FirmwarePatch.PATCH_SHA,12,WHITE).setTextIsSelectable(true);
                    }
                    popup("Local diagnostics",body,"Export",()->document(LOG,"konkr-diagnostics.txt"),"Close");
                });
            } catch(Exception e) { runOnUiThread(()->{ if(foreground) info("Log unavailable",Backend.WARNING); }); }
        });
    }

    void support(LinearLayout parent) {
        Uri uri=Uri.parse(Config.SUPPORT_URL);
        if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null) return;
        LinearLayout section=card(parent);
        text(section,"Enjoying KONKR MCU Flasher?",19,WHITE);
        text(section,"This project is free and open source, developed independently for the KONKR community. If it helped fix your controller, consider supporting its development.",15,TEXT);
        Button link=action(section,"Support development",false,v->{
            try { startActivity(new Intent(Intent.ACTION_VIEW,uri).addCategory(Intent.CATEGORY_BROWSABLE)); }
            catch(ActivityNotFoundException e) { info("Browser unavailable","Install a browser to open this page."); }
        });
        link.setCompoundDrawablesWithIntrinsicBounds(getResources().getIdentifier("heart","drawable",getPackageName()),0,0,0);
    }
    void about() {
        LinearLayout layout=box();
        text(layout,"KONKR MCU Flasher",20,WHITE);
        text(layout,"v0.1.0-alpha  ·  "+(backend.trialBuild()?"Stock v8 trial":"Diagnostic build"),15,ACCENT);
        text(layout,"Community firmware v8.1 Alpha 6",15,WHITE);
        text(layout,"Independent controller diagnostics and local firmware preparation for Pocket FIT Elite. All features are free. No ads or telemetry.",16,TEXT);
        text(layout,backend.trialBuild()?"Stock v8 only. Supervised test build.":"Physical writes are locked pending validation.",13,AMBER);
        String repo="https://github.com/slimpdev/konkr-mcu-flasher";
        action(layout,"MIT License",false,v->open(repo+"/blob/main/LICENSE"));
        action(layout,"GitHub",false,v->open(repo));
        action(layout,"GitHub Issues",false,v->open(repo+"/issues"));
        support(layout);
        popup("About",layout,"Close",null,null);
    }
    void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch(ActivityNotFoundException e) { info("Browser unavailable","Install a browser to open this page."); }
    }
}
