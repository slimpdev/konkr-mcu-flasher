package dev.slimp.konkrmcu;

import android.content.*;
import android.os.*;
import android.provider.Settings;
import android.util.AtomicFile;
import android.util.Base64;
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
    static final String WARNING="Keep power connected. Do not press Power, retry, reboot or reset the controller.";
    Diagnostics diagnostics=new Diagnostics();
    String lastMessage="";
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
        if(active()) throw new IOException();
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

    private static String exec(byte[] input,String... args) throws Exception {
        java.lang.Process p=new ProcessBuilder(args).redirectErrorStream(true).start();
        FutureTask<byte[]> output=new FutureTask<>(()->read(p.getInputStream(),256*1024));
        FutureTask<Void> writer=new FutureTask<>(()->{
            try(OutputStream s=p.getOutputStream()) { if(input!=null) s.write(input); }
            return null;
        });
        new Thread(output).start();
        new Thread(writer).start();
        try {
            if(!p.waitFor(15,TimeUnit.SECONDS) || p.exitValue()!=0) throw new IOException();
            byte[] bytes=output.get(2,TimeUnit.SECONDS);
            return new String(bytes,StandardCharsets.UTF_8);
        } finally { p.destroyForcibly(); }
    }

    private static String id() { return UUID.randomUUID().toString().replace("-",""); }
    private static String encode(byte[] bytes) { return Base64.encodeToString(bytes,Base64.NO_WRAP); }
    private byte[] asset(String name) throws IOException { return read(app.getAssets().open(name),131072); }
    // This vendor xsu joins arguments into a shell command, drops stdin and may
    // return 0 after a command error. Only read fixed scripts from the installed APK.
    private String observe(String verb,String key) throws Exception {
        if(!platform() || !key.matches("[0-9a-f]{32}")) throw new IOException();
        String path=app.getApplicationInfo().sourceDir;
        if(!path.matches("/data/app/[A-Za-z0-9_~+=./-]+/base\\.apk") || path.contains("..")) throw new IOException();
        String args;
        if(verb.equals("probe")) args="session.sh probe "+key+" alpha6 "+path+" "+FirmwarePatch.sha256(asset("alpha6"));
        else if(verb.equals("start") || verb.equals("status")) args="rehearsal.sh "+verb+" "+key;
        else throw new IOException();
        String[] parts=args.split(" ",2);
        String cmd="unzip -p "+path+" assets/"+parts[0]+" | /system/bin/sh -s -- "+parts[1]+"; echo PROBE_EXIT=$?";
        String out=exec(null,XSU,"/system/bin/sh","-c","'"+cmd+"'").replace("\r","").trim();
        if(!out.endsWith("\nPROBE_EXIT=0")) throw new IOException();
        return out.substring(0,out.lastIndexOf('\n'));
    }

    private String command(String verb,String key,boolean restore) throws Exception {
        if(!platform() || !key.matches("[0-9a-f]{32}")) throw new IOException();
        String target=restore ? "stock" : "alpha6";
        byte[] worker=asset("session.sh");
        String script=new String(worker,StandardCharsets.UTF_8);
        if(verb.equals("probe")) return observe(verb,key);
        if(verb.equals("prepare")) {
            byte[] helper=asset(target);
            script=script.replace("@HELPER@",encode(helper)).replace("@ELF_SHA@",FirmwarePatch.sha256(helper));
        }
        if(verb.equals("prepare")) script=script.replace("@IMAGE@",encode(image(restore)))
            .replace("@WORKER@",encode(worker)).replace("@WORKER_SHA@",FirmwarePatch.sha256(worker));
        return exec(script.getBytes(StandardCharsets.UTF_8),XSU,"/system/bin/sh","-s","--",verb,key,target);
    }

    Session.Checks check() {
        Session.Checks c=new Session.Checks();
        Diagnostics d=new Diagnostics();
        String board="";
        try { board=exec(null,"/system/bin/getprop","ro.board.platform").trim(); }
        catch(Exception ignored) {}
        c.platform=platform() && board.equals("sun");
        d.add("Device compatibility",Diagnostics.observed(!device() || !board.isEmpty(),device() && board.equals("sun")),
            !device()?"Unsupported platform. Requires Pocket FIT Elite, SM8750P and arm64.":board.equals("sun")?"":"Board sun is not confirmed.");
        d.add("Android build",Diagnostics.observed(!Build.DISPLAY.isEmpty(),BUILD.equals(Build.DISPLAY)),
            BUILD.equals(Build.DISPLAY)?"":"Required build "+BUILD);
        Intent b=app.registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        boolean plugKnown=b!=null && b.hasExtra(BatteryManager.EXTRA_PLUGGED);
        if(plugKnown) {
            int plug=b.getIntExtra(BatteryManager.EXTRA_PLUGGED,0);
            c.powered=plug==BatteryManager.BATTERY_PLUGGED_AC || plug==BatteryManager.BATTERY_PLUGGED_USB;
            if(b.getIntExtra(BatteryManager.EXTRA_SCALE,-1)==100)
                c.battery=b.getIntExtra(BatteryManager.EXTRA_LEVEL,-1);
        }
        c.input=pad()!=null && ticket.getBoolean("rangeChecked",false);
        c.image=verified();
        List<String> flags=Collections.emptyList();
        if(c.platform) {
            d.identity="The app could not confirm vendor xsu access.";
            try {
                String id=exec(null,XSU,"id").trim();
                Matcher m=Pattern.compile("^uid=([0-9]+)(?:\\([^)]*\\))? gid=([0-9]+)").matcher(id);
                if(m.find()) {
                    d.identity="UID "+m.group(1)+" · GID "+m.group(2);
                    String context=exec(null,XSU,"id","-Z").trim();
                    boolean expected=context.equals("u:r:xsud:s0");
                    d.identity+=expected?" · "+context:" · Unexpected SELinux context";
                    c.root=expected && id.startsWith("uid=0(root)") && m.group(2).equals("0");
                    if(c.root) flags=Arrays.asList(command("probe",id(),false).split("\n"));
                }
            } catch(Exception ignored) { /* Do not expose shell output or infer skipped results. */ }
        }
        d.root=Diagnostics.observed(c.platform,c.root);
        d.add("Root access",d.root,c.platform?d.identity:"Skipped on an unverified platform.");
        boolean probed=flags.contains("DIRECTORY");
        c.uart=flags.contains("UART");
        c.free=flags.contains("FREE");
        c.helper=probed && flags.contains("JOURNAL") && flags.contains("HELPER");
        c.idle=!active() && flags.contains("IDLE");
        d.add("Working directory",Diagnostics.observed(c.root,probed),c.root && !probed?"Private staging could not be verified.":"");
        d.add("Diagnostic log",Diagnostics.observed(probed,flags.contains("JOURNAL")),"");
        d.add("ARM64 helper",Diagnostics.observed(probed,c.helper),probed?"Empty input must be rejected before UART access.":"");
        d.add("UART access",Diagnostics.observed(c.uart || flags.contains("UART_MISSING"),c.uart && c.free),
            c.free?"No owner detected. Port left unopened.":c.uart?"Busy or exclusive access unconfirmed.":"");
        d.add("Previous session",Diagnostics.observed(active() || probed,c.idle),"");
        d.add("MCU identification",UNKNOWN,"Physical KR02 B and AB cannot yet be distinguished.");
        d.add("Vendor recovery",UNKNOWN,"Requires validation on the target.");
        d.add("Original firmware",Diagnostics.action(true,c.image),c.image?"Stock v8 and Alpha 6 hashes verified.":"Import verified KR02 B stock v8.");
        d.add("External power",Diagnostics.action(plugKnown,c.powered),c.powered?"":"Connect USB or AC power.");
        d.add("Battery",Diagnostics.action(c.battery>=0 && c.battery<=100,c.battery>=60),
            (c.battery>=0?c.battery+"% · ":"")+"60% minimum");
        d.add("Controller",Diagnostics.action(true,c.input),c.input?"Manual test confirmed.":pad()==null?"No matching controller connected.":"Complete the controller test.");
        d.add("Screen-off procedure",UNKNOWN,"A lifecycle rehearsal cannot validate bootloader entry.");
        d.checked=true;
        checks=c;
        diagnostics=d;
        return c;
    }

    boolean dryActive() { return ticket.contains("dry"); }
    String dryResult() { return ticket.getString("dryResult",""); }
    String rehearsal(boolean start) throws Exception {
        if(active() || !platform()) throw new IOException();
        String key=ticket.getString("dry","");
        if(start) {
            if(dryActive()) throw new IOException();
            Session.Checks c=check();
            if(!c.root || !c.helper || !c.idle || !c.powered || c.battery<60 || c.battery>100)
                throw new IOException();
            key=id();
            if(!ticket.edit().putString("dry",key).putLong("dryStarted",System.currentTimeMillis())
                .remove("dryResult").commit()) throw new IOException();
        }
        if(!key.matches("[0-9a-f]{32}")) throw new IOException();
        String result=observe(start?"start":"status",key);
        if(!result.matches("STARTING|WAIT_SLEEP|WAIT_WAKE|OBSERVED|DOZE_OBSERVED|INCOMPLETE")) throw new IOException();
        if(result.equals("OBSERVED") || result.equals("DOZE_OBSERVED") || result.equals("INCOMPLETE"))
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

    boolean active() { return ticket.contains("id"); }
    boolean restore() { return ticket.getBoolean("restore",false); }
    int boot() { return Settings.Global.getInt(app.getContentResolver(),Settings.Global.BOOT_COUNT,-1); }

    void prepare(boolean restore) throws Exception {
        if(active() || dryActive() || !check().blockers().isEmpty() || boot()<0) throw new IOException();
        String key=id();
        if(!ticket.edit().putString("id",key).putBoolean("restore",restore).putInt("boot",boot())
            .putBoolean("rangeChecked",false).commit()) throw new IOException();
        if(!command("prepare",key,restore).trim().equals("STARTED")) throw new IOException();
    }

    private String current(String verb) throws Exception {
        return command(verb,ticket.getString("id",""),restore());
    }

    Session status() throws Exception {
        String[] parts=current("status").split("\n",2);
        int start=ticket.getInt("boot",-1);
        if(parts.length!=2) throw new IOException();
        return Session.read(parts[0],parts[1],restore(),start>=0 && boot()>start,pad()!=null);
    }

    String log() throws Exception {
        if(!active() && !ticket.contains("last")) return diagnostics.report()+"Screen rehearsal "+(dryActive()?"Pending":dryResult().isEmpty()?"Not run":dryResult());
        String raw=active()?current("status"):command("archive",ticket.getString("last",""),restore());
        StringBuilder safe=new StringBuilder(restore()?"Stock v8\n":"Alpha 6\n");
        for(String line:raw.split("\n"))
            if(line.matches("[A-Z0-9_ ]{1,80}") && !line.contains("HEX")) safe.append(line).append('\n');
        return safe.toString();
    }

    void authorize() throws Exception {
        if(status().state!=Session.State.WAITING_FOR_WRITE_AUTHORIZATION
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
            change.putString("last",ticket.getString("id","")).remove("id");
        }
        if(!change.putBoolean("rangeChecked",true).commit()) throw new IOException();
    }
}
