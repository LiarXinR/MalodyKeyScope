package app.keyscope.rhythm;

import android.media.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.ExecutorService;

/** Shared clock, audio focus and seek lifecycle for both replay views. */
abstract class ReplayPlayback {
    static final int AUDIO=11;
    final Preview app;
    final ReplayStore.Analysis source;
    Rejudge.Detail notes;
    ReplayPages book;
    final ExecutorService worker;
    int selected;
    TextView play,music;
    Window window;
    boolean tracking;
    abstract void update();
    ReplayPlayback(Preview app,ReplayStore.Analysis item,Rejudge.Detail notes,int index,ExecutorService worker){
        this.app=app;source=item;this.notes=notes;this.worker=worker;selected=index;
        book=new ReplayPages(notes,item.r.rate,index);
        audio=(AudioManager)app.getSystemService(android.content.Context.AUDIO_SERVICE);
        window=app.getWindow();
    }
    void rejudge(Rejudge.Detail next){
        if(notes==next)return;
        book=book.rejudge(next,selected);
        notes=next;
    }
    void closePlayback(){
        if(closed) return;
        closed=true;loading++;pause();releasePlayer();
    }
    void toggleMusic(){
        if(!prepared) chooseMusic();
        else {enabled=!enabled;syncMusic(true);soundLabel();}
    }
    private volatile int loading;
    volatile boolean closed;
    private MediaPlayer player;
    private boolean prepared,enabled=true,sounding;
    private long waitStart;
    private boolean preparing,seeking,completed;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private int desired=-1,inFlight=-1,seekCount;
    private final Runnable seekTimeout=()->{if(seeking && !closed) audioFailed();};
    private AudioFocusRequest focus;
    private final AudioManager audio;
    private final Choreographer display=Choreographer.getInstance();
    private final ReplayFrames pace=new ReplayFrames();
    private final Choreographer.FrameCallback frame=this::onVsync;
    private int audioDuration;
    void go(int t,int index) {
        book.seek(t,SystemClock.uptimeMillis());
        selected=index<0?notes.closest(book.position):index;
        if(!tracking) syncMusic(true);
        update();
    }
    void start(){
        if(closed) return;
        waitStart=SystemClock.uptimeMillis();seekCount=0;
        book.play(waitStart);
        play.setText("Ⅱ 暂停");
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        syncMusic(true);
        display.removeFrameCallback(frame);
        pace.reset(app.targetFps());
        selected=Math.max(0,notes.lower(book.position+1)-1);
        update();
        display.postFrameCallback(frame);
    }
    void pause(){
        if(sounding || seeking || completed)
            android.util.Log.i("InsightCard","Preview audio stop, seeks "+seekCount);
        display.removeFrameCallback(frame);book.playing=false;
        play.setText("▶ 播放");
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        syncMusic(false);
        if(!closed) update();
    }
    private void onVsync(long frameTimeNanos){
        if(!book.playing || closed) return;
        if(!pace.due(frameTimeNanos)){display.postFrameCallback(frame);return;}
        int previous=book.position;
        long now=SystemClock.uptimeMillis();
        if(preparing && enabled && now-waitStart<3000) {
            book.seek(book.position,now);
        } else if(seeking && enabled) {
            book.seek(book.position,now);
        } else if(sounding && player!=null) {
            try {
                book.followAudio(player.getCurrentPosition(),source.c.audioStart,now);
            } catch(IllegalStateException error){audioFailed();}
        } else {
            if(preparing) {enabled=false;music.setText("静音");}
            book.advance(now);
        }
        syncMusic(false);
        if(previous!=book.position || !book.playing){
            selected=Math.max(0,notes.lower(book.position+1)-1);
            update();
        }
        if(book.playing) display.postFrameCallback(frame);else pause();
    }
    void chooseMusic(){
        pause();app.startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(android.content.Intent.CATEGORY_OPENABLE).setType("audio/*"),AUDIO);
    }
    private void soundLabel(){music.setText(!prepared?"选音乐":enabled?"音乐开":"静音");}
    private void releasePlayer(){
        handler.removeCallbacks(seekTimeout);
        desired=inFlight=-1;
        sounding=prepared=preparing=seeking=completed=false;
        if(player!=null){player.release();player=null;}
        if(focus!=null){audio.abandonAudioFocusRequest(focus);focus=null;}
    }
    private void audioFailed(){
        releasePlayer();soundLabel();
    }
    void loadMusic(Uri manual){
        int ticket=++loading;
        releasePlayer();music.setText("载入音乐");preparing=enabled=true;
        worker.execute(()->{
            ParcelFileDescriptor fd=null;
            try {
                if(closed || ticket!=loading) return;
                if(manual!=null) fd=app.getContentResolver().openFileDescriptor(manual,"r");
                else {
                    // Seekable, unlinked cache file. Only the open descriptors keep it alive.
                    File track=File.createTempFile("preview-",".audio",app.getCacheDir());
                    try(RandomAccessFile file=new RandomAccessFile(track,"rw")){
                        if(!track.delete()) throw new IOException("无法创建临时音轨");
                        try(FileOutputStream out=new FileOutputStream(file.getFD())){
                            HistoryLink.music(source.r.md5,out,()->ticket!=loading || closed);
                            file.seek(0);
                            fd=ParcelFileDescriptor.dup(file.getFD());
                        }
                    } finally {if(track.exists()) track.delete();}
                }
                if(fd==null) throw new IOException("音乐不可用");
                ParcelFileDescriptor ready=fd;
                app.runOnUiThread(()->prepare(ready,ticket));
            } catch(Exception ex) {
                if(fd!=null) try{fd.close();}catch(IOException ignored){}
                app.runOnUiThread(()->{if(!closed && ticket==loading) audioFailed();});
            }
        });
    }
    private void prepare(ParcelFileDescriptor descriptor,int ticket){
        try(ParcelFileDescriptor fd=descriptor) {
            if(ticket!=loading || closed) return;
            player=new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            player.setDataSource(fd.getFileDescriptor());
            player.setOnErrorListener((p,what,extra)->{if(p==player) audioFailed();return true;});
            player.setOnSeekCompleteListener(p->{
                if(p!=player || closed || !seeking) return;
                handler.removeCallbacks(seekTimeout);
                seeking=false;
                if(!enabled || !book.playing || desired<0) return;
                if(desired!=inFlight) {syncMusic(true);return;}
                try {beginSound();} catch(RuntimeException ex){audioFailed();}
            });
            player.setOnCompletionListener(p->{
                if(p!=player || closed || !sounding || seeking) return;
                completed=true;sounding=false;
                book.seek(book.position,SystemClock.uptimeMillis());
                dropFocus();
            });
            player.setOnPreparedListener(p->{
                if(p!=player || closed) return;
                try {audioDuration=p.getDuration();}
                catch(IllegalStateException error){audioFailed();return;}
                preparing=false;prepared=true;
                soundLabel();syncMusic(true);
            });
            player.prepareAsync();
        } catch(Exception ex){if(!closed && ticket==loading) audioFailed();}
    }
    private void dropFocus(){
        if(focus!=null){audio.abandonAudioFocusRequest(focus);focus=null;}
    }
    private void beginSound(){
        if(!book.playing || closed || !prepared || !enabled) return;
        if(Math.abs(book.rate-1)>.0001)
            player.setPlaybackParams(new PlaybackParams().setSpeed((float)book.rate).setPitch(1f));
        player.start();sounding=true;
        android.util.Log.i("InsightCard","Preview audio playing");
        book.seek(book.position,SystemClock.uptimeMillis());
    }
    private void syncMusic(boolean seekNow){
        if(seekNow) completed=false;
        if(!prepared) return;
        try {
            int t=book.position-source.c.audioStart;
            if(!book.playing || !enabled || completed || t<0 || t>=audioDuration) {
                desired=-1;
                if(sounding){player.pause();sounding=false;}
                dropFocus();
                return;
            }
            if((sounding || seeking) && !seekNow) return;
            if(sounding){player.pause();sounding=false;}
            if(focus==null){
                focus=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setOnAudioFocusChangeListener(change->{if(change<0 && !closed && book.playing) pause();}).build();
                if(audio.requestAudioFocus(focus)!=AudioManager.AUDIOFOCUS_REQUEST_GRANTED){
                    enabled=false;focus=null;soundLabel();return;
                }
            }
            desired=t;
            if(seeking) return;
            // No periodic resync seeks. A prepared player already at the target
            // (especially a fresh track at 0 ms) starts directly.
            if(Math.abs(player.getCurrentPosition()-t)<=16) {beginSound();return;}
            seeking=true;inFlight=t;seekCount++;
            handler.postDelayed(seekTimeout,3500);
            player.seekTo(t,MediaPlayer.SEEK_CLOSEST);
        } catch(RuntimeException ex){audioFailed();}
    }
}
