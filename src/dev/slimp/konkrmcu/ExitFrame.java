package dev.slimp.konkrmcu;

import java.io.IOException;

final class ExitFrame {
    static String unwrap(String output,String nonce) throws IOException {
        String end="END_"+nonce+"=0\n";
        int pos=output.length()-end.length();
        if(pos<2 || !output.endsWith(end) || output.charAt(pos-1)!='\n' ||
            output.indexOf("END_"+nonce)!=pos) throw new IOException();
        return output.substring(0,pos);
    }
}
