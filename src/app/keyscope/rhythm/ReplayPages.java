package app.keyscope.rhythm;

/** Page and transport math in original (unscaled) chart milliseconds. */
final class ReplayPages {
    final Rejudge.Detail notes;
    final int start,end;
    final double rate;
    int columns=5,span=2500,position;
    private final int[] latest;
    private long baseTime;
    private int basePosition;
    boolean playing;
    ReplayPages(Rejudge.Detail notes,double rate,int selected) {
        this.notes=notes;this.rate=rate;
        start=Math.min(0,notes.notes[0].h-250);
        int tail=0;
        latest=new int[notes.notes.length];
        for(int i=0;i<latest.length;i++) {
            Rework.Note n=notes.notes[i];
            tail=Math.max(tail,n.hold?n.t:n.h);
            latest[i]=tail;
        }
        end=tail+500;
        position=selected==0?start:notes.notes[selected].h;
    }
    ReplayPages rejudge(Rejudge.Detail detail,int selected){
        if(detail.notes.length!=notes.notes.length)throw new IllegalArgumentException("回放音符数已变化");
        ReplayPages next=new ReplayPages(detail,rate,selected);
        next.columns=columns;next.span=span;
        next.position=next.clamp(position);
        next.baseTime=baseTime;next.basePosition=basePosition;
        next.playing=playing;
        return next;
    }
    int firstVisible(int time) {
        int lo=0,hi=latest.length;
        while(lo<hi) {
            int mid=(lo+hi)>>>1;
            if(latest[mid]<time) lo=mid+1;else hi=mid;
        }
        return lo;
    }
    int width(){return span*columns;}
    int page(){return Math.min(position-start,end-start-1)/width();}
    int origin(){return start+page()*width();}
    int pages(){return (end-start+width()-1)/width();}
    int column(){return Math.min(columns-1,(position-origin())/span);}
    int clamp(int t){return Math.min(end,Math.max(start,t));}
    void seek(int time,long now){baseTime=now;position=basePosition=clamp(time);}
    void play(long now){seek(position>=end?start:position,now);playing=true;}
    void advance(long now) {
        if(!playing) return;
        position=clamp(basePosition+(int)Math.round((now-baseTime)*rate));
        if(position>=end) playing=false;
    }
    void followAudio(int mediaPosition,int offset,long now) {
        if(!playing) return;
        // Decoder startup and buffering can repeat or slightly regress a sample.
        // Hold the playhead there instead of seeking the audio to catch a timer.
        seek(Math.max(position,mediaPosition+offset),now);
        if(position>=end) playing=false;
    }
    int nearest(int lane,int time) {
        int best=notes.closest(time),distance=span;
        for(int i=firstVisible(time-span);i<latest.length && notes.notes[i].h<=time+distance;i++) {
            Rework.Note note=notes.notes[i];
            if(note.k!=lane) continue;
            int gap=note.hold && time>=note.h && time<=note.t?0:Math.abs(note.h-time);
            if(gap<distance){best=i;distance=gap;}
        }
        return best;
    }
}
