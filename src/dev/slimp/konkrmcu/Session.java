package dev.slimp.konkrmcu;

import java.util.ArrayList;
import java.util.List;

/** Reconstruct from the root ticket and its transcript, never from a saved UI screen. */
public final class Session {
    static final String NO_LOCK_WARNING="Screen lock is off. No swipe or PIN is needed. Wait for the bootloader result after waking the screen.";
    public enum State {
        IDLE, COMPATIBILITY_CHECK, IMAGE_VERIFIED, PREPARING, WAIT_SCREEN, UART_READY, WAITING_FOR_BOOTLOADER,
        WAITING_FOR_WRITE_AUTHORIZATION, WRITING, TRANSFER_CONFIRMED,
        VENDOR_RESTART_REQUIRED, CONTROLLER_CHECK_REQUIRED, COMPLETED, SAFE_TO_CLOSE, FAILED, RECOVERY_REQUIRED
    }

    public static final class Checks {
        public boolean platform, root, helper, uart, uartBaseline, input, backupVerified,
            mobileValidated, image, idle;
        public boolean hardware;
        public boolean noLock;
        public int battery = -1;

        public boolean batteryReady() { return battery>=60 && battery<=100; }

        // The image and backup can be missing when the user checks before importing.
        // Re-evaluate those, the pad and power on return from the file picker.
        public boolean reusableDeviceCheck() {
            return platform && root && helper && hardware && uart && uartBaseline && idle && mobileValidated
                && batteryReady();
        }

        public List<String> blockers() {
            List<String> why = new ArrayList<>();
            if (!platform) why.add("Expected Pocket FIT Elite, SM8750P, sun, arm64 and the tested Android build.");
            if (!root) why.add("Verify vendor xsu access and run Check compatibility.");
            if (!helper) why.add("Check helper and journal access in View check results.");
            if (!hardware) why.add("Reconnect the Elite controller and check compatibility.");
            if (!uart) why.add("UART unavailable. Close other updaters and recheck.");
            else if (!uartBaseline) why.add("Open AYASettings and recheck GameWindow UART ownership.");
            if (!backupVerified) why.add("Use Back up original stock v8 to verify a separate copy.");
            if (!idle) why.add("Session not confirmed idle. Review Recovery guide.");
            if (!batteryReady()) why.add("A verified battery level of at least 60% is required.");
            if (!image) why.add("Import exact stock v8.");
            if (!mobileValidated) why.add("Mobile validation unavailable. Check the build and compatibility results.");
            return why;
        }
    }

    public final State state;
    public final int count;
    public final boolean markerMissing;
    public final String entryResult;
    private static final String[] MEANING={"Bootloader marker confirmed.","Clock unavailable.","Receive timeout.",
            "UART poll failed.","UART disconnected or unavailable.","UART read failed.",
            "End of UART stream.","Receive limit reached.","Normal MCU startup detected.",
            "Bootloader text followed by extra bytes. Marker rejected."};
    private static String explainWake(String log) {
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "(?m)^BOOT_RX 3([1-9]) ([0-9]{1,5}) ([0-9]{1,10}|UNKNOWN)$").matcher(log);
        if(!m.find()) return "Bootloader not confirmed (code 10).";
        return MEANING[Integer.parseInt(m.group(1))]+" Received "+m.group(2)+" bytes. "+
            ("UNKNOWN".equals(m.group(3))?"Elapsed time unavailable.":"Elapsed: "+m.group(3)+" ms.");
    }
    private static String explainEntry(String log) {
        java.util.regex.Matcher m=java.util.regex.Pattern.compile(
            "RX_BYTES ([0-9]+)\\nELAPSED_MS ([0-9]+)\\nDRIVER_TX (UNCHANGED|UNKNOWN)\\nEXCLUSIVE RELEASED\\nENTRY_RESULT 3([0-9])\\nUART_TX_BYTES 0\\nEXIT_CODE 3\\4\\n$").matcher(log);
        if(!m.find()) return "UART setup failed. No entry confirmation.";
        return MEANING[Integer.parseInt(m.group(4))]+" Received "+m.group(1)+" bytes in "+
            m.group(2)+" ms. Sent 0 bytes. Driver TX "+m.group(3).toLowerCase(java.util.Locale.ENGLISH)+".";
    }
    private Session(State state, int count) { this(state,count,false); }
    private Session(State state, int count,boolean missing) {
        this(state,count,missing,"");
    }
    private Session(State state,int count,boolean missing,String entry) {
        this.state=state; this.count=count; markerMissing=missing; entryResult=entry;
    }

    public static Session read(String status, String log, boolean stock, boolean restarted, boolean controller) {
        // A live read can end halfway through a write. Never authorize from a partial line.
        if(status.equals("CLOSED_BEFORE_WRITE") && log.isEmpty())
            return new Session(State.FAILED,0,false,
                "No write started. Settings and services restored. If controls do not respond, turn the screen off for 10 seconds, then press Power once without holding Navigation. Test the controls before another attempt.");
        if(status.equals("CLOSED_ENTRY_MARKER") && log.isEmpty() && !stock)
            return new Session(State.FAILED,0,false,
                "Entry test finished. Services and power settings restored. If controls do not respond, turn the screen off for 10 seconds, then press Power once without holding Navigation. Check the sticks and buttons.");
        boolean running = status.equals("RUNNING");
        boolean partial = running && !log.endsWith("\n");
        if(log.startsWith("ENTRY RX ONLY\n")) {
            if(status.equals("SAFE_TO_CLOSE")) return new Session(State.SAFE_TO_CLOSE,0,false,explainEntry(log));
            if(status.equals("UART_READY") && log.equals("ENTRY RX ONLY\nWAIT_BOOT_MARKER\n"))
                return new Session(State.UART_READY,0);
            return new Session(running?State.WAITING_FOR_BOOTLOADER:State.RECOVERY_REQUIRED,0);
        }
        TransferReport report = TransferReport.parse(partial ? log.substring(0,log.lastIndexOf('\n')+1) : log,stock);
        State s = State.RECOVERY_REQUIRED;
        if (status.equals("SAFE_TO_CLOSE")) {
            boolean missing=log.endsWith("ENGINE_CODE 10\nEXIT_CODE 10\n");
            return new Session(State.SAFE_TO_CLOSE,0,missing,missing?explainWake(log):"");
        }
        if (!report.invalid) {
            if ((status.equals("CANCELLED_BEFORE_ENGINE") || status.equals("CLOSED_NO_WRITE")) && log.isEmpty()) {
                s=State.FAILED;
            } else if (status.equals("PREPARING") && log.isEmpty()) {
                s = State.PREPARING;
            } else if (status.equals("WAIT_SCREEN") && log.isEmpty()) {
                s=State.WAIT_SCREEN;
            } else if (status.equals("UART_READY") && report.lines==3 && log.endsWith("\n")) {
                s=State.UART_READY;
            } else if (report.complete && log.endsWith("\n") && restarted && status.equals("CLOSED")) {
                s=State.COMPLETED;
            } else if (report.complete && log.endsWith("\n") && restarted && status.equals("FINISHED 0 SETTINGS")) {
                s=State.VENDOR_RESTART_REQUIRED;
            } else if (report.complete && log.endsWith("\n") &&
                    (status.equals("FINISHED 0 FREE") || (restarted && status.equals("FINISHED 0 RESTORED")))) {
                s = restarted && controller ? State.CONTROLLER_CHECK_REQUIRED : State.TRANSFER_CONFIRMED;
            } else if (running) {
                if (report.lines >= 6) s=State.WRITING;
                else if (report.lines == 5 && !partial) s=State.WAITING_FOR_WRITE_AUTHORIZATION;
                else if (report.lines >= 2) s=State.WAITING_FOR_BOOTLOADER;
                else s=State.PREPARING;
            }
        }
        return new Session(s,report.acknowledgments);
    }

    public static boolean screenReady(boolean interactive,boolean keyguard,boolean deviceLocked) {
        return interactive && !keyguard && !deviceLocked;
    }

    public boolean calibrationAllowed() {
        return state==State.CONTROLLER_CHECK_REQUIRED;
    }
}
