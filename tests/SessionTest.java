import dev.slimp.konkrmcu.*;
import static dev.slimp.konkrmcu.Session.State.*;

public class SessionTest {
    static int checks;
    static void check(boolean b) {
        if (!b) throw new AssertionError("Session check "+checks);
        checks++;
    }

    public static void main(String[] args) throws Exception {
        // Swipe, PIN, no lock and biometric wake all require an interactive,
        // unlocked display. Screen state alone never supplies a boot marker.
        check(!Session.screenReady(true,true,false));
        check(!Session.screenReady(true,true,true));
        check(!Session.screenReady(true,false,true));
        check(!Session.screenReady(false,false,false));
        check(Session.screenReady(true,false,false));
        check(Session.read("RUNNING","",false,false,true).state!=WAITING_FOR_WRITE_AUTHORIZATION);
        String rx="ENTRY RX ONLY\nWAIT_BOOT_MARKER\n";
        check(Session.read("UART_READY",rx,false,false,false).state==UART_READY);
        check(Session.read("RUNNING",rx+"WAIT_ARM\n",false,false,false).state==WAITING_FOR_BOOTLOADER);
        String end=rx+"RX_BYTES 103\nELAPSED_MS 3456\nDRIVER_TX UNCHANGED\nEXCLUSIVE RELEASED\nENTRY_RESULT 30\nUART_TX_BYTES 0\nEXIT_CODE 30\n";
        check(Session.read("SAFE_TO_CLOSE",end,false,false,false).entryResult.startsWith("Bootloader marker confirmed."));
        check(Session.read("SAFE_TO_CLOSE",end.replace("30","38"),false,false,false).entryResult.startsWith("Normal MCU"));
        check(Session.read("FINISHED 30 UNKNOWN",end,false,false,false).state==RECOVERY_REQUIRED);
        check(Session.read("CLOSED_ENTRY_MARKER","",false,false,false).entryResult.contains("10 seconds"));
        check(Session.read("CLOSED_ENTRY_MARKER","TX_BLOCK 0\n",false,false,false).state==RECOVERY_REQUIRED);
        check(Session.read("CLOSED_ENTRY_MARKER","",true,false,false).state==RECOVERY_REQUIRED);
        check(Session.read("CLOSED_NO_WRITE","",false,false,false).entryResult.isEmpty());
        Session.Checks c = new Session.Checks();
        c.battery=60;
        for (java.lang.reflect.Field f: c.getClass().getFields())
            if (f.getType()==boolean.class) f.setBoolean(c,true);
        check(c.blockers().isEmpty());
        check(!new Session.Checks().reusableDeviceCheck());
        check(c.reusableDeviceCheck());
        c.image=false;
        c.backupVerified=false;
        check(c.reusableDeviceCheck() && !c.blockers().isEmpty());
        c.image=true;
        check(c.reusableDeviceCheck() && !c.blockers().isEmpty());
        c.backupVerified=true;
        check(c.blockers().isEmpty());
        for (String required:new String[]{"root","helper","idle","platform","hardware","uart","uartBaseline","mobileValidated"}) {
            java.lang.reflect.Field field=Session.Checks.class.getField(required);
            field.setBoolean(c,false);
            check(!c.reusableDeviceCheck());
            field.setBoolean(c,true);
        }
        for(int level:new int[]{-1,0,59,101}) {
            c.battery=level;
            check(!c.batteryReady() && !c.reusableDeviceCheck() && !c.blockers().isEmpty());
        }
        for(int level:new int[]{60,76,100}) {
            c.battery=level;
            check(c.batteryReady() && c.reusableDeviceCheck() && c.blockers().isEmpty());
        }
        c.battery=60;
        c.uartBaseline=false;
        check(c.blockers().stream().anyMatch(x->x.contains("GameWindow")));
        c.uartBaseline=true;
        check(c.blockers().isEmpty());
        for (java.lang.reflect.Field f: c.getClass().getFields()) if (f.getType()==boolean.class) {
            f.setBoolean(c,false);
            check(c.blockers().isEmpty()==(f.getName().equals("input") || f.getName().equals("noLock")));
            f.setBoolean(c,true);
        }
        c.battery=59;
        check(!c.blockers().isEmpty());
        c.battery=100;
        c.hardware=false;
        check(!c.blockers().isEmpty());
        for (boolean restore : new boolean[]{true,false}) {
            check(Session.read("PREPARING","",restore,false,false).state==PREPARING);
            check(Session.read("SAFE_TO_CLOSE","ENGINE_CODE 10\nEXIT_CODE 10\n",restore,false,false).markerMissing);
            check(!Session.read("SAFE_TO_CLOSE","ENGINE_CODE 18\nEXIT_CODE 18\n",restore,false,false).markerMissing);
            check(Session.read("SAFE_TO_CLOSE","ERROR OPEN\n",restore,false,false).state==SAFE_TO_CLOSE);
            String fail="BOOT_RX 38 25055 6110\nBLOCKS_SENT 0\nENGINE_CODE 10\nEXIT_CODE 10\n";
            Session wake=Session.read("SAFE_TO_CLOSE",fail,restore,false,false);
            check(wake.entryResult.contains("Normal MCU startup") && wake.entryResult.contains("25055 bytes") && wake.entryResult.contains("6110 ms"));
            check(Session.read("FINISHED 10 UNKNOWN",fail,restore,false,false).state==RECOVERY_REQUIRED);
            check(Session.read("CLOSED_BEFORE_WRITE","",restore,false,false).entryResult.contains("10 seconds"));
            check(Session.read("CLOSED_BEFORE_WRITE","TX_BLOCK 0\n",restore,false,false).state==RECOVERY_REQUIRED);
            check(Session.read("CLOSED_NO_WRITE","",restore,false,false).state==FAILED);
            check(Session.read("CLOSED_NO_WRITE","TX_BLOCK 0\n",restore,false,false).state==RECOVERY_REQUIRED);
            check(Session.read("CANCELLED_BEFORE_ENGINE","",restore,false,false).state==FAILED);
            check(Session.read("CANCELLED_BEFORE_ENGINE","WAIT_ARM\n",restore,false,false).state==RECOVERY_REQUIRED);
            check(Session.read("PREPARE_FAILED","",restore,false,false).state==RECOVERY_REQUIRED);
            check(Session.read("WAIT_SCREEN","",restore,false,false).state==WAIT_SCREEN);
            check(!Session.read("PREPARING","",restore,true,true).calibrationAllowed());
            check(Session.read("PREPARING",TransferReport.start(restore)[0],restore,true,true).state==RECOVERY_REQUIRED);
            StringBuilder b = new StringBuilder();
            int i=0;
            for (String h: TransferReport.start(restore)) {
                b.append(h).append('\n');
                i++;
                Session live=Session.read("RUNNING",b.toString(),restore,false,false);
                check(!live.calibrationAllowed());
                check((Session.read("UART_READY",b.toString(),restore,false,false).state==UART_READY)==(i==3));
                check((live.state==WAITING_FOR_WRITE_AUTHORIZATION)==(i==5));
                check(Session.read("FINISHED 1 BUSY",b.toString(),restore,true,true).state==RECOVERY_REQUIRED);
            }
            for (i=0;i<1010;i++) b.append("TX_BLOCK "+i+" T_MS "+i+"\nACK_BLOCK "+i+" T_MS "+i+"\nPROGRESS_ACK "+(i+1)+"\n");
            for (String e:TransferReport.END) b.append(e).append('\n');
            String log=b.toString();
            check(Session.read("RUNNING",log,restore,true,true).state==WRITING);
            check(Session.read("FINISHED 0 SETTINGS",log,restore,true,true).state==VENDOR_RESTART_REQUIRED);
            check(!Session.read("FINISHED 0 SETTINGS",log,restore,true,true).calibrationAllowed());
            check(Session.read("CLOSED",log,restore,true,true).state==COMPLETED);
            for(String status:new String[]{"CLOSED","FINISHED 0 SETTINGS","FINISHED 0 RESTORED"}) {
                check(Session.read(status,log,!restore,true,true).state==RECOVERY_REQUIRED);
                check(Session.read(status,log,restore,false,true).state==RECOVERY_REQUIRED);
                check(Session.read(status,log.substring(0,log.length()-1),restore,true,true).state==RECOVERY_REQUIRED);
            }
            check(Session.read("FINISHED 0 FREE",log,restore,false,true).state==TRANSFER_CONFIRMED);
            check(Session.read("FINISHED 0 FREE",log,restore,true,false).state==TRANSFER_CONFIRMED);
            check(Session.read("FINISHED 0 RESTORED",log,restore,true,true).state==CONTROLLER_CHECK_REQUIRED);
            check(Session.read("FINISHED 0 RESTORED",log,restore,true,false).state==TRANSFER_CONFIRMED);
            check(Session.read("FINISHED 0 RESTORED",log,restore,false,true).state==RECOVERY_REQUIRED);
            check(Session.read("FINISHED 0 UNKNOWN",log,restore,true,true).state==RECOVERY_REQUIRED);
            check(Session.read("FINISHED 1 RESTORED",log,restore,true,true).state==RECOVERY_REQUIRED);
            check(Session.read("FINISHED 0 RESTORED",log.substring(0,log.lastIndexOf("EXIT_CODE")),restore,true,true).state==RECOVERY_REQUIRED);
            check(Session.read("FINISHED 0 RESTORED",log.substring(0,log.length()-1),restore,true,true).state==RECOVERY_REQUIRED);
            check(Session.read("FINISHED 0 FREE",log.substring(0,log.length()-1),restore,true,true).state==RECOVERY_REQUIRED);
            for (int n=0;n<3;n++) check(Session.read("FINISHED 0 FREE",log,restore,true,true).calibrationAllowed());
            check(!TransferReport.parse(log,!restore).complete);
            for (String broken:new String[]{log+"EXIT_CODE 0\n",log.replace("WAIT_ARM\n",""),
                    log.replace("ACK_BLOCK 12 ","ACK_BLOCK 11 "),log.replace("ACK_BLOCK 1 ","ACK_BLOCK 1 T_MS 1\nACK_BLOCK 1 "),
                    log.replace("TX_BLOCK 0 ","TX_BLOCK 1 "),log.replace("STARTUP_MARKER 1","STARTUP_MARKER 0"),
                    log.replace("QUIT_SENT 1","QUIT_SENT 0"),log.replace("T_MS 99\n","T_MS 0\n"),
                    log.replace("BOOT_MARKER VERIFIED","BAD"),log.replace("ACKS_VERIFIED 1010","ACKS_VERIFIED 1011")})
                {
                    check(Session.read("FINISHED 0 FREE",broken,restore,true,true).state==RECOVERY_REQUIRED);
                    check(Session.read("FINISHED 0 RESTORED",broken,restore,true,true).state==RECOVERY_REQUIRED);
                }
        }
        System.out.println("PASS "+checks+" session assertions");
    }
}
