package app.keyscope.rhythm;

/** One transfer. Time is monotonic milliseconds and excludes user pauses. */
final class TransferProgress {
    private boolean paused,stopped,locked;
    private long pausedAt,pausedTime,start,first,last;
    private String phase;
    synchronized boolean available(){return !locked&&!stopped;}
    synchronized boolean paused(){return paused;}
    synchronized boolean stopped(){return stopped;}
    synchronized void toggle(long now){
        if(!available())return;
        if(paused){pausedTime+=Math.max(0,now-pausedAt);paused=false;notifyAll();}
        else{pausedAt=now;paused=true;}
    }
    synchronized void stop(){
        if(!available())return;
        stopped=true;paused=false;notifyAll();
    }
    synchronized void finish(){locked=true;paused=false;notifyAll();}
    synchronized boolean checkpoint(boolean commit,Runnable onPause){
        if(locked||stopped)return false;
        if(paused)onPause.run();
        while(paused&&!stopped&&!locked){
            try{wait();}
            catch(InterruptedException e){Thread.currentThread().interrupt();stopped=true;}
        }
        if(stopped||locked)return false;
        if(commit)locked=true;
        return true;
    }
    synchronized String remaining(String label,long done,long total,long now){
        long elapsed=(paused?pausedAt:now)-pausedTime;
        if(!label.equals(phase)||done<last){phase=label;start=elapsed;first=done;}
        last=done;
        if(total<=0||done>=total)return "";
        if(elapsed-start<900||done<=first)return " · 估算中";
        long seconds=Math.max(1,(long)Math.ceil((total-done)/1000.0*(elapsed-start)/(done-first)));
        if(seconds>=3600)return " · 本阶段约剩 "+seconds/3600+" 时 "+seconds/60%60+" 分";
        if(seconds>=60)return " · 本阶段约剩 "+seconds/60+" 分 "+seconds%60+" 秒";
        return " · 本阶段约剩 "+seconds+" 秒";
    }
}
