package app.keyscope.rhythm;
import java.util.*;
/** Android-only isolated benchmark: lanes, model ID, menu/detail/cancel, optional cache directory.
 * "timing" fields are lanes, model, wall ms, process CPU ms, worker CPU ms. */
public class Bench {
  static byte[] chart(int ix,int count) throws Exception {
    Random r=new Random(ix);
    StringBuilder b=new StringBuilder("osu file format v14\n[General]\nMode:3\n[Metadata]\nVersion:D"+ix+"\n[Difficulty]\nCircleSize:4\nOverallDifficulty:8\n[TimingPoints]\n0,500,4,2,1,100,1,0\n[HitObjects]\n");
    int[] last=new int[4]; int time=1000;
    for(int i=0;i<count;i++){
       time+=i%6==0?0:60+ix*4;
       int k=r.nextInt(4);
       for(int j=0;j<4&&last[k]>=time;j++) k=(k+1)%4;
       if(last[k]>=time){time+=200;}
       boolean ln=ix%3!=0 && i%(ix%3==1?5:2)==0;
       last[k]=time+(ln?175:0);
       b.append((2*k+1)*64).append(",192,").append(time).append(ln?",128,0,"+last[k]+":0:0:0:0:":",1,0,0:0:0:0:").append('\n');
    }
    return b.toString().getBytes("UTF-8");
  }
  static long ms(){return System.nanoTime()/1000000;}
  public static void main(String[] args)throws Exception{
    int lanes=Integer.parseInt(args[0]), id=Integer.parseInt(args[1]);
    boolean detail=args[2].equals("detail");
    if(args.length>3) Analyser.storage(new java.io.File(args[3]));
    Chart[] charts=new Chart[9];
    for(int i=0;i<charts.length;i++){
        byte[] data=chart(i,3800);
        charts[i]=Chart.parse(data);charts[i].contentId=ChartMatcher.digest(data);
    }
    if(args[2].equals("cancel")){
        long start=ms();
        Rating r=Analyser.candidate(charts[0],1,id,true,true,()->ms()-start>=250);
        if(r!=null || Analyser.ready(charts[0].contentId,1,id,true,false,false)!=null)
            throw new AssertionError("cancelled estimate leaked");
        long elapsed=ms()-start;
        Rating retry=Analyser.candidate(charts[0],1,id,true,true,()->false);
        if(retry==null || !retry.model.startsWith("Mixed")) throw new AssertionError("retry");
        System.out.println("timing cancelled "+elapsed+" retry "+retry.star+" "+retry.rank);
        return;
    }
    java.util.concurrent.ExecutorService pool=java.util.concurrent.Executors.newFixedThreadPool(lanes,job->{
        Thread t=new Thread(job,"InsightCandidates");t.setPriority(Thread.NORM_PRIORITY-2);return t;
    });
    try{
        long wall=ms(),cpu=android.os.Process.getElapsedCpuTime();
        java.util.concurrent.atomic.AtomicLong busy=new java.util.concurrent.atomic.AtomicLong();
        List<java.util.concurrent.Future<Rating>> tasks=new ArrayList<>();
        for(Chart c:charts) tasks.add(pool.submit(()->{
            long start=android.os.Debug.threadCpuTimeNanos();
            Rating r=detail?Analyser.compute(c,1,id,true,true,false):Analyser.candidate(c,1,id,true,true,()->false);
            busy.addAndGet(android.os.Debug.threadCpuTimeNanos()-start);
            return r;
        }));
        for(java.util.concurrent.Future<Rating> f:tasks)f.get();
        cpu=android.os.Process.getElapsedCpuTime()-cpu; wall=ms()-wall;
        System.out.println("timing "+lanes+" "+id+" "+wall+" "+cpu+" "+busy.get()/1000000);
        int i=0;
        for(java.util.concurrent.Future<Rating> f:tasks) {
            Rating r=f.get();
            System.out.println("row "+i+++" "+r.model+" "+r.star+" "+r.rank+" "+r.numeric+" "+r.lnStar+" "+r.vibro+
                (detail?" "+Arrays.hashCode(r.curve)+" "+r.patterns.hashCode()+" "+r.sv:""));
        }
    } finally{pool.shutdown();}
  }
}
