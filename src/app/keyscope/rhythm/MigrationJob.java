package app.keyscope.rhythm;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import java.io.*;
import static app.keyscope.rhythm.GameManifest.check;

/** One user-initiated transfer per process. No Activity references in the worker. */
public final class MigrationJob extends Service {
    private static final String CHANNEL="local-migration";
    private static final int NOTICE=684;
    static final int SAVE=1,APPLY=2,CHECK=3,REVIEW=4;
    static final class Review {
        final Uri uri;final String source,target,summary;final byte[] digest;
        Review(Uri uri,String source,String target,String summary,byte[] digest){
            this.uri=uri;this.source=source;this.target=target;this.summary=summary;this.digest=digest;
        }
    }
    static final class State {
        final String message;final int percent;final boolean running;final Review review;
        State(String text,int percent,boolean running,Review review){
            message=text;this.percent=percent;this.running=running;this.review=review;
        }
    }
    static volatile State state=new State("",-1,false,null);
    private static volatile TransferProgress control=new TransferProgress();
    static boolean canStop(){return state.running&&control.available();}
    static boolean paused(){return control.paused();}
    static void togglePause(){
        if(!canStop())return;
        control.toggle(SystemClock.elapsedRealtime());
        state=new State(paused()?"正在暂停，等待当前读写结束…":"正在继续…",state.percent,true,null);
    }
    static void stopTransfer(){
        if(!canStop())return;
        control.stop();state=new State("正在停止，等待当前读写结束…",-1,true,null);
    }
    static final class Cancelled extends RuntimeException {
        Cancelled(){super("已停止迁移");}
    }
    private TransferProgress job;
    private NotificationManager manager;
    private String title,phase="";
    private long last;
    private volatile boolean active;
    static void begin(Context ctx,int op,Uri uri,String target,Review review){
        if(state.running)return;
        control=new TransferProgress();
        state=new State("正在准备…",-1,true,null);
        Intent job=new Intent(ctx,MigrationJob.class).setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION|(op==SAVE?Intent.FLAG_GRANT_WRITE_URI_PERMISSION:0))
            .putExtra("op",op).putExtra("target",target);
        if(review!=null)job.putExtra("source",review.source).putExtra("digest",review.digest);
        try{ctx.startForegroundService(job);}
        catch(RuntimeException e){control.finish();state=new State("无法启动迁移，请回到前台重试。",-1,false,null);}
    }
    private Notification notification(State s){
        Intent open=new Intent(this,InstallTools.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText(s.message).setStyle(new Notification.BigTextStyle().bigText(s.message))
            .setContentIntent(PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT))
            .setOnlyAlertOnce(true).setOngoing(s.running).setAutoCancel(!s.running)
            .setProgress(s.running?100:0,Math.max(0,s.percent),s.running&&s.percent<0).build();
    }
    private void showProgress(String text,int pct){
        if(!active||job.stopped()||job!=control)return;
        State current=new State(text,pct,true,null);
        state=current;
        try{manager.notify(NOTICE,notification(current));}catch(RuntimeException ignored){}
    }
    private void progress(String label,long done,long total){
        if(!active||job!=control)throw new Cancelled();
        int pct=total<=0?-1:(int)Math.min(100,done*100.0/total);
        String line=label+(pct<0?"":("  "+pct+"%"));
        // Never hold the service lock while a worker waits for Resume or Stop.
        if(!job.checkpoint(GameBackup.COMMIT.equals(label),()->showProgress(
                line+" · 已暂停\n请保持游戏关闭，返回此页继续",pct)))throw new Cancelled();
        long now=SystemClock.elapsedRealtime();
        if(phase.equals(label)&&now-last<240&&done!=total)return;
        phase=label;last=now;
        showProgress(line+job.remaining(label,done,total,now)+"\n可切到后台，请保持游戏关闭",pct);
    }
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int start){
        if(i==null){stopSelf(start);return START_NOT_STICKY;}
        job=control;
        final int op=i.getIntExtra("op",0);
        title=op==SAVE?"备份游戏数据":op==APPLY?"恢复游戏数据":"校验游戏备份";
        manager=getSystemService(NotificationManager.class);
        manager.createNotificationChannel(new NotificationChannel(CHANNEL,"游戏数据迁移",NotificationManager.IMPORTANCE_LOW));
        try{
            startForeground(NOTICE,notification(state));
        }catch(RuntimeException e){
            control.finish();state=new State("系统未允许后台迁移，请在前台重试。",-1,false,null);stopSelf(start);return START_NOT_STICKY;
        }
        manager.cancel(NOTICE+1);active=true;
        new Thread(()->{
            State result;
            try{result=runJob(op,i);}
            catch(Exception|LinkageError e){
                if(!job.stopped())Diagnostics.error(this,op==SAVE?Issue.Area.SAVE:op==APPLY?Issue.Area.RESTORE:Issue.Area.CHECK,e);
                String reason=e.getMessage();
                result=new State("未完成 · "+(reason==null?e.getClass().getSimpleName():reason)+
                    (op==SAVE?"\n请勿使用未完成的备份或卸载游戏。":""),-1,false,null);
            }
            final State done=result;
            getMainExecutor().execute(()->finish(done,start));
        },"game-migration").start();
        return START_NOT_STICKY;
    }
    private synchronized void finish(State done,int start){
        if(!active)return;
        active=false;job.finish();
        if(job.stopped())done=new State("已停止，原游戏数据未替换。"+(title.equals("备份游戏数据")?"\n本次 ZIP 可能不完整，请重新备份。":""),-1,false,null);
        stopForeground(STOP_FOREGROUND_REMOVE);
        state=done;
        try{manager.notify(NOTICE+1,notification(done));}catch(RuntimeException ignored){}
        stopSelf(start);
    }
    @Override public void onTimeout(int startId,int type){
        // Reject subsequent Binder progress calls before any pending commit.
        finish(new State("后台运行超时，请重新核对迁移结果。",-1,false,null),startId);
    }
    private State runJob(int op,Intent i)throws Exception{
        Uri uri=i.getData();String target=i.getStringExtra("target"),source;
        int written=-1;
        if(op==SAVE||op==APPLY){
            progress("连接 Shizuku",0,0);
            written=Migration.transfer(this,op,uri,target,op==SAVE?target:i.getStringExtra("source"),
                i.getByteArrayExtra("digest"),this::progress);
            if(op==APPLY)return new State("已恢复 "+written+" 个文件到 "+target,100,false,null);
        }
        progress("读取备份信息",0,0);
        try(InputStream in=getContentResolver().openInputStream(uri)){source=GameBackup.source(in);}
        check(op!=SAVE||source.equals(target),"备份来源不符");
        GameBackup.Details details=new GameBackup.Details();
        int total;
        try(ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(uri,"r")){
            total=GameBackup.read(new ParcelFileDescriptor.AutoCloseInputStream(fd),source,null,fd.getStatSize(),
                this::progress,details);
        }
        check(op!=SAVE||total==written,"文件数不符");
        BackupLibrary.verified(this,uri);
        String summary=total+" 个文件 · "+details.summary();
        Review confirm=op==REVIEW?new Review(uri,source,target,summary,details.fingerprint):null;
        return new State((op==REVIEW?"校验通过，返回确认恢复":"备份校验通过")+" · "+source+"\n"+summary,100,false,confirm);
    }
}
