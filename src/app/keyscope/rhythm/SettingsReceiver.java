package app.keyscope.rhythm;

import android.app.Activity;
import android.content.*;
import android.os.Bundle;

/** Only the game may send display changes and reader status. */
public final class SettingsReceiver extends BroadcastReceiver {
    static final String APP="app.keyscope.rhythm", ACTION=APP+".READ_DISPLAY";
    static final String[] LAYOUT={"cardX","cardY","cardScale","danX","danY","danScale"};
    static void applyChanges(Context context,Bundle data) {
        if(data==null) return;
        SharedPreferences.Editor edit=prefs(context).edit();
        int reader=data.getInt("readerStatus",0);
        if(reader>=GameSupport.CONNECTED && reader<=GameSupport.DOWNLOAD){
            long now=System.currentTimeMillis();
            edit.putInt("readerStatus",reader).putLong("readerTime",now);
            if(reader==GameSupport.MATCHED) edit.putLong("lastMatch",now);
        }
        int od=data.getInt("od",-1);
        if(od>=0 && od<=100) edit.putInt("od",od);
        if(data.containsKey("tails")) edit.putBoolean("tails",data.getBoolean("tails"));
        for(String key:LAYOUT) {
            int value=data.getInt(key,-1);
            if(value>=0 && value<=1000) edit.putInt(key,value);
        }
        int model=data.getInt("candidateModel",-1);
        if(model>=0 && model<Rating.MODELS.length){
            edit.putInt("candidateModel",model);
            edit.putBoolean("candidateByModel",data.getBoolean("candidateByModel"));
            edit.putBoolean("candidateDesc",data.getBoolean("candidateDesc"));
        }
        edit.apply();
    }
    static void publish(Panel panel,Bundle data) {
        if(!panel.game) return;
        if(android.os.Build.VERSION.SDK_INT>=34){
            android.app.BroadcastOptions opts=android.app.BroadcastOptions.makeBasic()
                .setShareIdentityEnabled(true).setDeferralPolicy(android.app.BroadcastOptions.DEFERRAL_POLICY_NONE);
            Intent i=new Intent(APP+".SAVE_DISPLAY").setClassName(APP,APP+".SettingsReceiver")
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtras(data);
            try {panel.a.sendBroadcast(i,null,opts.toBundle());return;}
            catch(RuntimeException ignored){}
        }
        panel.history.sendPreferences(data);
    }
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("display",Context.MODE_PRIVATE);}
    static Options read(Context c){
        SharedPreferences p=prefs(c);
        return new Options(p.getString("order",null),Options.migrate(
                p.getInt("flags",Options.DEFAULTS),p.getBoolean("splitHud",false)));
    }
    static void save(Context c,Options options){
        SharedPreferences.Editor edit=prefs(c).edit();
        if(read(c).slots[0]!=options.slots[0]) edit.putInt("candidateModel",options.slots[0]);
        edit.putString("order",options.order()).putInt("flags",options.flags).putBoolean("splitHud",true).apply();
    }
    @Override public void onReceive(Context c,Intent i) {
        if((APP+".SAVE_DISPLAY").equals(i.getAction())){
            if(android.os.Build.VERSION.SDK_INT>=34 && "me.mugzone.emiria".equals(getSentFromPackage())){
                String[] packages=c.getPackageManager().getPackagesForUid(getSentFromUid());
                if(packages!=null && java.util.Arrays.asList(packages).contains("me.mugzone.emiria"))
                    applyChanges(c,i.getExtras());
            }
            return;
        }
        if(!isOrderedBroadcast() || !ACTION.equals(i.getAction())) return;
        Options options=read(c);
        Bundle out=new Bundle();
        out.putString("order",options.order());
        out.putInt("flags",options.flags);
        out.putBoolean("result",prefs(c).getBoolean("result",true));
        out.putInt("od",prefs(c).getInt("od",80));
        out.putBoolean("tails",prefs(c).getBoolean("tails",true));
        for(String key:LAYOUT) out.putInt(key,prefs(c).getInt(key,-1));
        out.putInt("uid",android.os.Process.myUid());
        out.putBinder("history",HistoryLink.inbox(c));
        out.putBoolean("candidateByModel",prefs(c).getBoolean("candidateByModel",false));
        out.putBoolean("candidateDesc",prefs(c).getBoolean("candidateDesc",false));
        out.putInt("candidateModel",prefs(c).getInt("candidateModel",options.slots[0]));
        setResult(Activity.RESULT_OK,null,out);
        prefs(c).edit().putLong("request",System.currentTimeMillis()).apply();
    }
    static void request(Panel panel,int token) {
        Intent i=new Intent(ACTION).setClassName(APP,APP+".SettingsReceiver");
        try {
            panel.a.sendOrderedBroadcast(i,null,new BroadcastReceiver() {
                @Override public void onReceive(Context c,Intent unused) {
                    Bundle b=getResultExtras(false);
                    if(getResultCode()==Activity.RESULT_OK && b!=null) {
                        if(!panel.closed && token==panel.configToken) {
                            panel.history.connect(b);panel.restoreLayout(b);panel.restoreSort(b);
                        }
                        panel.configure(token,new Options(b.getString("order"),b.getInt("flags",Options.DEFAULTS)));
                    } else panel.configFallback(token);
                }
            },null,Activity.RESULT_CANCELED,null,null);
        } catch(RuntimeException e) {panel.configFallback(token);}
    }
}
