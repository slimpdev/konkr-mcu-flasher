import dev.slimp.konkrmcu.FirmwarePatch;
import dev.slimp.konkrmcu.TransferReport;
import dev.slimp.konkrmcu.Session;
import java.nio.file.*;
import java.util.Arrays;
import java.nio.charset.StandardCharsets;

public final class OfflineTest {
    static void require(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
    static boolean rejected(byte[] bytes){try{FirmwarePatch.apply(bytes);return false;}catch(IllegalArgumentException e){return true;}}
    public static void main(String[] args) throws Exception {
        require(rejected(new byte[0]),"empty image rejected");
        require(rejected(new byte[FirmwarePatch.SIZE]),"wrong same-size image rejected");
        if(args.length>=2){byte[] stock=Files.readAllBytes(Paths.get(args[0])), expected=Files.readAllBytes(Paths.get(args[1]));byte[] copy=stock.clone(), result=FirmwarePatch.apply(stock);require(Arrays.equals(result,expected),"matches exact Alpha 6 image");require(Arrays.equals(stock,copy),"input unchanged");require(rejected(expected),"double patch rejected");copy[100]^=1;require(rejected(copy),"one-byte corruption rejected");int diff=0;for(int i=0;i<stock.length;i++)if(stock[i]!=result[i])diff++;require(diff==2,"exactly two changed bytes");}
        if(args.length>=3){String log=new String(Files.readAllBytes(Paths.get(args[2])),StandardCharsets.UTF_8);require(TransferReport.valid(log),"real successful log accepted");require(!TransferReport.valid(log.replaceFirst("(?m)^ACK_BLOCK 17 T_MS [0-9]+\\r?\\n","")),"missing ACK rejected");require(!TransferReport.valid(log.replace("EXIT_CODE 0","EXIT_CODE 1")),"failed exit rejected");require(!TransferReport.valid(log.replace("ACK_BLOCK 17 ","ACK_BLOCK 18 ")),"out-of-order ACK rejected");require(!TransferReport.valid(log+"\nERROR injected\n"),"error rejected");}
        if(args.length>=3) {
            String raw=new String(Files.readAllBytes(Paths.get(args[2])),StandardCharsets.UTF_8).replace("\r","");
            require(Session.read("FINISHED 0 FREE",raw,false,false,true).state==Session.State.TRANSFER_CONFIRMED,
                "reference transfer before reboot");
            require(Session.read("FINISHED 0 RESTORED",raw,false,true,true).calibrationAllowed(),
                "reference transfer after reboot with restored owner");
            for(String status:new String[]{"FINISHED 0 UNKNOWN","FINISHED 1 RESTORED","PREPARE_FAILED"})
                require(Session.read(status,raw,false,true,true).state==Session.State.RECOVERY_REQUIRED,
                    "reference log alone cannot clear "+status);
        }
        if(args.length>=4) {
            String stockLog=new String(Files.readAllBytes(Paths.get(args[3])),StandardCharsets.UTF_8);
            require(Session.read("FINISHED 0 RESTORED",stockLog,true,true,true).calibrationAllowed(),
                "stock trial transcript complete");
            require(!TransferReport.parse(stockLog,false).complete,"stock log cannot prove Alpha 6");
        }
        if(args.length>=5) {
            String alpha=new String(Files.readAllBytes(Paths.get(args[4])),StandardCharsets.UTF_8);
            Session session=Session.read("FINISHED 0 RESTORED",alpha,false,true,true);
            require(session.calibrationAllowed() && session.count==1010,"physical Alpha 6 after reboot");
            require(!Session.read("FINISHED 0 RESTORED",alpha,true,true,true).calibrationAllowed(),"wrong ticket rejected");
        }
        require(!TransferReport.valid("ACKS_VERIFIED 1010\nEXIT_CODE 0"),"summary-only false positive rejected");
    }
}
