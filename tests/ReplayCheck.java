package app.keyscope.rhythm;

import java.io.*;
import java.nio.file.*;

public class ReplayCheck {
    private static void checkPacing(){
        if(ReplayFrames.target(0,144.00002f)!=144 || ReplayFrames.target(0,119.9f)!=120 ||
            ReplayFrames.target(0,60)!=60 || ReplayFrames.target(60,144)!=60 ||
            ReplayFrames.target(120,144)!=120) throw new AssertionError("FPS preferences");
        ReplayFrames frames=new ReplayFrames();
        for(int target:new int[]{30,60,90,120,144}){
            for(int screen:new int[]{60,90,120,144}){
                frames.reset(target);
                long origin=600_000_000_000L;
                int count=0;
                for(int i=0;i<screen*10;i++){
                    long sample=origin+Math.round(i*1e9/screen);
                    if(frames.due(sample)) count++;
                    if(frames.due(sample)) throw new AssertionError("same vsync twice");
                }
                int expected=10*Math.min(target,screen);
                if(Math.abs(count-expected)>1)
                    throw new AssertionError(target+" FPS @ "+screen+" Hz: "+count+" vs "+expected);
                if(!frames.due(origin+20_000_000_000L) || frames.due(origin+20_000_100_000L))
                    throw new AssertionError("late frame burst");
            }
        }
    }
    private static void checkTiming() throws Exception {
        Chart c=new Chart();c.keys=4;
        Replay r=new Replay();r.rate=2;
        int[] errors={-33,33,34,-81,82,0};
        for(int i=0;i<errors.length;i++) {
            int h=500+500*i;
            c.note(i%4,h,h);
            if(i==errors.length-1) continue;
            r.actions.add(new Replay.Action(h+errors[i],i%4,true));
            r.actions.add(new Replay.Action(h+errors[i]+50,i%4,false));
        }
        c.finish();
        Rejudge.Detail d=new Rejudge.Detail(c,r,80,true);
        if(!java.util.Arrays.equals(d.grade,new byte[]{0,0,1,1,2,5}) ||
           d.head[0]!=-16.5 || !Double.isNaN(d.head[5]) || d.next(0,5)!=5 ||
           d.next(5,2)!=4 || d.missed[1]!=1 || d.matched[1]!=1 || d.absolute[1]!=16.5)
            throw new AssertionError("mania boundaries and MISS wrap");
        Chart chord=new Chart();chord.keys=4;
        chord.note(0,100,100);chord.note(2,100,100);chord.note(3,200,200);
        chord.finish();
        Rejudge.Detail keys=new Rejudge.Detail(chord,r,85,false);
        if(keys.closest(100)!=0 || keys.closest(101)!=0 || keys.closest(180)!=2)
            throw new AssertionError("chord seek");
    }
    private static void checkMalody() {
        int[][] limits={{65,105,150},{55,95,140},{45,85,130},{37,77,122},{29,69,114},
                        {56,96,130},{46,86,120},{36,76,110},{28,68,102},{20,60,94}};
        int[] values={100,75,40,0};
        for(int i=0;i<10;i++) for(int j=0;j<3;j++) {
            int x=limits[i][j];
            if(Replay.MalodyAcc.weight(i,x-1)!=values[j] ||
               Replay.MalodyAcc.weight(i,x)!=values[j+1]) throw new AssertionError("exclusive window");
        }
        Replay.MalodyAcc m=new Replay.MalodyAcc();
        m.add(50,false,100);
        if(m.percent(2)!=75) throw new AssertionError("Dash chart clock");
        m.add(-50,false,120);
        m.add(54,false,120);
        m.add(131,true,120);
        if(m.count!=4 || m.percent(2)!=62.5) throw new AssertionError("Turbo, boundary or automatic miss");
    }
    private static void checkPause(String[] args) throws Exception {
        byte[] chart=Files.readAllBytes(Paths.get(args[1]));
        Replay expected=new Replay(Files.readAllBytes(Paths.get(args[3])));
        Replay actual=new Replay(Files.readAllBytes(Paths.get(args[0])));
        Chart c=expected.match(chart);
        actual.match(chart);
        if(actual.pauses!=Integer.parseInt(args[4]) || actual.actions.size()!=expected.actions.size()
                || !java.util.Arrays.equals(actual.malody.offsets,expected.malody.offsets)
                || !java.util.Arrays.equals(actual.malody.totals,expected.malody.totals))
            throw new AssertionError("pause changed note count, inputs or Malody ACC");
        for(int i=0;i<actual.actions.size();i++) {
            Replay.Action a=actual.actions.get(i),b=expected.actions.get(i);
            if(a.time!=b.time || a.lane!=b.lane || a.down!=b.down)
                throw new AssertionError("input mismatch at "+i);
        }
        for(boolean tails:new boolean[]{true,false}) {
            Rejudge.Detail a=new Rejudge.Detail(c,actual,90,tails),b=new Rejudge.Detail(c,expected,90,tails);
            if(a.result.score!=b.result.score || !java.util.Arrays.equals(a.grade,b.grade)
                    || !java.util.Arrays.equals(a.release,b.release) || !java.util.Arrays.equals(a.broken,b.broken))
                throw new AssertionError("pause changed OD or LN release");
        }
    }
    public static void main(String[] args) throws Exception {
        if(args.length==3&&args[2].equals("real")){
            Replay r=new Replay(Files.readAllBytes(Paths.get(args[0])));
            Chart c=r.match(Files.readAllBytes(Paths.get(args[1])));
            System.out.println("notes="+c.notes+" judged="+r.malody.count+" pauses="+r.pauses+" acc="+r.acc+" grade="+r.level+" pro="+r.pro);
            for(int k=0;k<10;k++)System.out.print(r.malody.percent(k)+" ");
            System.out.println();
            for(Replay.Action a:r.actions)if(a.time>=17600&&a.time<=17900)
                System.out.println(a.time+" lane="+a.lane+" "+a.down);
            return;
        }
        if(args.length==5 && args[2].equals("pause")) {checkPause(args);return;}
        if(args.length==3 && args[2].equals("countdown")) {
            Replay replay=new Replay(Files.readAllBytes(Paths.get(args[0])));
            Chart chart=replay.match(Files.readAllBytes(Paths.get(args[1])));
            if(replay.pauses!=0 || replay.malody.count!=chart.notes || replay.actions.get(0).time!=-1852)
                throw new AssertionError("touch-only prelude and countdown");
            return;
        }
        checkMalody();
        checkPacing();
        checkTiming();
        String mc="{\"meta\":{\"mode\":0,\"mode_ext\":{\"column\":4}},"+
            "\"time\":[{\"beat\":[0,0,1],\"bpm\":120},{\"beat\":[0,1,2],\"bpm\":240}],"+
            "\"note\":[{\"beat\":[0,0,1],\"column\":0},{\"beat\":[0,3,4],\"column\":1}]}";
        String scroll=mc.replace("\"note\":[","\"effect\":[{\"beat\":[0,0,1],\"scroll\":2},{\"beat\":[0,1,2],\"scroll\":0}],\"note\":[");
        Chart sv=Chart.parse(scroll.getBytes(java.nio.charset.StandardCharsets.UTF_8),true);
        if(sv.scroll.get(0d)!=-50 || sv.scroll.get(250d)!=-1e308) throw new AssertionError("MC scroll");
        String svOsu="osu file format v14\n[General]\nMode:3\n[Difficulty]\nCircleSize:4\n[TimingPoints]\n"+
            "0,500,4,2,1,100,1,0\n0,-50,4,2,1,100,0,0\n4000,-100,4,2,1,100,0,0\n[HitObjects]\n"+
            "64,192,100,1,0,0:0:0:0:\n64,192,200,1,0,0:0:0:0:\n64,192,300,1,0,0:0:0:0:\n64,192,400,1,0,0:0:0:0:";
        Chart svLocal=Chart.parse(svOsu.getBytes(java.nio.charset.StandardCharsets.UTF_8),true);
        if(svLocal.scroll.size()!=2 || svLocal.tempo.size()!=1 || svLocal.section(100,400).scroll.get(100d)!=-50)
            throw new AssertionError("osu SV inheritance");
        Chart timing=Chart.parse(mc.getBytes(java.nio.charset.StandardCharsets.UTF_8),true);
        if(timing.objects.get(1).h!=312 || timing.malodyHead(1)!=313) throw new AssertionError("separate MC clocks");
        String withMusic=mc.replace("\"note\":[","\"note\":[{\"type\":1,\"beat\":[0,0,1],\"sound\":\"song.ogg\",\"offset\":272},");
        Chart bgm=Chart.parse(withMusic.getBytes(java.nio.charset.StandardCharsets.UTF_8),true);
        if(bgm.audioStart!=272 || !"song.ogg".equals(bgm.audioName) || bgm.first!=timing.first)
            throw new AssertionError("audio offset affects chart clock");
        if(!timing.snap(250).equals("8分位") || !timing.snap(312).equals("16分位") ||
            !timing.interval(0,125).equals("16分") || !timing.interval(0,166).equals("12分") ||
            !timing.interval(125,312).equals("8分") || !timing.interval(250,312).equals("16分") ||
            !timing.interval(250,250).isEmpty() || !timing.snap(375).equals("正拍"))
            throw new AssertionError("MC phase, triplets and variable BPM");
        Review.Changes changes=new Review.Changes(new byte[]{0,1,5,3,1},new byte[]{5,1,2,1,2});
        if(changes.better!=2 || changes.worse!=2 || changes.recovered!=1 || changes.lost!=1 ||
            changes.next(0,true)!=4 || changes.next(4,true)!=0 || changes.next(3,false)!=2)
            throw new AssertionError("comparison navigation");
        for(String bad:new String[]{"test.apk","test.mrv.apk","test.mc","test.osu","test.zip",null}) {
            try {ImportFile.check(bad,100,true);throw new AssertionError("extension");}catch(IOException expected){}
        }
        ImportFile.check("TEST.MRV",-1,true);
        ImportFile.check("map.osu",200,false);ImportFile.check("map.MC",300,false);
        try {ImportFile.check("test.mrv",0,true);throw new AssertionError("empty");}catch(IOException expected){}
        ImportFile.check("test.mrv",Replay.LIMIT,true);
        try {ImportFile.check("test.mrv",Replay.LIMIT+1,true);throw new AssertionError("size");}catch(IOException expected){}
        try {ImportFile.check("test.mc",Chart.LIMIT+1,false);throw new AssertionError("chart size");}catch(Chart.TooLarge expected){}
        try {ImportFile.read(new ByteArrayInputStream(new byte[]{80,75,3,4,0}),true,-1);throw new AssertionError("renamed APK");}
        catch(IOException expected){}
        if(!java.util.Arrays.equals(ImportFile.read(Files.newInputStream(Paths.get(args[0])),true,-1),Files.readAllBytes(Paths.get(args[0]))))
            throw new AssertionError("replay import");
        Options o=new Options(null,Options.DEFAULTS);
        if(!o.roomCard()||!o.hud(false)||!o.hud(false,true)||!o.hud(true)||!o.hud(true,true)
            ||o.liveFlags()!=0||Options.LEFT!=12||Options.defaultY(true)!=500||Options.defaultY(false)!=945)
            throw new AssertionError("initial windows");
        for(int flag:new int[]{Options.ENABLED,Options.AUTHORS,Options.GRAPH,Options.PATTERNS,Options.DETAILS,
            Options.WINDOW_LN,Options.LN_COMPOSITION,Options.COMPARE,Options.SLICE})
            if(!o.has(flag))throw new AssertionError("default card flag "+flag);
        if(o.has(Options.PATTERN_SHARE)||o.has(Options.NO_SV)||o.has(Options.NO_VIBRO))
            throw new AssertionError("default card switches");
        for(int mask=0;mask<4;mask++){
            int flags=Options.DEFAULTS|((mask&1)!=0?Options.DISABLE_LIVE_DAN:0)
                    |((mask&2)!=0?Options.DISABLE_REPLAY_DAN:0);
            Options split=new Options(null,Options.migrate(flags,true));
            if(split.hud(false)!=((mask&1)==0) || split.hud(true)!=((mask&2)==0))
                throw new AssertionError("independent HUD switches");
            Options old=new Options(null,Options.migrate(flags&~Options.DISABLE_REPLAY_DAN,false));
            if(old.hud(true)!=old.hud(false)) throw new AssertionError("HUD migration");
        }
        if(new Options(null,0).hud(true) || new Options(null,0).hud(false)) throw new AssertionError("master disabled");
        for(int mask=0;mask<16;mask++){
            int flags=Options.DEFAULTS | ((mask&1)!=0?Options.NO_ROOM_CARD:0) |
                ((mask&2)!=0?Options.NO_ROOM_HUD:0) | ((mask&4)!=0?Options.DISABLE_LIVE_DAN:0) |
                ((mask&8)!=0?Options.DISABLE_REPLAY_DAN:0);
            Options current=new Options(null,Options.migrate(flags,true,true)).withThreads(4);
            if(current.roomCard()!=((mask&1)==0) || current.hud(false,true)!=((mask&2)==0)
                || current.hud(false)!=((mask&4)==0) || current.hud(true,true)!=((mask&8)==0))
                throw new AssertionError("room switches");
        }
        if(new Options(null,Options.migrate(Options.DEFAULTS|Options.DISABLE_LIVE_DAN,true,false)).hud(false,true))
            throw new AssertionError("existing play switch");
        java.util.Set<Integer> seen=new java.util.HashSet<>();
        for(int id:Rating.PICKER) {
            Options saved=new Options(o.withSlot(0,id).order(),Options.DEFAULTS|Options.WINDOW_LN);
            if(!seen.add(id) || saved.slots[0]!=id || Rating.GUIDE[id].isBlank() || !saved.has(Options.WINDOW_LN))
                throw new AssertionError("model settings");
        }
        if(seen.size()!=9) throw new AssertionError("missing estimator");
        if(!Rating.MODELS[Rating.PICKER[0]].equals("Mixed") || !Rating.MODELS[Rating.PICKER[1]].equals("Sunny"))
            throw new AssertionError("picker names");
        if(!o.order().equals("102") || !o.withSlot(0,0).order().equals("012") ||
           !o.withSlot(1,3).order().equals("132") || !new Options("222",0).order().equals("102"))
            throw new AssertionError("slot order");
        Replay r=new Replay(Files.readAllBytes(Paths.get(args[0])));
        LaneAcc meter=new LaneAcc(4);
        r.visitGrades(meter::recorded);
        if(!meter.complete(60)||meter.complete(61)||meter.overall()!=0||
           !java.util.Arrays.equals(meter.stats(0).miss,new int[]{15,15,15,15}))
            throw new AssertionError("result lane counts");
        try {r.match(new byte[0]);throw new AssertionError("mismatch");} catch(IOException expected){}
        Chart c=r.match(Files.readAllBytes(Paths.get(args[1])));
        int before=c.last;
        c.last+=5000;
        r.decode(c); // All heads and releases present, no late frame for a silent tail.
        c.last=before;
        int[] shares=PatternShare.values(new String[]{"RC","A|100","B|100","C|100"},true);
        if(!java.util.Arrays.equals(shares,new int[]{334,333,333}))
            throw new AssertionError("pattern shares must sum to 100.0%");
        if(PatternShare.values(new String[]{"LN","A|100","B|50"},false)[1]!=500)
            throw new AssertionError("relative pattern bars");
        Chart part=c.section(1100,4050);
        LiveSections.Clock clock=new LiveSections.Clock();
        int unknown=LiveSections.NO_TIME;
        if(clock.update(unknown,true,1.5,100)!=0 || clock.update(unknown,true,1.5,200)!=150 ||
                clock.update(1000,true,1.5,300)!=1000 || clock.estimated() ||
                clock.update(1000,false,1.5,400)!=1150 || clock.update(1000,false,1.5,900)!=1150 ||
                clock.update(500,true,1.5,1400)!=500) throw new AssertionError("clock: speed / pause / retry");
        LiveSections.Clock playback=new LiveSections.Clock();
        if(playback.replay(1250,true,1.5,100)!=1250 || playback.replay(1250,true,1.5,320)!=1250 ||
                playback.replay(15000,false,1.5,540)!=15000 || playback.replay(15000,false,1.5,800)!=15000 ||
                playback.replay(3000,true,1.5,1020)!=3000 || playback.estimated() ||
                playback.replay(unknown,true,1.5,1240)!=3330 || !playback.estimated() ||
                playback.replay(0,false,1.5,1460)!=0 || playback.estimated())
            throw new AssertionError("replay position: repeated samples, pause, seek, speed, fallback");
        LiveSections segments=new LiveSections(
            "1000\t13000\t5.15\t5.2\tReform 5\tLN 6\t0\t24\n"+
            "13000\t25000\t6.95\t0\tReform 9\t\t0\t24\n"+
            "25000\t30500\t8\t0\tAlpha\t\t0\t12",0);
        LiveSections display=new LiveSections("0\t500\t3\t3\tRC\t—\t0\t9\n"+
            "500\t1500\t6\t6\tRC\tLN 7\t0\t25\n1500\t2000\t8\t8\tRC\t\t1\t30",100);
        if(!display.at(0).summary().contains("LN —") || display.at(0).ln!=0 ||
            !display.at(400).summary().contains("LN 7") || !display.at(1400).summary().equals("VIBRO") ||
            !display.range(part,1400,1800).rank.equals("VIBRO") ||
            display.range(part,900,1800).peak!=6) throw new AssertionError("LN visibility and Vibro");
        if(!display.at(0).lnLine.equals("LN —") || !display.at(400).lnLine.equals("LN 6.00★   LN 7") ||
            !display.at(1400).lnLine.isEmpty() || !display.at(1400).rcLine.equals("VIBRO") ||
            segments.at(1100).rcLine.contains("LN") || !segments.at(15000).lnLine.isEmpty())
            throw new AssertionError("HUD must keep RC and LN in separate rows");
        LiveSections.Part start=segments.parts.get(0),next=segments.parts.get(1);
        LiveSections.Range one=segments.range(part,start.from+10,start.from+100);
        LiveSections.Range two=segments.range(part,start.to-2000,start.to+1000);
        if(one.average!=start.star || one.peak!=start.star || !one.rank.equals(start.rank) ||
            Math.abs(two.average-(start.star*2+next.star)/3)>1e-9 || two.peak!=next.star)
            throw new AssertionError("section must follow actual live parts and weight boundary overlap");
        if(segments.parts.size()!=3 || segments.at(c.first)!=segments.at(c.first+7000) ||
                segments.at(c.first+15000).star<6.8 || segments.at(c.last).star!=8)
            throw new AssertionError("adaptive segment boundaries");
        if(part.notes!=7 || part.holds!=3 || part.first!=1000 || part.dominant!=120 || c.notes!=60)
            throw new AssertionError("section, BPM inheritance, LN crossing boundaries");
        try {c.section(1250,1600);throw new AssertionError("empty section");}catch(IOException expected){}
        Path fixtures=Files.createTempDirectory(Paths.get(args[1]).getParent(),"store-");
        Path dir=Files.createDirectory(fixtures.resolve("chart"));
        Path history=Files.createDirectory(fixtures.resolve("replay"));
        File chart=Files.copy(Paths.get(args[1]),dir.resolve("different-name.osu")).toFile();
        Path saved=Files.copy(Paths.get(args[0]),history.resolve("latest.mrv"));
        ReplayStore store=new ReplayStore(dir.toFile(),java.util.Collections.singletonList(chart),new ChartMatcher());
        Path local=dir.resolve("music.mc");
        Files.writeString(local,withMusic);
        Path song=Files.write(dir.resolve("song.ogg"),new byte[]{1,2,3});
        ReplayStore tracks=new ReplayStore(dir.toFile(),java.util.Collections.singletonList(local.toFile()),new ChartMatcher());
        if(!tracks.music(ChartMatcher.digest(Files.readAllBytes(local)),()->false).equals(song.toFile()))
            throw new AssertionError("matching track");
        for(String wrong:new String[]{"../song.ogg","/song.ogg","bad.apk","unknown.mp3"}){
            Files.writeString(local,withMusic.replace("song.ogg",wrong));
            tracks.matcher.clear();
            try {tracks.music(ChartMatcher.digest(Files.readAllBytes(local)),()->false);throw new AssertionError("unrelated track");}
            catch(IOException expected){}
        }
        String id=r.md5+"/0000099999/0000001234";
        ReplayStore.Analysis match=store.latest(id,1,()->false);
        // Append a valid unknown protobuf field with a 4 MiB body to the small fixture.
        byte[] original=Files.readAllBytes(saved);
        try {
            Files.write(saved,new byte[]{122,(byte)128,(byte)128,(byte)128,2},StandardOpenOption.APPEND);
            Files.write(saved,new byte[4*1024*1024],StandardOpenOption.APPEND);
            long len=Files.size(saved);
            for(long size:new long[]{-1,len}) {
                Replay imported=new Replay(ImportFile.read(Files.newInputStream(saved),true,size));
                imported.match(Files.readAllBytes(chart.toPath()));
                if(imported.bytes()!=len) throw new AssertionError("truncated course");
            }
            if(store.page(0,r.md5,new ReplayStore.Index(),()->false).total!=1 ||
               store.latest(id,1,()->false).r.bytes()!=len ||
               store.recorded(id,null,true,0,()->false).r.bytes()!=len)
                throw new AssertionError("long course file fallback");
        } finally {Files.write(saved,original);}
        ReplayStore.Page first=store.page(0,()->false);
        ByteArrayOutputStream pageBytes=new ByteArrayOutputStream();
        first.write(new DataOutputStream(pageBytes));
        ReplayStore.Row row=ReplayStore.Page.receive(new DataInputStream(new ByteArrayInputStream(pageBytes.toByteArray()))).rows.get(0);
        if(!row.title.equals("T") || !row.difficulty.equals("H") || row.when!=1234000 || row.points!=99999 ||
           !row.hash.equalsIgnoreCase(r.md5) || !row.id.equals(r.identity()) || !store.select(0,row.id,()->false).r.md5.equals(r.md5))
            throw new AssertionError("history page");
        try {store.select(0,"wrong",()->false);throw new AssertionError("stale page");} catch(IOException expected){}
        try {store.page(0,()->true);throw new AssertionError("cancel page");} catch(IOException expected){}
        Review review=new Review();
        review.select(match,false);
        if(review.matchingChart(r)!=match.c) throw new AssertionError("offline chart reuse");
        Replay unrelated=new Replay();unrelated.md5="00000000000000000000000000000000";
        if(review.matchingChart(unrelated)!=null) throw new AssertionError("wrong offline chart");
        try {review.select(match,true);throw new AssertionError("same row");} catch(IOException expected){}
        for(int j=0;j<10;j++) {
            Replay other=new Replay();
            other.id=String.format("%032d",j);other.md5=r.md5;
            review.select(new ReplayStore.Analysis(other,c),true);
        }
        if(review.size()!=8 || review.a!=match || !Review.aligned(review.a,review.b) ||
            review.contains(String.format("%032d",0))) throw new AssertionError("pinned LRU");
        review.b.r.md5="other";
        if(Review.aligned(review.a,review.b)) throw new AssertionError("cross chart");
        review.b.r.md5=r.md5;
        review.select(review.b,false);
        if(review.b!=match || review.a==match) throw new AssertionError("swap");
        unrelated.id="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
        ReplayStore.Analysis foreign=new ReplayStore.Analysis(unrelated,c);
        try {review.select(foreign,true);throw new AssertionError("foreign reference");}
        catch(IOException expected){}
        if(review.b!=match) throw new AssertionError("preserve good reference");
        review.select(foreign,false);
        if(review.b!=null || review.a!=foreign) throw new AssertionError("latest changed chart");
        review.clear();
        if(review.size()!=0 || review.a!=null || review.b!=null || !Files.exists(saved)) throw new AssertionError("clear");
        Review.Details cache=new Review.Details();
        Rejudge.Detail detail=cache.load(match,80,true);
        ReplayPages book=new ReplayPages(detail,1.25,0);
        if(book.page()!=0 || book.pages()!=3 || book.nearest(0,1100)!=0 || book.firstVisible(1100)!=0)
            throw new AssertionError("page init");
        book.play(100);book.advance(2100);
        if(book.position!=2500 || book.column()!=1)throw new AssertionError("play rate");
        ReplayPages switched=book.rejudge(new Rejudge.Detail(match.c,match.r,80,false,2),0);
        if(!switched.playing||switched.position!=2500||switched.notes.malody!=2)
            throw new AssertionError("switch during playback");
        switched.advance(2500);
        if(switched.position!=3000)throw new AssertionError("clock continuity");
        switched.playing=false;
        ReplayPages paused=switched.rejudge(detail,0);
        if(paused.playing||paused.position!=3000||paused.notes!=detail)
            throw new AssertionError("paused switch");
        book.seek(12500,3000);
        if(book.page()!=1 || book.column()!=0)throw new AssertionError("page boundary");
        book.advance(99000);
        if(book.playing || book.position!=book.end || book.page()!=2)throw new AssertionError("end");
        book.play(100000);
        if(book.position!=book.start || !book.playing)throw new AssertionError("replay");
        book.followAudio(0,0,100500);
        if(book.position!=0)throw new AssertionError("decoder startup");
        book.followAudio(265,100,100650);
        book.followAudio(260,100,100850);
        if(book.position!=365)throw new AssertionError("audio drift");
        book.advance(100950);
        if(book.position!=490)throw new AssertionError("muted handoff");
        book.seek(100,101000);
        book.followAudio(45,100,101100);
        if(book.position!=145)throw new AssertionError("user rewind");
        if(Math.abs(detail.head[0]+106.4)>.001 || Math.abs(detail.release[0]+52)>.001 ||
           detail.closest(1510)!=1 || detail.closest(-1)!=0 || detail.closest(50000)!=59 ||
           detail.notes[1].k!=1 || detail.next(0,5)!=-1 || detail.next(0,2)!=1 || detail!=cache.load(match,79,true))
            throw new AssertionError("time, lane, rate and LN");
        if(!Double.isNaN(cache.load(match,80,false).release[0])) throw new AssertionError("tail off");
        String play=java.util.Base64.getEncoder().encodeToString(Files.readAllBytes(saved));
        if(store.recorded(id,play,true,0,()->false).r.score!=99999) throw new AssertionError("active replay");
        try {store.recorded(id.replace("1234","1235"),play,true,0,()->false);throw new AssertionError("wrong identity");}
        catch(IOException expected){}
        if(match.score(0,true).score==match.score(100,true).score) throw new AssertionError("stale OD");
        if(match.score(79,true)!=match.score(80,true)) throw new AssertionError("same integer window");
        if(match.score(80,true)==match.score(80,false)) throw new AssertionError("stale tail");
        if(match.r.score!=99999) throw new AssertionError("result");
        try {store.latest(id,System.currentTimeMillis()+10000,()->false);throw new AssertionError("stale result");}
        catch(IOException expected){}
        try {store.latest(id.replace("/0000099999","/0000099998"),1,()->false);throw new AssertionError("wrong score");}
        catch(IOException expected){}
        for(Replay manual:new Replay[]{null,r}) {
            ReplayStore.Analysis item=manual==null?store.latest(null,0,()->false):store.analyze(null,r.md5,()->false);
            ByteArrayOutputStream output=new ByteArrayOutputStream();
            ReplayStore.write(new DataOutputStream(output),item);
            ReplayStore.Analysis loaded=ReplayStore.receive(new DataInputStream(new ByteArrayInputStream(output.toByteArray())),manual);
            if(loaded.r.malody.count!=c.notes || loaded.r.pro!=r.pro || loaded.r.level!=r.level ||
               !java.util.Arrays.equals(loaded.r.malody.offsets,match.r.malody.offsets) ||
               !java.util.Arrays.equals(loaded.r.malody.totals,match.r.malody.totals))
                throw new AssertionError("manual and linked Malody ACC results differ");
            for(int index=0;index<10;index++) {
                Rejudge.Detail d=new Rejudge.Detail(loaded.c,loaded.r,80,true,index);
                int[] counts=new int[4];
                for(int i=0;i<d.notes.length;i++)
                    counts[java.util.Arrays.asList("BEST","COOL","GOOD","MISS").indexOf(d.judgement(i))]++;
                if(!java.util.Arrays.equals(counts,match.r.malody.counts[index]) || d.tails ||
                   (counts[3]>0 && !d.judgement(d.next(0,5)).equals("MISS")))
                    throw new AssertionError("Malody timeline or jump");
            }
            if(!loaded.c.snap(1000).equals("正拍") || !loaded.c.interval(1000,1125).equals("16分"))
                throw new AssertionError("osu beat grid IPC");
            if(!loaded.r.identity().equals(r.identity()) || loaded.r.scoreTime!=1234 || !Review.aligned(match,loaded) ||
                    loaded.r.actions.size()!=r.actions.size() || loaded.c.notes!=c.notes ||
                    new Rejudge(loaded.c,loaded.r,80,true).score!=new Rejudge(c,r,80,true).score)
                throw new AssertionError("IPC roundtrip");
        }
        for(int i=0;i<10;i++) Files.write(history.resolve("unrelated"+i+".mrv"),new byte[]{0});
        Files.setLastModifiedTime(saved,java.nio.file.attribute.FileTime.fromMillis(1000));
        if(store.page(0,()->false).rows.size()!=8 || store.page(8,()->false).rows.size()!=3 ||
           store.page(8,()->false).rows.get(2).index!=10 || store.page(0,()->false).rows.get(0).problem.isEmpty())
            throw new AssertionError("paging with invalid rows");
        if(store.recorded(id,null,true,0,()->false).r.score!=99999) throw new AssertionError("older than 8");
        ReplayStore.Index index=new ReplayStore.Index();
        ReplayStore.Page same=store.page(0,r.md5,index,()->false);
        if(same.total!=1 || same.rows.get(0).index!=10) throw new AssertionError("same-chart filter");
        pageBytes.reset();same.write(new DataOutputStream(pageBytes));
        ReplayStore.Row ref=ReplayStore.Page.receive(new DataInputStream(new ByteArrayInputStream(pageBytes.toByteArray()))).rows.get(0);
        if(ref.index!=10 || !store.select(ref.index,ref.id,()->false).r.identity().equals(r.identity()))
            throw new AssertionError("filtered index");
        if(store.page(0,"00000000000000000000000000000000",index,()->false).total!=0)
            throw new AssertionError("empty filter");
        for(int i=0;i<10;i++) Files.copy(saved,history.resolve("same"+i+".mrv"));
        if(store.page(8,r.md5,index,()->false).rows.size()!=3) throw new AssertionError("filtered paging");
        if(store.page(8,null,index,"Ｔ h a",1,()->false).rows.size()!=3 ||
                store.page(0,null,index,"no such title",0,()->false).total!=0)
            throw new AssertionError("full library title/difficulty/artist search");
        String osu=Files.readString(chart.toPath());
        Path second=Files.writeString(dir.resolve("second.osu"),osu.replace("Title:T","Title:Alpha"));
        String alt=ChartMatcher.digest(Files.readAllBytes(second));
        java.nio.charset.Charset ascii=java.nio.charset.StandardCharsets.ISO_8859_1;
        byte[] record=new String(Files.readAllBytes(saved),ascii).replace(r.md5,alt).getBytes(ascii);
        Files.write(history.resolve("second.mrv"),record);
        ReplayStore songs=new ReplayStore(dir.toFile(),java.util.Arrays.asList(chart,second.toFile()),new ChartMatcher());
        ReplayStore.Page asc=songs.page(0,null,index,"",1,()->false);
        if(!asc.rows.get(0).title.equals("Alpha") || !asc.rows.get(0).hash.equals(alt)
            || !songs.page(0,null,index,"",2,()->false).rows.get(0).title.equals("T")
            || songs.page(0,null,index,"aLpHa",0,()->false).total!=1
            || songs.page(0,r.md5,index,"alpha",1,()->false).total!=0)
            throw new AssertionError("sort and isolate charts");
        if(r.pauses!=1 || r.rate!=1.25) throw new AssertionError("recovery");
        for(boolean tail:new boolean[]{true,false}) for(int od=0;od<=100;od++) {
            Rejudge j=match.score(od,tail);
            Rejudge.Detail trace=cache.load(match,od,tail);
            int[] counts=new int[6];
            for(int g:trace.grade)counts[g]++;
            if(trace.result.score!=j.score || !java.util.Arrays.equals(j.counts,counts))
                throw new AssertionError("timeline judgements");
            System.out.print(j.score+" "+j.accuracy);
            for(int n:j.counts)System.out.print(" "+n);
            System.out.println();
        }
    }
}
