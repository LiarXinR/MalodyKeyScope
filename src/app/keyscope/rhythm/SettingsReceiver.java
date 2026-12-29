package app.keyscope.rhythm;

import android.app.Activity;
import android.content.*;
import android.os.Bundle;

/** Only the game may send display changes and reader status. */
public final class SettingsReceiver extends BroadcastReceiver {
    static final String APP="app.keyscope.rhythm", ACTION=APP+".READ_DISPLAY";
    static final String[] LAYOUT={"cardX","cardY","cardScale","resultX","resultY","resultScale","menuHeight","danX","danY","danScale"};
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
        PreviewStyle.copy(data,edit);
        edit.apply();
    }
    static void publish(Panel panel,Bundle data) {
        if(!panel.game) return;
        if(panel.history.sendPreferences(data)) return;
        if(GameHosts.localOnly(panel.a)){
            applyChanges(panel.a,data);
            return;
        }
        if(android.os.Build.VERSION.SDK_INT>=34){
            android.app.BroadcastOptions opts=android.app.BroadcastOptions.makeBasic()
                .setShareIdentityEnabled(true).setDeferralPolicy(android.app.BroadcastOptions.DEFERRAL_POLICY_NONE);
            Intent i=new Intent(APP+".SAVE_DISPLAY").setClassName(APP,APP+".SettingsReceiver")
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtras(data);
            try {panel.a.sendBroadcast(i,null,opts.toBundle());return;}
            catch(RuntimeException ignored){}
        }
    }
    static SharedPreferences prefs(Context c){return c.getSharedPreferences("display",Context.MODE_PRIVATE);}
    static Options read(Context c){
        SharedPreferences p=prefs(c);
        return new Options(p.getString("order",null),Options.migrate(
                p.getInt("flags",Options.DEFAULTS),p.getBoolean("splitHud",false),p.getBoolean("splitRoom",false)));
    }
    static final String REPLAY_ROWS="replayHudRows";
    static int replayRows(Context c){
        SharedPreferences p=prefs(c);
        return p.getInt(REPLAY_ROWS,p.getInt("flags",Options.DEFAULTS))&Options.HUD_CONTENT;
    }
    static void save(Context c,Options options){
        SharedPreferences.Editor edit=prefs(c).edit();
        if(!prefs(c).contains(REPLAY_ROWS))edit.putInt(REPLAY_ROWS,replayRows(c));
        if(read(c).slots[0]!=options.slots[0]) edit.putInt("candidateModel",options.slots[0]);
        edit.putString("order",options.order()).putInt("flags",options.flags)
            .putBoolean("splitHud",true).putBoolean("splitRoom",true).apply();
        HistoryLink.pushSettings();
    }
    @Override public void onReceive(Context c,Intent i) {
        if((APP+".SAVE_DISPLAY").equals(i.getAction())){
            if(android.os.Build.VERSION.SDK_INT>=34){
                String host=GameHosts.sender(c,getSentFromUid());
                if(host!=null && host.equals(getSentFromPackage()) && host.equals(GameHosts.last(c)))
                    applyChanges(c,i.getExtras());
            }
            return;
        }
        if(!isOrderedBroadcast() || !ACTION.equals(i.getAction())) return;
        Bundle out=snapshot(c);
        out.putInt("uid",android.os.Process.myUid());
        out.putBinder("history",HistoryLink.inbox(c));
        setResult(Activity.RESULT_OK,null,out);
    }
    static Bundle snapshot(Context c){
        Options options=read(c);
        Bundle out=new Bundle();
        out.putInt("installedBuild",GameHosts.BUILD);
        out.putInt(REPLAY_ROWS,replayRows(c));
        out.putLong("stamp",android.os.SystemClock.elapsedRealtimeNanos());
        ThemeColors overlay=Appearance.gameTheme(c);
        out.putString(ThemeColors.KEY,overlay.id);
        out.putBoolean("softOverlay",overlay.soft);
        out.putInt(ThemeColors.CARD_CLEAR,Appearance.transparency(c,false));
        out.putInt(ThemeColors.HUD_CLEAR,Appearance.transparency(c,true));
        out.putString("order",options.order());
        out.putInt("flags",options.flags);
        SharedPreferences display=prefs(c);
        out.putBoolean("summaryEnabled",display.getBoolean("summaryEnabled",display.getBoolean("result",true)));
        out.putBoolean("summaryChart",display.getBoolean("summaryChart",Options.DEFAULT_CHART_PAGE));
        for(String key:new String[]{"result","summaryNumbers","summaryBars","summaryHands"})
            out.putBoolean(key,display.getBoolean(key,true));
        out.putInt("od",prefs(c).getInt("od",80));
        out.putBoolean("tails",prefs(c).getBoolean("tails",true));
        for(String key:LAYOUT) out.putInt(key,prefs(c).getInt(key,-1));
        out.putBoolean("candidateByModel",prefs(c).getBoolean("candidateByModel",false));
        out.putBoolean("candidateDesc",prefs(c).getBoolean("candidateDesc",false));
        out.putInt("candidateModel",prefs(c).getInt("candidateModel",options.slots[0]));
        PreviewStyle.load(c).put(out);
        out.putBoolean("followKeySkin",SkinUse.PREVIEW.follows(prefs(c)));
        String[] skins=new String[19];
        for(int k=1;k<skins.length;k++)skins[k]=KeySkin.active(c,k);
        out.putStringArray("manualSkins",skins);
        String[] titles=new String[skins.length];
        for(int k=1;k<skins.length;k++)titles[k]=SkinUse.PREVIEW.preference(KeySkin.prefs(c),k);
        out.putStringArray("previewSkinTitles",titles);
        return out;
    }
    static void request(Panel panel,int token) {
        if(GameHosts.localOnly(panel.a)){
            panel.receivedSettings(token,snapshot(panel.a));
            return;
        }
        Intent i=new Intent(ACTION).setClassName(APP,APP+".SettingsReceiver")
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND);
        try {
            panel.a.sendOrderedBroadcast(i,null,new BroadcastReceiver() {
                @Override public void onReceive(Context c,Intent unused) {
                    Bundle b=getResultExtras(false);
                    if(getResultCode()==Activity.RESULT_OK && b!=null) panel.receivedSettings(token,b);
                }
            },null,Activity.RESULT_CANCELED,null,null);
        } catch(RuntimeException e) {android.util.Log.w("InsightCard","Display request unavailable");}
    }
}
