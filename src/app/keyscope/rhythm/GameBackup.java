package app.keyscope.rhythm;

import java.io.*;
import java.security.*;
import java.util.*;
import java.util.zip.*;
import java.nio.file.Files;
import org.json.*;
import static app.keyscope.rhythm.GameManifest.check;

/** KeyScope mobile archive v1. No arbitrary root paths, account fields or executable operations. */
final class GameBackup {
    private static final String HEADER="KeyScope/source", END="KeyScope/complete", PREFS="KeyScope/settings.json";
    private static final Set<String> DIRS=new HashSet<>(Arrays.asList("chart","skin","sounds","replay"));
    private static final Set<String> DB=new HashSet<>(), SETTINGS=new HashSet<>(Arrays.asList((
        "track_cover use_workshop offset global_offset hit_offset music_offset audio_offset judge_offset auto_key chart_music_preview com_motion com_thick dim_alpha edit_dim edit_grid_size edit_note_thick edit_scale edit_scroll edit_spectrogram edit_waveform effect_volume "+
        "filter_mode full_width_key hide_status hit_dis hit_volume hold_adjust intro_mask2 inverse_y keep_tone key_sound key_sound_type keymap lang main_volume mode_speed2 "+
        "music_loop play_fps resolution show_bga show_fps show_intro show_sample skin_speeds skip_keysound skip_prelude sort_mode sound_hash touch_enable use_portrait use_skin_control "+
        "use_vsync user_judge_level user_mode user_mods").split(" ")));
    static {
        for(String d:new String[]{"chart","song","score","collection"}){DB.add(d+".bin");DB.add(d+".bin_unqlite_journal");}
        for(String k:new String[]{"track_cover","offset","global_offset","hit_offset","music_offset","audio_offset","judge_offset","column_deg","edit_grid_sx","scene_scale","use_column3d","watch_pos"})
            for(int i=0;i<16;i++)SETTINGS.add(k+"_"+i);
    }
    interface Idle { void checkStopped()throws Exception; }
    private static File[] children(File parent)throws IOException {
        File[] list=parent.listFiles();check(list!=null,"目录无法读取，请确认游戏已创建数据且 Shizuku 有权限");Arrays.sort(list);return list;
    }
    static ArrayList<File> roots(File dir)throws IOException{
        ArrayList<File> list=new ArrayList<>();
        for(File f:children(dir)){
            String n=f.getName();
            if(!DIRS.contains(n)&&!DB.contains(n))continue;
            check(!Files.isSymbolicLink(f.toPath()) && (DIRS.contains(n)?f.isDirectory():f.isFile()),"游戏目录类型异常");
            list.add(f);
        }
        return list;
    }
    private static boolean valid(Object v,int depth)throws JSONException{
        if(depth>6)return false;
        if(v instanceof JSONArray){
            JSONArray a=(JSONArray)v;
            for(int i=0;i<a.length();i++)if(!valid(a.get(i),depth+1))return false;
            return true;
        }
        return v instanceof Number || v instanceof Boolean || v instanceof String && ((String)v).length()<=65536;
    }
    private static JSONObject config(File root)throws Exception{
        File f=new File(root,"config.json");
        check(!Files.isSymbolicLink(f.toPath()),"无效配置路径");
        if(!f.exists())return new JSONObject();
        check(f.length()<=262144,"配置文件过大");
        return new JSONObject(new String(Files.readAllBytes(f.toPath()),"UTF-8"));
    }
    private static String small(InputStream in)throws IOException{
        ByteArrayOutputStream buf=new ByteArrayOutputStream();GamePackage.copy(in,buf,262144);return buf.toString("UTF-8");
    }
    private static void text(ZipOutputStream z,String name,String value)throws IOException{
        z.putNextEntry(new ZipEntry(name));z.write(value.getBytes("UTF-8"));z.closeEntry();
    }
    private static void path(String name)throws IOException {
        check(name.length()<2048 && !name.contains("\\") && !name.contains("\0"),"无效文件路径");
        String[] parts=name.split("/",-1);
        check(parts.length<=48 && (parts.length==1?DB.contains(name):DIRS.contains(parts[0])),"文件不属于迁移范围");
        for(String p:parts)check(!p.isEmpty()&&!p.equals(".")&&!p.equals(".."),"备份路径不安全");
    }
    static final String COMMIT="替换游戏数据";
    interface Progress { void update(String phase,long done,long total); }
    static final Progress NONE=(s,n,m)->{};
    static final class Details {
        final SortedSet<String> groups=new TreeSet<>();
        String settings="";
        byte[] fingerprint;
        String summary(){return String.join("、",groups)+"\n"+settings;}
        void prefs(JSONObject cfg)throws Exception{
            settings="游戏设置 "+cfg.length()+" 项";
            for(String key:new String[]{"scene_scale_","column_deg_"}){
                StringJoiner parts=new StringJoiner("  ·  ");
                for(int i=0;i<16;i++){
                    String k=key+i;if(!cfg.has(k)||!(cfg.get(k) instanceof Number))continue;
                    double value=cfg.getDouble(k);
                    parts.add("编号 "+i+"  "+(key.startsWith("scene")?
                        java.math.BigDecimal.valueOf(value).movePointRight(2).setScale(2,java.math.RoundingMode.HALF_UP)
                            .stripTrailingZeros().toPlainString()+"%":cfg.get(k)+"°"));
                }
                if(parts.length()>0)settings+="\n"+(key.startsWith("scene")?"场景缩放":"轨道斜度")+"   "+parts;
            }
            StringJoiner found=new StringJoiner("  ·  ");
            for(String k:new TreeSet<>(SETTINGS)){
                if((k.equals("offset")||k.contains("_offset")||k.startsWith("offset_"))&&cfg.has(k)){
                    Object value=cfg.get(k);
                    found.add(k+(value instanceof Number?" = "+value:""));
                }
            }
            settings+="\n偏移字段   "+(found.length()==0?"配置中未找到":found.toString());
        }
    }
    // Preserve decimal values, including 1.0 in speed arrays, when writing Unity preferences.
    private static String encode(Object v)throws JSONException {
        if(v instanceof JSONObject){
            JSONObject o=(JSONObject)v;StringJoiner out=new StringJoiner(",","{","}");
            for(Iterator<String> it=o.keys();it.hasNext();){
                String k=it.next();out.add(JSONObject.quote(k)+":"+encode(o.get(k)));
            }
            return out.toString();
        }
        if(v instanceof JSONArray){
            JSONArray a=(JSONArray)v;StringJoiner out=new StringJoiner(",","[","]");
            for(int i=0;i<a.length();i++)out.add(encode(a.get(i)));return out.toString();
        }
        return v instanceof String?JSONObject.quote((String)v):String.valueOf(v);
    }
    private static final class Item {
        final File file;final long length,modified;
        Item(File f){file=f;length=f.length();modified=f.lastModified();}
        boolean same(){return file.isFile()&&length==file.length()&&modified==file.lastModified();}
    }
    private static void scan(Map<String,Item> files,File f,String name,int depth,Progress progress)throws Exception{
        check(!Files.isSymbolicLink(f.toPath()) && depth<=48,"数据目录包含链接或嵌套过深");
        if((files.size()&63)==0)progress.update("统计游戏文件",files.size(),0);
        if(f.isDirectory()){for(File c:children(f))scan(files,c,name+"/"+c.getName(),depth+1,progress);return;}
        path(name);check(f.isFile()&&files.size()<300000,"文件类型不受支持或文件过多");
        files.put(name,new Item(f));
    }
    // Estimate from exactly the same allowlisted tree as export. Do not read song contents here.
    static final class Space {
        final int count;
        final long bytes,recommended;
        Space(int count,long bytes){
            this.count=count;this.bytes=bytes;
            long margin=Math.max(64L*1024*1024,bytes/20);
            recommended=Math.addExact(bytes,Math.addExact(margin,1024L*count));
        }
        void checkAvailable(long available)throws IOException{
            check(available<0||available>=recommended,"保存位置的可用空间低于建议预留量。请换一个位置或清理空间后重试。");
        }
    }
    private static Map<String,Item> inventory(File root,Idle idle,Progress progress)throws Exception{
        idle.checkStopped();progress.update("统计游戏文件",0,0);
        Map<String,Item> files=new LinkedHashMap<>();
        for(File f:roots(root))scan(files,f,f.getName(),0,progress);
        check(!files.isEmpty(),"未读取到可备份的数据");
        return files;
    }
    private static Space estimate(Map<String,Item> files){
        long total=0;
        for(Item item:files.values())total=Math.addExact(total,item.length);
        return new Space(files.size(),total);
    }
    static Space estimate(File root,Idle idle)throws Exception{
        Space plan=estimate(inventory(root,idle,NONE));
        idle.checkStopped();
        return plan;
    }
    static int export(File root,String pkg,OutputStream dest,Idle idle)throws Exception{
        return export(root,pkg,dest,idle,NONE);
    }
    static int export(File root,String pkg,OutputStream dest,Idle idle,Progress progress)throws Exception{
        return export(root,pkg,dest,idle,progress,-1);
    }
    static int export(File root,String pkg,OutputStream dest,Idle idle,Progress progress,long available)throws Exception {
        Map<String,Item> files=inventory(root,idle,progress);
        Space plan=estimate(files);
        plan.checkAvailable(available);
        idle.checkStopped();
        long total=plan.bytes,done=0;
        byte[] buf=new byte[131072];
        try(ZipOutputStream z=new ZipOutputStream(new BufferedOutputStream(dest))){
            z.setLevel(1);text(z,HEADER,pkg);
            JSONObject cfg=config(root),prefs=new JSONObject();
            for(String k:SETTINGS)if(cfg.has(k)&&valid(cfg.get(k),0))prefs.put(k,cfg.get(k));
            text(z,PREFS,encode(prefs));
            progress.update("写入备份",0,total);
            for(Map.Entry<String,Item> entry:files.entrySet()){
                Item item=entry.getValue();
                check(item.same()&&!Files.isSymbolicLink(item.file.toPath()),"备份时文件有变化");
                ZipEntry file=new ZipEntry(entry.getKey());z.putNextEntry(file);
                try(FileInputStream in=new FileInputStream(item.file)){
                    for(int n;(n=in.read(buf))!=-1;){z.write(buf,0,n);done+=n;progress.update("写入备份",done,total);}
                }
                z.closeEntry();check(file.getSize()==item.length&&item.same(),"备份时文件有变化");
            }
            idle.checkStopped();text(z,END,String.valueOf(files.size()));
        }
        return files.size();
    }
    private static final class Meter extends FilterInputStream {
        final byte[] tail=new byte[22];
        void finish()throws IOException{
            byte[] rest=new byte[65536];while(read(rest)!=-1){}
            check((size<0||done==size)&&tail[0]==80&&tail[1]==75&&tail[2]==5&&tail[3]==6&&tail[20]==0&&tail[21]==0,
                "备份末尾不完整或格式已更改，未恢复");
        }
        final long size;final String phase;final Progress progress;long done;
        Meter(InputStream in,String phase,long size,Progress progress){
            super(in);this.phase=phase;this.size=size;this.progress=progress;progress.update(phase,0,size);
        }
        @Override public int read(byte[] b,int off,int len)throws IOException{
            int n=super.read(b,off,len);if(n>0){
                int last=Math.min(n,tail.length);
                System.arraycopy(tail,last,tail,0,tail.length-last);
                System.arraycopy(b,off+n-last,tail,tail.length-last,last);
                done+=n;progress.update(phase,done,size);
            }return n;
        }
    }
    static String source(InputStream stream)throws Exception{
        ZipInputStream zip=new ZipInputStream(new BufferedInputStream(stream));
        ZipEntry first=zip.getNextEntry();check(first!=null&&HEADER.equals(first.getName()),"请选择 KeyScope 手机版生成的备份");
        String pkg=small(zip);if(!pkg.equals("app.keyscope.lab"))GameManifest.validate(pkg,"");return pkg;
    }
    static int read(InputStream stream,String pkg,File stage)throws Exception{
        return read(stream,pkg,stage,-1,NONE,new Details());
    }
    static int read(InputStream stream,String pkg,File stage,long size,Progress progress,Details details)throws Exception{
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        Meter meter=new Meter(new DigestInputStream(stream,digest),stage==null?"校验备份":"写入暂存目录",size,progress);
        HashSet<String> names=new HashSet<>();
        Map<File,ZipEntry> copies=new LinkedHashMap<>();long bytes=0;
        try(ZipInputStream zip=new ZipInputStream(new BufferedInputStream(meter,131072))){
            ZipEntry first=zip.getNextEntry();
            check(first!=null&&HEADER.equals(first.getName())&&pkg.equals(small(zip)),"来源发生变化，请重新选择");
            ZipEntry settings=zip.getNextEntry();check(settings!=null&&PREFS.equals(settings.getName()),"备份缺少设置清单");
            JSONObject prefs=new JSONObject(small(zip));
            Iterator<String> it=prefs.keys();
            while(it.hasNext()){String k=it.next();check(SETTINGS.contains(k)&&valid(prefs.get(k),0),"备份包含不受支持的设置");}
            details.prefs(prefs);
            if(stage!=null && prefs.length()>0)Files.write(new File(stage,"prefs").toPath(),encode(prefs).getBytes("UTF-8"));
            byte[] buf=new byte[65536];
            for(ZipEntry e;(e=zip.getNextEntry())!=null;){
                String name=e.getName();
                if(END.equals(name)){
                    check(!names.isEmpty()&&Integer.toString(names.size()).equals(small(zip))&&zip.getNextEntry()==null,"备份文件数不符");
                    meter.finish();details.fingerprint=digest.digest();
                    long done=0;
                    if(stage!=null)progress.update("回读校验",0,bytes);
                    for(Map.Entry<File,ZipEntry> pair:copies.entrySet()){
                        File f=pair.getKey();ZipEntry item=pair.getValue();CRC32 crc=new CRC32();
                        try(InputStream input=new FileInputStream(f)){
                            for(int n;(n=input.read(buf))!=-1;){crc.update(buf,0,n);done+=n;progress.update("回读校验",done,bytes);}
                        }
                        check(crc.getValue()==item.getCrc() && f.length()==item.getSize(),"暂存回读失败");
                    }
                    return names.size();
                }
                path(name);check(!e.isDirectory()&&names.add(name)&&names.size()<=300000,"重复路径或文件过多");
                details.groups.add(name.split("/",2)[0]);
                if(stage==null){while(zip.read(buf)!=-1){}continue;}
                File f=new File(stage,name);
                check(f.getCanonicalPath().startsWith(stage.getCanonicalPath()+File.separator) && (f.getParentFile().mkdirs()||f.getParentFile().isDirectory())
                    && f.createNewFile(),"暂存文件失败");
                try(OutputStream out=new BufferedOutputStream(new FileOutputStream(f))){
                    GamePackage.copy(zip,out,Math.max(0,stage.getUsableSpace()-64L*1024*1024));
                }
                copies.put(f,e);bytes+=e.getSize();
            }
        }
        throw new IOException("备份不完整，未恢复");
    }
    // Only called before the first move. Never touch the saved original files.
    private static void discard(File f){
        if(!Files.isSymbolicLink(f.toPath())&&f.isDirectory()){
            File[] files=f.listFiles();if(files!=null)for(File child:files)discard(child);
        }
        f.delete();
    }
    private static void move(File f,File folder)throws IOException{
        File dest=new File(folder,f.getName());check(!dest.exists()&&f.renameTo(dest),"移动失败，请保留暂存目录");
    }
    static int restore(File root,String from,InputStream in,Idle idle)throws Exception{
        return restore(root,from,in,idle,-1,NONE,null);
    }
    static int restore(File root,String from,InputStream in,Idle idle,long size,Progress progress,byte[] expected)throws Exception{
        idle.checkStopped();
        ArrayList<File> original=roots(root);
        File session=new File(root,".keyscope-"+UUID.randomUUID()),stage=new File(session,"new"),old=new File(session,"old");
        check(session.mkdir()&&stage.mkdir()&&old.mkdir(),"无法建立临时目录");
        int count;
        ArrayList<File> incoming;
        try{
            Details result=new Details();count=read(in,from,stage,size,progress,result);
            check(expected==null||MessageDigest.isEqual(expected,result.fingerprint),"备份在确认后发生变化，已停止恢复");
            incoming=roots(stage);
            check(!incoming.isEmpty(),"备份为空");
            idle.checkStopped();check(original.equals(roots(root)),"原数据已变化");
            progress.update(COMMIT,0,0);
            // Resume may happen minutes later. Recheck before the first rename.
            idle.checkStopped();check(original.equals(roots(root)),"暂停期间原数据已变化");
        }catch(Exception problem){
            discard(session);throw problem;
        }
        File prefs=new File(stage,"prefs");
        JSONObject patch=prefs.isFile()?loadSettings(prefs):new JSONObject();
        exchange(root,session,stage,patch,original,incoming,idle,progress);
        prefs.delete();
        return count;
    }
    private static JSONObject loadSettings(File file)throws Exception{
        check(file.isFile()&&!Files.isSymbolicLink(file.toPath())&&file.length()<=262144,"旧设置快照异常");
        return new JSONObject(new String(Files.readAllBytes(file.toPath()),"UTF-8"));
    }
    private static void exchange(File root,File session,File stage,JSONObject patch,ArrayList<File> original,
            ArrayList<File> incoming,Idle idle,Progress progress)throws Exception{
        File old=new File(session,"old"),ready=new File(session,"ready"),before=new File(session,"before.json");
        File tmp=new File(session,"config.tmp");
        JSONObject prior=new JSONObject();
        if(patch.length()>0){
            JSONObject cfg=config(root);
            for(Iterator<String> keys=patch.keys();keys.hasNext();){
                String k=keys.next();Object v=patch.get(k);
                check(SETTINGS.contains(k)&&(v==JSONObject.NULL||valid(v,0)),"快照包含未知配置");
                if(cfg.has(k))check(valid(cfg.get(k),0),"此设置无法安全回退");
                prior.put(k,cfg.has(k)?cfg.get(k):JSONObject.NULL);
            }
            byte[] bytes=encode(prior).getBytes("UTF-8");
            check(bytes.length<=262144,"旧配置过大");Files.write(before.toPath(),bytes);
        }
        ArrayList<File> removed=new ArrayList<>(),added=new ArrayList<>();
        try{
            idle.checkStopped();
            for(File f:original){move(f,old);removed.add(new File(old,f.getName()));}
            for(File f:incoming){move(f,root);added.add(new File(root,f.getName()));}
            idle.checkStopped();
            if(patch.length()>0){
                progress.update("核对游戏设置",0,0);
                JSONObject cfg=config(root);
                for(Iterator<String> it=patch.keys();it.hasNext();){
                    String k=it.next();if(patch.isNull(k))cfg.remove(k);else cfg.put(k,patch.get(k));
                }
                byte[] output=encode(cfg).getBytes("UTF-8");check(output.length<=262144,"合并后配置过大");
                Files.write(tmp.toPath(),output);
                check(Arrays.equals(output,Files.readAllBytes(tmp.toPath())),"配置回读失败");
                idle.checkStopped();
            }
            Files.write(ready.toPath(),snapshot(old,before));
            idle.checkStopped();
            if(patch.length()>0)Files.move(tmp.toPath(),new File(root,"config.json").toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        }catch(Exception ex){
            ready.delete();
            for(File f:added)move(f,stage);
            for(File f:removed)move(f,root);
            throw ex;
        }finally{tmp.delete();}
    }
    private static final String SESSION="[.]keyscope-(?:[0-9a-f]{16}|[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})";
    // Compare the paths and sizes in the rollback point without rereading large audio files.
    private static void index(File file,MessageDigest md,int depth)throws Exception{
        check(depth<55&&!Files.isSymbolicLink(file.toPath()),"旧目录含链接或路径太深");
        boolean dir=file.isDirectory();
        check(dir||file.isFile(),"文件类型异常");
        md.update((file.getName()+"\\0"+(dir?"d":Long.toString(file.length()))+"\\0").getBytes("UTF-8"));
        if(dir){for(File child:children(file))index(child,md,depth+1);md.update((byte)0);}
    }
    private static byte[] snapshot(File old,File before)throws Exception{
        MessageDigest md=MessageDigest.getInstance("SHA-256");
        index(old,md,0);
        if(before.exists()){
            check(before.isFile()&&!Files.isSymbolicLink(before.toPath())&&before.length()<=262144,"旧设置快照异常");
            md.update(Files.readAllBytes(before.toPath()));
        }
        return md.digest();
    }
    private static long measure(File f,int depth)throws IOException{
        check(depth<55&&!Files.isSymbolicLink(f.toPath()),"暂存目录含链接或路径太深");
        if(f.isFile())return f.length();
        long n=0;for(File child:children(f))n+=measure(child,depth+1);return n;
    }
    private static String describe(File session)throws Exception{
        check(session.getName().matches(SESSION)&&session.isDirectory()&&!Files.isSymbolicLink(session.toPath()),"无效的暂存目录");
        File old=new File(session,"old"),stage=new File(session,"new"),ready=new File(session,"ready");
        for(File f:children(session))check(Arrays.asList("old","new","ready","before.json").contains(f.getName()),"存在未知文件");
        long bytes=measure(session,0);
        check(old.isDirectory()&&stage.isDirectory(),"暂存结构不完整");
        ArrayList<File> saved=roots(old);
        check(saved.size()==children(old).length,"旧目录包含未知内容");
        boolean pending=false;
        for(File f:children(stage)){
            String n=f.getName();
            if("prefs".equals(n)&&f.isFile())continue;
            check(DIRS.contains(n)||DB.contains(n),"暂存包含未知文件");
            pending=true;
        }
        check(!pending||saved.isEmpty(),"暂存状态不明");
        String kind=saved.isEmpty()?"temp":"legacy";
        if(ready.exists()){
            File before=new File(session,"before.json");
            check(!pending&&ready.isFile()&&ready.length()==32,"恢复标记异常");
            check(MessageDigest.isEqual(snapshot(old,before),Files.readAllBytes(ready.toPath())),"旧文件或设置快照不完整");
            if(!saved.isEmpty())kind="restore";
            else if(before.exists())kind="settings";
        }else check(!new File(session,"before.json").exists(),"上次操作中断");
        return session.getName()+"|"+session.lastModified()+"|"+bytes+"|"+kind;
    }
    static String sessions(File root)throws Exception{
        StringJoiner rows=new StringJoiner("\n");
        int n=0;
        for(File f:children(root))if(f.getName().matches(SESSION)){
            check(++n<=1000,"暂存记录过多");
            try{rows.add(describe(f));}catch(Exception bad){rows.add(f.getName()+"|"+f.lastModified()+"|0|blocked");}
        }
        return rows.toString();
    }
    static void recover(File root,String row,boolean remove,Idle idle)throws Exception{
        idle.checkStopped();
        String name=row.split("[|]",-1)[0];check(name.matches(SESSION),"记录不合法");
        File session=new File(root,name);
        check(describe(session).equals(row),"暂存记录已变化，请刷新");
        File old=new File(session,"old");
        idle.checkStopped();
        if(remove){
            discard(session);check(!session.exists(),"部分暂存文件未删除，请刷新");return;
        }
        boolean settings=row.endsWith("|settings");
        check(settings||row.endsWith("|restore")||row.endsWith("|legacy"),"没有可还原的数据");
        File prefs=new File(session,"before.json");
        JSONObject patch=prefs.exists()?loadSettings(prefs):new JSONObject();
        ArrayList<File> original=roots(root),incoming=roots(old);
        if(settings)original.clear();
        check(settings?patch.length()>0:!incoming.isEmpty(),"旧数据为空");
        File next=new File(root,".keyscope-"+UUID.randomUUID());
        check(next.mkdir()&&new File(next,"new").mkdir()&&new File(next,"old").mkdir(),"无法保存当前数据");
        idle.checkStopped();
        exchange(root,next,old,patch,original,incoming,idle,NONE);
        if(children(old).length==0)discard(session);
    }
}
