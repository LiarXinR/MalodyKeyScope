package app.keyscope.rhythm;

import java.io.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Worker-only local chart lookup shared by RoomInfo and saved .mrv files. */
final class ChartMatcher {
    private static final class Entry {
        long size,modified;
        String hash;
    }
    private final Map<File,Entry> cache=new HashMap<>();
    volatile File reading;
    void clear(){cache.clear();}
    private final byte[] buffer=new byte[32768];
    static String digest(byte[] bytes) throws NoSuchAlgorithmException {
        return hex(MessageDigest.getInstance("MD5").digest(bytes));
    }
    private static String hex(byte[] data) {
        StringBuilder b=new StringBuilder();
        for(byte a:data) b.append(Character.forDigit((a>>4)&15,16)).append(Character.forDigit(a&15,16));
        return b.toString();
    }
    File find(File root,List<File> files,String wanted,long song,BooleanSupplier cancelled) {
        if(wanted==null || !wanted.matches("[0-9a-fA-F]{32}")) return null;
        String key=wanted.toLowerCase(Locale.ROOT);
        return findAll(root,files,Collections.singleton(key),song,cancelled).get(key);
    }
    Map<String,File> findAll(File root,List<File> files,Set<String> wanted,long song,BooleanSupplier cancelled) {
        Map<String,File> found=new HashMap<>();
        if(root==null || wanted.isEmpty()) return found;
        File priority=new File(root,"_song_"+song);
        String base=root.getAbsolutePath()+File.separator;
        try {
            MessageDigest md=MessageDigest.getInstance("MD5");
            for(int pass=song>0?0:1;pass<=1;pass++) for(File f:files) {
                if(cancelled.getAsBoolean() || found.size()==wanted.size()) return found;
                File parent=f.getParentFile();
                boolean near=song>0 && (priority.equals(parent)||priority.equals(parent.getParentFile()));
                if((pass==0)!=near) continue;
                try {
                    Entry old=cache.get(f);
                    long size=f.length(),time=f.lastModified();
                    if(size<=0 || size>Chart.LIMIT) continue;
                    if(old!=null && old.size==size && old.modified==time) {
                        if(wanted.contains(old.hash)) found.putIfAbsent(old.hash,f);
                        continue;
                    }
                    if(!f.getAbsolutePath().startsWith(base) || !f.getCanonicalFile().equals(f.getAbsoluteFile()) || !f.isFile()) continue;
                    md.reset();
                    long read=0;
                    reading=f;
                    try(InputStream in=new FileInputStream(f)) {
                        for(int n;(n=in.read(buffer))!=-1;) {
                            read+=n;
                            if(read>Chart.LIMIT) break;
                            md.update(buffer,0,n);
                        }
                    } finally {reading=null;}
                    if(read!=size || f.lastModified()!=time) continue;
                    Entry entry=new Entry();
                    entry.size=size;entry.modified=time;entry.hash=hex(md.digest());
                    cache.put(f,entry);
                    if(wanted.contains(entry.hash)) found.putIfAbsent(entry.hash,f);
                } catch(IOException | SecurityException ignored) {}
            }
        } catch(NoSuchAlgorithmException ignored) {}
        return found;
    }
}
