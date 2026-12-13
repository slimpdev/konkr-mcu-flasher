package dev.slimp.konkrmcu;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.InputDevice;
import java.io.IOException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Deliberately separate from the firmware backend. No shell or transport API. */
final class Backend {
    static final ExecutorService IO=Executors.newSingleThreadExecutor();
    final SharedPreferences state;
    Backend(Context context) { state=context.getSharedPreferences("rx",0); }
    static InputDevice pad() {
        for(int id:InputDevice.getDeviceIds()) {
            InputDevice d=InputDevice.getDevice(id);
            if(d!=null && d.getVendorId()==0x4001 && d.getProductId()==0x0428 &&
                    d.supportsSource(InputDevice.SOURCE_JOYSTICK)) return d;
        }
        return null;
    }
    boolean controllerAllowed() { return pad()!=null; }
    void confirmController(int id,boolean tested) throws IOException {
        InputDevice d=pad();
        if(!tested || d==null || d.getId()!=id ||
            !state.edit().putBoolean("tested",true).commit()) throw new IOException();
    }
}
