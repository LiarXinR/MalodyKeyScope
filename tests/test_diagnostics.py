"""Exercise the Android report formatter offline with synthetic private values."""
from pathlib import Path
from tempfile import TemporaryDirectory
import subprocess

root=Path(__file__).resolve().parents[1]
src=root/'src/app/keyscope/rhythm'
stubs={
'SharedPreferences.java':"""package android.content;
public class SharedPreferences extends java.util.HashMap<String,Object>{
 public String getString(String k,String v){return (String)getOrDefault(k,v);}
 public long getLong(String k,long v){return (Long)getOrDefault(k,v);}
 public int getInt(String k,int v){return (Integer)getOrDefault(k,v);}
 public boolean getBoolean(String k,boolean v){return (Boolean)getOrDefault(k,v);}
 public boolean contains(String k){return containsKey(k);}
 public Editor edit(){return new Editor();}
 public class Editor{
   public Editor putString(String k,String v){put(k,v);return this;}
   public Editor putInt(String k,int v){put(k,v);return this;}
   public Editor putLong(String k,long v){put(k,v);return this;}
   public Editor clear(){SharedPreferences.this.clear();return this;}
   public void apply(){}
 }
}""",
'Context.java':"""package android.content;
public class Context{
 private java.util.Map<String,SharedPreferences> map=new java.util.HashMap<>();
 public String getPackageName(){return "app.keyscope.rhythm";}
 public SharedPreferences getSharedPreferences(String name,int flags){return map.computeIfAbsent(name,k->new SharedPreferences());}
 public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}
}""",
'PackageManager.java':"""package android.content.pm;
public class PackageManager{
 public static class NameNotFoundException extends Exception{}
 public PackageInfo getPackageInfo(String id,int f)throws NameNotFoundException{
  PackageInfo p=new PackageInfo();p.versionName=id.contains("PRIVATE")?"PRIVATE-nickname":"1.0.3-preview";return p;
 }
}""",
'PackageInfo.java':"""package android.content.pm;
public class PackageInfo{public String versionName; public long getLongVersionCode(){return 392;}}""",
'Build.java':"""package android.os;
public class Build{public static class VERSION{public static final int SDK_INT=35;}}""",
'DiagnosticCheck.java':"""package app.keyscope.rhythm;
import android.content.*;
class GameHosts{
 static final int BUILD=43;
 static final String ROOT="me.mugzone.emiria",LAB="app.keyscope.lab";
 static String last(Context c){return "third.PRIVATE.user";}
 static boolean portable(Context c,String h){return true;}
 static String loaderVersion(Context c,String h){return "1.0";}
 static String label(Context c,String host){return "共存版 "+host;}
}
class SettingsReceiver{
 static final String APP="app.keyscope.rhythm";
 static SharedPreferences prefs(Context c){return c.getSharedPreferences("display",0);}
 static Options read(Context c){return new Options();}
}
class Options{
 static final int ENABLED=1,DISABLE_LIVE_DAN=128,DISABLE_REPLAY_DAN=512;
 boolean has(int flag){return flag==1;}
 int threads(){return 2;}
}
public class DiagnosticCheck{
 public static void main(String[] args){
  Context c=new Context();
  SettingsReceiver.prefs(c).put("token","PRIVATE-token");
  Throwable e=new java.io.IOException("暂停恢复 /storage/PRIVATE/PRIVATE-song.mrv user=PRIVATE token=PRIVATE");
  for(int i=0;i<8;i++)Diagnostics.error(c,Issue.Area.GAME_RESULT,e);
  String text=Diagnostics.report(c);
  assert !text.contains("PRIVATE")&&text.contains("暂停恢复")&&text.contains("共存版");
  assert text.indexOf("暂停恢复")==text.lastIndexOf("暂停恢复");
  for(int i=0;i<50;i++)Diagnostics.error(c,i%2==0?Issue.Area.MATCH:Issue.Area.HISTORY,e);
  text=Diagnostics.report(c);
  assert text.split("暂停恢复",-1).length==41;
  assert !text.contains("PRIVATE");
  assert text.indexOf("历史成绩")<text.indexOf("回放匹配");
  assert !c.getSharedPreferences("diagnostic-events",0).toString().contains("PRIVATE");
  Diagnostics.clear(c);
  assert !Diagnostics.report(c).contains("暂停恢复");
  assert SettingsReceiver.prefs(c).contains("token");
  System.out.println("PASS report, redaction, 40-entry cap, deduplication, order and reset");
 }
}"""
}
with TemporaryDirectory(dir=root/'build') as temp:
    out=Path(temp)
    for name,data in stubs.items():(out/name).write_text(data,encoding='utf8')
    subprocess.run(['javac','--release','11','-encoding','UTF-8','-d',out,*out.glob('*.java'),
                    src/'Diagnostics.java',src/'Issue.java',src/'GameSupport.java'],check=True)
    subprocess.run(['java','-ea','-cp',out,'app.keyscope.rhythm.DiagnosticCheck'],check=True)
