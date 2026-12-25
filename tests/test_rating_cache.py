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
            System.out.println("PASS: coalesced requests, cross-parse hit, isolated options/rates, Sunny side result, pattern enrichment and 200-entry LRU");
        } finally {pool.shutdownNow();}
    }
}
''',encoding='utf8')
    deps='Patterns Rework SunnyRanks LiveSections Azusa Calibration Roxy RoxyData Rating Options Mixed DanTrees'.split()
    subprocess.run(['javac','--release','11','-encoding','UTF-8','-cp',str(gson),'-d',tmp,*w.glob('*.java'),*[src/(x+'.java') for x in deps]],check=True)
    subprocess.run(['java','-ea','-cp',tmp+os.pathsep+str(gson),'app.keyscope.rhythm.CacheTest'],check=True,timeout=15)
