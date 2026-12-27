package app.keyscope.rhythm;

import android.app.*;
import android.os.Bundle;
import android.util.Log;
import android.view.*;
import io.github.libxposed.api.XposedModule;

/** One host, main process only. The scene reader does not replace game methods. */
public final class Entry extends XposedModule {
    private static final String HOST="me.mugzone.emiria", TAG="InsightCard";
    private boolean main;
    @Override public void onModuleLoaded(ModuleLoadedParam p) {
        main=!p.isSystemServer() && HOST.equals(p.getProcessName());
    }
    @Override public void onPackageReady(PackageReadyParam p) {
        if(!main || !p.isFirstPackage() || !HOST.equals(p.getPackageName())) return;
        if(GameHosts.PORTABLE.equals(p.getApplicationInfo().className)) return;
        // Subscribe before UnityPlayer loads the game, not on first resume.
        try {
            System.loadLibrary("insightscene");
            Log.i(TAG,"Scene early subscription requested");
        } catch(LinkageError | SecurityException e) {
            Log.w(TAG,"Scene early load failed: "+e.getClass().getSimpleName());
        }
        try {
            hook(Instrumentation.class.getDeclaredMethod("callApplicationOnCreate",Application.class))
                .intercept(chain -> {
                    Object result=chain.proceed();
                    try {
                        Application app=(Application)chain.getArg(0);
                        if(HOST.equals(app.getPackageName())) {
                            app.registerActivityLifecycleCallbacks(new Lifecycle());
                            Log.i(TAG,"Malody lifecycle ready");
                        }
                    } catch(Throwable t) { Log.w(TAG,"Lifecycle unavailable",t); }
                    return result;
                });
        } catch(Throwable t) { Log.w(TAG,"Cannot attach module",t); }
    }
    static final class Lifecycle implements Application.ActivityLifecycleCallbacks {
        Panel panel;
        Activity current;
        int generation;
        private static boolean unity(View v) {
            if(v.getClass().getName().startsWith("com.unity3d.player.")) return true;
            if(v instanceof ViewGroup) {
                ViewGroup group=(ViewGroup)v;
                for(int i=0;i<group.getChildCount();i++) if(unity(group.getChildAt(i))) return true;
            }
            return false;
        }
        @Override public void onActivityResumed(Activity a) {
            current=a;
            int token=++generation;
            if(panel!=null && panel.a==a){attach(a,0,token);return;}
            a.getWindow().getDecorView().postDelayed(() -> attach(a,0,token),450);
        }
        void attach(Activity a,int attempt,int token) {
            if(generation!=token || current!=a || a.isDestroyed() || a.isFinishing()) return;
            try {
                View decor=a.getWindow().getDecorView();
                if(!unity(decor) && !a.getClass().getName().contains("UnityPlayer")) {
                    if(attempt<4) decor.postDelayed(()->attach(a,attempt+1,token),650);
                    else Log.i(TAG,"Unity view not found");
                    return;
                }
                if(panel!=null && panel.a!=a) {panel.close();panel=null;}
                if(panel==null) panel=new Panel(a,true);
                panel.resume();
            } catch(Throwable t) { Log.w(TAG,"Card unavailable",t); }
        }
        @Override public void onActivityPaused(Activity a) {
            if(current==a) current=null;
            if(panel!=null && panel.a==a) panel.pause();
        }
        @Override public void onActivityDestroyed(Activity a) {
            if(panel!=null && panel.a==a) {panel.close();panel=null;}
        }
        @Override public void onActivityCreated(Activity a,Bundle b) {}
        @Override public void onActivityStarted(Activity a) {}
        @Override public void onActivityStopped(Activity a) {}
        @Override public void onActivitySaveInstanceState(Activity a,Bundle b) {}
    }
}
