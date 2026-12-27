package app.keyscope.rhythm;
import java.util.concurrent.*;

public final class TransferProgressTest {
    public static void main(String[] args)throws Exception{
        ExecutorService worker=Executors.newSingleThreadExecutor();
        try{
            for(boolean stop:new boolean[]{false,true}){
                TransferProgress job=new TransferProgress();
                assert job.remaining("备份",0,100,0).contains("估算");
                assert job.remaining("备份",10,100,1000).contains("9 秒");
                job.toggle(1000);
                CountDownLatch blocked=new CountDownLatch(1);
                Future<Boolean> result=worker.submit(()->job.checkpoint(false,blocked::countDown));
                assert blocked.await(2,TimeUnit.SECONDS);
                assert !result.isDone();
                if(stop)job.stop();else job.toggle(61000);
                assert result.get(2,TimeUnit.SECONDS)==!stop;
                if(stop){assert !job.available() && job.stopped();continue;}
                assert job.remaining("备份",20,100,62000).contains("8 秒");
                assert job.remaining("校验",0,80,63000).contains("估算");
                assert job.remaining("校验",40,80,65000).contains("2 秒");
                job.toggle(65000);
                CountDownLatch held=new CountDownLatch(1);
                Future<Boolean> swap=worker.submit(()->job.checkpoint(true,held::countDown));
                assert held.await(2,TimeUnit.SECONDS);
                assert !swap.isDone();
                job.toggle(70000);
                assert swap.get(2,TimeUnit.SECONDS);
                assert !job.available();
                job.stop();job.toggle(71000);
                assert !job.stopped()&&!job.paused();
            }
        }finally{worker.shutdownNow();}
        System.out.println("PASS pause, resume, stop, per-phase ETA excluding 60s pause, commit lock");
    }
}
