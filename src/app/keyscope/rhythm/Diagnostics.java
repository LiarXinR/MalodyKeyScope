package app.keyscope.rhythm;

import android.content.*;
import android.os.*;
import java.text.SimpleDateFormat;
import java.util.*;

final class Diagnostics {
    private static final int MAX=40;
    private static SharedPreferences store(Context c){return c.getSharedPreferences("diagnostic-events",0);}
    static void error(Context c,Issue.Area area,Throwable e){record(c,area,Issue.classify(e));}
    static synchronized void record(Context c,Issue.Area area,Issue issue){
        if(!SettingsReceiver.APP.equals(c.getPackageName()))return;
        SharedPreferences p=store(c);
        long now=System.currentTimeMillis();
        String entry="b"+GameHosts.BUILD+"  "+area.text+" / "+issue.text;
        if(entry.equals(p.getString("last",""))&&Math.abs(now-p.getLong("time",0))<30000)return;
        int slot=p.getInt("next",0);
        p.edit().putString("e"+slot,when(now)+"  "+entry).putInt("next",(slot+1)%MAX)
            .putString("last",entry).putLong("time",now).apply();
    }
    static synchronized void clear(Context c){store(c).edit().clear().apply();}
    private static String when(long time){
        return time<=0?"暂无":new SimpleDateFormat("MM-dd HH:mm:ss",Locale.ROOT).format(new Date(time));
    }
    private static String yes(boolean b){return b?"开":"关";}
    static synchronized String report(Context c){
        SharedPreferences p=SettingsReceiver.prefs(c),events=store(c);
        Options options=SettingsReceiver.read(c);
        String host=GameHosts.last(c);
        String type=host.isEmpty()?"未连接":GameHosts.ROOT.equals(host)||GameHosts.LAB.equals(host)?GameHosts.label(c,host):"免 Root 共存版";
        String version="未知",game="暂无";
        try{
            version=c.getPackageManager().getPackageInfo(c.getPackageName(),0).versionName;
            if(!host.isEmpty()){
                android.content.pm.PackageInfo pkg=c.getPackageManager().getPackageInfo(host,0);
                String v=pkg.versionName;
                game=(v!=null&&v.matches("[0-9]+(\\.[0-9]+){1,4}")?v:"未知")+" ("+pkg.getLongVersionCode()+")";
            }
        }catch(android.content.pm.PackageManager.NameNotFoundException ignored){}
        String loader=GameHosts.portable(c,host)?GameHosts.loaderVersion(c,host):"不适用";
        int fps=p.getInt("appFps",0);
        StringBuilder out=new StringBuilder("KeyScope 诊断报告\n");
        out.append("生成时间  ").append(when(System.currentTimeMillis()))
            .append("\nKeyScope  ").append(version).append(" (").append(GameHosts.BUILD).append(")")
            .append("\nAndroid API  ").append(Build.VERSION.SDK_INT)
            .append("\nMalody V  ").append(game).append("\n连接方式  ").append(type)
            .append("\n联动加载器  ").append(loader==null?"未识别":loader)
            .append("\n游戏加载的构建  ").append(p.getInt("moduleBuild",0))
            .append("\n上次请求  ").append(when(p.getLong("request",0)))
            .append("\n上次匹配  ").append(when(p.getLong("lastMatch",0)))
            .append("\n最近识别  ").append(when(p.getLong("readerTime",0))).append("\n")
            .append(GameSupport.message(p.getInt("readerStatus",0)))
            .append("\n\n游戏联动  ").append(yes(options.has(Options.ENABLED)))
            .append("\n游玩小窗  ").append(yes(!options.has(Options.DISABLE_LIVE_DAN)))
            .append("    回放小窗  ").append(yes(!options.has(Options.DISABLE_REPLAY_DAN)))
            .append("\n结算分析  ").append(yes(p.getBoolean("result",true)))
            .append("\n计算线程  ").append(options.threads())
            .append("    帧率  ").append(fps==0?"跟随屏幕":String.valueOf(fps))
            .append("\n\n最近错误（新到旧）\n");
        int next=events.getInt("next",0);
        for(int i=1;i<=MAX;i++){
            String line=events.getString("e"+((next+MAX-i)%MAX),null);
            if(line==null)break;
            out.append(line).append('\n');
        }
        if(!events.contains("last"))out.append("暂无记录\n");
        return out.toString();
    }
}
