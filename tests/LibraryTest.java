package app.keyscope.rhythm;

import android.os.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.BooleanSupplier;

class Analyser {
    static final java.util.concurrent.CountDownLatch started=new java.util.concurrent.CountDownLatch(1);
    static final java.util.concurrent.CountDownLatch release=new java.util.concurrent.CountDownLatch(1);
    static Rating summary(String contentId,double speed,int algorithm,boolean window,boolean detect){return null;}
    static Rating saved(String hash,double speed,int algorithm,boolean window,boolean detect){return null;}
    static int calls;
    static volatile BooleanSupplier inFlight;
    static Rating candidate(Chart c,double speed,int algorithm,boolean window,boolean detect,BooleanSupplier stop){
        calls++;
        if(c.version.startsWith("slow/") && algorithm==1){
            inFlight=stop;
            started.countDown();
            try {release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();}
        }
        return Rating.compute(c,speed,algorithm);
    }
}
class Panel {
    int model=1;
    boolean savedSort,savedDesc,byModel,desc;
    void saveSort(boolean method,boolean reversed){savedSort=method;savedDesc=reversed;}
    int activeModel(){return model;}
    void menuProgress(double speed,int done,int total){}
    boolean windowLn(){return false;}
    boolean detectVibro(){return true;}
    static final double[] RATES={1};
    int rate,scans;
    final CardState state=new CardState();
    final Panel live=this;
    final List<Difficulty> menu=new ArrayList<>();
    Chart chart;
    String label;
    double speed(){return 1;}
    void detailShown(){}
    void detailClosed(){}
    void pick(){}
    void menuReady(double speed){}
    void menuHeader(int count,boolean stars,boolean desc,boolean computing,double speed){
        byModel=stars;this.desc=desc;message("menu","");
    }
    void status(String s){if(s.isEmpty() || s.equals("谱库扫描未完成")) scans++;}
    int readerStatus,matched;
    void selectionStatus(String status,String detail){
        readerStatus=GameSupport.selection(status);
        if(readerStatus==GameSupport.MATCHED) matched++;
    }
    void pending(){message("","");}
    void backButton(){}
    void recheck(){}
    void message(String title,String body){chart=null;menu.clear();marked=null;label=title+body;}
    void show(Chart c,String source){chart=c;label=source;}
    static String fmt(String format,Object... args){return String.format(Locale.ROOT,format,args);}
    File marked;
    void markCandidate(android.widget.TextView row,Difficulty d,boolean current){
        if(current)marked=d.file;
        else if(d.file.equals(marked))marked=null;
    }
    android.widget.TextView candidate(Difficulty d,boolean current){
        menu.add(d);
        android.widget.TextView row=new android.widget.TextView();
        markCandidate(row,d,current);
        return row;
    }
}

public class LibraryTest {
    static Panel panel=new Panel();
    static void await(BooleanSupplier condition) throws Exception {
        long end=System.currentTimeMillis()+3000;
        while(!condition.getAsBoolean()) {
            if(System.currentTimeMillis()>end) throw new AssertionError("Timed out at "+panel.label);
            Runnable r=Handler.tasks.poll();
            if(r!=null) r.run(); else Thread.sleep(2);
        }
    }
    static void open(File file) {
        FileObserver.active.get(file.getParent()).onEvent(FileObserver.OPEN,file.getName());
    }
    static File create(Path root,String name,int duration) throws Exception {
        Path f=root.resolve("chart/"+name+".osu");
        Files.createDirectories(f.getParent());
        Files.writeString(f,"[General]\nMode:3\n[Metadata]\nVersion:"+name+
                "\n[Difficulty]\nCircleSize:4\n[HitObjects]\n32,0,0,1,0\n32,0,"+duration+",1,0");
        return f.toFile();
    }
    public static void main(String[] args) throws Exception {
        Path dir=Paths.get(args[0]);
        File a=create(dir,"a/hard",1000),b=create(dir,"a/easy",3000),c=create(dir,"b/only",2000);
        File fastPick=null;
        for(int i=0;i<20;i++){
            fastPick=create(dir,"slow/"+i,2100+i);
            Files.writeString(fastPick.toPath(),"\n96,0,500,1,0\n160,0,1000,1,0",StandardOpenOption.APPEND);
        }
        Library lib=new Library(panel,dir.toFile());
        try {
            lib.resume();
            await(()->panel.scans==1);
            open(a);
            await(()->Handler.tasks.isEmpty());
            lib.scene(CardState.Scene.SELECTION);
            open(b);
            await(()->Handler.tasks.isEmpty());
            lib.selected("\nclosed");
            if(panel.chart!=null || lib.hasGroup()) throw new AssertionError("autoplay");
            lib.selected("\n!chart member");
            if(panel.readerStatus!=GameSupport.NO_SELECTION || panel.matched!=0)
                throw new AssertionError("incompatible selection reported as matched");
            lib.selected("a/hard.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("a/hard"));
            Chart retained=panel.chart;
            int scans=panel.scans;
            lib.suspend();
            open(b);
            await(()->Handler.tasks.isEmpty());
            lib.resumeExisting();
            lib.selected("a/hard.osu");
            await(()->Handler.tasks.isEmpty());
            if(panel.chart!=retained || panel.scans!=scans) throw new AssertionError("warm resume reloaded chart");
            System.out.println("PASS: warm resume retains selected chart and skips scan");
            lib.selected("a/hard.osu");
            if(panel.matched!=1) throw new AssertionError("match status missing or sent on every poll");
            panel.model=3;
            lib.back();
            lib.selected("a/hard.osu");
            await(()->panel.menu.size()==2);
            if(!a.equals(panel.marked))throw new AssertionError("current chart missing");
            if(Analyser.calls!=0 || panel.menu.stream().anyMatch(d->d.label().contains("计算中")))
                throw new AssertionError("NPS must not run candidate estimates");
            if(panel.byModel || panel.desc) throw new AssertionError("first menu must use ascending NPS");
            lib.sortBy(false);
            if(!panel.menu.get(0).file.equals(b)) throw new AssertionError("NPS order");
            lib.reverse();
            if(!panel.menu.get(0).file.equals(a)) throw new AssertionError("descending");
            lib.sortBy(true);
            if(!panel.savedSort || !panel.savedDesc) throw new AssertionError("sort changes lost");
            lib.restoreSort(false,false);
            lib.restoreSort(panel.savedSort,panel.savedDesc);
            lib.back();
            if(!a.equals(panel.marked))throw new AssertionError("current chart lost on sort");
            if(!panel.byModel || !panel.desc) throw new AssertionError("sort not restored on return");
            lib.reverse();
            lib.sortBy(false);
            lib.load(b,true);
            lib.selected("a/hard.osu");
            await(()->panel.chart!=null && panel.label.equals("手动锁定"));
            lib.follow();
            lib.refresh();
            lib.refresh();
            await(()->panel.scans==2 && panel.chart!=null && panel.chart.version.equals("a/hard"));
            lib.selected("a/easy.osu");
            lib.scene(CardState.Scene.PLAY);
            lib.scene(CardState.Scene.HOME);
            lib.scene(CardState.Scene.SELECTION);
            lib.selected("b/only.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("b/only"));
            lib.selected("\nclosed");
            await(()->Handler.tasks.isEmpty());
            lib.selected("\nvisible");
            open(a);open(b);
            lib.refresh();
            await(()->panel.scans==3 && panel.menu.size()==2);
            lib.load(a,true);
            lib.follow();
            await(()->panel.menu.size()==2);
            lib.load(a,true);
            lib.back();
            await(()->panel.menu.size()==2);
            lib.load(b,true);
            lib.selected("\nclosed");
            open(a);
            await(()->Handler.tasks.isEmpty());
            if(panel.chart!=null || lib.hasGroup()) throw new AssertionError("stale lock / autoplay");
            lib.selected("b/only.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("b/only"));
            lib.selected("\nclosed");
            lib.selected("\nvisible");
            open(c);
            await(()->panel.chart!=null && panel.chart.version.equals("b/only"));
            lib.stop();
            lib.resume();
            await(()->panel.scans==4);
            lib.scene(CardState.Scene.SELECTION);
            lib.selected("\nclosed");
            if(panel.chart!=null || lib.hasGroup()) throw new AssertionError("stale after resume");
            lib.selected("a/easy.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("a/easy"));
            // Editors can preserve both file size and timestamp when replacing a chart.
            for(int event:new int[]{FileObserver.CLOSE_WRITE,FileObserver.MOVED_TO}){
                Chart originalChart=panel.chart;
                int expected=event==FileObserver.CLOSE_WRITE?3210:3000;
                long stamp=b.lastModified(),bytes=b.length();
                create(dir,"a/easy",expected);
                if(!b.setLastModified(stamp) || b.length()!=bytes) throw new AssertionError("editor fixture");
                FileObserver.active.get(b.getParent()).onEvent(event,b.getName());
                await(()->panel.chart!=null && panel.chart!=originalChart && panel.chart.last==expected);
            }
            System.out.println("PASS: editor save and replacement invalidate the same-size same-time automatic selection");
            lib.scene(CardState.Scene.ROOM);
            String ka="@"+ChartMatcher.digest(Files.readAllBytes(a.toPath()))+"/0000000123";
            String kb="@"+ChartMatcher.digest(Files.readAllBytes(b.toPath()))+"/0000000123";
            lib.selected(ka);
            lib.selected("?"+kb.substring(1));
            if(panel.chart!=null || !panel.label.contains("等待下载")) throw new AssertionError("room missing");
            if(panel.readerStatus!=GameSupport.DOWNLOAD) throw new AssertionError("room download status");
            lib.selected(kb);
            await(()->panel.chart!=null && panel.chart.version.equals("a/easy") && panel.label.equals("多人选谱"));
            if(panel.readerStatus!=GameSupport.MATCHED) throw new AssertionError("room selection status");
            lib.selected(ka);
            lib.refresh();
            await(()->panel.chart!=null && panel.chart.version.equals("a/hard"));
            lib.selected("\nclosed");
            if(panel.chart!=null) throw new AssertionError("room stale");
            lib.scene(CardState.Scene.SELECTION);
            // A new folder was never watched, and an older song shares its basename.
            create(dir,"fresh/only",4000);
            create(dir,"fresh/alt",4000);
            lib.selected("fresh/only.osu\nfresh\nonly.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("fresh/only"));
            lib.back();
            await(()->panel.menu.size()==2);
            lib.selected("fresh/alt.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("fresh/alt"));
            int before=panel.scans;
            lib.selected("later/hard.osu");
            await(()->panel.scans>before);
            if(panel.chart!=null) throw new AssertionError("wrong chart while downloading");
            create(dir,"later/hard",5000);
            FileObserver.active.get(dir.resolve("chart").toString()).onEvent(FileObserver.MOVED_TO,"later");
            await(()->panel.chart!=null && panel.chart.version.equals("later/hard"));
            // Scanning the missing path must not restore it after a song change.
            int scanned=panel.scans;
            lib.selected("absent/other.osu");
            lib.selected("a/easy.osu");
            await(()->panel.scans>scanned && panel.chart!=null && panel.chart.version.equals("a/easy"));
            // Force a full candidate batch to stall. Picking a chart must still run
            // immediately, and a completed stale batch must not repaint the new menu.
            panel.model=1;
            lib.setThreads(2);
            lib.restoreSort(true,false);
            lib.selected("slow/0.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("slow/0"));
            lib.back();
            await(()->Analyser.started.getCount()==0 && panel.menu.size()==20);
            lib.scene(CardState.Scene.PLAY);
            if(!Analyser.inFlight.getAsBoolean()) throw new AssertionError("play must cancel the active estimate");
            lib.scene(CardState.Scene.SELECTION);
            lib.selected("slow/0.osu");
            await(()->panel.chart!=null && panel.chart.version.equals("slow/0"));
            lib.back();
            await(()->panel.menu.size()==20);
            lib.load(fastPick,true);
            await(()->panel.chart!=null && panel.chart.version.equals("slow/19"));
            panel.model=0;
            lib.back();
            Analyser.release.countDown();
            await(()->panel.menu.size()==20 && panel.menu.stream().allMatch(d->d.algorithm==0));
            if(panel.menu.stream().anyMatch(d->!Double.isFinite(d.star)))
                throw new AssertionError("missing score after switching");
            int beforeResume=panel.scans;
            List<Difficulty> complete=new ArrayList<>(panel.menu);
            lib.suspend();
            lib.resumeExisting();
            await(()->Handler.tasks.isEmpty());
            if(!panel.menu.equals(complete) || panel.scans!=beforeResume)
                throw new AssertionError("warm resume replaced candidate list");
            System.out.println("PASS: retain completed candidate list across foreground switch");
            System.out.println("PASS: chart pick bypasses blocked estimators, stale results discarded for 20 difficulties");
            System.out.println("PASS: unobserved download, duplicate names, moved folder, late scan after song switch");
            System.out.println("PASS: Library scan, exact change, back, follow, refresh during OPEN, play/home and resume");
        } finally {lib.close();}
    }
}
