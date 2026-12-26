package app.keyscope.rhythm;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Worker-only estimates. Never feed chart text to the JS compiler. */
final class Analyser {
    private static volatile RatingStore disk;
    // Send only the keyword; the adapter never needs the original title.
    static String vibroText(String text){
        if(text==null) return "";
        String lower=text.toLowerCase(Locale.ROOT);
        return lower.contains("vibro") || lower.contains("virbo")?"vibro":"";
    }
    static void storage(java.io.File dir){
        if(dir!=null && disk==null) disk=new RatingStore(dir);
    }
    private static final ThreadLocal<BooleanSupplier> cancelled=new ThreadLocal<>();
    // Also polled by the JS interrupt handler, including during long estimates.
    private static boolean obsolete(){
        BooleanSupplier test=cancelled.get();
        return test!=null && test.getAsBoolean();
    }
    private static native String run(String text,String model,double rate,String features,boolean patterns);
    private static final class Engine {
        static { System.loadLibrary("analysis"); }
        static void ensureLoaded(){}
    }
    // Keep small results after Library evicts the corresponding note arrays.
    private static <K,V> Map<K,V> lru(int capacity) {
        return new LinkedHashMap<K,V>(16,.75f,true) {
            protected boolean removeEldestEntry(Map.Entry<K,V> e){return size()>capacity;}
        };
    }
    private static final Map<String,Cache> results=lru(200);
    private static final Map<String,Map<String,LiveSections>> recentLive=lru(8);
    private static synchronized Map<String,LiveSections> sections(Chart c) {
        if(c.contentId==null) return bucket(c).live;
        return recentLive.computeIfAbsent(c.contentId,k->lru(4));
    }
    private static final Map<Chart,Cache> transientResults=new WeakHashMap<>();
    private static synchronized Cache bucket(Chart c) {
        if(c.contentId==null) return transientResults.computeIfAbsent(c,k->new Cache());
        return results.computeIfAbsent(c.contentId,k->new Cache());
    }
    // Never acquire a native calculation's lock on the UI thread.
    static Rating ready(String contentId,double rate,int id,boolean window,boolean composition,boolean patterns) {
        if(contentId==null) return null;
        Cache cache;
        synchronized(Analyser.class){cache=results.get(contentId);}
        if(cache==null) return null;
        Rating r=cache.scores.get(id+"/"+rate+"/"+window+"/"+composition);
        return r!=null && (!patterns || !r.patterns.isEmpty())?r:null;
    }
    private static final class Cache {
        final Map<String,Rating> scores=Collections.synchronizedMap(lru(32));
        final Map<String,String> baselines=lru(6);
        final Map<Double,float[]> profiles=lru(6);
        final Map<Double,Mixed> mixed=lru(6);
        final Map<String,LiveSections> live=lru(4);
        String patterns;
        boolean sv;
        final Map<Double,float[]> msd=lru(6);
    }
    // Emit only validated numeric fields. Malody charts are already converted to milliseconds.
    static String chartText(Chart c,int shift) {
        StringBuilder b=new StringBuilder(c.notes*30+300);
        b.append("osu file format v14\n\n[General]\nMode: 3\n\n[Difficulty]\nCircleSize:")
                .append(c.keys).append("\nOverallDifficulty:").append(c.od<0?8:c.od)
                .append("\n\n[TimingPoints]\n");
        if(c.tempo.isEmpty()) b.append("0,500,4,2,1,100,1,0\n");
        TreeSet<Double> times=new TreeSet<>(c.tempo.keySet());
        times.addAll(c.scroll.keySet());
        for(double t:times){
            Double bpm=c.tempo.get(t), inherited=c.scroll.get(t);
            if(bpm!=null) b.append(t+shift).append(',').append(60000/bpm).append(",4,2,1,100,1,0\n");
            if(inherited!=null) b.append(t+shift).append(',').append(inherited).append(",4,2,1,100,0,0\n");
        }
        b.append("\n[HitObjects]\n");
        List<Rework.Note> notes=new ArrayList<>(c.objects);
        notes.sort(Comparator.comparingInt(n->n.h));
        for(Rework.Note n:notes){
            b.append((2*n.k+1)*256/c.keys).append(",192,").append(n.h+shift);
            if(n.hold) b.append(",128,0,").append(n.t+shift).append(":0:0:0:0:\n");
            else b.append(",1,0,0:0:0:0:\n");
        }
        return b.toString();
    }
    // The live estimator is independent of the selected full-map algorithm.
    // Run only for play, replay or a linked selection, never for candidate lists.
    static LiveSections live(Chart c,double rate,int flags) {
        String key=rate+"/"+flags;
        Map<String,LiveSections> saved=sections(c);
        synchronized(saved){
            LiveSections prior=saved.get(key);
            if(prior!=null) return prior;
            Engine.ensureLoaded();
            int shift=Math.max(0,-c.first);
            String features="{\"fixed\":"+((flags&Options.FIXED_WINDOW)!=0)+",\"vibro\":"+((flags&Options.NO_LIVE_VIBRO)==0)+"}";
            String result=run(chartText(c,shift),"#live",rate,features,false);
            if(result==null || result.isEmpty()) throw new IllegalStateException("分段计算不可用");
            LiveSections live=new LiveSections(result,shift);
            saved.put(key,live);
            return live;
        }
    }
    static Rating compute(Chart c,double rate,int id,boolean patterns,boolean window) {
        return compute(c,rate,id,patterns,window,false);
    }
    static Rating compute(Chart c,double rate,int id,boolean patterns,boolean window,boolean composition) {
        return evaluate(c,rate,id,patterns,window,composition,false,true);
    }
    // The menu never needs a graph, patterns or LN percentages. If detection
    // is disabled a cheaper result must not leak into a later Vibro-enabled run.
    static Rating candidate(Chart c,double rate,int id,boolean window,boolean detect,BooleanSupplier stop){
        if(stop.getAsBoolean()) return null;
        Rating hit=summary(c.contentId,rate,id,window,detect);
        if(hit!=null) return hit;
        cancelled.set(stop);
        try {return evaluate(c,rate,id,false,window,false,true,detect);}
        finally {cancelled.remove();}
    }
    static Rating summary(String hash,double rate,int id,boolean window,boolean detect){
        Rating r=ready(hash,rate,id,window,false,false);
        if(r==null && window) r=ready(hash,rate,id,true,true,false);
        if(r==null && !detect && hash!=null){
            Cache cache;
            synchronized(Analyser.class){cache=results.get(hash);}
            if(cache!=null) r=cache.scores.get(id+"/"+rate+"/"+window+"/false/noVibro");
        }
        return r;
    }
    static Rating saved(String hash,double rate,int id,boolean window,boolean detect){
        if(disk==null || hash==null) return null;
        String key=id+"/"+rate+"/"+window+"/false";
        Rating r=disk.get(hash,key);
        if(r==null && window) r=disk.get(hash,id+"/"+rate+"/true/true");
        return r==null && !detect?disk.get(hash,key+"/noVibro"):r;
    }
    private static void save(Cache cache,Chart c,String key,Rating value){
        cache.scores.put(key,value);
        if(disk!=null && c.contentId!=null) disk.put(c.contentId,key,value);
    }
    private static Rating evaluate(Chart c,double rate,int id,boolean patterns,boolean window,boolean composition,
                                   boolean menu,boolean detect) {
        String name=Rating.MODELS[id];
        Cache cache=bucket(c);
        String config=rate+"/"+window+"/"+composition;
        String suffix=menu && !detect?"/noVibro":"";
        String key=id+"/"+config+suffix;
        synchronized(cache){
            if(obsolete()) return null;
            Rating old=cache.scores.get(key);
            if(old==null && disk!=null && c.contentId!=null){
                old=disk.get(c.contentId,key);
                if(old!=null){
                    cache.scores.put(key,old);
                    if(old.curve!=null) cache.profiles.put(rate,old.curve);
                    if(!old.patterns.isEmpty()){cache.patterns=old.patterns;cache.sv=old.sv;}
                }
            }
            if(old!=null && (menu || old.curve!=null) && (!patterns || !old.patterns.isEmpty())) return old;
            boolean wrongKeys=(id>=2 && id<=6 && c.keys!=4) || (id>=7 && c.keys!=7);
            String use=wrongKeys?"Sunny":name;
            long start=System.nanoTime();
            try {
                Engine.ensureLoaded();
                float[] curve=cache.profiles.get(rate);
                // Defer graph smoothing until a card opens. Keep the actual
                // estimator output intact, even if graph generation fails.
                if(old!=null) {
                    if(old.curve!=null) curve=old.curve;
                    if(curve==null){
                        String details=run(chartText(c,0),"#profile",rate,"{}",patterns && cache.patterns==null);
                        if(details==null) return old;
                        String[] fields=details.split("\t",-1);
                        curve=parseCurve(fields[0]);cache.profiles.put(rate,curve);
                        if(!fields[1].isEmpty()){cache.patterns=fields[1];cache.sv=fields[2].equals("1");}
                    } else if(patterns && cache.patterns==null) {
                        String details=run(chartText(c,0),"#patterns",1,"{}",false);
                        if(details==null) return old;
                        String[] fields=details.split("\t",-1);
                        cache.patterns=fields[0];cache.sv=fields[1].equals("1");
                    }
                    Rating enriched=new Rating(old.star,old.rank,old.model,cache.patterns==null?"":cache.patterns);
                    enriched.numeric=old.numeric;enriched.lnStar=old.lnStar;enriched.curve=curve;
                    enriched.composition=old.composition;enriched.vibro=old.vibro;enriched.sv=cache.sv;
                    save(cache,c,key,enriched);
                    return enriched;
                }
                String prior=cache.baselines.get(config);
                StringBuilder input=new StringBuilder("{\"cache\":true,\"windowLN\":").append(window);
                if(!menu && curve==null) prior=null;
                if(prior!=null) input.append(",\"reuse\":").append(prior);
                input.append(",\"menu\":").append(menu);
                // Azusa uses the regular Daniel reference but a special HO
                // Sunny reference. Only supply Daniel, without rounding.
                if(id==2 && c.keys==4){
                    Rating dan=cache.scores.get("4/"+config+suffix);
                    if(dan!=null && dan.model.equals("Daniel") && Double.isFinite(dan.numeric))
                        input.append(",\"daniel\":{\"star\":").append(dan.star)
                             .append(",\"numericDifficulty\":").append(dan.numeric).append('}');
                }
                input.append(",\"composition\":").append(composition);
                String title=vibroText(c.title),version=vibroText(c.version);
                if(!title.isEmpty() || !version.isEmpty())
                    input.append(",\"meta\":{\"Title\":\"").append(title)
                         .append("\",\"Version\":\"").append(version).append("\"}");
                if(c.keys>=4 && c.keys<=10) {
                    boolean comp=c.keys==4 && (id==1 || id==5);
                    // Use head times only, just as Mixed.Rows does. The last LN
                    // tail must not push a short chart over the marathon threshold.
                    double seconds=c.keys==4?(c.heads[c.heads.length-1]-(double)c.heads[0])/1000.:0;
                    float[] values=cache.msd.get(rate);
                    if(comp){
                        Mixed m=cache.mixed.get(rate);
                        if(m==null || (id==5 && !Double.isFinite(m.comp) && m.msd!=null)){
                            m=new Mixed(new Mixed.Rows(c),rate,c.rework(rate),id==5,c.keys,values);
                            cache.mixed.put(rate,m);
                        }
                        values=m.msd;seconds=m.seconds;
                        if(Double.isFinite(m.compRaw)) input.append(",\"comp\":").append(m.compRaw);
                        else if(id==5) use="Sunny";
                    } else if(values==null && (detect || (c.keys==4 && seconds>300))){
                        values=Mixed.ratings(new Mixed.Rows(c),rate,c.keys);
                    }
                    if(values!=null){
                        cache.msd.put(rate,values);
                        input.append(",\"msd\":").append(Arrays.toString(values));
                        if(c.keys==4) input.append(",\"seconds\":").append(seconds);
                    }
                }
                if(obsolete()) return null;
                String output=run(chartText(c,0),use,rate,input.append('}').toString(),patterns && cache.patterns==null);
                if(obsolete()) return null;
                if(output==null) throw new IllegalStateException();
                String[] parts=output.split("\u001e",-1);
                if(parts.length!=3) throw new IllegalStateException();
                Rating value=decode(parts[0],name,id,cache,curve);
                if(value.curve!=null) cache.profiles.put(rate,value.curve);
                if(prior==null && !parts[1].isEmpty()) cache.baselines.put(config,parts[1]);
                if(id!=0) {
                    String sunny="0/"+config+suffix;
                    if(!cache.scores.containsKey(sunny)){
                        Rating priorSunny=disk!=null?disk.get(c.contentId,sunny):null;
                        if(priorSunny!=null) cache.scores.put(sunny,priorSunny);
                        else save(cache,c,sunny,decode(parts[2].isEmpty()?parts[0]:parts[2],"Sunny",0,cache,value.curve));
                    }
                }
                save(cache,c,key,value);
                android.util.Log.i("InsightCard","MMA "+value.model+" "+(System.nanoTime()-start)/1000000+" ms");
                return value;
            } catch(LinkageError | RuntimeException failure) {
                android.util.Log.w("InsightCard","MMA unavailable "+failure.getClass().getSimpleName());
                if(old!=null) return old;
                double star=c.rework(rate);
                return new Rating(star,SunnyRanks.rank(c.keys,c.holds/(double)c.notes,star),
                        "Sunny · 兼容估算","键型分析暂不可用");
            }
        }
    }
    // An estimator or pattern pass can time out even when the Sunny graph fits.
    // Retry only the full-chart profile, never the model or candidate list.
    static float[] profile(Chart chart,double rate) {
        Cache cache=bucket(chart);
        synchronized(cache) {
            float[] hit=cache.profiles.get(rate);
            if(hit!=null) return hit;
            try {
                Engine.ensureLoaded();
                String result=run(chartText(chart,0),"#profile",rate,"{}",false);
                if(result!=null) {
                    float[] points=parseCurve(result.split("\t",-1)[0]);
                    cache.profiles.put(rate,points);
                    return points;
                }
            } catch(LinkageError | RuntimeException ignored) {}
            android.util.Log.w("InsightCard","Full chart profile unavailable, notes="+chart.notes+" rate="+rate);
            return null;
        }
    }
    private static Rating decode(String output,String name,int id,Cache cache,float[] curve) {
        String[] result=output.split("\t",-1);
        double star=Double.parseDouble(result[0]);
        if(!Double.isFinite(star) || star<0) throw new IllegalArgumentException();
        if(!result[3].isEmpty()) {cache.patterns=result[3];cache.sv=result[9].equals("1");}
        String model=name.equals(result[2])?name:name+(id==1?" · ":" → ")+result[2];
        Rating value=new Rating(star,result[1].replace("Unknown difficulty","暂无段位"),model,
                cache.patterns==null?"":cache.patterns);
        value.numeric=Double.parseDouble(result[4]);
        value.lnStar=Double.parseDouble(result[6]);
        value.composition=result[7];
        value.vibro=result[8].equals("1");
        value.sv=cache.sv;
        value.curve=curve!=null?curve:result[5].isEmpty()?null:parseCurve(result[5]);
        return value;
    }
    private static float[] parseCurve(String text){
        String[] points=text.split(",");
        float[] values=new float[points.length];
        for(int i=0;i<points.length;i++) values[i]=Float.parseFloat(points[i]);
        return values;
    }
}
