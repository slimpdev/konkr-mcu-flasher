package dev.slimp.konkrmcu;

import java.util.ArrayList;
import java.util.List;

/** Only display evidence from a check that actually ran. Never grants write permission. */
final class Diagnostics {
    enum Status {
        OPTIONAL("Optional","i"), PASS("Passed","✓"), FAIL("Failed","×"), UNKNOWN("Not checked","–"), ACTION("Action required","!");
        final String label,mark;
        Status(String label,String mark) { this.label=label; this.mark=mark; }
    }
    static final class Item {
        final String name,note;
        final Status status;
        Item(String name,Status status,String note) {
            this.name=name; this.status=status; this.note=note;
        }
    }
    final List<Item> rows=new ArrayList<>();
    boolean checked;
    Status root=Status.UNKNOWN;
    String identity="No APK identity available.";
    void add(String name,Status state,String note) { rows.add(new Item(name,state,note)); }
    static Status observed(boolean attempted,boolean ok) {
        return !attempted?Status.UNKNOWN:ok?Status.PASS:Status.FAIL;
    }
    static Status action(boolean known,boolean ok) {
        return !known?Status.UNKNOWN:ok?Status.PASS:Status.ACTION;
    }
    String report() {
        StringBuilder text=new StringBuilder("Compatibility checks\n");
        for(Item r:rows) text.append(r.name).append(" — ").append(r.status.label)
            .append(r.note.isEmpty()?"":"\n"+r.note).append('\n');
        return text.toString();
    }
}
