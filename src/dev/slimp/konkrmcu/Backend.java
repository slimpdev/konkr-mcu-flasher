package dev.slimp.konkrmcu;

import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.util.AtomicFile;
import android.view.InputDevice;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import static dev.slimp.konkrmcu.Diagnostics.Status.*;
import java.util.concurrent.*;

final class Backend {
    static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private final Context app;
    private final SharedPreferences ticket;
    private final AtomicFile stock;
    private static final String XSU="/product/bin/xsu";
    private static final String BUILD="01.00_20260409_private_user";
    static final String WARNING="Leave any charger connected. Do not press Power, retry, reboot or reset the controller.";
    Diagnostics diagnostics=new Diagnostics();
    String lastMessage="",stageStep="";
    // Scoped to the retained activity backend. Never persist probe results across launches.
    private List<String> probeFlags=Collections.emptyList();
    Session.Checks checks=new Session.Checks();

    Backend(Context context) {
        app=context.getApplicationContext();
        ticket=app.getSharedPreferences("mcu",0);
        stock=new AtomicFile(new File(app.getNoBackupFilesDir(),"stock-v8.bin"));
    }

    static byte[] read(InputStream source,int limit) throws IOException {
        if(source==null) throw new IOException();
        try(InputStream in=source; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
            byte[] buf=new byte[4096];
            for(int n;(n=in.read(buf))!=-1;) {
                if(out.size()+n>limit) throw new IOException();
                out.write(buf,0,n);
            }
            return out.toByteArray();
        }
    }

    void save(byte[] image) throws IOException {
        FirmwarePatch.apply(image);
        if(active() || dryActive()) throw new IOException();
        FileOutputStream f=stock.startWrite();
        try { f.write(image); stock.finishWrite(f); }
        catch(IOException e) { stock.failWrite(f); throw e; }
        image(false);
    }

    byte[] image(boolean restore) throws IOException {
        byte[] base=read(stock.openRead(),FirmwarePatch.SIZE);
        byte[] alpha=FirmwarePatch.apply(base);
        return restore ? base : alpha;
    }

    boolean verified() {
        try { image(false); return true; } catch(Exception e) { return false; }
    }

    static boolean device() {
        return Build.VERSION.SDK_INT>=31 && "PocketFITElite".equals(Build.DEVICE)
            && "Pocket FIT Elite".equals(Build.MODEL) && "SM8750P".equals(Build.SOC_MODEL)
            && Build.SUPPORTED_ABIS.length>0
            && "arm64-v8a".equals(Build.SUPPORTED_ABIS[0]);
    }

    static boolean platform() { return device() && BUILD.equals(Build.DISPLAY); }

    static InputDevice pad() {
        for(int id:InputDevice.getDeviceIds()) {
            InputDevice d=InputDevice.getDevice(id);
            if(d!=null && d.getVendorId()==0x4001 && d.getProductId()==0x0428
                && d.supportsSource(InputDevice.SOURCE_JOYSTICK)) return d;
        }
        return null;
    }

    private static String exec(String... args) throws Exception {
        return execWithTimeout(15,args);
    }

    private static String execWithTimeout(int seconds,String... args) throws Exception {
        java.lang.Process p=new ProcessBuilder(args).redirectErrorStream(true).start();
        FutureTask<byte[]> output=new FutureTask<>(()->read(p.getInputStream(),256*1024));
        p.getOutputStream().close();
        new Thread(output).start();
        try {
            if(!p.waitFor(seconds,TimeUnit.SECONDS) || p.exitValue()!=0) throw new IOException();
            byte[] bytes=output.get(2,TimeUnit.SECONDS);
            return new String(bytes,StandardCharsets.UTF_8);
        } finally { p.destroyForcibly(); }
    }

    private static String id() { return UUID.randomUUID().toString().replace("-",""); }
    private byte[] asset(String name) throws IOException { return read(app.getAssets().open(name),131072); }

    // xsu joins argv, discards stdin and can report success on failure.
    // Only fixed verbs, platform-owned paths, hex digests and fresh tickets enter the shell.
    private String observe(String verb,String key) throws Exception {
        return command(verb,key,false);
    }

    private String command(String verb,String key,boolean restore) throws Exception {
        if(!platform() || !key.matches("[0-9a-f]{32}") ||
            !verb.matches("discover|original|journals|journal|restarted|reset|probe|prepare|status|cancel|authorize|complete|archive|start|screen|fixture|backup")) throw new IOException();
        String apk=app.getApplicationInfo().sourceDir;
        if(!apk.matches("/data/app/[A-Za-z0-9_~+=./-]+/base\\.apk") || apk.contains("..")) throw new IOException();
        boolean screen=verb.equals("start") || verb.equals("screen");
        boolean fixture=verb.equals("fixture");
        String script=screen?"rehearsal.sh":"session.sh";
        String target=restore?"stock":"alpha6";
        String nonce=id();
        File file=null;
        String extra="";
        try {
            if(fixture || verb.equals("prepare") || verb.equals("backup")) {
                byte[] data;
                if(fixture) {
                    data=new byte[FirmwarePatch.SIZE];
                    new java.security.SecureRandom().nextBytes(data);
                } else data=image(restore);
                stageStep="Create temporary file";
                file=new File(app.getNoBackupFilesDir(),"stage-"+nonce);
                String path=file.getAbsolutePath();
                if(!path.matches("/data/user/0/dev\\.slimp\\.konkrmcu/no_backup/stage-[a-f0-9]{32}") ||
                   !file.createNewFile()) throw new IOException();
                stageStep="Protect temporary file";
                android.system.Os.chmod(path,0600);
                try(FileOutputStream out=new FileOutputStream(file)) {
                    out.write(data);
                    out.getFD().sync();
                }
                stageStep="Verify transfer";
                extra=" "+android.os.Process.myUid()+" "+FirmwarePatch.sha256(data);
            }
            boolean helper=file!=null || verb.equals("probe");
            String elf=helper?FirmwarePatch.sha256(asset(target)):"-";
            String cmd="(set -eu; umask 077; export PATH=/system/bin; "+
                "test $(id -u) = 0; test $(id -Z) = u:r:xsud:s0; "+
                "b=/data/local/konkr-mcu; if [ ! -e $b ]; then mkdir -m 700 $b; fi; "+
                "test ! -L $b; test $(stat -c %u:%a $b) = 0:700; "+
                "d=$b/call-"+nonce+"; mkdir $d; cd $d; "+
                "trap \"rm -f bridge task helper data; rmdir $d\" EXIT; "+
                "p="+apk+"; unzip -p $p assets/bridge.sh >bridge; "+
                "test $(stat -c %u:%a:%h bridge) = 0:600:1; "+
                "test $(sha256sum bridge | cut -c1-64) = "+FirmwarePatch.sha256(asset("bridge.sh"))+"; "+
                "sh bridge $p "+script+" "+FirmwarePatch.sha256(asset(script))+" "+
                (verb.equals("screen")?"status":verb)+" "+key+" "+target+" "+elf+extra+
                "; ); rc=$?; echo END_"+nonce+"=$rc";
            if(cmd.length()>1200) throw new IOException();
            String out=execWithTimeout((verb.equals("cancel") || verb.equals("reset"))?60:15,XSU,"/system/bin/sh","-c","'"+cmd+"'").replace("\r","");
            String payload=ExitFrame.unwrap(out,nonce);
            return screen || fixture ? payload.trim() : payload;
        } finally {
            if(file!=null && file.exists() && !file.delete()) throw new IOException();
        }
    }

    Session.Checks check() { return check(false,false); }

    boolean controllerTestCompleted() {
        return diagnostics.checked && !checks.input && ticket.getBoolean("rangeChecked",false) && pad()!=null;
    }

    String afterLocalChange(String message) {
        if(active() || dryActive()) throw new IllegalStateException();
        boolean reuse=diagnostics.checked && checks.reusableDeviceCheck() && !probeFlags.isEmpty();
        Session.Checks updated=check(true,reuse);
        List<String> blockers=updated.blockers();
        if(!blockers.isEmpty()) return message+" "+blockers.get(0);
        return message+(reuse?" Previous compatibility check applied.":" Compatibility checked automatically.");
    }

    private Session.Checks check(boolean afterChange,boolean reuse) {
        Session.Checks c=new Session.Checks();
        Diagnostics d=new Diagnostics();
        stageStep="";
        String board="";
        try { board=exec("/system/bin/getprop","ro.board.platform").trim(); }
        catch(Exception ignored) {}
        c.platform=platform() && board.equals("sun");
        d.add("Device compatibility",Diagnostics.observed(!device() || !board.isEmpty(),device() && board.equals("sun")),
            !device()?"Unsupported platform. Requires Pocket FIT Elite, SM8750P and arm64.":board.equals("sun")?"":"Board sun is not confirmed.");
        d.add("Android build",Diagnostics.observed(!Build.DISPLAY.isEmpty(),BUILD.equals(Build.DISPLAY)),
            BUILD.equals(Build.DISPLAY)?"":"Required build "+BUILD);
        Intent b=app.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int plug=b==null?-1:b.getIntExtra(BatteryManager.EXTRA_PLUGGED,-1);
        boolean connected=plug==BatteryManager.BATTERY_PLUGGED_AC || plug==BatteryManager.BATTERY_PLUGGED_USB;
        if(b!=null && b.getIntExtra(BatteryManager.EXTRA_SCALE,-1)==100)
            c.battery=b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
        c.hardware=c.platform && pad()!=null;
        c.input=c.hardware && ticket.getBoolean("rangeChecked",false);
        c.image=verified();
        List<String> flags=Collections.emptyList();
        if(c.platform && reuse) {
            flags=probeFlags;
            d.identity=diagnostics.identity;
            c.root=checks.root;
        } else if(c.platform) {
            d.identity="The app could not confirm vendor xsu access.";
            try {
                String id=exec(XSU,"id").trim();
                Matcher m=Pattern.compile("^uid=([0-9]+)(?:\\([^)]*\\))? gid=([0-9]+)").matcher(id);
                if(m.find()) {
                    d.identity="UID "+m.group(1)+" · GID "+m.group(2);
                    String context=exec(XSU,"id","-Z").trim();
                    boolean expected=context.equals("u:r:xsud:s0");
                    d.identity+=expected?" · "+context:" · Unexpected SELinux context";
                    c.root=expected && id.startsWith("uid=0(root)") && m.group(2).equals("0");
                    if(c.root) {
                        flags=Arrays.asList(command("probe",id(),false).split("\n"));
                        if(flags.contains("IDLE") && !active() && !dryActive() &&
                            command("fixture",id(),false).equals("STAGED") &&
                            command("fixture",id(),true).equals("STAGED")) {
                            flags=new ArrayList<>(flags);
                            flags.add("STAGED");
                        }
                    }
                }
            } catch(Exception ignored) { /* Do not expose shell output or infer skipped results. */ }
        }
        d.root=Diagnostics.observed(c.platform,c.root);
        d.add("Root access",d.root,c.platform?d.identity:"Skipped on an unverified platform.");
        boolean probed=flags.contains("DIRECTORY");
        c.noLock=flags.contains("LOCK_NONE");
        d.add("Screen lock",c.noLock?OPTIONAL:Diagnostics.observed(flags.contains("LOCK_ENABLED"),true),
            c.noLock?Session.NO_LOCK_WARNING:"");
        c.uart=flags.contains("UART");
        c.uartBaseline=c.uart && flags.contains("UART_BASELINE") && !flags.contains("UART_UNCONFIRMED");
        c.helper=probed && flags.contains("JOURNAL") && flags.contains("HELPER");
        c.idle=!active() && !dryActive() && flags.contains("IDLE");
        d.add("Working directory",Diagnostics.observed(c.root,probed),c.root && !probed?"Private staging could not be verified.":"");
        d.add("Diagnostic log",Diagnostics.observed(probed,flags.contains("JOURNAL")),"");
        d.add("Private file transfer",Diagnostics.observed(probed && flags.contains("IDLE") && !active() && !dryActive(),flags.contains("STAGED")),
            flags.contains("STAGED")?"Two random files and both helper hashes verified.":stageStep);
        d.add("ARM64 helper",Diagnostics.observed(probed,c.helper),probed?"Empty input must be rejected before UART access.":"");
        c.helper=c.helper && flags.contains("STAGED");
        d.add("UART access",Diagnostics.observed(c.uart || flags.contains("UART_MISSING"),c.uartBaseline),
            c.uartBaseline?"Expected GameWindow owner. Exclusive access not tested.":c.uart?"Expected vendor baseline unconfirmed. Port left unopened.":"");
        d.add("Previous session",Diagnostics.observed(active() || probed,c.idle),"");
        d.add("Controller hardware",Diagnostics.observed(c.platform,c.hardware),"Elite platform and 4001:0428 joystick. Installed firmware unknown.");
        if(communityBuild()) {
            c.mobileValidated=flags.contains("COMMUNITY");
            c.backupVerified=c.image && flags.contains("STOCK_BACKUP");
            if(afterChange && c.image && !c.backupVerified && c.mobileValidated && c.root && c.helper && c.idle) {
                try {
                    c.backupVerified=command("backup",id(),true).trim().equals("BACKED_UP");
                    if(c.backupVerified) {
                        flags=new ArrayList<>(flags);
                        flags.add("STOCK_BACKUP");
                    }
                } catch(Exception ignored) { /* A missing backup keeps both targets locked. */ }
            }
            d.add("Stock backup",Diagnostics.action(probed,c.backupVerified),c.backupVerified?
                "A separate stock v8 copy matches the expected SHA-256.":"Import stock v8 or use Back up original stock v8 to verify a protected copy.");
        } else {
            c.mobileValidated=trialBuild() && flags.contains(alphaTrial()?"ALPHA_TRIAL":"STOCK_TRIAL") &&
                "RX_MARKER".equals(ticket.getString("rxResult",""));
            c.backupVerified=c.mobileValidated && c.image;
            d.add(alphaTrial()?"Alpha 6 trial":"Stock trial",Diagnostics.observed(probed && trialBuild(),c.mobileValidated),
                c.mobileValidated?alphaTrial()?"One Alpha 6 trial. Stock session verified.":"One stock v8 trial. A completed receive-only session matches this build.":"No unused matching trial.");
        }
        d.add("Vendor recovery",UNKNOWN,"A failed write may require AYANEO support. Recovery is not guaranteed.");
        d.add("Original firmware",Diagnostics.action(true,c.image),c.image?"KR02 B application verified. Stock v8 and Alpha 6 hashes match.":"Import verified KR02 B stock v8.");
        d.add("External power",connected?PASS:OPTIONAL,connected?"USB or AC power detected.":"A charger is recommended but not required.");
        d.add("Battery",Diagnostics.action(c.battery>=0 && c.battery<=100,c.batteryReady()),
            (c.battery>=0?c.battery+"% · ":"")+"60% minimum");
        d.add("Controller",c.hardware && !c.input?Diagnostics.Status.OPTIONAL:Diagnostics.action(true,c.input),c.input?"Manual test confirmed.":pad()==null?"No matching controller connected.":"Optional before flashing. Required after flashing.");
        d.add("Screen-off procedure",Diagnostics.observed(c.mobileValidated,c.mobileValidated),
            c.mobileValidated?communityBuild()?"Validated on one reference Elite. Display, power and UART are rechecked during preparation.":"Boot marker and unchanged TX counter verified in the prior rehearsal.":"A screen check alone cannot validate entry.");
        probeFlags=c.reusableDeviceCheck()?flags:Collections.emptyList();
        d.checked=true;
        checks=c;
        diagnostics=d;
        return c;
    }

    boolean entryTest() {
        try {
            return new String(asset("session.sh"),StandardCharsets.UTF_8).contains("\nentry=enabled\n");
        } catch(Exception e) { return false; }
    }

    boolean communityBuild() {
        try {
            return new String(asset("session.sh"),StandardCharsets.UTF_8).contains("\ncommunity=enabled\n");
        } catch(Exception e) { return false; }
    }

    boolean permits(boolean stockTarget) {
        if(entryTest()) return communityBuild() && !stockTarget;
        return communityBuild() || trialBuild() && stockTarget!=alphaTrial();
    }

    void verifyBackup(android.net.Uri uri) throws Exception {
        byte[] copy=read(app.getContentResolver().openInputStream(uri),FirmwarePatch.SIZE);
        if(!FirmwarePatch.STOCK_SHA.equals(FirmwarePatch.sha256(copy))) throw new IOException();
        // afterLocalChange verifies the protected copy separately from this export.
    }

    boolean alphaTrial() {
        try {
            String script=new String(asset("session.sh"),StandardCharsets.UTF_8);
            return Pattern.compile("(?m)^stock_log=[a-f0-9]{64}$").matcher(script).find();
        } catch(Exception e) { return false; }
    }

    boolean trialBuild() {
        try {
            String script=new String(asset("session.sh"),StandardCharsets.UTF_8);
            return java.util.regex.Pattern.compile("(?m)^trial=[a-f0-9]{64}$").matcher(script).find();
        } catch(Exception e) { return false; }
    }

    boolean dryActive() { return ticket.contains("dry"); }
    String dryResult() { return ticket.getString("dryResult",""); }
    String rehearsal(boolean start) throws Exception {
        if(active() || !platform()) throw new IOException();
        String key=ticket.getString("dry","");
        if(start) {
            if(dryActive()) throw new IOException();
            Session.Checks c=check();
            if(!c.root || !c.helper || !c.idle || !c.batteryReady())
                throw new IOException();
            key=id();
            if(!ticket.edit().putString("dry",key).putLong("dryStarted",System.currentTimeMillis())
                .remove("dryResult").commit()) throw new IOException();
        }
        if(!key.matches("[0-9a-f]{32}")) throw new IOException();
        String result=observe(start?"start":"screen",key);
        if(!result.matches("RX_LISTENING|RX_MARKER|RX_INCONCLUSIVE|STARTING|WAIT_SLEEP|WAIT_WAKE|OBSERVED|DOZE_OBSERVED|INCOMPLETE")) throw new IOException();
        if(result.equals("RX_MARKER") || result.equals("RX_INCONCLUSIVE") || result.equals("OBSERVED") || result.equals("DOZE_OBSERVED") || result.equals("INCOMPLETE"))
            ticket.edit().remove("dry").putString("dryResult",result).commit();
        return result;
    }
    boolean dryExpired() {
        long elapsed=System.currentTimeMillis()-ticket.getLong("dryStarted",0);
        return elapsed>150000 || elapsed<0;
    }
    void expireDry() {
        if(dryActive() && dryExpired()) ticket.edit().remove("dry").putString("dryResult","INCOMPLETE").commit();
    }

    boolean discovered;
    boolean recovered() { return ticket.getBoolean("recovered",false); }

    void discover() throws Exception {
        if(active() || !communityBuild() || !platform()) return;
        String found=command("discover",id(),false).trim();
        if(found.equals("IDLE")) return;
        if(!found.matches("FOUND [0-9a-f]{32} (stock|alpha6) [01]")) throw new IOException();
        String[] f=found.split(" ");
        if(!ticket.edit().putString("id",f[1]).putBoolean("restore",f[2].equals("stock"))
            .putBoolean("submitted",f[3].equals("1")).putBoolean("recovered",true)
            .putBoolean("rangeChecked",false).remove("boot").remove("dry").commit()) throw new IOException();
    }

    boolean unlocked() {
        android.app.KeyguardManager lock=app.getSystemService(android.app.KeyguardManager.class);
        PowerManager power=app.getSystemService(PowerManager.class);
        return lock!=null && power!=null && Session.screenReady(power.isInteractive(),
            lock.isKeyguardLocked(),lock.isDeviceLocked());
    }

    byte[] originalForExport() throws Exception {
        if(verified()) return image(true);
        byte[] copy=android.util.Base64.decode(command("original",id(),true),android.util.Base64.DEFAULT);
        FirmwarePatch.apply(copy);
        return copy;
    }

    void exportJournals(OutputStream stream) throws Exception {
        String[] keys=command("journals",id(),false).trim().split("\n");
        if(!keys[0].equals("JOURNALS")) throw new IOException();
        if(keys.length==1) stream.write(log().getBytes(StandardCharsets.UTF_8));
        for(int i=1;i<keys.length;i++) {
            String raw=command("journal",keys[i],false);
            if(!raw.startsWith("JOURNAL\n")) throw new IOException();
            stream.write(("Session "+i+"\n"+sanitize(raw.substring(8))+"\n").getBytes(StandardCharsets.UTF_8));
        }
    }

    String resetApplication() throws Exception {
        if(!communityBuild() || dryActive()) throw new IOException();
        if(active()) {
            closeFailed();
            if(status().state!=Session.State.FAILED || active()) throw new IOException();
        }
        if(!command("reset",id(),false).trim().equals("RESET")) throw new IOException();
        if(!app.getSystemService(android.app.ActivityManager.class).clearApplicationUserData())
            throw new IOException();
        return "Reset requested.";
    }

    boolean active() { return ticket.contains("id"); }
    boolean restore() { return ticket.getBoolean("restore",false); }
    int boot() { return Settings.Global.getInt(app.getContentResolver(),Settings.Global.BOOT_COUNT,-1); }

    String prepare(boolean restore) throws Exception {
        if(!permits(restore) || active() || dryActive() || !check().blockers().isEmpty() || boot()<0) throw new IOException();
        String key=id();
        if(!ticket.edit().putString("id",key).putBoolean("restore",restore).putInt("boot",boot())
            .putBoolean("rangeChecked",false).putBoolean("submitted",false).remove("recovered").commit()) throw new IOException();
        String result=command("prepare",key,restore).trim();
        if(result.equals("PREFLIGHT_REJECTED")) {
            if(!ticket.edit().remove("id").commit()) throw new IOException();
            check();
            return "Preparation stopped before startup. Check the battery, controller and AYANEO services, then run Check compatibility.";
        }
        if(!result.equals("STARTED")) throw new IOException();
        return "Preparation requested.";
    }

    private String current(String verb) throws Exception {
        return command(verb,ticket.getString("id",""),restore());
    }

    boolean recoveredBoot;
    boolean restarted() {
        if(recovered()) return recoveredBoot;
        int start=ticket.getInt("boot",-1);
        return start>=0 && boot()>start;
    }

    String closeFailed() throws Exception {
        if(!active() || status().state!=Session.State.SAFE_TO_CLOSE ||
            !current("cancel").trim().equals("CLOSED_NO_WRITE")) throw new IOException();
        return "Settings and services restored. Verifying closure.";
    }

    Session status() throws Exception {
        String[] parts=current("status").split("\n",2);
        if(parts.length!=2) throw new IOException();
        // CLOSED already requires boot_changed and restored ownership in the root script.
        boolean afterBoot=restarted() || (recovered() && parts[0].equals("CLOSED"));
        if(recovered() && parts[0].startsWith("FINISHED 0 "))
            afterBoot=recoveredBoot=current("restarted").trim().equals("RESTARTED");
        Session result=Session.read(parts[0],parts[1],restore(),afterBoot,pad()!=null);
        if(result.state==Session.State.FAILED) {
            if((parts[0].equals("CANCELLED_BEFORE_ENGINE") && ticket.getBoolean("submitted",false)) || !ticket.edit().remove("id")
                .putBoolean("rangeChecked",false).commit()) throw new IOException();
            checks=new Session.Checks();
            diagnostics=new Diagnostics();
        } else if(result.state==Session.State.COMPLETED) {
            if(!ticket.getBoolean("submitted",false) || !ticket.edit()
                .putString("last",ticket.getString("id","")).putBoolean("lastStock",restore()).remove("id")
                .putBoolean("rangeChecked",true).commit()) throw new IOException();
            checks=new Session.Checks();
            diagnostics=new Diagnostics();
        }
        return result;
    }

    String log() throws Exception {
        if(!active() && !ticket.contains("last")) return diagnostics.report()+"Screen rehearsal "+(dryActive()?"Pending":dryResult().isEmpty()?"Not run":dryResult());
        String raw=active()?current("status"):command("archive",ticket.getString("last",""),ticket.getBoolean("lastStock",restore()));
        if(active() && raw.contains("\n")) raw=raw.substring(raw.indexOf('\n')+1);
        return sanitize(raw);
    }

    private String sanitize(String raw) {
        StringBuilder safe=new StringBuilder();
        for(String line:raw.split("\n"))
            if(line.matches("[A-Z0-9_ ]{1,80}") && !line.contains("HEX")) safe.append(line).append('\n');
        return safe.toString();
    }

    void signalReady() {
        android.os.PowerManager pm=app.getSystemService(android.os.PowerManager.class);
        String key=ticket.getString("id","");
        if(!permits(restore()) || key.isEmpty() || pm==null || pm.isInteractive() ||
            key.equals(ticket.getString("cue","")) || !ticket.edit().putString("cue",key).commit()) return;
        try {
            android.media.ToneGenerator tone=new android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC,85);
            tone.startTone(android.media.ToneGenerator.TONE_PROP_ACK,550);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(tone::release,1100);
        } catch(RuntimeException ignored) { }
    }

    void authorize() throws Exception {
        if(entryTest() || !active() || recovered() || !unlocked() || !permits(restore()) || status().state!=Session.State.WAITING_FOR_WRITE_AUTHORIZATION
            || ticket.getBoolean("submitted",false) || !ticket.edit().putBoolean("submitted",true).commit()
            || !current("authorize").trim().equals("AUTHORIZED")) throw new IOException();
    }

    boolean controllerAllowed() {
        if(dryActive()) return false;
        if(!active()) return true;
        try { return status().calibrationAllowed(); } catch(Exception e) { return false; }
    }

    void confirmController(int device,boolean allChecked) throws Exception {
        InputDevice currentPad=pad();
        if(!allChecked || currentPad==null || currentPad.getId()!=device || !controllerAllowed()) throw new IOException();
        SharedPreferences.Editor change=ticket.edit();
        if(active()) {
            if(!status().calibrationAllowed() || !current("complete").trim().equals("CLOSED")) throw new IOException();
            change.putString("last",ticket.getString("id","")).putBoolean("lastStock",restore()).remove("id");
        }
        if(!change.putBoolean("rangeChecked",true).commit()) throw new IOException();
        checks=new Session.Checks();
        diagnostics=new Diagnostics();
    }
}
