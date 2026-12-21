package app.keyscope.rhythm;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Single-worker tail reader. Start at EOF, skip incomplete lines and bound
 * the amount read on a write burst. No log text is sent to the UI or disk. */
final class SceneLog {
    private final File dir;
    private final Map<String,Long> cursors=new HashMap<>();
    private final Consumer<CardState.Scene> sink;
    private static final int LIMIT=65536;
    private static final Pattern NAME=Pattern.compile("[0-9]{8}_[0-9]{4}\\.log");

    SceneLog(File dir,Consumer<CardState.Scene> sink) {
        this.dir=dir;
        this.sink=sink;
    }
    static boolean accepted(String name) {
        return name!=null && NAME.matcher(name).matches();
    }
    private boolean regular(File f) throws IOException {
        return f.getCanonicalFile().equals(f.getAbsoluteFile()) &&
            Files.isRegularFile(f.toPath(),LinkOption.NOFOLLOW_LINKS);
    }
    void baseline() throws IOException {
        File[] entries=dir.listFiles();
        if(entries==null) return;
        for(File f:entries) if(accepted(f.getName()) && regular(f))
            cursors.put(f.getName(),f.length());
    }
    void changed(String name) throws IOException {
        if(!accepted(name)) return;
        File f=new File(dir,name);
        if(!regular(f)) {cursors.remove(name);return;}
        long offset=cursors.getOrDefault(name,0L);
        try(RandomAccessFile in=new RandomAccessFile(f,"r")) {
            long size=in.length();
            if(size<offset) offset=0;
            if(size==offset) {cursors.put(name,size);return;}
            boolean skip=size-offset>LIMIT;
            if(skip) offset=size-LIMIT;
            in.seek(offset);
            byte[] data=new byte[(int)(size-offset)];
            in.readFully(data);
            int begin=0;
            for(int i=0;i<data.length;i++) {
                if(data[i]!='\n') continue;
                if(!skip && i-begin<=2048) {
                    String line=new String(data,begin,i-begin,StandardCharsets.UTF_8);
                    CardState.Scene event=SceneEvents.parse(line);
                    if(event!=CardState.Scene.OTHER) sink.accept(event);
                }
                skip=false;
                begin=i+1;
            }
            cursors.put(name,offset+begin);
        }
    }
}
