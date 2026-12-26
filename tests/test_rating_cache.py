"""JVM cache integration. Replace only Android logging and the JNI engine boundary."""
from pathlib import Path
import os, subprocess, tempfile, re
root=Path(__file__).resolve().parents[1]
src=root/'src/app/keyscope/rhythm'
gson=next((Path.home()/'.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10.1').glob('*/*.jar'))
(root/'build').mkdir(exist_ok=True)
with tempfile.TemporaryDirectory(dir=root/'build') as tmp:
    w=Path(tmp)
    java=(src/'Analyser.java').read_text(encoding='utf8')
    stub=r'''
    static int calls,detailCalls;
    static synchronized String run(String text,String model,double rate,String f,boolean details) {
        if(model.equals("#profile")) {
            detailCalls++;
            return details?null:"1,2\t\t0";
        }
        if(model.equals("#patterns")){detailCalls++;return "RC\t1";}
        calls++;
        String row="5.5\tRank\t"+model+"\t\t7.5\t1,2\t0\t\t0\t0";
        return row+"\u001e{}\u001e"+row.replace(model,"Sunny");
    }
'''
    java=re.sub(r'    private static native String run\([^\n]+;',lambda m:stub,java)
    java=java.replace('System.loadLibrary("analysis");','')
    (w/'Analyser.java').write_text(java,encoding='utf8')
    (w/'Chart.java').write_text((src/'Chart.java').read_text(encoding='utf8').replace(
        'android.util.JsonReader','com.google.gson.stream.JsonReader'),encoding='utf8')
    (w/'Log.java').write_text('package android.util; public class Log {public static void i(String t,String m){} public static void w(String t,String m){}}')
    (w/'CacheTest.java').write_text(r'''
package app.keyscope.rhythm;
import java.util.concurrent.*;
class CacheTest {
    static Chart file(int hash){
        Chart c=new Chart();c.keys=6;c.contentId="chart"+hash;
        return c;
    }
    static Rating score(int hash){return Analyser.compute(file(hash),1,1,false,true);}
    public static void main(String[] a)throws Exception{
        assert Analyser.vibroText("[ViRbO]").equals("vibro");
        assert Analyser.vibroText("Vibro\"\\\n").equals("vibro");
        assert Analyser.vibroText("Other").isEmpty();
        ExecutorService pool=Executors.newFixedThreadPool(4);
        try {
            Future<Rating> first=pool.submit(()->score(0));
            for(int n=0;n<20;n++) pool.submit(()->score(0));
            pool.shutdown();
            if(!pool.awaitTermination(5,TimeUnit.SECONDS)) throw new AssertionError();
            assert Analyser.calls==1 && first.get()==score(0);
            assert Analyser.ready("chart0",1,0,true,false,false)!=null;
            assert Analyser.ready("chart0",1,1,true,false,true)==null;
            Rating more=Analyser.compute(file(0),1,1,true,true);
            assert more.sv && more.patterns.equals("RC") && more.curve==first.get().curve;
            assert Analyser.compute(file(0),1,0,true,true).patterns.equals("RC");
            assert Analyser.calls==1 && Analyser.detailCalls==1;
            Analyser.compute(file(0),1.1,1,false,true);
            Analyser.compute(file(0),1,1,false,false);
            Analyser.compute(file(0),1,1,false,true,true);
            assert Analyser.calls==4;
            for(int i=1;i<200;i++) score(i);
            score(0);score(200);
            assert Analyser.ready("chart0",1,1,true,false,true)==more;
            assert Analyser.ready("chart1",1,1,true,false,false)==null;
            assert Analyser.calls==204;
            String hash="0123456789abcdef0123456789abcdef";
            RatingStore store=new RatingStore(new java.io.File(a[0]));
            String key="1/1.0/true/false";
            Rating r=new Rating(7.354321,"Alpha / LN 7","Mixed","Jack");
            r.numeric=Double.NaN;r.lnStar=4.8;r.vibro=true;r.sv=true;
            r.curve=new float[128];r.curve[127]=7.34f;r.composition="LN 56%";
            store.put(hash,key,r);
            Analyser.storage(new java.io.File(a[0]));
            Rating fromDisk=Analyser.saved(hash,1,1,true,true);
            assert fromDisk.star==r.star && fromDisk.rank.equals(r.rank) && fromDisk.lnStar==4.8;
            assert fromDisk.curve[127]==7.34f && Double.isNaN(fromDisk.numeric) && fromDisk.vibro && fromDisk.sv;
            assert fromDisk.patterns.equals(r.patterns) && fromDisk.composition.equals(r.composition);
            assert Analyser.saved(hash,1.1,1,true,true)==null && Analyser.saved(hash,1,2,true,true)==null;
            assert Analyser.saved(hash,1,1,false,true)==null;
            assert Analyser.saved(hash.replace('0','f'),1,1,true,true)==null;
            Chart persisted=file(400);persisted.contentId=hash;
            assert Analyser.compute(persisted,1,1,true,true).star==r.star && Analyser.calls==204;
            java.io.File f=new java.io.File(a[0],"keyscope-ratings").listFiles()[0];
            try(java.io.RandomAccessFile b=new java.io.RandomAccessFile(f,"rw")){b.writeInt(123);}
            assert store.get(hash,key)==null;
            assert Analyser.candidate(file(402),1,1,true,true,()->true)==null && Analyser.calls==204;
            Chart course=file(403);
            int before=Analyser.detailCalls;
            Rating partial=new Rating(6.5,"Rank","Mixed","");
            // Force a fresh cache bucket with a menu-only result and failed combined pass.
            course.contentId="aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
            store.put(course.contentId,key,partial);
            assert Analyser.compute(course,1,1,true,true).curve==null;
            float[] recovered=Analyser.profile(course,1);
            assert recovered.length==2 && recovered[1]==2;
            assert Analyser.profile(course,1)==recovered && Analyser.detailCalls==before+2;
            assert Analyser.compute(course,1,1,false,true).curve==recovered;
            assert Analyser.profile(course,1.2)!=recovered && Analyser.detailCalls==before+3;
            Options o=new Options("102",Options.DEFAULTS);
            for(int n=1;n<=4;n++){
                Options fresh=o.withThreads(n);
                assert fresh.threads()==n && fresh.withSlot(0,3).threads()==n && fresh.liveFlags()==o.liveFlags();
                assert (fresh.flags&Options.DEFAULTS)==Options.DEFAULTS;
            }
            System.out.println("PASS: durable score, exact round-trip, damaged file, settings, cancellation");
            System.out.println("PASS: coalesced requests, cross-parse hit, isolated options/rates, Sunny side result, pattern enrichment and 200-entry LRU");
        } finally {pool.shutdownNow();}
    }
}
''',encoding='utf8')
    deps='Patterns Rework SunnyRanks LiveSections Azusa Calibration Roxy RoxyData Rating Options Mixed DanTrees RatingStore'.split()
    subprocess.run(['javac','--release','11','-encoding','UTF-8','-cp',str(gson),'-d',tmp,*w.glob('*.java'),*[src/(x+'.java') for x in deps]],check=True)
    subprocess.run(['java','-ea','-cp',tmp+os.pathsep+str(gson),'app.keyscope.rhythm.CacheTest',tmp],check=True,timeout=15)
