package app.keyscope.rhythm;
import java.nio.file.*;
import java.util.*;
public class Check {
    public static void main(String[] paths) throws Exception {
        for(String path:paths) {
            byte[] data=Files.readAllBytes(Paths.get(path));
            if(path.endsWith(".bad")) {
                try { Chart.parse(data); throw new AssertionError(path); }
                catch(Exception expected) {continue;}
            }
            Chart c=Chart.parse(data);
            // Historical PC baseline only. The card uses the MMA engine.
            for(Rework.Note n:c.objects) {
                c.rows.merge(n.h,1<<n.k,(a,b)->a|b);
                if(n.hold)c.rows.putIfAbsent(n.t,0);
            }
            Patterns.measure(c);
            System.out.printf(Locale.ROOT,"%d %d %d %d %.9f %.9f %.9f %d %d",c.keys,c.notes,c.holds,c.last-c.first,c.low,c.high,c.dominant,c.peak(1),c.peak(1.5));
            for(double v:c.coverage) System.out.printf(Locale.ROOT," %.9f",v);
            for(double rate:new double[]{.8,1,1.2,1.5}) System.out.printf(Locale.ROOT," %.9f",Rework.stars(c,rate));
            if(c.keys==4) for(double r:new double[]{.8,1,1.2,1.5}) {
                double d=c.daniel(r),a=Azusa.numeric(c,r,c.rework(r),d);
                System.out.printf(Locale.ROOT," %.9f %.4f",d,Double.isFinite(a)?3.4+.38*a:-1);
                double ro=c.roxy(r).value;
                System.out.printf(Locale.ROOT," %.4f",Double.isFinite(ro)?3.4+.38*ro:-1);
                System.out.printf(Locale.ROOT," %.4f",Rating.compute(c,r,1).star);
            }
            if(c.keys==4 || c.keys==6 || c.keys==7) {
                double star=Rework.stars(c,1);
                System.out.print("|"+SunnyRanks.rank(c.keys,c.holds/(double)c.notes,star));
            }
            System.out.println();
        }
    }
}
