package app.keyscope.rhythm;

import android.os.*;
import android.util.Log;
import java.io.*;
import java.util.*;

/** Mirrors game scene messages, independently of file reads in the chart browser. */
final class SceneWatch {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final HandlerThread thread=new HandlerThread("InsightScenes",android.os.Process.THREAD_PRIORITY_BACKGROUND);
    private final Handler worker;
    private final Panel panel;
    private final File dir;
    private final SceneLog reader;
    private final Set<String> queued=new HashSet<>();
    private FileObserver watch;
    private CardState.Scene last=CardState.Scene.OTHER;
    private volatile boolean closed;

    SceneWatch(Panel panel,File files) {
        this.panel=panel;
        dir=new File(files,"log");
        reader=new SceneLog(dir,scene->{
            // Unity can print the same call stack in several different forms.
            if(scene==last) return;
            last=scene;
            ui.post(()->{
                if(closed) return;
                Log.i("InsightCard","Scene "+scene);
                panel.onScene(scene);
            });
        });
        thread.start();
        worker=new Handler(thread.getLooper());
        worker.post(this::start);
    }

    @SuppressWarnings("deprecation")
    private void start() {
        if(closed) return;
        try {
            if(!dir.isDirectory()) {
                worker.postDelayed(this::start,3000);
                return;
            }
            if(!dir.getAbsoluteFile().equals(dir.getCanonicalFile())) return;
            reader.baseline();
            watch=new FileObserver(dir.getPath(),FileObserver.MODIFY|FileObserver.CLOSE_WRITE|
                    FileObserver.CREATE|FileObserver.DELETE|FileObserver.MOVED_FROM|FileObserver.MOVED_TO) {
                @Override public void onEvent(int event,String path) {
                    if(closed || !SceneLog.accepted(path)) return;
                    synchronized(queued) {if(!queued.add(path)) return;}
                    worker.postDelayed(()->{
                        synchronized(queued) {queued.remove(path);}
                        if(closed) return;
                        try {reader.changed(path);}
                        catch(IOException | RuntimeException ignored) { /* file rotated or busy */ }
                    },35);
                }
            };
            watch.startWatching();
            Log.i("InsightCard","Scene watch started");
        } catch(IOException | RuntimeException ignored) {
            Log.w("InsightCard","No scene log available");
        }
    }
    void close() {
        closed=true;
        worker.post(()->{
            if(watch!=null) watch.stopWatching();
            thread.quitSafely();
        });
    }
}
