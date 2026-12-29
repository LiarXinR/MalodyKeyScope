package app.keyscope.rhythm;

import android.content.SharedPreferences;

/** Both views use the same imported atlases. Old choices are read-only
 * defaults so a change on one side cannot become the other's new default. */
enum SkinUse {
    PREVIEW("谱面预览","preview",97),
    REPLAY("成绩回放","replay",98);

    final String title,followKey;
    final int picker;
    private final String prefix;
    SkinUse(String title,String prefix,int picker){
        this.title=title;this.prefix=prefix;this.picker=picker;
        followKey=prefix+"FollowSkin";
    }
    String key(int keys){return prefix+"Key"+keys;}
    boolean follows(SharedPreferences display){
        return display.getBoolean(followKey,display.getBoolean("followKeySkin",false));
    }
    String selected(SharedPreferences skins,int keys){
        return skins.getString(key(keys),skins.getString("key"+keys,""));
    }
    String preference(SharedPreferences skins,int keys){
        String id=selected(skins,keys);
        // Older imports automatically selected style 1. Do not treat that
        // as a request to override a more specific in-game style.
        if(id.isEmpty()||!id.equals(skins.getString(key(keys)+"Override","")))return "";
        return skins.getString("title"+id,"");
    }
    boolean hasChoice(SharedPreferences skins,int keys){
        return skins.contains(key(keys))||skins.contains("key"+keys);
    }
    static void remove(SharedPreferences skins,SharedPreferences.Editor edit,String id,int keys){
        for(SkinUse use:values())
            if(id.equals(use.selected(skins,keys)))edit.putString(use.key(keys),"").remove(use.key(keys)+"Override");
        if(id.equals(skins.getString("key"+keys,"")))edit.remove("key"+keys);
    }
}
