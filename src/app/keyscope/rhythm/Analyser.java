package app.keyscope.rhythm;

import java.util.*;

/** All evaluation runs on the card worker. Never feed chart text to the JS compiler. */
final class Analyser {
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
    private static final class Baseline {
        final String json;
        final float[] curve;
        Baseline(String json,float[] curve){this.json=json;this.curve=curve;}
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
        final Map<String,Baseline> baselines=lru(6);
        final Map<Double,Mixed> mixed=lru(6);
        final Map<String,LiveSections> live=lru(4);
        String patterns;
        boolean sv;
        final Map<Double,float[]> multiKey=lru(6);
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
        String name=Rating.MODELS[id];
        Cache cache=bucket(c);
        String config=rate+"/"+window+"/"+composition;
        String key=id+"/"+config;
        synchronized(cache){
            Rating old=cache.scores.get(key);
            if(old!=null && (!patterns || !old.patterns.isEmpty())) return old;
            boolean wrongKeys=(id>=2 && id<=6 && c.keys!=4) || (id>=7 && c.keys!=7);
            String use=wrongKeys?"Sunny":name;
            long start=System.nanoTime();
            try {
                Engine.ensureLoaded();
                // Add pattern information without re-evaluating the estimator.
                if(old!=null) {
                    if(cache.patterns==null) {
                        String details=run(chartText(c,0),"#patterns",1,"{}",false);
                        if(details==null) return old;
                        String[] fields=details.split("\t",-1);
                        cache.patterns=fields[0];cache.sv=fields[1].equals("1");
                    }
                    Rating enriched=new Rating(old.star,old.rank,old.model,cache.patterns);
                    enriched.numeric=old.numeric;enriched.lnStar=old.lnStar;enriched.curve=old.curve;
                    enriched.composition=old.composition;enriched.vibro=old.vibro;enriched.sv=cache.sv;
                    cache.scores.put(key,enriched);
                    return enriched;
                }
                Baseline prior=cache.baselines.get(config);
                StringBuilder input=new StringBuilder("{\"cache\":true,\"windowLN\":").append(window);
                if(prior!=null) input.append(",\"reuse\":").append(prior.json);
                input.append(",\"composition\":").append(composition);
                // Never concatenate untrusted chart metadata into the feature JSON.
                if((c.title+"\n"+c.version).toLowerCase(Locale.ROOT).contains("vibro"))
                    input.append(",\"meta\":{\"Title\":\"vibro\"}");
                if(c.keys==4) {
                    Mixed m=cache.mixed.computeIfAbsent(rate,k->c.mixed(k));
                    if(id==5 && !Double.isFinite(m.comp) && m.msd!=null) {
                        m=new Mixed(c,rate,c.rework(rate),true);
                        cache.mixed.put(rate,m);
                    }
                    if(m.msd!=null) input.append(",\"msd\":").append(Arrays.toString(m.msd))
                            .append(",\"seconds\":").append(m.seconds);
                    if(Double.isFinite(m.compRaw)) input.append(",\"comp\":").append(m.compRaw);
                    else if(id==5) use="Sunny";
                }
                else if(c.keys>=5 && c.keys<=10) {
                    float[] values=cache.multiKey.computeIfAbsent(rate,k->Mixed.ratings(new Mixed.Rows(c),k,c.keys));
                    if(values!=null) input.append(",\"msd\":").append(Arrays.toString(values));
                }
                String output=run(chartText(c,0),use,rate,input.append('}').toString(),patterns && cache.patterns==null);
                if(output==null) throw new IllegalStateException();
                String[] parts=output.split("\u001e",-1);
                if(parts.length!=3) throw new IllegalStateException();
                Rating value=decode(parts[0],name,id,cache,prior==null?null:prior.curve);
                if(prior==null && !parts[1].isEmpty()) cache.baselines.put(config,new Baseline(parts[1],value.curve));
                if(id!=0) {
                    String sunny="0/"+config;
                    if(!cache.scores.containsKey(sunny))
                        cache.scores.put(sunny,decode(parts[2].isEmpty()?parts[0]:parts[2],"Sunny",0,cache,value.curve));
                }
                cache.scores.put(key,value);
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
        if(curve!=null){value.curve=curve;return value;}
        String[] points=result[5].split(",");
        value.curve=new float[points.length];
        for(int i=0;i<points.length;i++) value.curve[i]=Float.parseFloat(points[i]);
        return value;
    }
}
