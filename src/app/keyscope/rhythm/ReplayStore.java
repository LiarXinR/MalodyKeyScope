package app.keyscope.rhythm;

import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import static app.keyscope.rhythm.Chart.require;

/** Only access the game's local chart and replay folders from its process. */
final class ReplayStore {
    final File root;
    final List<File> inventory;
    final ChartMatcher matcher;
    ReplayStore(File root,List<File> list,ChartMatcher matcher) {
        this.root=root;inventory=list;this.matcher=matcher;
    }
    static final class Analysis {
        final Replay r;
        final Chart c;
        private final Rejudge[] scores=new Rejudge[62];
        Analysis(Replay r,Chart c){this.r=r;this.c=c;}
        // Stable uses integral windows. OD values sharing a window and LN
        // mode have identical judgements. Never reuse across different plays.
        synchronized Rejudge score(int od,boolean tails) throws IOException {
            int index=Rejudge.windowStep(od)+(tails?31:0);
            if(scores[index]==null) scores[index]=new Rejudge(c,r,od,tails);
            return scores[index];
        }
    }
    static boolean matches(Replay r,String key) {
        if(key==null || !key.matches("[a-fA-F0-9]{32}/[0-9]{10}/[0-9]{10}")) return false;
        String[] p=key.split("/");
        return p[0].equalsIgnoreCase(r.md5) && r.score==Long.parseLong(p[1]) && r.scoreTime==Long.parseLong(p[2]);
    }
    Analysis recorded(String key,String payload,boolean playback,long since,BooleanSupplier cancelled) throws Exception {
        return analyze(recordedFile(key,payload,playback,since,cancelled),null,cancelled);
    }
    Replay recordedFile(String key,String payload,boolean playback,long since,BooleanSupplier cancelled) throws Exception {
        if(payload!=null) {
            Replay r=new Replay(Base64.getDecoder().decode(payload));
            require(matches(r,key),"回放与所选成绩不匹配");
            return r;
        }
        if(!playback) return latestFile(key,since,cancelled);
        // Historical replays can be years older than this session. Prioritize
        // the recorded minute, then check the rest by exact identity.
        long time=Long.parseLong(key.substring(44))*1000L;
        require(time>0,"旧回放缺少记录时间");
        java.text.SimpleDateFormat stamp=new java.text.SimpleDateFormat("yyyyMMdd_HHmm",Locale.ROOT);
        String minute=stamp.format(new Date(time));
        File[] files=newest();
        Index index=new Index();
        for(int pass=0;pass<2;pass++) for(File file:files) {
            if(cancelled.getAsBoolean()) throw new IOException("回放分析已取消");
            if((pass==0)!=file.getName().startsWith(minute)) continue;
            Replay r;
            try {
                // Exclude other charts before loading multi-megabyte frame streams.
                if(pass!=0) {
                    String hash=index.chart(file);
                    if(!hash.isEmpty() && !key.regionMatches(true,0,hash,0,32)) continue;
                }
                r=read(file);
            } catch(IOException ignored){continue;}
            if(matches(r,key)) return r;
        }
        throw new IOException("未找到与播放记录对应的 .mrv");
    }
    private File[] newest() throws IOException {
        require(root!=null,"游戏目录不可用");
        File dir=new File(root.getParentFile(),"replay");
        require(dir.getAbsoluteFile().equals(dir.getCanonicalFile()),"回放目录不可用");
        File[] files=dir.listFiles(f->f.getName().toLowerCase(Locale.ROOT).endsWith(".mrv") && f.isFile());
        require(files!=null && files.length>0,"尚无已保存的 .mrv");
        Map<File,Long> times=new HashMap<>();
        for(File f:files) times.put(f,f.lastModified());
        Arrays.sort(files,Comparator.comparingLong((File f)->times.get(f)).reversed().thenComparing(File::getName));
        return files;
    }
    private Replay read(File f) throws IOException {
        long size=f.length(),time=f.lastModified();
        require(f.getCanonicalFile().equals(f.getAbsoluteFile()) && size>0,"回放不可用");
        byte[] raw=Replay.read(new FileInputStream(f),size);
        require(f.lastModified()==time && raw.length==size,"回放正在保存");
        return new Replay(raw);
    }
    static final class Row {
        int index,points;
        long when;
        double acc,rate;
        String id="",hash="",title="",difficulty="",problem="";
    }
    // Read all headers only for same-chart results, title sorting or search.
    // This index lives on the game's history worker and never contains inputs.
    static final class Index {
        private static final class Entry {
            long size,modified;
            String chart;
        }
        private final Map<File,Entry> entries=new HashMap<>();
        private final Map<String,Title> names=new HashMap<>();
        private final byte[] header=new byte[1024];
        String chart(File file) throws IOException {
            long size=file.length(),modified=file.lastModified();
            Entry old=entries.get(file);
            if(old!=null && old.size==size && old.modified==modified) return old.chart;
            if(size<1 || size>Replay.LIMIT || !file.getCanonicalFile().equals(file.getAbsoluteFile())) return "";
            Entry entry=new Entry();
            entry.size=size;entry.modified=modified;
            try(FileInputStream in=new FileInputStream(file)) {
                int count=in.read(header);
                if(count<1) return "";
                try {entry.chart=Replay.chartHeader(header,count);}
                catch(IOException truncated){entry.chart="";}
                if(entry.chart.isEmpty() && count<size) {
                    in.getChannel().position(0);
                    byte[] bytes=Replay.read(in,size);
                    entry.chart=Replay.chartHeader(bytes,bytes.length);
                }
            }
            entries.put(file,entry);
            return entry.chart;
        }
    }
    static final class Page {
        static final int SIZE=8;
        int total,offset;
        final List<Row> rows=new ArrayList<>();
        void write(DataOutputStream out) throws IOException {
            out.writeUTF("");out.writeInt(total);out.writeInt(offset);out.writeInt(rows.size());
            for(Row row:rows) {
                out.writeInt(row.index);out.writeUTF(row.id);out.writeLong(row.when);out.writeInt(row.points);
                out.writeDouble(row.acc);out.writeDouble(row.rate);
                out.writeUTF(row.hash);out.writeUTF(row.title);out.writeUTF(row.difficulty);out.writeUTF(row.problem);
            }
        }
        static Page receive(DataInputStream in) throws IOException {
            String error=in.readUTF();require(error.isEmpty(),error);
            Page page=new Page();
            page.total=in.readInt();page.offset=in.readInt();int count=in.readInt();
            require(page.offset>=0 && count>=0 && count<=SIZE && count<=page.total-page.offset,"无效成绩列表");
            for(int i=0;i<count;i++) {
                Row row=new Row();row.index=in.readInt();
                row.id=in.readUTF();row.when=in.readLong();row.points=in.readInt();
                row.acc=in.readDouble();row.rate=in.readDouble();
                row.hash=in.readUTF();row.title=in.readUTF();row.difficulty=in.readUTF();row.problem=in.readUTF();
                page.rows.add(row);
            }
            return page;
        }
    }
    Page page(int offset,BooleanSupplier cancelled) throws IOException {
        return page(offset,null,null,cancelled);
    }
    Page page(int offset,String chart,Index index,BooleanSupplier cancelled) throws IOException {
        return page(offset,chart,index,"",0,cancelled);
    }
    static String fold(String value) {
        return java.text.Normalizer.normalize(value,java.text.Normalizer.Form.NFKC).trim().toLowerCase(Locale.ROOT);
    }
    static final class Title {
        final String title,difficulty,text;
        final int keys;
        Title(Chart c) {
            title=c.title.substring(0,Math.min(160,c.title.length()));
            difficulty=c.version.substring(0,Math.min(100,c.version.length()));
            keys=c.keys;
            text=fold(title+" "+difficulty+" "+c.artist.substring(0,Math.min(160,c.artist.length())));
        }
        boolean has(String[] keywords){
            for(String word:keywords) if(!text.contains(word))return false;
            return true;
        }
    }
    private void resolve(Set<String> hashes,Index index,BooleanSupplier cancelled) throws IOException {
        hashes.removeAll(index.names.keySet());
        if(hashes.isEmpty()) return;
        Map<String,File> found=matcher.findAll(root,inventory,hashes,0,cancelled);
        for(Map.Entry<String,File> e:found.entrySet()) {
            require(!cancelled.getAsBoolean(),"已取消");
            File f=e.getValue();
            try {
                if(!f.getCanonicalFile().equals(f.getAbsoluteFile())) continue;
                matcher.reading=f;
                byte[] bytes=Chart.read(new FileInputStream(f));
                if(ChartMatcher.digest(bytes).equals(e.getKey()))
                    index.names.put(e.getKey(),new Title(Chart.metadata(bytes)));
            } catch(Exception ignored) {
                // Retain the score when the chart has been removed or cannot be parsed.
            } finally {matcher.reading=null;}
        }
    }
    static int titleOrder(String a,String b,int order,java.text.Collator collator) {
        if(a.isEmpty()!=b.isEmpty()) return a.isEmpty()?1:-1;
        return order==2?collator.compare(b,a):collator.compare(a,b);
    }
    Page page(int offset,String chart,Index index,String query,int order,BooleanSupplier cancelled) throws IOException {
        File[] files=newest();
        Index cache=index==null?new Index():index;
        if(chart!=null) require(chart.matches("[a-fA-F0-9]{32}"),"无效谱面标识");
        String search=fold(query);
        boolean allNames=!search.isEmpty() || order!=0;
        List<Integer> selected=new ArrayList<>();
        Map<Integer,String> keys=new HashMap<>();
        if(chart!=null || allNames) {
            cache.entries.keySet().retainAll(new HashSet<>(Arrays.asList(files)));
            for(int i=0;i<files.length;i++) {
                require(!cancelled.getAsBoolean(),"已取消");
                String hash="";
                try {hash=cache.chart(files[i]).toLowerCase(Locale.ROOT);}
                catch(IOException | SecurityException ignored) {}
                if(chart!=null && !chart.equalsIgnoreCase(hash)) continue;
                selected.add(i);
                if(!hash.isEmpty()) keys.put(i,hash);
            }
            if(allNames){
                resolve(new HashSet<>(keys.values()),cache,cancelled);
                if(!search.isEmpty()) {
                    String[] words=search.split("\\s+");
                    selected.removeIf(i->{
                        Title name=cache.names.get(keys.get(i));
                        return name==null || !name.has(words);
                    });
                }
                if(order!=0) {
                    java.text.Collator collator=java.text.Collator.getInstance(Locale.CHINA);
                    collator.setStrength(java.text.Collator.PRIMARY);
                    // Stable sort retains newest-first ordering within one title.
                    selected.sort((i,j)->{
                        Title a=cache.names.get(keys.get(i)),b=cache.names.get(keys.get(j));
                        if(a==b) return 0;
                        return titleOrder(a==null?"":a.title,b==null?"":b.title,order,collator);
                    });
                }
            }
        } else for(int i=0;i<files.length;i++) selected.add(i);
        Page page=new Page();page.total=selected.size();
        if(page.total==0) return page;
        page.offset=Math.min(Math.max(0,offset)/Page.SIZE,(page.total-1)/Page.SIZE)*Page.SIZE;
        Set<String> visible=new HashSet<>();
        for(int pos=page.offset;pos<Math.min(page.total,page.offset+Page.SIZE);pos++) {
            int i=selected.get(pos);
            require(!cancelled.getAsBoolean(),"已取消");
            Row row=new Row();row.index=i;row.when=files[i].lastModified();
            page.rows.add(row);
            try {
                Replay r=read(files[i]);
                require(chart==null || chart.equalsIgnoreCase(r.md5),"文件已更新，请刷新");
                row.hash=r.md5.toLowerCase(Locale.ROOT);
                require(!allNames || row.hash.equals(keys.get(i)),"文件已更新，请刷新");
                row.id=r.identity();row.acc=r.acc;row.points=r.score;row.rate=r.rate;
                if(r.scoreTime>0) row.when=r.scoreTime*1000;
                visible.add(row.hash);
            } catch(IOException ex){row.problem=ex.getMessage()==null?"无法读取":ex.getMessage();}
        }
        if(!allNames) resolve(visible,cache,cancelled);
        for(Row row:page.rows) {
            Title meta=cache.names.get(row.hash);
            if(meta==null) continue;
            row.title=meta.title;row.difficulty=meta.difficulty;
            if(meta.keys!=4) row.problem=meta.keys+"K 暂不支持换算成绩";
        }
        require(!cancelled.getAsBoolean(),"已取消");
        return page;
    }
    Analysis select(int index,String id,BooleanSupplier cancelled) throws Exception {
        File[] files=newest();
        String stale="历史记录已变化，请刷新列表";
        require(index>=0 && index<files.length,stale);
        Replay r=read(files[index]);
        require(r.identity().equals(id),stale);
        return analyze(r,null,cancelled);
    }
    Analysis latest(String id,long since,BooleanSupplier cancelled) throws Exception {
        return analyze(latestFile(id,since,cancelled),null,cancelled);
    }
    private Replay latestFile(String id,long since,BooleanSupplier cancelled) throws Exception {
        File[] files=newest();
        if(id==null) return read(files[0]);
        String[] parts=id.split("/");
        require(parts.length==3 && since>0,"未确认本局身份");
        for(int i=0;i<Math.min(8,files.length) && !cancelled.getAsBoolean();i++) {
            if(files[i].lastModified()<since-1000) break;
            Replay r;
            try {r=read(files[i]);} catch(IOException e){continue;}
            if(!matches(r,id)) continue;
            return r;
        }
        throw new IOException("未找到与本局一致的已保存回放");
    }
    Analysis analyze(Replay r,String manual,BooleanSupplier cancelled) throws Exception {
        String hash=r==null?manual:r.md5;
        if(r!=null) return new Analysis(r,r.match(original(hash,cancelled)));
        Chart chart=currentChart(hash,cancelled);
        require(chart.keys==4,"目前只支持换算 4K 谱面的 OD 成绩");
        return new Analysis(null,chart);
    }
    private byte[] original(String hash,BooleanSupplier cancelled) throws Exception {
        require(!inventory.isEmpty(),"谱库尚未就绪，请稍后重试");
        File f=matcher.find(root,inventory,hash,0,cancelled);
        require(f!=null,"游戏谱库中没有匹配的原谱，请检查是否已下载或更新");
        require(f.getCanonicalFile().equals(f.getAbsoluteFile()),"谱面路径已变化");
        return Chart.read(new FileInputStream(f));
    }
    Chart currentChart(String hash,BooleanSupplier cancelled) throws Exception {
        byte[] bytes=original(hash,cancelled);
        require(ChartMatcher.digest(bytes).equalsIgnoreCase(hash),"谱面已更新");
        return Chart.parse(bytes,true);
    }
    static final int AUDIO_LIMIT=64*1024*1024;
    // Resolve a track from the matched chart itself. No path comes from IPC.
    File music(String hash,BooleanSupplier cancelled) throws Exception {
        File f=matcher.find(root,inventory,hash,0,cancelled);
        require(f!=null && f.getCanonicalFile().equals(f.getAbsoluteFile()),"未找到对应谱面");
        byte[] bytes=Chart.read(new FileInputStream(f));
        require(ChartMatcher.digest(bytes).equalsIgnoreCase(hash),"谱面已变化");
        Chart c=Chart.parse(bytes,true);
        String name=c.audioName.trim();
        if(name.startsWith("\"") && name.endsWith("\"") && name.length()>1) name=name.substring(1,name.length()-1);
        require(name.length()<=255 && !name.contains("/") && !name.contains("\\") &&
            name.toLowerCase(Locale.ROOT).matches(".+\\.(mp3|ogg|wav|flac|m4a|aac|opus)"),"谱面未指定可用音乐");
        File track=new File(f.getParentFile(),name);
        require(track.getCanonicalFile().equals(track.getAbsoluteFile()) && track.isFile() &&
            track.length()>0 && track.length()<=AUDIO_LIMIT,"未找到可用音频");
        return track;
    }
    // Send only the chart clock and data needed for offline rejudgement.
    static void write(DataOutputStream out,Analysis item) throws IOException {
        Chart c=item.c;
        out.writeUTF("");out.writeUTF(c.title.substring(0,Math.min(c.title.length(),300)));
        out.writeUTF(c.version.substring(0,Math.min(c.version.length(),300)));
        out.writeUTF(c.artist.substring(0,Math.min(c.artist.length(),300)));
        out.writeInt(c.audioStart);out.writeInt(c.beats.size());
        for(Chart.Beat point:c.beats) {
            out.writeDouble(point.start);out.writeDouble(point.ms);out.writeDouble(point.phase);
        }
        out.writeInt(c.notes);
        for(Rework.Note n:c.objects){out.writeByte(n.k);out.writeInt(n.h);out.writeInt(n.hold?n.t:n.h);}
        Replay r=item.r;
        // Keep Malody's rounded MC clock even for manual imports and cached charts.
        out.writeInt(0x4d414332);
        for(int i=0;i<c.notes;i++) out.writeByte(c.malodyHead(i)-c.objects.get(i).h);
        if(r==null) return;
        out.writeUTF(r.identity());out.writeUTF(r.md5);out.writeLong(r.scoreTime);
        out.writeInt(r.mods);out.writeInt(r.score);out.writeInt(r.combo);out.writeDouble(r.acc);
        out.writeDouble(r.rate);out.writeInt(r.pauses);out.writeInt(r.actions.size());
        for(Replay.Action e:r.actions){out.writeInt(e.time);out.writeByte(e.lane);out.writeBoolean(e.down);}
        out.writeInt(r.level);out.writeBoolean(r.pro);
        require(r.malody!=null && r.malody.count==c.notes,"缺少 Malody 判定");
        out.writeInt(r.judgeSpeed);
        for(int offset:r.malody.offsets) out.writeInt(offset);
    }
    static Analysis receive(DataInputStream in,Replay manual) throws IOException {
        String error=in.readUTF();
        require(error.isEmpty(),error);
        Chart c=new Chart();c.keys=4;c.title=in.readUTF();c.version=in.readUTF();
        c.artist=in.readUTF();
        c.audioStart=in.readInt();
        int anchors=in.readInt();
        require(anchors>=0 && anchors<=20000,"无效节拍数量");
        for(int i=0;i<anchors;i++) c.tempoPoint(in.readDouble(),in.readDouble(),in.readDouble());
        int count=in.readInt();
        require(count>0 && count<=60000,"无效谱面长度");
        for(int i=0;i<count;i++) c.note(in.readUnsignedByte(),in.readInt(),in.readInt());
        c.finish();
        require(in.readInt()==0x4d414332,"回放联动已更新，请重启 Malody");
        for(int i=0;i<count;i++) {
            int shift=in.readByte();
            require(Math.abs(shift)<=1,"无效音符时间");
            if(shift>0)c.roundedUp.set(i);
            if(shift<0)c.roundedDown.set(i);
        }
        if(manual!=null){manual.decode(c);return new Analysis(manual,c);}
        Replay r=new Replay();
        r.id=in.readUTF();r.md5=in.readUTF();r.scoreTime=in.readLong();
        r.identity();require(r.md5.matches("[a-fA-F0-9]{32}"),"无效谱面标识");
        r.mods=in.readInt();r.score=in.readInt();r.combo=in.readInt();r.acc=in.readDouble();
        r.rate=in.readDouble();r.pauses=in.readInt();int len=in.readInt();
        require(len>0 && len<=400000 && r.rate>=.05 && r.rate<=10,"回放事件或倍率异常");
        for(int i=0;i<len;i++) r.actions.add(new Replay.Action(in.readInt(),in.readUnsignedByte(),in.readBoolean()));
        r.level=in.readInt();r.pro=in.readBoolean();
        r.judgeSpeed=in.readInt();
        require(r.judgeSpeed>=5 && r.judgeSpeed<=1000,"无效判定倍率");
        r.malody=new Replay.MalodyAcc(count);
        for(int i=0;i<count;i++) {
            int offset=in.readInt();
            require(offset==Replay.MalodyAcc.NO_INPUT || Math.abs((long)offset)<172800000,"无效 Malody 判定");
            r.malody.record(i,offset,r.judgeSpeed);
        }
        return new Analysis(r,c);
    }
}
