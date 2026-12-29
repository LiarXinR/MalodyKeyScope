package app.keyscope.rhythm;

import android.content.Context;
import android.content.pm.PackageManager;

/** Select the last game that actually completed the Binder handshake. */
final class GameHosts {
    // Compiled into the running game module. The installed App can be newer.
    static final int BUILD=63;
    static final String PORTABLE="app.keyscope.host.KeyScopeHost";
    static final String ROOT="me.mugzone.emiria", LAB="app.keyscope.lab", KEY="linkedGame";
    private static final byte[] LAB_CERT=digest("a00d59f23f01c9a87cc5a8373881ba6711e17e32e135b8a8b813125213cabaed");
    private static final byte[] APP_CERT=digest("3a7d61d48fd404d7e0eabc991985ec2386d9c4a6655cf1b58444bc6d5fe62572");
    private static byte[] digest(String hex){
        byte[] bytes=new byte[hex.length()/2];
        for(int i=0;i<bytes.length;i++) bytes[i]=(byte)Integer.parseInt(hex.substring(2*i,2*i+2),16);
        return bytes;
    }
    private static final String LOCAL="cde275deacc525c73a79c9b1527a8f96638fbc45c87349ebad4dfcc6b8fc9a79";
    static boolean custom(Context app,String name){
        if(name==null || name.isEmpty())return false;
        PackageManager pm=app.getPackageManager();
        try {
            if(!PORTABLE.equals(pm.getApplicationInfo(name,0).className)) return false;
            String cert=app.getSharedPreferences("exports",0).getString(name,LOCAL);
            String selected=LocalSigner.choice(app);
            return (!selected.isEmpty()&&pm.hasSigningCertificate(name,digest(selected),PackageManager.CERT_INPUT_SHA256))
                || pm.hasSigningCertificate(name,digest(cert),PackageManager.CERT_INPUT_SHA256)
                || pm.hasSigningCertificate(name,digest(LOCAL),PackageManager.CERT_INPUT_SHA256);
        } catch(PackageManager.NameNotFoundException | SecurityException ignored){return false;}
    }
    static String sender(Context app,int uid){
        if(uid<0) return null;
        PackageManager pm=app.getPackageManager();
        String[] names=pm.getPackagesForUid(uid);
        if(names==null || names.length!=1) return null;
        String name=names[0];
        if(ROOT.equals(name)) return ROOT;
        if(LAB.equals(name) && pm.hasSigningCertificate(name,LAB_CERT,PackageManager.CERT_INPUT_SHA256)) return LAB;
        return custom(app,name)?name:null;
    }
    static boolean localOnly(Context host){
        if(!LAB.equals(host.getPackageName())) return false;
        PackageManager pm=host.getPackageManager();
        try {
            return pm.getPackageInfo(SettingsReceiver.APP,0).getLongVersionCode()<37 ||
                !pm.hasSigningCertificate(SettingsReceiver.APP,APP_CERT,PackageManager.CERT_INPUT_SHA256);
        } catch(PackageManager.NameNotFoundException | SecurityException e){return true;}
    }
    static String last(Context app){
        String name=SettingsReceiver.prefs(app).getString(KEY,"");
        return LAB.equals(name) || ROOT.equals(name) || custom(app,name)?name:"";
    }
    static String loaderVersion(Context app,String name){
        try(java.io.InputStream in=app.getAssets().open("host.bin")){
            java.io.ByteArrayOutputStream buf=new java.io.ByteArrayOutputStream();
            GamePackage.copy(in,buf,65536);
            return GamePackage.loaderVersion(new java.io.File(app.getPackageManager().getApplicationInfo(name,0).sourceDir),buf.toByteArray());
        }catch(Exception e){return null;}
    }
    static boolean portable(Context app,String name){
        if(name==null||name.isEmpty())return false;
        try{return PORTABLE.equals(app.getPackageManager().getApplicationInfo(name,0).className);}
        catch(PackageManager.NameNotFoundException ignored){return false;}
    }
    static String label(Context app,String name){
        if(ROOT.equals(name)) try {
            if(PORTABLE.equals(app.getPackageManager().getApplicationInfo(name,0).className))
                return "免 Root 版";
        } catch(PackageManager.NameNotFoundException ignored){}
        if(!ROOT.equals(name) && custom(app,name)) return "共存版 · "+name;
        return LAB.equals(name)?"免 Root 版":ROOT.equals(name)?"Root 版 · LSPosed":"等待游戏连接";
    }
}
