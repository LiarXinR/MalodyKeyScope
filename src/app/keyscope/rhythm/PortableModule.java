package app.keyscope.rhythm;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.util.Log;

/** Stable Android-only contract with the optional local host. No Xposed dependency. */
public final class PortableModule implements Application.ActivityLifecycleCallbacks {
    private Activity host;
    private Panel panel;
    private int generation;

    public static Application.ActivityLifecycleCallbacks create(int api) {
        if(api!=1) throw new IllegalArgumentException("Unsupported host");
        return new PortableModule();
    }
    @Override public void onActivityResumed(Activity a){
        if(!a.getClass().getName().equals("me.mugzone.emiria.MainActivity")) return;
        int token=++generation;
        if(host!=a && panel!=null){panel.close();panel=null;}
        host=a;
        if(panel!=null) attach(a,token);
        else a.getWindow().getDecorView().postDelayed(()->attach(a,token),750);
    }
    private void attach(Activity a,int token){
        if(generation!=token || host!=a || a.isFinishing() || a.isDestroyed()) return;
        try {
            if(panel==null) panel=new Panel(a,true);
            panel.resume();
        } catch(RuntimeException | LinkageError e){Log.w("InsightCard","Panel unavailable",e);}
    }
    @Override public void onActivityPaused(Activity a){
        if(host==a){generation++;if(panel!=null) panel.pause();}
    }
    @Override public void onActivityDestroyed(Activity a){
        if(host==a){generation++;host=null;if(panel!=null) panel.close();panel=null;}
    }
    @Override public void onActivityStarted(Activity a){}
    @Override public void onActivityStopped(Activity a){}
    @Override public void onActivityCreated(Activity a,Bundle b){}
    @Override public void onActivitySaveInstanceState(Activity a,Bundle b){}
}
