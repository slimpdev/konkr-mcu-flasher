package dev.slimp.konkrmcu;

final class Evidence {
    static String review(String text,String hold,String rx) {
        String bad="Unrecognized or incomplete report. No conclusion.";
        if(text.length()>4096 || !text.endsWith("\n")) return bad;
        String[] x=text.split("\n",-1);
        if(x.length!=9 || !x[0].equals("KONKR RX 1")) return bad;
        boolean listen=x[1].equals("MODE RECEIVE");
        String hash=listen?rx:hold;
        if(!listen && !x[1].equals("MODE HOLD") || !hash.matches("[0-9a-f]{64}") ||
           !x[2].equals("SHA256 "+hash) || !x[3].equals("OWNER SOLE_SAMPLED") ||
           !x[4].equals("RELEASE CONFIRMED") || !x[5].equals("GAMEWINDOW RETURNED") ||
           !x[6].matches("DRIVER_TX (UNKNOWN|UNCHANGED)") ||
           !x[7].equals(listen?"MARKER OBSERVED":"MARKER NOT_TESTED")) return bad;
        return (listen?"Saved RX report. Marker observed. ":"Saved ownership report. No boot test. ")+
            "One owner sampled and GameWindow returned. "+
            (x[6].endsWith("UNKNOWN")?"TX unverified.":"Driver TX counter unchanged.")+
            " Verify the physical trace and controls separately.";
    }
}
