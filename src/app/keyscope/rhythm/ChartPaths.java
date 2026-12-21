package app.keyscope.rhythm;

import java.io.File;
import java.net.URLDecoder;
import java.util.*;

/** Only resolve against the read-only inventory. Never open a path supplied
 * directly by the game or infer a chart from title or read order. */
final class ChartPaths {
    private final Map<String,File> byPath=new HashMap<>();
    private final Map<String,File> aliases=new HashMap<>();
    private final String root;
    ChartPaths(File dir,List<File> files) {
        root=dir.getAbsolutePath().replace('\\','/')+"/";
        for(File f:files) {
            String path=f.getAbsolutePath().replace('\\','/');
            if(!path.startsWith(root)) continue;
            String relative=path.substring(root.length());
            add(relative,f);
            add("chart/"+relative,f);
            add("files/chart/"+relative,f);
            add(f.getName(),f);
        }
    }
    private void add(String key,File value) {
        unique(byPath,key,value);
        unique(aliases,normalize(key),value);
    }
    private static void unique(Map<String,File> map,String key,File value) {
        if(map.containsKey(key) && !value.equals(map.get(key))) map.put(key,null);
        else map.put(key,value);
    }
    private static String normalize(String key) {
        try {key=URLDecoder.decode(key.replace("+","%2B"),"UTF-8");}
        catch(IllegalArgumentException | java.io.UnsupportedEncodingException ignored) {}
        return key.toLowerCase(Locale.ROOT);
    }
    // JNI returns FilePath, ChartDir and FileName from the same chart object.
    File resolveSelection(String value) {
        String[] parts=value.split("\n",-1);
        if(parts.length==1) return resolve(value);
        if(parts.length!=3) return null;
        boolean hasDir=!parts[1].isEmpty();
        boolean qualified=parts[0].contains("/") || parts[0].contains("\\");
        File a=hasDir && !qualified?null:resolve(parts[0]);
        String name=parts[2];
        if(name.isEmpty() || name.contains("/") || name.contains("\\")) return a;
        File b=parts[1].isEmpty()?null:resolve(parts[1]+"/"+name);
        if(a!=null && b!=null && !a.equals(b)) return null;
        if(a!=null || b!=null) return a!=null?a:b;
        // A new download may have the same basename as an older song.
        // Never substitute the old chart while the new directory is unindexed.
        return hasDir || qualified?null:resolve(name);
    }
    File resolve(String path) {
        if(path==null || path.isEmpty()) return null;
        path=path.replace('\\','/');
        if(path.startsWith("file://")) path=path.substring(7);
        while(path.contains("//")) path=path.replace("//","/");
        if(path.startsWith("/storage/self/primary/"))
            path="/sdcard/"+path.substring("/storage/self/primary/".length());
        if(path.startsWith(root)) path=path.substring(root.length());
        else if(path.startsWith("/sdcard/") && root.startsWith("/storage/emulated/0/")) {
            String alias="/sdcard/"+root.substring("/storage/emulated/0/".length());
            if(!path.startsWith(alias)) return null;
            path=path.substring(alias.length());
        }
        if(path.startsWith("./")) path=path.substring(2);
        if(path.startsWith("/") || path.contains("../")) return null;
        if(byPath.containsKey(path)) return byPath.get(path);
        String key=normalize(path);
        if(key.startsWith("/") || key.contains("../")) return null;
        return aliases.get(key);
    }
}
