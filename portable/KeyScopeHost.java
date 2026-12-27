package app.keyscope.host;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;
import dalvik.system.PathClassLoader;
import java.io.File;

/** Local host v1. Only accept the installed release, never files supplied by other apps. */
public final class KeyScopeHost extends Application {
    private static final String APP="app.keyscope.rhythm", TAG="KeyScopeHost";
    private static final String CERT="3a7d61d48fd404d7e0eabc991985ec2386d9c4a6655cf1b58444bc6d5fe62572";

    @Override public void onCreate(){
        super.onCreate();
        if(Build.VERSION.SDK_INT<28 || !getPackageName().equals(Application.getProcessName())) return;
        try {
            PackageManager pm=getPackageManager();
            PackageInfo info=pm.getPackageInfo(APP,0);
            byte[] hash=new byte[32];
            for(int i=0;i<32;i++) hash[i]=(byte)Integer.parseInt(CERT.substring(i*2,i*2+2),16);
            if(!pm.hasSigningCertificate(APP,hash,PackageManager.CERT_INPUT_SHA256)
                    || info.getLongVersionCode()<40 || !info.applicationInfo.enabled){
                Log.w(TAG,"Compatible signed companion required");return;
            }
            ApplicationInfo app=info.applicationInfo;
            if(!app.sourceDir.equals(pm.getApplicationInfo(APP,0).sourceDir)) return;
            // The scene bridge needs the host's Unity namespace, unlike the standalone estimators.
            File reader=new File(app.nativeLibraryDir,"libinsightscene.so");
            System.load(reader.isFile()?reader.getAbsolutePath():app.sourceDir+"!/lib/arm64-v8a/libinsightscene.so");
            String libs=app.nativeLibraryDir+File.pathSeparator+app.sourceDir+"!/lib/arm64-v8a";
            PathClassLoader loader=new PathClassLoader(app.sourceDir,libs,getClassLoader());
            Class<?> type=loader.loadClass("app.keyscope.rhythm.PortableModule");
            if(type.getClassLoader()!=loader) return;
            ActivityLifecycleCallbacks module=(ActivityLifecycleCallbacks)type.getMethod("create",int.class).invoke(null,1);
            if(module!=null) registerActivityLifecycleCallbacks(module);
            Log.i(TAG,"API 1 companion build "+info.getLongVersionCode());
        } catch(PackageManager.NameNotFoundException e){Log.i(TAG,"Companion not installed");}
        catch(ReflectiveOperationException | LinkageError | RuntimeException e){
            Log.w(TAG,"Module unavailable: "+e.getClass().getSimpleName(),e);
        }
    }
}
