package dev.slimp.konkrmcu;

public class EvidenceTest {
    public static void main(String[] args) {
        String a=new String(new char[64]).replace('\0','a'), b=a.replace('a','b');
        String log="KONKR RX 1\nMODE HOLD\nSHA256 "+a+"\nOWNER SOLE_SAMPLED\nRELEASE CONFIRMED\nGAMEWINDOW RETURNED\nDRIVER_TX UNKNOWN\nMARKER NOT_TESTED\n";
        assert Evidence.review(log,a,b).contains("TX unverified");
        for(String bad:new String[]{log+log,log.trim(),log.replace(a,b),log.replace("UNKNOWN","CHANGED"),
            log.replace("SOLE_SAMPLED","BUSY"),log.replace("RETURNED","UNKNOWN"),log.replace("HOLD","RECEIVE")})
            assert Evidence.review(bad,a,b).contains("No conclusion");
        assert Evidence.review(log.replace(a,b).replace("HOLD","RECEIVE").replace("NOT_TESTED","OBSERVED"),a,b).contains("Marker observed");
        System.out.println("PASS diagnostic evidence and mismatched report rejection");
    }
}
