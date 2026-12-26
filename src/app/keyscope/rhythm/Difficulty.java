package app.keyscope.rhythm;

import java.io.File;
import java.util.*;

/** Keep only menu metadata, never a whole folder's note arrays. */
final class Difficulty {
    final File file;
    final String version,problem,contentId;
    String rank="";
    double numeric=Double.NaN;
    int algorithm=-1;
    boolean fallback,window,detectVibro,waiting;
    final double density;
    double star=Double.NaN;
    String starSource="Sunny";
    double rate;
    final int keys;
    static final Comparator<Difficulty> ORDER=order(false,false);
    private double value(boolean byModel) {
        if(!byModel) return density;
        if(algorithm<=0 || fallback) return star;
        if(rank.startsWith("<")) return -Double.MAX_VALUE;
        if(rank.startsWith(">")) return Double.MAX_VALUE;
        return numeric;
    }
    static Comparator<Difficulty> order(boolean byModel,boolean descending) {
        int sign=descending?-1:1;
        return Comparator.comparingInt((Difficulty d)->!byModel?0:
                !Double.isFinite(d.star)?3:d.fallback?2:!Double.isFinite(d.value(true))?1:0)
            .thenComparingDouble(d->Double.isFinite(d.value(byModel))?sign*d.value(byModel):Double.POSITIVE_INFINITY)
            .thenComparingDouble(d->byModel && Double.isFinite(d.star)?sign*d.star:0)
          .thenComparing(d->d.version,String.CASE_INSENSITIVE_ORDER).thenComparing(d->d.file);
    }

    Difficulty(File file,Chart c,String problem) {
        this.file=file;contentId=c.contentId;
        this.problem=problem;
        keys=c.keys;
        version=c.version.trim().isEmpty()?file.getName():c.version.trim();
        int duration=problem!=null?0:c.rows.isEmpty()?c.last-c.first:c.rows.lastKey()-c.rows.firstKey();
        density=duration>0?c.notes*1000./duration:Double.POSITIVE_INFINITY;
    }
    void apply(Rating rating,int model,double speed,boolean ln,boolean detect) {
        algorithm=model;rate=speed;window=ln;detectVibro=detect;
        star=numeric=Double.NaN;fallback=false;
        if(rating==null){rank="暂无段位";return;}
        if(rating.vibro && detect){rank="VIBRO";return;}
        star=rating.star;numeric=rating.numeric;starSource=rating.starSource();
        rank=rating.rank.isEmpty()?"暂无段位":rating.rank;
        fallback=model!=0 && (rating.model.contains("→ Sunny") || rating.model.startsWith("Sunny"));
    }
    String label() {
        String stats=problem!=null?problem:keys+"K  ·  "+
                (Double.isFinite(density)?String.format(Locale.ROOT,"%.2f NPS",density):"— NPS");
        String rating=Double.isFinite(star)?String.format(Locale.ROOT,"  ·  %s %.3f★",starSource,star):"";
        if(problem!=null || (rank.isEmpty() && !waiting)) return version+"\n"+stats;
        return version+"\n"+stats+rating+"  ·  "+(fallback?"回退 Sunny · ":"")+(rank.isEmpty()?"计算中…":rank);
    }
}
