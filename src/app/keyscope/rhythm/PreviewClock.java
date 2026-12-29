package app.keyscope.rhythm;

/** Chart milliseconds. Every seek and rate change re-anchors the monotonic clock. */
final class PreviewClock {
    final int start,end;
    int rate,position;
    private long anchor,when;
    boolean playing;
    PreviewClock(int start,int end,int rate){
        this.start=start;this.end=Math.max(start+1,end);this.rate=Math.min(200,Math.max(50,rate));
        position=start;
    }
    // The preview includes 700 ms of lead-in and a 350 ms post-roll.
    int elapsedMillis(){return Math.max(0,Math.min(position,end-350)-(start+700));}
    int elapsedSeconds(){return elapsedMillis()/1000;}
    void tick(long now){
        if(!playing)return;
        long t=anchor+Math.max(0,now-when)*rate/100;
        position=(int)Math.min(end,t);
        if(position==end)playing=false;
    }
    void seek(int time,long now){
        anchor=position=Math.max(start,Math.min(end,time));when=now;
        if(position==end)playing=false;
    }
    void play(long now){
        seek(position>=end?start:position,now);playing=true;
    }
    void pause(long now){tick(now);playing=false;}
    void rate(int value,long now){
        tick(now);seek(position,now);rate=Math.min(200,Math.max(50,value));
    }
}
