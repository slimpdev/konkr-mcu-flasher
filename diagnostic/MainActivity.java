package dev.slimp.konkrmcu;

import android.content.Intent;
import android.os.Bundle;
import android.widget.*;
import java.io.*;
import java.security.MessageDigest;
import java.util.Locale;

public final class MainActivity extends Screen {
    TextView pad, result, evidence;
    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        text(page,"KONKR RX Diagnostics",26,WHITE);
        text(page,"Test build   /   v0.1.0-alpha   /   No firmware engines",13,ACCENT);
        LinearLayout row=columns(), left=card(row), right=card(row);
        text(left,"Receive-only rehearsal",20,WHITE);
        badge(left,"Hardware launch locked");
        text(left,"No UART operation starts here. Do not enter the bootloader. Keep external power connected.",16,AMBER);
        divider(left);
        text(left,"Receiver SHA-256",13,TEXT);
        text(left,hash("receive"),12,WHITE);
        text(left,"Ownership probe SHA-256",13,TEXT);
        text(left,hash("hold"),12,WHITE);
        text(right,"Independent evidence",20,WHITE);
        evidence=text(right,"",15,TEXT);
        action(right,"Review diagnostic report",false,v->{
            try { startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain"),1); }
            catch(Exception e) { info("File unavailable","No document picker is available."); }
        });
        text(right,"Controller recovery",20,WHITE);
        pad=field(right,"Controller","");
        result=text(right,"",15,TEXT);
        action(right,"Test controller",true,v->{
            backend.state.edit().remove("tested").apply();
            startActivity(new Intent(this,ControllerActivity.class));
        });
        text(right,"Only test after normal startup. Check both sticks, triggers and buttons again after every rehearsal.",13,TEXT);
    }
    private String hash(String file) {
        try(InputStream in=getAssets().open(file)) {
            MessageDigest md=MessageDigest.getInstance("SHA-256");
            byte[] buf=new byte[4096];
            for(int n;(n=in.read(buf))!=-1;) md.update(buf,0,n);
            StringBuilder s=new StringBuilder();
            for(byte b:md.digest()) s.append(String.format(Locale.ROOT,"%02x",b&255));
            return s.toString();
        } catch(Exception e) { return "Unavailable"; }
    }
    @Override protected void onResume() {
        super.onResume();
        boolean connected=Backend.pad()!=null;
        pad.setText(connected?"Connected":"Disconnected");
        result.setText(connected && backend.state.getBoolean("tested",false)?
            "Previous manual check recorded. Retest after any new session.":"Manual check required.");
        evidence.setText(backend.state.getString("report","No report reviewed. A saved report cannot certify the connected device."));
    }
    @Override protected void onActivityResult(int request,int code,Intent data) {
        super.onActivityResult(request,code,data);
        if(request!=1 || code!=RESULT_OK || data==null) return;
        String verdict="Unrecognized or incomplete report. No conclusion.";
        try(InputStream in=getContentResolver().openInputStream(data.getData())) {
            byte[] b=new byte[4097];
            int len=0,n;
            while(len<b.length && (n=in.read(b,len,b.length-len))>0) len+=n;
            String report=new String(b,0,len,java.nio.charset.StandardCharsets.US_ASCII);
            verdict=Evidence.review(report,hash("hold"),hash("receive"));
        } catch(Exception ignored) {}
        backend.state.edit().putString("report",verdict).remove("tested").apply();
        evidence.setText(verdict);
    }
}
