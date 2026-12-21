package app.keyscope.rhythm;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class SelectionTest {
    static void check(boolean ok) {if(!ok) throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        File a=new File("alpha/ex1.mc"),b=new File("alpha/ex2.mc"),c=new File("beta/ex1.mc");
        Selection s=new Selection();
        check(s.confirm(a) && !s.confirm(a));
        s.browse(a);
        check(!s.confirm(a) && s.showingMenu && !s.acceptOpen(b));
        s.lock(b);
        check(!s.confirm(a) && s.confirm(b) && !s.showingMenu);
        s.lock(a);
        check(s.acceptOpen(c) && s.confirmed==null);
        s.lock(c);
        check(!s.confirm(c));
        s.reset();
        check(s.confirm(c));
        s.reset();
        check(s.acceptOpen(b) && s.confirm(b));
        System.out.println("PASS: exact selection, return to menu, manual lock, song change and re-entry");
        Chart mc=new Chart(),osu=new Chart();
        mc.decode(Files.readAllBytes(Paths.get("assets/preview.mc")));
        osu.decode(("[General]\nMode:3\n[Metadata]\nVersion:Easy: 4K\n[Difficulty]\nCircleSize:4\n"+
                "[HitObjects]\n32,0,0,1,0\n32,0,4000,128,0,5000:0:0:0:0:").getBytes(StandardCharsets.UTF_8));
        Difficulty m=new Difficulty(a,mc,null),o=new Difficulty(b,osu,null);
        check(m.version.equals(mc.version) && !mc.version.isEmpty());
        check(o.version.equals("Easy: 4K") && o.density==.4);
        List<Difficulty> rows=new ArrayList<>();
        for(int n:new int[]{14,12,13,9}){
            Chart chart=new Chart();chart.keys=4;chart.first=0;chart.last=1000;chart.notes=n;
            rows.add(new Difficulty(a,chart,null));
        }
        rows.sort(Difficulty.ORDER);
        check(rows.get(0).density==9 && rows.get(1).density==12 && rows.get(2).density==13 && rows.get(3).density==14);
        rows.sort(Difficulty.order(false,true));
        check(rows.get(0).density==14 && rows.get(3).density==9);
        System.out.println("PASS: numeric NPS ascending 9,12,13,14 and descending");
        rows.clear();
        for(int i=0;i<12;i++) rows.add(m);
        rows.add(new Difficulty(c,new Chart(),"unreadable"));
        rows.add(o);
        rows.sort(Difficulty.ORDER);
        check(rows.get(0)==o && rows.get(13).file.equals(c));
        m.star=3.1;o.star=7.2;
        rows.sort(Difficulty.order(true,false));
        check(rows.get(0)==m && rows.get(12)==o && rows.get(13).file.equals(c));
        rows.sort(Difficulty.order(true,true));
        check(rows.get(0)==o && rows.get(13).file.equals(c));
        rows.sort(Difficulty.order(false,true));
        check(rows.get(0)==m && rows.get(13).file.equals(c));
        m.algorithm=o.algorithm=3;m.numeric=Double.NaN;m.rank="< Alpha low";o.numeric=11;
        rows.sort(Difficulty.order(true,false));
        check(rows.get(0)==m);
        rows.sort(Difficulty.order(true,true));
        check(rows.get(0)==o && rows.get(13).file.equals(c));
        m.numeric=13;
        m.rank="Gamma mid";o.rank="Alpha mid";
        rows.sort(Difficulty.order(true,false));
        check(rows.get(0)==o && m.label().contains("Gamma mid"));
        rows.sort(Difficulty.order(true,true));
        check(rows.get(0)==m && rows.get(13).file.equals(c));
        try {
            Chart.read(new java.io.ByteArrayInputStream(new byte[Chart.LIMIT+1]));
            throw new AssertionError();
        } catch(Chart.TooLarge e) {check(Chart.problem(e).contains("4 MiB"));}
        System.out.println("PASS: version, NPS including holds, >8 entries, unknown density and size error");
    }
}
