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
    static final int IMPORT=1, EXPORT=2, REVIEW=3, LOG=4, BACKUP=5, SAVE_ORIGINAL=6, SAVE_JOURNALS=7;
    TextView root,compat,firmware,progress,summary;
    Button details,dry,resumeVendor,supportLink;
    String dryState="";
    boolean showResults;
    TextView installWhy;
    Button reset,closeFailed,install,restore,alpha,backup,select,authorize,check,test;
    ProgressBar bar;
    Session live;
    boolean entry;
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
        entry=backend.entryTest();
        String mode=entry?"Receive only":backend.communityBuild()?"Community alpha":backend.alphaTrial()?"Alpha 6 trial":backend.trialBuild()?"Stock v8 trial":"Diagnostic build";
        text(brand,"Community Edition   ·   v0.1.1-alpha"+(wide?"":"   ·   "+mode),13,TEXT);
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
        supportLink=support(left,false);
        text(right,"Community firmware v8.1",20,WHITE);
        divider(right);
        LinearLayout version=row(right);
        badge(version,"Alpha 6");
        text(version,"   SPI stability fix",15,WHITE).setTypeface(MEDIUM);
        text(right,"Limits SPI busy waits to reduce false RT inputs. Tested on one Elite.",16,TEXT);
        firmware=text(right,"",13,TEXT);
        select=action(right,"Import original firmware",true,v->document(IMPORT,null));
        install=action(right,entry?"Test bootloader entry":"Install community firmware",false,v->prepare(false));
        installWhy=text(right,"",14,AMBER);
        restore=action(right,"Restore original firmware",false,v->prepare(true));
        if(entry) restore.setVisibility(View.GONE);
        text(right,entry?"Receive-only test. Neither firmware image can be written.":backend.communityBuild()?"Both operations require verified stock, a backup and two manual confirmations.":backend.alphaTrial()?"One supervised Alpha 6 installation only. Stock restore is locked.":backend.trialBuild()?"One supervised stock restore only. Alpha 6 installation is locked.":"Writes locked. Diagnostic build.",13,AMBER);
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
            progress.setText(instructions(dryMessage(backend.dryResult()),0));
        details=action(session,"View check results",false,v->results());
        bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(1010);
        session.addView(bar);
        authorize=action(session,"Authorize physical write",true,v->confirm("Write "+target()+" now?",
            "The bootloader was detected. Release all buttons. Keep the screen on. This can disable the controller. Authorization expires after 45 seconds.",
            "Write "+target(),this::authorizeOnce));
        closeFailed=action(session,entry?"Finish entry test":"Close failed session",false,v->work(backend::closeFailed));
        resumeVendor=action(session,"Open AYASettings",false,v->{
            if(!backend.active() || live==null || live.state!=VENDOR_RESTART_REQUIRED) return;
            try {
                startActivity(new Intent(Intent.ACTION_MAIN).setClassName("com.ayaneo.settings",
                    "com.ayaneo.settings.ui.global.MainActivity"));
            } catch(ActivityNotFoundException | SecurityException e) {
                info("AYASettings","Open AYASettings manually, then return to Flasher. Do not start another update.");
            }
        });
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
        reset=action(files,"Reset application data",false,v->resetDialog());
        reset.setVisibility(backend.communityBuild()?View.VISIBLE:View.GONE);
        render();
    }

    @Override protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("observing",backend.dryActive() || busy && !dryState.isEmpty());
        if(!backend.active() && !busy) out.putString("message",progress.getText().toString());
    }

    String target() { return entry?"Entry test":backend.restore()?"stock v8":"Alpha 6"; }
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
        String caption=rehearsing?"Dry run":busy?"Checking…":backend.diagnostics.checked?"Checks complete":"Idle";
        if(active) {
            caption=live==null?"Checking session":"In progress";
            if(live!=null) switch(live.state) {
                case CONTROLLER_CHECK_REQUIRED: caption="Test controller"; break;
                case VENDOR_RESTART_REQUIRED: caption="Resume services"; break;
                case SAFE_TO_CLOSE: caption=entry?"Entry test finished":"Stopped before write"; break;
                case RECOVERY_REQUIRED: caption="Check required"; break;
                case TRANSFER_CONFIRMED: caption="Transfer confirmed"; break;
                default: break;
            }
        }
        summary.setText(caption);
        details.setVisibility(backend.diagnostics.checked && !active?View.VISIBLE:View.GONE);
        firmware.setText(verified?"Stock v8 saved  ·  Both SHA-256 checks passed":"Stock v8 required  ·  Select a binary or vendor ZIP");
        firmware.setTextColor(verified?GREEN:TEXT);
        enable(dry,!active && !rehearsing && !busy);
        enable(check,!active && !busy && !rehearsing);
        if(supportLink!=null) enable(supportLink,!active && !busy && !rehearsing);
        enable(select,!active && !busy && !rehearsing);
        enable(alpha,verified && !active && !busy);
        enable(backup,verified && !active && !busy);
        enable(install,ok && backend.checks.mobileValidated && backend.permits(false));
        boolean safe=active && live!=null && live.state==SAFE_TO_CLOSE;
        closeFailed.setVisibility(safe?View.VISIBLE:View.GONE);
        enable(closeFailed,!busy);
        enable(reset,!busy && !rehearsing && (!active || safe));
        installWhy.setVisibility(install.isEnabled()?View.GONE:View.VISIBLE);
        if(install.isEnabled() && backend.checks.noLock) {
            installWhy.setVisibility(View.VISIBLE);
            installWhy.setText(Session.NO_LOCK_WARNING);
            installWhy.setTextColor(TEXT);
        }
        if(!install.isEnabled()) {
            installWhy.setTextColor(AMBER);
            String reason;
            if(safe) reason=entry?"Finish the entry test to restore services.":"Use Close failed session, then check compatibility again.";
            else if(active) reason=live==null || live.state==RECOVERY_REQUIRED?
                "Session unresolved. Keep the logs and follow Recovery guide.":
                "Finish the current session. Follow the instructions under Session.";
            else if(rehearsing) reason="Wait for the screen-off dry run to finish.";
            else if(busy) reason="Wait for the current operation to finish.";
            else if(!backend.permits(false)) reason="Installation locked in this build. Use the signed community release.";
            else if(!backend.diagnostics.checked) reason=(verified?"":"Import exact stock v8. ")+"Run Check compatibility.";
            else reason=android.text.TextUtils.join("\n",backend.checks.blockers());
            installWhy.setText(reason);
        }
        enable(restore,ok && backend.checks.mobileValidated && backend.permits(true));
        enable(test,!rehearsing && !busy && (!active || live!=null && live.calibrationAllowed()));
        resumeVendor.setVisibility(active && live!=null && live.state==VENDOR_RESTART_REQUIRED?View.VISIBLE:View.GONE);
        bar.setVisibility(active && !entry?View.VISIBLE:View.GONE);
        authorize.setVisibility(!entry && active && live!=null && live.state==WAITING_FOR_WRITE_AUTHORIZATION?View.VISIBLE:View.GONE);
        enable(authorize,!submitted && backend.unlocked() && !backend.recovered());
        if(active) {
            String message="Session status unknown. "+Backend.WARNING;
            if(live!=null) {
                bar.setProgress(live.count);
                message=target()+" \u2022 "+live.state.name().toLowerCase(java.util.Locale.ENGLISH).replace('_',' ')+"\n"
                    +live.count+" / 1010 blocks acknowledged  \u2022  "+(live.count*100/1010)+"%\n";
                if(entry) message="Receive only · "+caption+"\n";
                if(entry && !live.entryResult.isEmpty()) message+=live.entryResult+" Finish the test to restore power settings and services.";
                else if(live.calibrationAllowed()) message+="Check the controller before completing this session.";
                else if(live.state==VENDOR_RESTART_REQUIRED) message+="Open AYASettings once, then return here. Do not start another update.";
                else if(live.state==TRANSFER_CONFIRMED && backend.restarted())
                    message+="Android restarted. Waiting for the built-in controller. Do not retry.";
                else if(live.state==TRANSFER_CONFIRMED) message+="Transfer confirmed without Flash readback. Restart Android once, then reopen Flasher to test the controller.";
                else if(live.state==PREPARING) message+="Keep the screen on. Preparing services. Do not press any shortcut.";
                else if(live.state==WAIT_SCREEN) message+="Turn the screen off now. Wait for the double beep. No beep means stop.";
                else if(live.state==UART_READY || live.state==WAITING_FOR_BOOTLOADER)
                    message+="After the double beep and shortcut, release Navigation and wait for confirmation. Do not repeat the shortcut.";
                else if(live.state==WAITING_FOR_WRITE_AUTHORIZATION)
                    message+=backend.recovered()?"Recovered session. Authorization disabled. Wait for the worker to stop.":
                        !backend.unlocked()?"Unlock Android without pressing Power again.":
                        "Bootloader detected. Release all controls. Confirm within 45 seconds. Keep the screen on.";
                else if(live.state==WRITING) message+="Keep the screen on. Leave any charger connected. Do not press Power or restart.";
                else if(live.state==SAFE_TO_CLOSE) message+=(live.markerMissing?live.entryResult+" ":"")+"No write started. Close this session to restore power settings and AYANEO services.";
                else message+=Backend.WARNING;
            }
            progress.setText(instructions(message,message.lastIndexOf('\n')+1));
        }
    }

    private CharSequence instructions(String value,int start) {
        android.text.SpannableString label=new android.text.SpannableString(value);
        int flags=android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE;
        label.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),start,value.length(),flags);
        label.setSpan(new android.text.style.ForegroundColorSpan(ACCENT),start,value.length(),flags);
        return label;
    }

    @Override protected void onResume() {
        super.onResume();
        foreground=true;
        if(!backend.discovered && !backend.active() && backend.communityBuild() && Backend.device()) {
            if(busy) return;
            busy=true;
            render();
            Backend.IO.execute(()->{
                try { backend.discover(); backend.discovered=true; }
                catch(Exception ignored) { backend.discovered=false; }
                runOnUiThread(()->{
                    busy=false;
                    if(isDestroyed()) return;
                    if(backend.active()) { recreate(); return; }
                    if(!backend.discovered)
                        progress.setText("Session lookup failed. Check vendor root access and reopen Flasher.");
                    refresh();
                });
            });
            return;
        }
        if(!busy && live==null && !backend.active() && !backend.dryActive() && backend.controllerTestCompleted())
            work(()->backend.afterLocalChange("Controller test confirmed."),true);
        else refresh();
    }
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
                    progress.setText(instructions(dryMessage(dryState),0));
                    render();
                    if(foreground && backend.dryActive()) timer.postDelayed(monitor,1800);
                });
            });
            return;
        }
        if(!backend.active()) {
            if(live!=null && live.state==FAILED && !live.entryResult.isEmpty())
                progress.setText(instructions(live.entryResult,0));
            else if(live!=null) progress.setText(live.state==FAILED?
                "No write started. Settings and services restored. Ensure normal controller operation and run Check compatibility again.":
                "Controller check complete. Original power settings restored.");
            live=null;
            prompted=false;
            submitted=false;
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
                if(current!=null && (current.state==COMPLETED || current.state==FAILED)) { refresh(); return; }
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
                } else if(current==null || current.state!=SAFE_TO_CLOSE) timer.postDelayed(monitor,current==null?3500:900);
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

    void work(Callable<String> task) { work(task,false); }

    void work(Callable<String> task,boolean updateCompatibility) {
        if(busy) return;
        busy=true;
        progress.setText(updateCompatibility?"Verifying local data and compatibility…":"Checking local data...");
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
                else if(showResults || updateCompatibility && !backend.checks.blockers().isEmpty()) results();
                else if(!updateCompatibility && !backend.active() && !backend.dryActive()) info("Local operation",message);
                showResults=false;
            });
        });
    }

    void confirm(String title,String message,String yes,Runnable apply) {
        LinearLayout body=box();
        TextView prompt=text(body,message,16,AMBER);
        if(yes.startsWith("Write ") || yes.equals("Start dry run")) prompt.setText(instructions(message,0));
        popup(title,body,yes,apply,"Decline");
    }
    void prepare(boolean stock) {
        String name=stock?"original stock v8":"community Alpha 6";
        LinearLayout body=box();
        boolean split=wide && getResources().getConfiguration().screenWidthDp>=760;
        LinearLayout steps=body,guide=box();
        if(split) {
            LinearLayout panels=row(body);
            steps=box();
            panels.addView(steps);
            panels.addView(guide);
            stretch(steps);
            stretch(guide);
            steps.setPadding(0,0,dp(16),0);
        }
        if(backend.checks.noLock) text(steps,Session.NO_LOCK_WARNING,16,TEXT).setTypeface(REGULAR,android.graphics.Typeface.BOLD);
        text(steps,entry?"Receive only. No write command is available. Keep media volume audible.":"A failed write can disable the controller. A charger is recommended. Keep media volume audible.",15,AMBER);
        text(steps,"1   Turn off the screen only when prompted.",16,ACCENT).setTypeface(REGULAR,android.graphics.Typeface.BOLD);
        text(steps,"2   Wait for the double beep. No beep means stop.",16,ACCENT).setTypeface(REGULAR,android.graphics.Typeface.BOLD);
        text(steps,"IMPORTANT: Physically press the Power button. Do not wake the screen using the fingerprint sensor.",16,AMBER).setTypeface(REGULAR,android.graphics.Typeface.BOLD);
        text(steps,"3   Hold Navigation for 2 seconds. Press Power once with an unregistered finger. Keep holding Navigation for 3 more seconds, then release.",16,ACCENT).setTypeface(REGULAR,android.graphics.Typeface.BOLD);
        text(steps,"4   After releasing Navigation, unlock if prompted. Wait for confirmation. Detection took about 6 seconds after Power in testing. Do not press Power again.",15,ACCENT);
        text(steps,entry?"Wait for the result, then tap Finish entry test.":"Prepare starts one attempt. Writing requires a separate confirmation after bootloader detection.",14,WHITE);
        if(!split) body.addView(guide,-1,-2);
        guide.addView(new ButtonMap(this,ButtonMap.ViewMode.FIRMWARE_PREVIEW),-1,-2);
        text(guide,"Navigation is above the left stick. Tap for the full guide.",14,TEXT);
        popup(entry?"Test bootloader entry?":"Prepare "+name+"?",body,entry?"Start entry test":"Prepare",
            ()->work(()->backend.prepare(stock)),"Decline",split?940:540);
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
        text(body,"Test both sticks, buttons and LT / RT. Skip the reset if they work.",16,ACCENT)
            .setTypeface(REGULAR,android.graphics.Typeface.BOLD);
        text(body,"Only if the range is wrong or a control fails, hold all four buttons together.",15,TEXT);
        text(body,"Tap the guide to enlarge it.",14,ACCENT);
        body.addView(new ButtonMap(this,ButtonMap.ViewMode.CALIBRATION));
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
        body.addView(new ButtonMap(this,ButtonMap.ViewMode.FIRMWARE));
        popup("Recovery guide",body,"Close",null,null);
    }

    String dryMessage(String state) {
        switch(state) {
            case "RX_LISTENING": return "Receive only. Waiting for the controller. No write permission.";
            case "RX_MARKER": return "Boot marker observed. No commands sent. Follow the agreed recovery plan.";
            case "RX_INCONCLUSIVE": return "Receive test inconclusive. Leave any charger connected. Do not retry or reboot.";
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
        confirm("Start a screen-off dry run?","At least 60% battery is required. A charger is recommended. This checks only whether a detached observer survives sleep and wake. Do not hold any controller button or enter the bootloader.",
            "Start dry run",()->work(()->{
                try { return dryMessage(backend.rehearsal(true)); }
                catch(Exception e) { return "Dry run unavailable. Check root access, power and previous sessions."; }
            }));
    }

    void resetDialog() {
        LinearLayout body=box();
        text(body,"Save your original stock v8 and diagnostics before resetting. After exporting, return here to continue.",15,WHITE);
        action(body,"Save original stock v8",false,v->document(SAVE_ORIGINAL,"dfu_update_b_kr02.bin"));
        action(body,"Save session logs",false,v->document(SAVE_JOURNALS,"konkr-sessions.txt"));
        text(body,"Reset removes all local images, protected backups, settings and session logs. It does not change MCU firmware. The app will close.",15,AMBER);
        popup("Reset application data",body,"Continue",()->confirm("Erase application data?",
            "This cannot be undone. Reset is blocked if a transfer is unresolved or restoration cannot be verified.",
            "Erase data",()->work(()->{
                try { return backend.resetApplication(); }
                catch(Exception e) { return "Reset incomplete. Preserve session data. Check AYANEO services, recovery status and root access."; }
            })),"Cancel");
    }

    void document(int request,String name) {
        Intent i=new Intent(name==null?Intent.ACTION_OPEN_DOCUMENT:Intent.ACTION_CREATE_DOCUMENT)
            .setType(name==null?"*/*":(request==LOG || request==SAVE_JOURNALS)?"text/plain":"application/octet-stream")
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
                return backend.afterLocalChange("Stock v8 saved. Alpha 6 verified locally. MCU unchanged.");
            }
            if(request==REVIEW) {
                String s=new String(Backend.read(getContentResolver().openInputStream(uri),512*1024),StandardCharsets.UTF_8);
                boolean valid=TransferReport.valid(s) || TransferReport.parse(s,true).complete;
                return valid?"Saved log has 1010 ordered ACKs and startup. No Flash readback or current device verification.":
                    "Unconfirmed log. Do not retry or reboot based on this file.";
            }
            if(request==SAVE_JOURNALS) {
                try(OutputStream stream=getContentResolver().openOutputStream(uri,"wt")) {
                    backend.exportJournals(stream);
                }
                return "Session logs exported.";
            }
            byte[] out=request==SAVE_ORIGINAL?backend.originalForExport():request==LOG?backend.log().getBytes(StandardCharsets.UTF_8):backend.image(request==BACKUP);
            try(OutputStream stream=getContentResolver().openOutputStream(uri,"wt")) { stream.write(out); }
            if(request==SAVE_ORIGINAL) {
                if(!java.util.Arrays.equals(out,Backend.read(getContentResolver().openInputStream(uri),out.length))) throw new IOException();
                return "Original stock v8 export verified.";
            }
            if(request==BACKUP) {
                backend.verifyBackup(uri);
                return backend.afterLocalChange("Stock v8 export verified.");
            }
            return "Export saved to your selected location.";
        },request==IMPORT || request==BACKUP);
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

    Button support(LinearLayout parent,boolean explain) {
        Uri uri=Uri.parse(Config.SUPPORT_URL);
        if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null) return null;
        if(explain) {
            text(parent,"Enjoying KONKR MCU Flasher?",19,WHITE);
            text(parent,"This project is free and open source, developed independently for the KONKR community. If it helped fix your controller, consider supporting its development.",15,TEXT);
        }
        Button link=action(parent,"Support developer",false,v->open(Config.SUPPORT_URL));
        link.setCompoundDrawablesWithIntrinsicBounds(getResources().getIdentifier("heart","drawable",getPackageName()),0,0,0);
        link.setCompoundDrawablePadding(dp(8));
        // Center the heart and label together, allowing a wrap on narrow screens.
        link.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            int label=(int)Math.ceil(link.getPaint().measureText(link.getText().toString()));
            int inset=Math.max(dp(10),(r-l-label-dp(30))/2);
            if(link.getPaddingLeft()!=inset) link.setPadding(inset,dp(8),inset,dp(8));
        });
        link.setEnabled(!busy && !backend.active() && !backend.dryActive());
        return link;
    }
    void about() {
        LinearLayout layout=box();
        text(layout,"KONKR MCU Flasher",20,WHITE);
        text(layout,"v0.1.1-alpha  ·  "+(entry?"Receive only":backend.communityBuild()?"Community alpha":backend.alphaTrial()?"Alpha 6 trial":backend.trialBuild()?"Stock v8 trial":"Diagnostic build"),15,ACCENT);
        text(layout,"Community firmware v8.1 Alpha 6",15,WHITE);
        text(layout,"Independent controller diagnostics and local firmware preparation for Pocket FIT Elite. All features are free. No ads or telemetry.",16,TEXT);
        text(layout,entry?"Read-only bootloader test. Firmware writes are disabled.":backend.communityBuild()?"Tested on one Elite. A failed transfer can disable the controller.":backend.alphaTrial()?"Alpha 6 only. Supervised test build.":backend.trialBuild()?"Stock v8 only. Supervised test build.":"Physical writes are locked pending validation.",13,AMBER);
        String repo="https://github.com/slimpdev/konkr-mcu-flasher";
        action(layout,"MIT License",false,v->open(repo+"/blob/main/LICENSE"));
        action(layout,"GitHub",false,v->open(repo));
        action(layout,"GitHub Issues",false,v->open(repo+"/issues"));
        support(layout,true);
        popup("About",layout,"Close",null,null);
    }
    void open(String url) {
        try { startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)); }
        catch(ActivityNotFoundException | SecurityException e) { info("Browser unavailable","Install a browser to open this page."); }
    }
}
