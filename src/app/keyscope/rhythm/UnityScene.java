package app.keyscope.rhythm;

import android.app.Activity;
import android.os.*;
import android.util.Log;
import app.keyscope.host.HostScene;
import android.view.*;
import java.lang.reflect.*;

/** Read-only adapter for compatible game builds.
 * Android's UI thread never invokes Unity APIs. Only one read can be pending. */
final class UnityScene {
    private static final String TAG="InsightCard";
    private static native int readScene();
    private static native String readSelectedPath(int source);
    private static native int readRate();
    private static native String readReplay(int source);
    private static native String readReplayClock();
    private LaneAcc lanes=new LaneAcc();
    private String laneHash="";
    private volatile long nextSelection;
    private volatile int resultTries;
    void refreshResult(){resultTries=0;}
    // Reuse the selection channel so existing portable hosts need no update.
    // No periodic Unity calls: one request on entry or when a preview opens.
    void skinFolder(int keys,java.util.function.Consumer<String> done){
        if(disabled||dispatch==null||panel.closed||keys<1||keys>18||panel.state.playing()){
            done.accept(null);return;
        }
        int token=generation;
        java.util.concurrent.atomic.AtomicBoolean delivered=new java.util.concurrent.atomic.AtomicBoolean();
        Runnable timeout=()->{if(delivered.compareAndSet(false,true))done.accept(null);};
        // Use an independent handler so pause() cannot cancel a pipe response.
        Handler response=new Handler(Looper.getMainLooper());
        response.postDelayed(timeout,400);
        try{
            dispatch.post(()->{
                if(delivered.get()||token!=generation)return;
                String name=null;
                try{
                    int code=2000000+keys;
                    name=portable?HostScene.readSelectedPath(code):readSelectedPath(code);
                }catch(RuntimeException|LinkageError unavailable){ /* saved configuration */ }
                String folder=name;
                response.post(()->{
                    if(!delivered.compareAndSet(false,true))return;
                    response.removeCallbacks(timeout);
                    done.accept(token==generation?folder:null);
                });
            });
        }catch(Exception|LinkageError unavailable){timeout.run();}
    }
    private volatile int previousCapture;
    void recheck() {
        nextSelection=0;
        if(disabled) {
            disabled=false;
            previous=-1;
            resume();
        }
    }
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Panel panel;
    private final boolean portable;
    private volatile int generation;
    private boolean disabled;
    private int attempts,previous=-1;
    private interface Dispatch { void post(Runnable action) throws Exception; }
    private Dispatch dispatch;
    private View boundPlayer;

    UnityScene(Panel panel) {
        this.panel=panel;
        portable=GameHosts.PORTABLE.equals(panel.a.getApplication().getClass().getName());
    }
    private static View player(View view) {
        if(view.getClass().getName().equals("com.unity3d.player.UnityPlayer")) return view;
        if(view instanceof ViewGroup) {
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) {
                View found=player(group.getChildAt(i));
                if(found!=null) return found;
            }
        }
        return null;
    }
    // Unity 2022 has several Android player variants. Prefer the named queue.
    // If unavailable, accept only the UnityMain looper of this UnityPlayer.
    private static Dispatch dispatcher(View view) throws Exception {
        for(String name:new String[]{"invokeOnMainThread","queueGLThreadEvent"}) {
            try {
                Method method=view.getClass().getDeclaredMethod(name,Runnable.class);
                method.setAccessible(true);
                return job->method.invoke(view,job);
            } catch(NoSuchMethodException ignored) {}
        }
        for(Field f:view.getClass().getDeclaredFields()) {
            if(Modifier.isStatic(f.getModifiers()) || !Thread.class.isAssignableFrom(f.getType())
                    || !f.getType().getName().startsWith("com.unity3d.player.")) continue;
            f.setAccessible(true);
            Thread thread=(Thread)f.get(view);
            if(thread==null || !"UnityMain".equals(thread.getName())) continue;
            for(Field h:thread.getClass().getDeclaredFields()) {
                if(Modifier.isStatic(h.getModifiers()) || !Handler.class.isAssignableFrom(h.getType())) continue;
                h.setAccessible(true);
                Handler handler=(Handler)h.get(thread);
                if(handler!=null && handler.getLooper().getThread()==thread) {
                    Handler queue=new Handler(handler.getLooper());
                    return job->{if(!queue.post(job)) throw new IllegalStateException();};
                }
            }
        }
        return null;
    }
    void resume() {
        // A previous fallback watcher may have been released in the background.
        disabled=false;
        previousCapture=-1;
        previous=-1;
        nextSelection=0;
        int token=++generation;
        attempts=0;
        if(dispatch!=null) begin(token);
        else ui.postDelayed(()->begin(token),900);
    }
    void resumeExisting() {
        if(disabled || dispatch==null){resume();return;}
        nextSelection=0;
        attempts=0;
        begin(++generation);
    }
    void pause() {
        generation++;
        ui.removeCallbacksAndMessages(null);
    }
    void disable(String reason) {
        disabled=true;
        pause();
        Log.w(TAG,"Scene fallback: "+reason);
        panel.sceneSource(false,reason);
    }
    private void begin(int token) {
        if(token!=generation) return;
        try {
            Activity a=panel.a;
            View view=player(a.getWindow().getDecorView());
            if(dispatch!=null && view!=null && view==boundPlayer){
                schedule(token,0);
                return;
            }
            String version=a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName;
            dispatch=view==null?null:dispatcher(view);
            if(dispatch==null) {
                if(++attempts<5) ui.postDelayed(()->begin(token),600);
                else disable("UnityMain unavailable");
                return;
            }
            if(!portable) System.loadLibrary("insightscene");
            boundPlayer=view;
            Log.i(TAG,"Scene reader loaded for Malody "+version);
            schedule(token,0);
        } catch(Exception | LinkageError e) {disable(e.getClass().getSimpleName());}
    }
    private void schedule(int token,int delay) {
        ui.postDelayed(()->{
            if(token!=generation) return;
            try {
                dispatch.post(()->{
                    if(token!=generation) return;
                    if(Looper.myLooper()==Looper.getMainLooper()
                            || !"UnityMain".equals(Thread.currentThread().getName())) {
                        ui.post(()->{if(token==generation) disable("unexpected game thread");});
                        return;
                    }
                    try {
                        int result=portable?HostScene.readScene():readScene();
                        ui.post(()->accept(token,result));
                        boolean changed=previousCapture!=result;
                        if(changed) {previousCapture=result;resultTries=0;}
                        if(changed||result!=2||!panel.showHud(result)||!panel.laneAcc()){
                            if(!laneHash.isEmpty()){lanes.reset();laneHash="";}
                        }
                        if(panel.showHud(result)){
                            try {
                                String packet=portable?(result==6?HostScene.readReplayClock():HostScene.readSelectedPath(2)):
                                    (result==6?readReplayClock():readSelectedPath(2));
                                ui.post(()->{if(token==generation && previous==result) panel.hud.sample(packet);});
                                int keys=panel.hud.liveKeys();
                                if(result==2&&panel.laneAcc()&&LaneAcc.supported(keys)){
                                    LaneAcc.Stats current=null;
                                    if(lanes.keys()!=keys)lanes=new LaneAcc(keys);
                                    if(packet!=null&&packet.length()>32&&packet.charAt(32)==','){
                                        String hash=packet.substring(0,32);
                                        if(!hash.equals(laneHash)){lanes.reset();laneHash=hash;}
                                        int offset=1000000+lanes.start();
                                        String batch=portable?HostScene.readSelectedPath(offset):readSelectedPath(offset);
                                        if(lanes.accept(batch))current=lanes.stats(panel.laneOptions().middle());
                                    }
                                    LaneAcc.Stats values=current;
                                    ui.post(()->{if(token==generation&&previous==2)panel.hud.accuracy(values);});
                                }
                            } catch(LinkageError | RuntimeException ignored) {}
                        }
                        if((result==3&&panel.history.enabled()) || (result==6&&panel.history.needsPlayback())) {
                            if(resultTries++<18) {
                                String key=portable?HostScene.readSelectedPath(result):readSelectedPath(result);
                                if(key!=null && key.length()==54) {
                                    resultTries=18;
                                    String payload=portable?HostScene.readReplay(result):readReplay(result);
                                    ui.post(()->{
                                        if(token==generation && previous==result)
                                            panel.history.capture(key,payload,result==6);
                                    });
                                }
                            }
                        }
                        if(result!=1 && (result!=5 || !panel.roomCard())) nextSelection=0;
                        else if(SystemClock.uptimeMillis()>=nextSelection) {
                            nextSelection=SystemClock.uptimeMillis()+(result==5?600:250);
                            try {
                                String selected=portable?HostScene.readSelectedPath(result):readSelectedPath(result);
                                boolean open=selected!=null && !selected.equals("\nclosed") && !selected.startsWith("\n!");
                                int rate=open?(portable?HostScene.readRate():readRate()):0;
                                if(selected!=null && selected.startsWith("\n!"))
                                    nextSelection=SystemClock.uptimeMillis()+3000;
                                ui.post(()->{
                                    if(token==generation && previous==result) {
                                        panel.library.selected(selected);
                                        panel.gameRate(rate);
                                    }
                                });
                            } catch(LinkageError | RuntimeException e) {
                                nextSelection=SystemClock.uptimeMillis()+3000;
                                Log.w(TAG,"Scene selection query unavailable");
                            }
                        }
                    } catch(LinkageError | RuntimeException e) {
                        ui.post(()->{if(token==generation) disable("JNI unavailable");});
                    }
                });
            } catch(Exception | LinkageError e) {disable("Unity queue unavailable");}
        },delay);
    }
    void accept(int token,int result) {
        if(token!=generation) return;
        if(result==-2) {schedule(token,16);return;}
        if((result==-1 || result==-6 || result==-7 || result==-8) && ++attempts<32) {schedule(token,450);return;}
        if(result<0) {disable("reader "+result);return;}
        attempts=0;
        if(result!=previous) {
            previous=result;
            CardState.Scene scene=decode(result);
            Log.i(TAG,"Scene Unity "+scene);
            panel.sceneSource(true,"");
            panel.onScene(scene);
            nextSelection=0;
            if(result!=1 && result!=5) panel.gameRate(0);
        }
        schedule(token,result==1?130:panel.showHud(result)?220:320);
    }
    static CardState.Scene decode(int result) {
        switch(result) {
            case 1: return CardState.Scene.SELECTION;
            case 2: return CardState.Scene.PLAY;
            case 3: return CardState.Scene.RESULT;
            case 4: return CardState.Scene.HOME;
            case 5: return CardState.Scene.ROOM;
            case 6: return CardState.Scene.REPLAY;
            default:return CardState.Scene.OTHER;
        }
    }
}
