package app.keyscope.rhythm;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.view.Display;
import android.view.Window;
import android.view.WindowManager;
import java.util.concurrent.*;

public final class Preview extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Panel panel;
    private Dashboard dashboard;
    private int request;
    SkinLibrary skins(SkinUse use){return new SkinLibrary(this,use,()->{
        if(use==SkinUse.PREVIEW)HistoryLink.pushSettings();
        else if(dashboard!=null)dashboard.skinChanged();
    });}
    private static final int REPORT=96;
    private String pendingReport;
    void previewReport(){
        final String report=Diagnostics.report(this);
        new Sheet.Builder(this).setTitle("诊断报告预览")
            .setMessage(report)
            .setNegativeButton("取消",null)
            .setPositiveButton("另存为 TXT",(d,w)->{
                pendingReport=report;
                startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE,"KeyScope-诊断报告.txt"),REPORT);
            }).show();
    }
    private void saveReport(String text,Uri uri){
        worker.execute(()->{
            try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){
                if(out==null)throw new java.io.IOException();
                out.write(text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            }catch(Exception e){notice("报告保存失败，请重新选择位置。");return;}
            notice("诊断报告已保存");
        });
    }
    private void notice(String text){
        runOnUiThread(()->{if(!isDestroyed())android.widget.Toast.makeText(this,text,android.widget.Toast.LENGTH_LONG).show();});
    }
    private int fps;
    int targetFps(){return frameLimit()==0?0:fps;}
    int frameLimit(){return SettingsReceiver.prefs(this).getInt("appFps",0);}
    void setTargetFps(int value){
        SettingsReceiver.prefs(this).edit().putInt("appFps",value).apply();
        loadTargetFps();
    }
    private Display.Mode[] screenModes(){
        Display display=getWindowManager().getDefaultDisplay();
        Display.Mode current=display.getMode();
        java.util.ArrayList<Display.Mode> modes=new java.util.ArrayList<>();
        for(Display.Mode mode:display.getSupportedModes()){
            if(mode.getPhysicalWidth()==current.getPhysicalWidth() &&
                    mode.getPhysicalHeight()==current.getPhysicalHeight()) modes.add(mode);
        }
        return modes.toArray(new Display.Mode[0]);
    }
    void applyFps(Window window){applyFps(window,fps);}
    void applyFps(Window window,int fps){
        // Only request modes at the current resolution. No system-wide changes.
        Display.Mode preferred=null;
        for(Display.Mode mode:screenModes()){
            if(mode.getRefreshRate()<=fps+.5f && (preferred==null ||
                    mode.getRefreshRate()>preferred.getRefreshRate())) preferred=mode;
        }
        WindowManager.LayoutParams attrs=window.getAttributes();
        attrs.preferredDisplayModeId=preferred==null?0:preferred.getModeId();
        attrs.preferredRefreshRate=preferred==null?fps:preferred.getRefreshRate();
        window.setAttributes(attrs);
    }
    void loadTargetFps(){
        float maximum=0;
        for(Display.Mode mode:screenModes()) maximum=Math.max(maximum,mode.getRefreshRate());
        fps=ReplayFrames.target(SettingsReceiver.prefs(this).getInt("appFps",0),maximum);
        applyFps(getWindow());
    }
    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        Appearance.loadTheme(this);
        if(saved!=null)pendingReport=saved.getString("pendingReport");
        loadTargetFps();
        HistoryLink.init(this);
        getWindow().getDecorView().setBackgroundColor(Appearance.theme.canvas);
        if(!getIntent().getBooleanExtra("preview",false)) {
            if(ThemeColors.AUTO.equals(SettingsReceiver.prefs(this).getString(ThemeColors.GAME_MODE,null)))
                HistoryLink.pushSettings();
            dashboard=new Dashboard(this,worker,saved==null?-1:saved.getInt("tab",-1),
                saved!=null&&saved.getBoolean("paletteOpen"));
            return;
        }
        panel=new Panel(this,false);
        sample();
    }
    @Override protected void onSaveInstanceState(Bundle state){
        super.onSaveInstanceState(state);
        state.putString("pendingReport",pendingReport);
        if(dashboard!=null){
            state.putInt("tab",dashboard.currentTab());
            state.putBoolean("paletteOpen",dashboard.paletteExpanded());
        }
    }
    @Override public Object onRetainNonConfigurationInstance(){
        return dashboard==null?null:dashboard.retained();
    }
    @Override protected void onResume() {
        super.onResume();
        if(panel!=null&&panel.player!=null)panel.player.refreshSkin();
        if(dashboard!=null){
            Appearance.loadTheme(this);
            dashboard.resumed();
        }
    }
    @Override protected void onPause() {
        if(panel!=null&&panel.player!=null)panel.player.pause();
        if(dashboard!=null) dashboard.paused();
        super.onPause();
    }
    void choose() {
        choose(7);
    }
    void choose(int code) {
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        // Providers disagree on the MIME type for .mrv. Validate the selected
        // document in importFile before reading any replay data.
        startActivityForResult(i,code);
    }
    byte[] importFile(Uri uri,boolean replay) throws java.io.IOException {
        String name=uri.getLastPathSegment();
        long size=-1;
        String display=android.provider.OpenableColumns.DISPLAY_NAME,length=android.provider.OpenableColumns.SIZE;
        try(android.database.Cursor cursor=getContentResolver().query(uri,null,null,null,null)) {
            if(cursor!=null && cursor.moveToFirst()) {
                int n=cursor.getColumnIndex(display),s=cursor.getColumnIndex(length);
                if(n>=0 && !cursor.isNull(n)) name=cursor.getString(n);
                if(s>=0 && !cursor.isNull(s)) size=cursor.getLong(s);
            }
        }
        ImportFile.check(name,size,replay);
        return ImportFile.read(getContentResolver().openInputStream(uri),replay,size);
    }
    @Override protected void onActivityResult(int code,int result,Intent data) {
        super.onActivityResult(code,result,data);
        for(SkinUse use:SkinUse.values())if(code==use.picker){
            if(result==RESULT_OK&&data!=null)skins(use).onResult(data);
            return;
        }
        if(code==REPORT){
            String text=pendingReport;pendingReport=null;
            if(result==RESULT_OK&&data!=null&&data.getData()!=null&&text!=null)saveReport(text,data.getData());
            return;
        }
        if(result!=RESULT_OK || data==null || data.getData()==null) return;
        if(dashboard!=null) dashboard.read(code,data.getData());
        else if(code==7) read(data.getData());
    }
    void sample() {read(null);}
    void read(Uri uri) {
        int id=++request;
        panel.message("正在分析","仅在本机计算");
        worker.execute(()->{
            try {
                byte[] data=uri==null?Chart.read(getAssets().open("preview.mc")):importFile(uri,false);
                Chart c=Chart.parse(data);
                c.contentId=ChartMatcher.digest(data);
                runOnUiThread(()->{if(id==request) panel.show(c,uri==null?"示例谱面":"本地文件");});
            } catch(Exception e) {
                Diagnostics.error(this,Issue.Area.CHART,e);
                runOnUiThread(()->{if(id==request) panel.message("读取失败",Chart.problem(e));});
            }
        });
    }
    @Override public void onBackPressed(){
        if(panel!=null && panel.player!=null){panel.player.dismiss();return;}
        super.onBackPressed();
    }
    @Override protected void onDestroy() {
        request++;if(dashboard!=null) dashboard.destroy();
        worker.shutdownNow();if(panel!=null) panel.close();super.onDestroy();
    }
}
