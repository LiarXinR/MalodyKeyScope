package app.keyscope.rhythm;

import java.io.File;

/** UI-thread state. A manual choice belongs only to this visit to a song. */
final class Selection {
    File confirmed;
    private File manualFolder;
    boolean showingMenu,visible;

    void reset() {
        follow();
        visible=false;
    }
    void follow() {
        confirmed=null;
        manualFolder=null;
        showingMenu=false;
    }
    void lock(File f) {manualFolder=f.getParentFile();}
    boolean locked(){return manualFolder!=null;}
    void browse(File f) {lock(f);showingMenu=true;}
    boolean confirm(File f) {
        visible=true;
        if(f.equals(confirmed)) return false;
        boolean first=confirmed==null;
        confirmed=f;
        // A late first sample must not undo a tap on the same song.
        if(first && f.getParentFile().equals(manualFolder)) return false;
        manualFolder=null;
        showingMenu=false;
        return true;
    }
    boolean acceptOpen(File f) {
        if(manualFolder!=null) {
            if(manualFolder.equals(f.getParentFile())) return false;
            follow();
        }
        return confirmed==null;
    }
}
