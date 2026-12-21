"""JVM integration test for Library, with a simulated UI queue and OPEN events."""
from pathlib import Path
import os, subprocess, tempfile

root=Path(__file__).resolve().parents[1]
os.chdir(root)
src=root/'src/app/keyscope/rhythm'
gson=next((Path.home()/'.gradle/caches/modules-2/files-2.1/com.google.code.gson/gson/2.10.1').glob('*/*.jar'))
work=Path(tempfile.mkdtemp(dir=root/'build'))
def stub(name,body):
    package='android.util' if name=='Log' else 'android.widget' if name=='TextView' else 'android.os'
    (work/(name+'.java')).write_text('package '+package+'; public '+body,encoding='utf8')
stub('Looper','class Looper {public static Looper getMainLooper(){return null;}}')
stub('Handler','''class Handler {
    public Handler(Looper l){}
    public static java.util.Queue<Runnable> tasks=new java.util.concurrent.ConcurrentLinkedQueue<>();
    public void post(Runnable r){tasks.add(r);}
    public void postDelayed(Runnable r,long delay){tasks.add(r);}
    public void removeCallbacks(Runnable r){tasks.remove(r);}
}''')
stub('SystemClock','class SystemClock {public static long uptimeMillis(){return System.currentTimeMillis();}}')
stub('FileObserver','''abstract class FileObserver {
    public static final int OPEN=32,CREATE=256,MOVED_TO=128,CLOSE_WRITE=8;
    public static java.util.Map<String,FileObserver> active=new java.util.concurrent.ConcurrentHashMap<>();
    final String dir;
    public FileObserver(String dir,int flags){this.dir=dir;}
    public void startWatching(){active.put(dir,this);}
    public void stopWatching(){active.remove(dir);}
    public abstract void onEvent(int event,String path);
}''')
stub('Log','class Log {public static void i(String tag,String msg){}}')
stub('TextView','class TextView {public void setText(String s){}}')
(work/'Chart.java').write_text((src/'Chart.java').read_text(encoding='utf8').replace('android.util.JsonReader','com.google.gson.stream.JsonReader'),encoding='utf8')
files=[src/(name+'.java') for name in ['Library','CardState','Selection','Difficulty','ChartPaths','ChartMatcher','Patterns','Rework','Azusa','Roxy','RoxyData','Calibration','Mixed','DanTrees']]
files.extend([src/'ReplayStore.java',src/'Replay.java',src/'Rejudge.java',src/'Rating.java',src/'SunnyRanks.java',src/'GameSupport.java'])
subprocess.run(['javac','--release','11','-encoding','UTF-8','-cp',str(gson),'-d',work,*work.glob('*.java'),*files,'tests/LibraryTest.java'],check=True)
subprocess.run(['java','-cp',str(work)+os.pathsep+str(gson),'app.keyscope.rhythm.LibraryTest',work],check=True,timeout=20)
