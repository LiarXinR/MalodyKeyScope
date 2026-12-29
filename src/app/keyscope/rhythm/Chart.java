package app.keyscope.rhythm;

import android.util.JsonReader;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Mobile adaptation of tempo.py, basic_patterns.py and Toolkit's mania parser. */
final class Chart {
    static final int LIMIT = 4 * 1024 * 1024;
    static final class TooLarge extends IOException {
        TooLarge() {super("谱面文件超过 4 MiB 上限，不含音频和背景。");}
    }
    static String problem(Exception e) {
        if(e instanceof TooLarge) return e.getMessage();
        if(e.getClass()==IOException.class && e.getMessage()!=null) return e.getMessage();
        return "请检查文件是否为完整的明文 Malody Key 或 osu!mania 谱面。";
    }
    String title="", artist="", version="", creator="";
    String contentId;
    long sourceSize,sourceTime;
    Chart section(int from,int to) throws IOException {
        Chart part=new Chart();
        part.keys=keys;part.od=od;part.title=title;part.artist=artist;
        part.creator=creator;part.version=version;
        for(Rework.Note n:objects) {
            if(n.h>to || (n.hold?n.t:n.h)<from) continue;
            part.note(n.k,n.h,n.hold?n.t:n.h);
        }
        require(part.notes>=4,"请选长一点，至少要包含 4 个音符");
        int left=part.rows.firstKey(),right=part.rows.lastKey();
        Map.Entry<Double,Double> prior=tempo.floorEntry((double)left);
        if(prior!=null) part.tempo.put(prior.getKey(),prior.getValue());
        part.tempo.putAll(tempo.subMap((double)left,true,(double)right,true));
        if(part.tempo.isEmpty() && !tempo.isEmpty()) part.tempo.put(tempo.firstKey(),tempo.firstEntry().getValue());
        Map.Entry<Double,Double> inherited=scroll.floorEntry((double)left);
        if(inherited!=null && (prior==null || inherited.getKey()>=prior.getKey()))
            part.scroll.put((double)left,inherited.getValue());
        part.scroll.putAll(scroll.subMap((double)left,true,(double)right,true));
        part.finish();
        return part;
    }
    String audioName="";
    int audioStart;
    int keys, notes, holds, first, last;
    double od=-1;
    final List<Rework.Note> objects=new ArrayList<>();
    // Keep the PC-compatible truncated clock for OD. Malody rounds each MC head.
    final BitSet roundedUp=new BitSet(),roundedDown=new BitSet();
    int malodyHead(int i) {
        return objects.get(i).h+(roundedUp.get(i)?1:roundedDown.get(i)?-1:0);
    }
    final Map<Double,Double> stars=new HashMap<>();
    private final Map<Double,Double> danielStars=new HashMap<>();
    private final Map<Double,Double> azusaScores=new HashMap<>();
    private final Map<Double,Roxy> roxyScores=new HashMap<>();
    private final Map<Double,Mixed> extra=new HashMap<>();
    synchronized Mixed mixed(double rate) {
        return extra.computeIfAbsent(rate,s->new Mixed(this,s,rework(s)));
    }
    synchronized double azusa(double rate) {
        if(keys!=4 || notes<80 || holds>notes*.18) return Double.NaN;
        return azusaScores.computeIfAbsent(rate,s->Azusa.numeric(this,s,rework(s),daniel(s)));
    }
    synchronized Roxy roxy(double rate) {
        return roxyScores.computeIfAbsent(rate,s->Roxy.evaluate(this,s));
    }
    synchronized double daniel(double rate) {
        return danielStars.computeIfAbsent(rate,s->Rework.daniel(this,s));
    }
    synchronized double rework(double rate) {
        Double cached=stars.get(rate);
        if(cached!=null) return cached;
        double value=Rework.stars(this,rate);
        stars.put(rate,value);
        return value;
    }
    // Negative inherited osu! timing points retain scroll velocity, not BPM.
    final TreeMap<Double,Double> scroll=new TreeMap<>();
    // Visual only. Analysis still receives the original osu-compatible timing data.
    final TreeMap<Double,Double> motion=new TreeMap<>();
    boolean osuMotion;
    final TreeMap<Double,Double> tempo = new TreeMap<>();
    final TreeMap<Integer,Integer> rows = new TreeMap<>();
    final double[] coverage = new double[4];
    double low, high, dominant;
    int[] heads;

    static byte[] read(InputStream stream) throws IOException {
        try (InputStream in = stream; ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] b = new byte[16384];
            for (int n; (n=in.read(b))!=-1;) {
                if (out.size()+n>LIMIT) throw new TooLarge();
                out.write(b,0,n);
            }
            return out.toByteArray();
        }
    }
    static Chart parse(byte[] data) throws IOException {
        return parse(data,false);
    }
    // Only the header is needed by the searchable history index. Avoid
    // allocating or scoring the hit objects of every chart in the library.
    static Chart metadata(byte[] data) throws IOException {
        Chart c=new Chart();
        try(BufferedReader in=new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(data),StandardCharsets.UTF_8))) {
            int ch;
            do {in.mark(1);ch=in.read();} while(ch==0xfeff || Character.isWhitespace(ch));
            in.reset();
            if(ch=='{') {
                JsonReader json=new JsonReader(in);
                json.beginObject();
                while(json.hasNext()) {
                    if(json.nextName().equals("meta")){c.meta(json);break;}
                    json.skipValue();
                }
            } else {
                String line,section="";
                while((line=in.readLine())!=null) {
                    line=line.trim();
                    if(line.startsWith("[")){
                        section=line.toLowerCase(Locale.ROOT);
                        if(section.equals("[hitobjects]")) break;
                        continue;
                    }
                    int i=line.indexOf(':');if(i<0) continue;
                    String k=line.substring(0,i).trim(),v=line.substring(i+1).trim();
                    if(section.equals("[difficulty]") && k.equals("CircleSize")) c.keys=(int)number(v);
                    if(!section.equals("[metadata]")) continue;
                    if(k.equals("TitleUnicode") && !v.isEmpty() || k.equals("Title") && c.title.isEmpty()) c.title=v;
                    if(k.equals("Version")) c.version=v;
                    if(k.equals("ArtistUnicode") && !v.isEmpty() || k.equals("Artist") && c.artist.isEmpty()) c.artist=v;
                }
            }
        }
        return c;
    }
    private boolean replayClock;
    // A tempo change may be off-beat in .mc. An osu! red point starts
    // its own grid. Integrate elapsed beats separately for inter-row gaps.
    static final class Beat {
        final double start,ms,phase,elapsed;
        Beat(double t,double duration,double origin,Beat prior) {
            start=t;ms=duration;phase=origin;
            elapsed=prior==null?0:prior.elapsed+(t-prior.start)/prior.ms;
        }
        double position(double t){return phase+(t-start)/ms;}
        double absolute(double t){return elapsed+(t-start)/ms;}
    }
    final List<Beat> beats=new ArrayList<>();
    void tempoPoint(double t,double ms,double phase) throws IOException {
        require(beats.size()<20000 && Double.isFinite(t) && Double.isFinite(ms) && ms>0 &&
            Double.isFinite(phase) && (beats.isEmpty() || beats.get(beats.size()-1).start<=t),"节拍点无效");
        beats.add(new Beat(t,ms,phase,beats.isEmpty()?null:beats.get(beats.size()-1)));
    }
    int segment(double t) {
        if(beats.isEmpty()) return -1;
        int lo=0,hi=beats.size();
        while(hi-lo>1) {
            int mid=(lo+hi)>>>1;
            if(beats.get(mid).start<=t) lo=mid;else hi=mid;
        }
        return lo;
    }
    private static final int[] DIVISIONS={1,2,3,4,5,6,7,8,9,10,12,16,20,24,32,48};
    String snap(int t) {
        if(beats.isEmpty()) return "节拍未知";
        Beat b=beats.get(segment(t+.999));
        double p=b.position(t);
        for(int n:DIVISIONS) if(Math.abs(p-Math.rint(p*n)/n)*b.ms<=1.05)
            return n==1?"正拍":4*n+"分位";
        return "非标准拍位";
    }
    String interval(int prev,int t) {
        if(t<=prev || beats.isEmpty()) return "";
        Beat l=beats.get(segment(prev)),r=beats.get(segment(t));
        double span=r.absolute(t)-l.absolute(prev);
        if(!(span>0) || !Double.isFinite(span)) return "";
        double tolerance=Math.min(.012,1.1/l.ms+1.1/r.ms);
        for(int n:DIVISIONS) if(Math.abs(span-1.0/n)<=Math.min(tolerance,.07/n)) return 4*n+"分";
        if(Math.abs(span-2)<=tolerance) return "2分";
        if(Math.abs(span-4)<=tolerance) return "全音符";
        return String.format(Locale.ROOT,"%.2f 拍",span);
    }
    static Chart parse(byte[] data,boolean replayClock) throws IOException {
        Chart chart = new Chart();
        chart.replayClock=replayClock;
        chart.decode(data);
        chart.finish();
        return chart;
    }
    void decode(byte[] data) throws IOException {
        if (data.length>LIMIT) throw new TooLarge();
        try (BufferedReader r=new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(data), StandardCharsets.UTF_8))) {
            r.mark(1);
            if (r.read()!=0xfeff) r.reset();
            int c;
            do {r.mark(1); c=r.read();} while (Character.isWhitespace(c));
            r.reset();
            if(c=='{') mc(new JsonReader(r)); else osu(r);
        }
        require(notes>0 && keys>=1 && keys<=18,"仅支持 1–18K 有效谱面");
    }
    static void require(boolean ok,String message) throws IOException {
        if(!ok) throw new IOException(message);
    }
    static double number(String s) {
        double n=Double.parseDouble(s);
        if(!Double.isFinite(n)) throw new NumberFormatException();
        return n;
    }
    static int ms(double t) throws IOException {
        require(Double.isFinite(t) && Math.abs(t)<86400000,"无效时间轴");
        return (int)t;
    }
    void note(int col,int start,int end) throws IOException {
        require(notes<60000,"超过 60000 个音符上限");
        require(col>=0 && col<keys && end>=start,"音符列或时间无效");
        int mask=rows.getOrDefault(start,0);
        require((mask & (1<<col))==0,"同列音符重叠");
        rows.put(start,mask | (1<<col));
        objects.add(new Rework.Note(col,start,end>start?end:-1,end>start));
        if (end>start) { holds++; rows.putIfAbsent(end,0); }
        notes++;
    }
    void osu(BufferedReader r) throws IOException {
        boolean mania=false;
        osuMotion=true;
        String section="",line;
        while((line=r.readLine())!=null) {
            line=line.trim();
            if(line.isEmpty() || line.startsWith("//")) continue;
            if(line.startsWith("[")) { section=line.toLowerCase(Locale.ROOT); continue; }
            if(section.equals("[timingpoints]")) {
                String[] f=line.split(",",9);
                if(f.length>=7 && f[6].trim().equals("0")) {
                    double inherited=number(f[1]);
                    if(inherited<0 && scroll.size()<20000) scroll.put(number(f[0]),inherited);
                    continue;
                }
                double len=number(f[1]);
                require(len>0 && tempo.size()<20000,"节拍无效");
                tempo.put(number(f[0]),60000/len);
            } else if(section.equals("[hitobjects]")) {
                require(mania && keys>=1 && keys<=18,"仅支持 osu!mania");
                String[] f=line.split(",",7);
                int type=Integer.parseInt(f[3].trim()), t=ms(number(f[2]));
                if((type&129)==0) continue;
                int col=Math.max(0,Math.min(keys-1,(int)(number(f[0])*keys/512)));
                note(col,t,(type&128)!=0?ms(number(f[5].split(":",2)[0])):t);
            } else {
                int i=line.indexOf(':');
                if(i<0) continue;
                String k=line.substring(0,i).trim(), v=line.substring(i+1).trim();
                if(section.equals("[general]") && k.equals("Mode")) mania=v.equals("3");
                if(section.equals("[general]") && k.equalsIgnoreCase("AudioFilename")) audioName=v;
                if(section.equals("[difficulty]") && k.equals("CircleSize")) keys=(int)number(v);
                if(section.equals("[difficulty]") && k.equals("OverallDifficulty")) od=number(v);
                if(section.equals("[metadata]")) {
                    if(k.equals("Creator")) creator=v;
                    if(k.equals("Version")) version=v;
                    if(k.equals("TitleUnicode") && !v.isEmpty() || k.equals("Title") && title.isEmpty()) title=v;
                    if(k.equals("ArtistUnicode") && !v.isEmpty() || k.equals("Artist") && artist.isEmpty()) artist=v;
                }
            }
        }
    }
    private static class Event {
        double beat=Double.NaN, end=Double.NaN, bpm, offset, scroll=Double.NaN;
        String sound;
        int col=-1,type;
    }
    static double beat(JsonReader r) throws IOException {
        r.beginArray();
        double a=r.nextDouble(), b=r.nextDouble(), d=r.nextDouble();
        r.endArray();
        require(d>0 && Double.isFinite(a+b/d),"无效 beat");
        return a+b/d;
    }
    static void events(JsonReader r,List<Event> list,int max) throws IOException {
        r.beginArray();
        while(r.hasNext()) {
            require(list.size()<max,"谱面事件过多");
            Event e=new Event();
            r.beginObject();
            while(r.hasNext()) switch(r.nextName()) {
                case "beat": e.beat=beat(r); break;
                case "endbeat": e.end=beat(r); break;
                case "type": e.type=r.nextInt(); break;
                case "column": e.col=r.nextInt(); break;
                case "scroll":
                    if(r.peek().name().equals("NUMBER")) e.scroll=r.nextDouble(); else r.skipValue();
                    break;
                case "bpm": e.bpm=r.nextDouble(); break;
                case "offset": e.offset=r.nextDouble(); break;
                case "sound":
                    if(r.peek().name().equals("STRING")) e.sound=r.nextString();
                    else r.skipValue();
                    break;
                default: r.skipValue();
            }
            r.endObject();
            list.add(e);
        }
        r.endArray();
    }
    void meta(JsonReader r) throws IOException {
        int mode=-1;
        r.beginObject();
        while(r.hasNext()) switch(r.nextName()) {
            case "mode": mode=r.nextInt(); break;
            case "creator": creator=r.nextString(); break;
            case "version": version=r.nextString(); break;
            case "mode_ext":
                r.beginObject();
                while(r.hasNext()) {
                    if(r.nextName().equals("column")) keys=r.nextInt(); else r.skipValue();
                }
                r.endObject(); break;
            case "song":
                r.beginObject();
                while(r.hasNext()) switch(r.nextName()) {
                    case "title": title=r.nextString(); break;
                    case "artist": artist=r.nextString(); break;
                    default: r.skipValue();
                }
                r.endObject(); break;
            default: r.skipValue();
        }
        r.endObject();
        require(mode==0 && keys>=1 && keys<=18,"仅支持 Malody Key 1–18K");
    }
    static double clock(Event e,double beat) {
        return 1000.0*(60.0/e.bpm)*(beat-e.beat)+e.offset;
    }
    private static double exactTime(List<Event> time,double beat) {
        int lo=0, hi=time.size();
        while(hi-lo>1) {
            int m=(lo+hi)>>>1;
            if(time.get(m).beat<=beat) lo=m; else hi=m;
        }
        return clock(time.get(lo),beat);
    }
    static int at(List<Event> time,double beat) throws IOException {
        return ms(exactTime(time,beat));
    }
    void mc(JsonReader r) throws IOException {
        od=8;
        List<Event> time=new ArrayList<>(), items=new ArrayList<>(), effects=new ArrayList<>();
        r.beginObject();
        while(r.hasNext()) switch(r.nextName()) {
            case "meta": meta(r); break;
            case "time": events(r,time,20000); break;
            case "effect": if(r.peek().name().equals("BEGIN_ARRAY")) events(r,effects,20000); else r.skipValue(); break;
            case "note": events(r,items,65000); break;
            default: r.skipValue();
        }
        r.endObject();
        require(!time.isEmpty() && keys>0,"缺少节拍或元数据");
        double offset=0;
        if(!replayClock) for(Event n:items) if(n.type!=0) {offset=-n.offset; break;}
        Event prev=null;
        for(Event t:time) {
            require(t.bpm>0 && Double.isFinite(t.beat) && (prev==null || prev.beat<=t.beat),"节拍线无效");
            t.offset=prev==null?offset:clock(prev,t.beat);
            tempo.put((double)ms(t.offset),t.bpm);
            if(replayClock) tempoPoint(t.offset,60000/t.bpm,t.beat);
            prev=t;
        }
        for(Event e:effects) if(Double.isFinite(e.beat) && Double.isFinite(e.scroll)){
            double when=at(time,e.beat);
            scroll.put(when,-Math.min(1e308,100/Math.abs(e.scroll)));
            motion.put(when,e.scroll);
        }
        if(replayClock) for(Event n:items) if(n.type==1 && n.sound!=null && !n.sound.isEmpty()) {
            double start=(Double.isFinite(n.beat)?at(time,n.beat):0)+n.offset;
            if(Math.abs(start)<86400000) {audioName=n.sound;audioStart=(int)Math.round(start);}
            break;
        }
        // PC conversion moves a colliding LN tail back to the first free millisecond.
        HashSet<Long> starts=new HashSet<>();
        for(Event n:items) if(n.type==0) {
            require(n.col>=0 && n.col<keys,"无效轨道");
            starts.add((long)at(time,n.beat)*32+n.col);
        }
        for(Event n:items) if(n.type==0) {
            double head=exactTime(time,n.beat);
            int t=ms(head), end=t;
            if(replayClock) {
                long rounded=Math.round(head);
                if(rounded>t) roundedUp.set(notes);
                if(rounded<t) roundedDown.set(notes);
            }
            if(!Double.isNaN(n.end)) {
                require(n.end>n.beat,"无效长条");
                end=at(time,n.end);
                while(end>t && starts.contains((long)end*32+n.col)) end--;
            }
            note(n.col,t,end);
        }
    }
    void finish() {
        first=rows.firstKey(); last=rows.lastKey();
        if(replayClock && beats.isEmpty()) {
            for(Map.Entry<Double,Double> e:tempo.entrySet()) {
                double len=60000/e.getValue();
                if(Double.isFinite(len) && len>0)
                    beats.add(new Beat(e.getKey(),len,0,beats.isEmpty()?null:beats.get(beats.size()-1)));
            }
        }
        if(!tempo.isEmpty()) {
            Map.Entry<Double,Double> active=tempo.floorEntry((double)first);
            double bpm=(active==null?tempo.firstEntry():active).getValue(), from=first;
            Map<Double,Double> weights=new LinkedHashMap<>();
            for(Map.Entry<Double,Double> e:tempo.entrySet()) {
                if(e.getKey()<=first || e.getKey()>=last) continue;
                weights.put(bpm, weights.getOrDefault(bpm,0.)+e.getKey()-from);
                bpm=e.getValue(); from=e.getKey();
            }
            weights.put(bpm,weights.getOrDefault(bpm,0.)+last-from);
            low=Collections.min(weights.keySet()); high=Collections.max(weights.keySet());
            dominant=Collections.max(weights.entrySet(),Map.Entry.comparingByValue()).getKey();
        }
        heads=new int[notes];
        int i=0;
        for(Map.Entry<Integer,Integer> row:rows.entrySet()) {
            int count=Integer.bitCount(row.getValue());
            int t=row.getKey()-first;
            for(int j=0;j<count;j++) heads[i++]=t;
        }
        rows.clear();
    }
    int peak(double rate) {
        int peak=0;
        for(int i=0,j=0;i<heads.length;i++) {
            while(heads[i]-heads[j]>=1000*rate) j++;
            peak=Math.max(peak,i-j+1);
        }
        return peak;
    }
}
