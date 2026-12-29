package app.keyscope.rhythm;

import android.content.*;
import android.os.Bundle;

final class PreviewStyle {
    int fall=100,length=100,thickness=100,fps=60;
    boolean sv=true;
    static PreviewStyle from(Bundle b){
        PreviewStyle s=new PreviewStyle();
        s.fall=Math.min(300,Math.max(25,b.getInt("fallSpeed",100)));
        s.length=Math.min(140,Math.max(60,b.getInt("laneLength",100)));
        s.thickness=Math.min(160,Math.max(20,b.getInt("noteThickness",100)));
        int fps=b.getInt("chartPreviewFps",60);
        s.fps=fps==0||fps==30?fps:60;
        s.sv=b.getBoolean("previewSv",true);return s;
    }
    void put(Bundle b){
        b.putInt("noteThickness",thickness);b.putInt("chartPreviewFps",fps);
        b.putInt("fallSpeed",fall);b.putInt("laneLength",length);b.putBoolean("previewSv",sv);
    }
    static void copy(Bundle b,SharedPreferences.Editor e){
        if(!b.containsKey("fallSpeed"))return;
        PreviewStyle s=from(b);
        e.putInt("noteThickness",s.thickness).putInt("chartPreviewFps",s.fps);
        e.putInt("fallSpeed",s.fall).putInt("laneLength",s.length).putBoolean("previewSv",s.sv);
    }
    static PreviewStyle load(Context c){
        SharedPreferences p=SettingsReceiver.prefs(c);
        Bundle b=new Bundle();
        b.putInt("fallSpeed",p.getInt("fallSpeed",100));
        b.putInt("noteThickness",p.getInt("noteThickness",100));
        b.putInt("chartPreviewFps",p.getInt("chartPreviewFps",60));
        b.putInt("laneLength",p.getInt("laneLength",100));
        b.putBoolean("previewSv",p.getBoolean("previewSv",true));
        return from(b);
    }
    void save(Panel p){
        Bundle b=new Bundle();put(b);
        if(p.game){p.previewStyle=this;SettingsReceiver.publish(p,b);}
        else {SettingsReceiver.applyChanges(p.a,b);HistoryLink.pushSettings();}
    }
}
