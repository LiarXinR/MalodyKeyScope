package app.keyscope.rhythm;

import android.app.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.text.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import static android.view.ViewGroup.LayoutParams.*;

final class Panel {
    ChartPlayer player;
    PreviewStyle previewStyle=new PreviewStyle();
    boolean followKeySkin;
    private String[] manualSkins,previewSkinTitles;
    String styleChoice(int keys){
        if(!game)return SkinUse.PREVIEW.preference(KeySkin.prefs(a),keys);
        return previewSkinTitles!=null&&keys>0&&keys<previewSkinTitles.length?previewSkinTitles[keys]:"";
    }
    String manualSkin(int keys){
        if(!game)return KeySkin.active(a,keys);
        return manualSkins!=null&&keys>0&&keys<manualSkins.length?manualSkins[keys]:null;
    }
    private void closePlayer(){
        if(player!=null){player.dismiss();player=null;}
        if(game&&history!=null)history.clearSkin();
    }
    private int cardClear=ThemeColors.DEFAULT_CARD,hudClear=ThemeColors.DEFAULT_HUD;
    final HistoryLink history;
    final Activity a;
    final boolean game;
    final Library library;
    SceneWatch sceneWatch;
    final UnityScene live;
    final LiveHud hud;
    private final WindowPlacement cardPlacement;
    void previewClosed(){
        scroll.scrollTo(0,0);
        body.forceLayout();scroll.requestLayout();card.requestLayout();
        requestFit();
        card.postOnAnimation(()->{if(!closed&&player==null)requestFit();});
    }
    int previewRate(int original){
        return game&&gameHundredths!=0?Math.abs(gameHundredths):original;
    }
    void bindPreview(View title,View scope,View grip){
        cardPlacement.bind(scope,false,null);
        cardPlacement.bind(title,false,null);
        cardPlacement.bind(grip,true,null);
    }
    private CardState.Scene activeScene=CardState.Scene.OTHER;
    boolean laneAcc(){return options.has(Options.LANE_DISPLAY);}
    private volatile Options replayHud=new Options(null,Options.DEFAULTS);
    Options laneOptions(){return activeScene==CardState.Scene.REPLAY?replayHud:options;}
    boolean replayLanes(){return options.hud(true)&&replayHud.has(Options.LANE_DISPLAY);}
    boolean showHud(int scene){
        return (scene==2 || scene==6) && options.hud(scene==6,state.multiplayer());
    }
    boolean roomCard(){return options.roomCard();}
    final TextView sourceStatus;
    Sheet picker;
    final FrameLayout root;
    final LinearLayout card,body;
    private final LinearLayout speedBar;
    final TextView info,badge;
    final ScrollView scroll;
    final float density;
    Chart chart;
    private ReplayStore.Analysis summaryItem;
    private boolean malodyResult=true;
    private volatile int odRequest;
    private final java.util.concurrent.ExecutorService judges=Library.background("InsightOD");
    String label;
    int rate=100;
    private int gameHundredths;
    boolean gameMirror;
    private boolean manualRate;
    private volatile Options options=new Options(null,Options.DEFAULTS);
    private int model=options.slots[0];
    int configToken;
    private boolean running,foreground,sortChanged;
    private long settingsStamp,resumedAt;
    private final android.os.Handler retries=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable releaseIdle=()->{if(!this.closed && !foreground && running) stopSession();};
    private TextView menuCaption;
    double speed() {
        return game && !manualRate?(gameHundredths!=0?Math.abs(gameHundredths)/100.:1.):rate/100.;
    }
    void gameRate(int code) {
        if(closed)return;
        int magnitude=Math.abs(code);
        boolean flip=(magnitude&0x1000)!=0;
        if(flip!=gameMirror){
            gameMirror=flip;
            if(player!=null)player.setMirror(flip);
        }
        code=Integer.signum(code)*(magnitude&~0x1000);
        if(code==gameHundredths)return;
        gameHundredths=code;
        if(manualRate || summaryItem!=null) return;
        if(chart!=null) show(chart,label);
        else library.rateChanged();
    }
    private int menuHeight=454;
    private boolean candidateList;
    private TextView heightLabel;
    private void resizeMenu(int step){
        menuHeight=Math.max(300,Math.min(1000,menuHeight+step));
        heightLabel.setText("列表高度  "+menuHeight);
        requestFit();
        android.os.Bundle b=new android.os.Bundle();
        b.putInt("menuHeight",menuHeight);
        SettingsReceiver.publish(this,b);
    }
    void menuHeader(int count,boolean stars,boolean descending,boolean computing,double speed) {
        message("候选谱面  ·  "+count+" 张","");
        candidateList=true;
        LinearLayout height=stack(true);
        heightLabel=text("列表高度  "+menuHeight,12,Appearance.theme.secondary,false);
        heightLabel.setGravity(Gravity.CENTER_VERTICAL);
        height.addView(heightLabel,new LinearLayout.LayoutParams(0,dp(32),1));
        for(int step:new int[]{-50,50}){
            TextView adjust=button(step<0?"−":"＋",v->resizeMenu(step));
            adjust.setContentDescription(step<0?"缩短候选列表":"加长候选列表");
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(48),dp(30));
            lp.leftMargin=dp(4);height.addView(adjust,lp);
        }
        body.addView(height);
        LinearLayout row=stack(true);
        TextView nps=button("按 NPS 排序",v->library.sortBy(false));
        Appearance.button(nps,!stars);cell(row,nps,34);
        cell(row,button(descending?"↓  降序":"↑  升序",v->library.reverse()),34);
        body.addView(row);
        modelRow(()->library.sortBy(true));
        menuCaption=text("",11,Appearance.theme.secondary,false);
        menuCaption.setHorizontallyScrolling(false);
        menuCaption.setAutoSizeTextTypeUniformWithConfiguration(8,11,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        body.addView(menuCaption);
        menuByModel=stars;menuCaption(speed,computing);
    }
    private boolean menuByModel;
    void menuReady(double speed) {menuCaption(speed,false);}
    void menuProgress(double speed,int done,int total){
        menuCaption(speed,true);
        if(menuCaption!=null) menuCaption.append("  "+done+"/"+total);
    }
    private void menuCaption(double speed,boolean busy) {
        String name=Rating.MODELS[model];
        if(menuCaption!=null) menuCaption.setText(fmt("%s   ·   %.2f×   ·   %s",
            menuByModel?(model==0?"按 Sunny 星数":"按 "+name+" 段位"):"按原速 NPS",speed,
            busy?"计算中…":"点选查看详情"));
    }
    private final java.util.concurrent.ExecutorService ratings=Library.background("InsightRatings");
    private final java.util.concurrent.ExecutorService sections=Library.background("InsightSections");
    private volatile int ratingRequest;
    final CardState state=new CardState();
    boolean closed;
    long corner=-1000,pressed;
    float initialX,initialY,downX,downY;
    boolean dragged;
    int dp(int n) {return Math.round(n*density);}
    static String fmt(String f,Object...args){return String.format(Locale.ROOT,f,args);}
    GradientDrawable round(int color,int r) {
        GradientDrawable bg=new GradientDrawable();
        bg.setColor(color);bg.setCornerRadius(dp(r));return bg;
    }
    LinearLayout stack(boolean horizontal) {
        LinearLayout l=new LinearLayout(a);
        l.setOrientation(horizontal?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    TextView text(String s,int size,int color,boolean bold) {
        TextView v=new TextView(a);
        v.setIncludeFontPadding(false);v.setText(s); v.setTextSize(size);v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));
        v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(0,dp(2),0,dp(2));
        if(cardClear>15)Appearance.protectText(v,cardClear);
        return v;
    }
    TextView button(String title,View.OnClickListener click) {
        TextView v=text(title,13,Appearance.theme.accent,true);
        v.setGravity(Gravity.CENTER);
        v.setPadding(dp(8),0,dp(8),0);
        v.setShadowLayer(0,0,0,0);
        Appearance.button(v,false); v.setOnClickListener(click);
        return v;
    }
    void cell(LinearLayout row,View v,int height) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(height),1);
        p.setMargins(dp(2),dp(3),dp(2),dp(3)); row.addView(v,p);
    }
    Panel(Activity a,boolean game) {
        this.a=a; this.game=game; density=a.getResources().getDisplayMetrics().density;
        Analyser.storage(a.getCacheDir());
        library=game?new Library(this,a.getExternalFilesDir(null)):null;
        history=game?new HistoryLink(this):null;
        live=game?new UnityScene(this):null;
        root=new FrameLayout(a) {
            // Only the card and badge handle touches. Selecting a song, changing
            // difficulty, or dismissing a game dialog must not hide either.
            @Override public boolean dispatchTouchEvent(MotionEvent e) {
                if(!game || state.visible()!=CardState.ViewMode.HIDDEN) return super.dispatchTouchEvent(e);
                if(state.playing() || state.masked()) return super.dispatchTouchEvent(e);
                if(e.getActionMasked()!=MotionEvent.ACTION_DOWN) return false;
                if(e.getX()<dp(58) && e.getY()<dp(78)) {
                    long now=SystemClock.uptimeMillis();
                    if(now-corner<410) {corner=-1000; open();}
                    else corner=now;
                } else corner=-1000;
                return false;
            }
            @Override protected void onSizeChanged(int w,int h,int ow,int oh) {
                super.onSizeChanged(w,h,ow,oh);
                post(()->fit(ow==0));
            }
        };
        root.setClickable(false);
        root.setClipChildren(false);
        root.setClipToPadding(false);
        card=stack(false);card.setPadding(dp(13),dp(10),dp(13),dp(11));
        if(!game)cardClear=Appearance.transparency(a,false);
        GradientDrawable surface=Appearance.shape(card,Appearance.theme.background(false,cardClear),Appearance.theme.edge,18);
        card.setBackground(surface);card.setClickable(true);card.setElevation(dp(5));
        LinearLayout top=stack(true);
        top.addView(new Appearance.Mark(a),new LinearLayout.LayoutParams(dp(22),dp(22)));
        TextView title=text("  谱面分析",14,Appearance.theme.ink,true);
        title.setGravity(Gravity.CENTER_VERTICAL);
        cardPlacement=new WindowPlacement(this,card,false);
        cardPlacement.bind(title,false,game?()->tools(title):null);
        top.addView(title,new LinearLayout.LayoutParams(0,dp(36),1));
        TextView size=text("↘",13,Appearance.theme.accent,true);size.setGravity(Gravity.CENTER);
        size.setContentDescription("拖动缩放卡片，50% 至 140%");
        cardPlacement.bind(size,true,null);
        top.addView(size,new LinearLayout.LayoutParams(dp(44),dp(36)));
        if(game) {
            top.addView(button("收起",v->choose(CardState.ViewMode.BADGE)),new LinearLayout.LayoutParams(dp(54),dp(35)));
            LinearLayout.LayoutParams hide=new LinearLayout.LayoutParams(dp(54),dp(35));hide.leftMargin=dp(5);
            top.addView(button("隐藏",v->choose(CardState.ViewMode.HIDDEN)),hide);
        }
        card.addView(top);
        scroll=new ScrollView(a);body=stack(false);
        scroll.setVerticalScrollBarEnabled(false);
        body.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(chart!=null && b-t!=ob-ot) requestFit();
        });
        scroll.addView(body,new ScrollView.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        card.addView(scroll,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        // The graph and labels may reflow asynchronously. Keep rate controls
        // at the bottom of the card even if its content needs scrolling.
        speedBar=stack(false);
        speedBar.setVisibility(View.GONE);
        card.addView(speedBar,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        info=text(game?"正在检查本地谱面":"本地预览  ·  无需启动游戏",11,Appearance.theme.secondary,false);
        card.addView(info);
        if(!game) {
            LinearLayout actions=stack(true);
            cell(actions,button("打开 .mc / .osu",v->((Preview)a).choose()),42);
            cell(actions,button("示例谱面",v->((Preview)a).sample()),42);
            card.addView(actions);
        }
        sourceStatus=text("正在连接游戏…",11,Appearance.theme.secondary,false);
        if(game) card.addView(sourceStatus);
        root.addView(card,new FrameLayout.LayoutParams(dp(310),dp(435)));
        badge=button("谱面分析",v->open());
        badge.setTextColor(Appearance.theme.inset); Appearance.interactive(badge,Appearance.theme.accent,0,17);
        badge.setOnTouchListener(this::drag);
        root.addView(badge,new FrameLayout.LayoutParams(dp(80),dp(40)));
        hud=game?new LiveHud(this):null;
        card.setVisibility(View.GONE);
        badge.setVisibility(game?View.VISIBLE:View.GONE);
        message("等待选谱","进入歌曲详情或确认房间谱面后自动读取。");
        if(game) {
            root.setVisibility(View.INVISIBLE);
            ((ViewGroup)a.getWindow().getDecorView()).addView(root,new ViewGroup.LayoutParams(MATCH_PARENT,MATCH_PARENT));
        } else {
            options=SettingsReceiver.read(a);model=options.slots[0];
            android.os.Bundle layout=new android.os.Bundle();
            for(String key:SettingsReceiver.LAYOUT) layout.putInt(key,SettingsReceiver.prefs(a).getInt(key,-1));
            restoreLayout(layout);
            a.setContentView(root);open();
        }
    }
    private int savedModel=-1;
    void restoreSort(android.os.Bundle b){
        savedModel=b.getInt("candidateModel",-1);
        sortChanged=library.restoreSort(b.getBoolean("candidateByModel"),b.getBoolean("candidateDesc"));
    }
    void saveSort(boolean byModel,boolean desc){
        android.os.Bundle b=new android.os.Bundle();
        b.putInt("candidateModel",model);
        b.putBoolean("candidateByModel",byModel);b.putBoolean("candidateDesc",desc);
        SettingsReceiver.publish(this,b);
    }
    void restoreLayout(android.os.Bundle b) {
        int saved=b.getInt("menuHeight",-1);
        if(saved>=300 && saved<=1000 && saved!=menuHeight){
            menuHeight=saved;
            if(candidateList){heightLabel.setText("列表高度  "+saved);requestFit();}
        }
        cardPlacement.restore(b);if(hud!=null) hud.placement.restore(b);
    }
    private final Runnable refit=()->fit(false);
    private void requestFit(){
        root.removeCallbacks(refit);root.post(refit);
    }
    void fit(boolean start) {
        if(closed || root.getWidth()==0 || root.getHeight()==0) return;
        int w=dp(game?348:386);
        int h=dp(candidateList?menuHeight:454); // Scrollable menus only. Analysis and results use their measured height.
        if(w<=0 || h<=0) return;
        cardPlacement.fit(w,h);
        if(hud!=null) hud.fit();
        FrameLayout.LayoutParams b=(FrameLayout.LayoutParams)badge.getLayoutParams();
        clamp(badge,start?dp(16):b.leftMargin,start?dp(60):b.topMargin);
    }
    void clamp(View v,float x,float y) {
        // Move the actual layout bounds. Some Unity windows keep the original
        // ScrollView clip/damage region when only translationX/Y changes.
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)v.getLayoutParams();
        p.gravity=Gravity.TOP|Gravity.LEFT;
        p.leftMargin=Math.max(0,Math.min(root.getWidth()-p.width,Math.round(x)));
        p.topMargin=Math.max(0,Math.min(root.getHeight()-p.height,Math.round(y)));
        v.setLayoutParams(p);
        root.invalidate();
    }
    boolean drag(View v,MotionEvent e) {
        View target=v==badge?badge:card;
        switch(e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                pressed=e.getEventTime();
                FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)target.getLayoutParams();
                initialX=p.leftMargin;initialY=p.topMargin;
                downX=e.getRawX();downY=e.getRawY();dragged=false;break;
            case MotionEvent.ACTION_MOVE:
                float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
                if(Math.hypot(dx,dy)>dp(6)) dragged=true;
                if(dragged) clamp(target,initialX+dx,initialY+dy);
                break;
            case MotionEvent.ACTION_UP:
                if(!dragged && e.getEventTime()-pressed>=ViewConfiguration.getLongPressTimeout()) tools(v);
                else if(!dragged) v.performClick();
                break;
        }
        return true;
    }
    void resume() {
        if(closed) return;
        resumedAt=SystemClock.uptimeMillis();
        root.removeCallbacks(releaseIdle);
        boolean wake=running && !foreground;
        foreground=true;
        if(wake) {
            library.resumeExisting();
            live.resumeExisting();
        }
        refreshSettings();
    }
    void refreshSettings(){
        if(!foreground || closed) return;
        retries.removeCallbacksAndMessages(null);
        int token=++configToken;
        SettingsReceiver.request(this,token);
        if(token!=configToken) return;
        // A cold or frozen companion process may not answer the first request.
        // Keep the window hidden until settings arrive or both retries time out.
        for(int delay:new int[]{1200,3200}) retries.postDelayed(()->{
            if(!closed && token==configToken) SettingsReceiver.request(this,token);
        },delay);
        retries.postDelayed(()->configFallback(token),5500);
    }
    void receivedSettings(int token,android.os.Bundle data){
        if(closed || token!=configToken) return;
        retries.removeCallbacksAndMessages(null);
        history.connect(data);
        configToken++;
        applySettings(data);
    }
    void pushedSettings(android.os.Bundle data){
        if(!closed && foreground) applySettings(data);
    }
    private boolean needsRestart;
    private void applySettings(android.os.Bundle data){
        needsRestart=data.getInt("installedBuild",0)>GameHosts.BUILD;
        long stamp=data.getLong("stamp",0);
        if(stamp!=0 && stamp<=settingsStamp) return;
        settingsStamp=stamp;
        ThemeColors nextTheme=ThemeColors.overlay(data.getString(ThemeColors.KEY),ThemeColors.AUTO,data.getBoolean("softOverlay",false));
        int nextCard=ThemeColors.transparency(data.getInt(ThemeColors.CARD_CLEAR,ThemeColors.DEFAULT_CARD));
        int nextHud=ThemeColors.transparency(data.getInt(ThemeColors.HUD_CLEAR,ThemeColors.DEFAULT_HUD));
        boolean repaint=Appearance.theme!=nextTheme;
        if(repaint){
            ThemeColors previous=Appearance.theme;
            Appearance.theme=nextTheme;
            Appearance.recolor(root,previous);
            badge.setTextColor(nextTheme.inset);
            Appearance.interactive(badge,nextTheme.accent,0,17);
        }
        if(repaint||nextCard!=cardClear){
            cardClear=nextCard;
            Appearance.protectText(card,cardClear);
            card.setBackground(Appearance.shape(card,nextTheme.background(false,cardClear),nextTheme.edge,18));
        }
        if(hud!=null&&(repaint||nextHud!=hudClear)){
            hudClear=nextHud;
            hud.background(hudClear);
        }
        boolean priorResult=history.enabled(),priorConversion=history.conversion();
        int priorLanes=history.summaryRows()|(options.flags&Options.MIDDLE_MASK);
        boolean priorChart=history.chartPage();
        history.settings(data);
        followKeySkin=data.getBoolean("followKeySkin");
        manualSkins=data.getStringArray("manualSkins");
        previewSkinTitles=data.getStringArray("previewSkinTitles");
        if(player!=null)player.settingsChanged();
        previewStyle=PreviewStyle.from(data);
        restoreLayout(data);
        restoreSort(data);
        Options next=new Options(data.getString("order"),data.getInt("flags",Options.DEFAULTS));
        int oldRows=replayHud.flags;
        replayHud=next.withHud(data.getInt(SettingsReceiver.REPLAY_ROWS,next.flags));
        configure(configToken,next);
        if(running&&activeScene==CardState.Scene.REPLAY&&((oldRows^replayHud.flags)&Options.HUD_CONTENT)!=0){
            if(replayLanes()&&history.playbackKey()==null)live.refreshResult();
            updateHud();
        }
        if(running && activeScene==CardState.Scene.RESULT && (priorResult!=history.enabled()||
                priorConversion!=history.conversion()||priorChart!=history.chartPage()||
                priorLanes!=(history.summaryRows()|(options.flags&Options.MIDDLE_MASK)))){
            history.scene(activeScene);
            if(history.enabled()){
                live.refreshResult();
            }
            renderMode();
        }
    }
    void configFallback(int token) {
        if(closed || token!=configToken || running) return;
        android.util.Log.w("InsightCard","Display settings unavailable, using last configuration");
        configure(token,options);
    }
    void configure(int token,Options next) {
        if(closed || token!=configToken) return;
        Options before=options;
        int oldModel=model,changed=before.flags^next.flags;
        boolean slots=!Arrays.equals(before.slots,next.slots);
        model=savedModel>=0 && savedModel<Rating.MODELS.length?savedModel:next.selected(options,model);
        savedModel=-1;
        options=next;
        if(game && (!running || before.threads()!=next.threads())) library.setThreads(next.threads());
        boolean enabled=next.has(Options.ENABLED);
        if(!enabled) hud.stop();
        android.util.Log.i("InsightCard","Display settings "+next.order()+" flags "+next.flags+
            (resumedAt==0?" live":" after resume "+(SystemClock.uptimeMillis()-resumedAt)+" ms"));
        resumedAt=0;
        if(!enabled)closePlayer();
        root.setVisibility(enabled?View.VISIBLE:View.INVISIBLE);
        if(!enabled) {
            if(running) stopSession();
            return;
        }
        sourceStatus.setVisibility(options.has(Options.DETAILS)?View.VISIBLE:View.GONE);
        info.setVisibility(options.has(Options.DETAILS) && info.length()>0?View.VISIBLE:View.GONE);
        if(!running || (changed&Options.DETAILS)!=0) fit(false);
        if(!running) {
            running=true;
            live.resume();
            library.resume();
        } else if(activeScene==CardState.Scene.ROOM && state.masked()==options.roomCard()){
            onScene(activeScene);
            live.recheck();
        } else if(state.playing()) {
            boolean replay=activeScene==CardState.Scene.REPLAY;
            if((!replay&&(changed&Options.HUD_CONTENT)!=0) || before.liveFlags()!=next.liveFlags() ||
                before.hud(replay,state.multiplayer())!=next.hud(replay,state.multiplayer())) updateHud();
        } else {
            boolean analysis=oldModel!=model || (changed&(Options.NO_VIBRO|Options.WINDOW_LN))!=0;
            boolean card=analysis || (changed&(Options.COMPARE|Options.PATTERNS|Options.NO_SV|
                Options.LN_COMPOSITION|Options.PATTERN_SHARE|Options.TRANSLATION_MASK))!=0;
            if(summaryItem!=null){
                if(card) refreshSummaryRating();
            } else if(chart!=null) {
                if(card || slots || (changed&(Options.GRAPH|Options.AUTHORS))!=0 ||
                    (section!=null && ((changed&Options.SLICE)!=0 || before.liveFlags()!=next.liveFlags())))
                    show(chart,label);
            } else if(analysis || slots || sortChanged) library.updateMenu(analysis || sortChanged);
        }
        sortChanged=false;
    }
    private int lastReport;
    private void report(int code){
        if(code==0 || (code==lastReport && code!=GameSupport.MATCHED)) return;
        lastReport=code;
        android.os.Bundle data=new android.os.Bundle();
        data.putInt("readerStatus",code);
        SettingsReceiver.publish(this,data);
    }
    void sceneSource(boolean connected,String reason) {
        if(closed) return;
        if(connected) {
            if(lastReport==0 || lastReport==GameSupport.NO_READER) report(GameSupport.CONNECTED);
            if(sceneWatch!=null) {sceneWatch.close();sceneWatch=null;}
            sourceStatus.setText("已连接游戏 · 等待选谱");
            sourceStatus.setTextColor(Appearance.theme.accent);
        } else {
            report(GameSupport.NO_READER);
            sourceStatus.setText("无法读取游戏场景 · "+reason);
            sourceStatus.setTextColor(Appearance.theme.gold);
            File files=a.getExternalFilesDir(null);
            if(sceneWatch==null && files!=null) sceneWatch=new SceneWatch(this,files);
        }
    }
    void selectionStatus(String status,String detail) {
        if(!closed && sceneWatch==null){
            report(GameSupport.selection(status));
            sourceStatus.setText("已连接游戏 · "+detail);
        }
    }
    void pause() {
        closePlayer();
        foreground=false;
        configToken++;
        retries.removeCallbacksAndMessages(null);
        if(!running) return;
        if(sceneWatch!=null){stopSession();return;}
        live.pause();
        library.suspend();
        root.removeCallbacks(releaseIdle);
        root.postDelayed(releaseIdle,60000);
    }
    private void stopSession(){
        odRequest++;
        running=false;
        activeScene=CardState.Scene.OTHER;
        cardPlacement.result(false);
        hud.stop();live.pause();history.pause();library.stop();
        if(sceneWatch!=null) {sceneWatch.close();sceneWatch=null;}
    }
    void close() {
        closePlayer();
        if(closed) return;
        closed=true;
        root.removeCallbacks(releaseIdle);
        retries.removeCallbacksAndMessages(null);
        ratingRequest++;
        ratings.shutdownNow();sections.shutdownNow();
        odRequest++;judges.shutdownNow();
        if(live!=null) live.pause();
        if(picker!=null) picker.dismiss();
        if(sceneWatch!=null) sceneWatch.close();
        if(game) {hud.stop();history.close();library.close();}
        if(root.getParent() instanceof ViewGroup) ((ViewGroup)root.getParent()).removeView(root);
    }
    void open() {choose(CardState.ViewMode.CARD);}
    void choose(CardState.ViewMode mode) {
        state.select(mode);
        renderMode();
    }
    private void updateHud(){
        boolean replay=activeScene==CardState.Scene.REPLAY;
        if((activeScene==CardState.Scene.PLAY || replay) && options.hud(replay,state.multiplayer()))
            hud.start(lastWhole,replay);
        else hud.stop();
    }
    void onScene(CardState.Scene scene) {
        if(closed) return;
        boolean wasMasked=state.masked();
        state.source(scene,options.roomCard());
        library.scene(state.masked()?CardState.Scene.HOME:scene);
        if(state.masked() && picker!=null) picker.dismiss();
        if(scene!=CardState.Scene.OTHER)cardPlacement.result(scene==CardState.Scene.RESULT);
        boolean resultChanged=(activeScene==CardState.Scene.RESULT)!=(scene==CardState.Scene.RESULT);
        history.scene(scene);
        activeScene=scene;
        updateHud();
        if(scene==CardState.Scene.OTHER) return;
        // Song also hosts the main menu jukebox. Wait for visible details.
        applyScene(scene==CardState.Scene.SELECTION?CardState.Scene.HOME:scene);
        if(resultChanged||wasMasked!=state.masked()) renderMode();
    }
    void detailClosed() {applyScene(CardState.Scene.HOME);}
    void detailShown() {applyScene(CardState.Scene.SELECTION);}
    private void applyScene(CardState.Scene scene) {
        CardState.ViewMode before=state.visible();
        boolean wasPlaying=state.playing();
        state.scene(scene);
        if(state.playing() || state.visible()!=CardState.ViewMode.CARD)closePlayer();
        if(state.playing() && picker!=null) picker.dismiss();
        if(wasPlaying!=state.playing() || before!=state.visible()) renderMode();
    }
    void renderMode() {
        corner=-1000;
        CardState.ViewMode mode=state.visible();
        badge.setVisibility(mode==CardState.ViewMode.BADGE?View.VISIBLE:View.GONE);
        boolean noResult=game && activeScene==CardState.Scene.RESULT && !history.enabled();
        card.setVisibility(mode!=CardState.ViewMode.CARD||noResult?View.GONE:player==null?View.VISIBLE:View.INVISIBLE);
        root.invalidate();
    }
    void status(String s) {
        info.setText(s);
        info.setVisibility(options.has(Options.DETAILS) && !s.isEmpty()?View.VISIBLE:View.GONE);
    }
    private SeekBar resultSlider;
    private CompoundButton resultTails;
    private boolean syncing;
    private Runnable updateJudge;
    void syncJudge(int od,boolean tail){
        if(summaryItem==null || updateJudge==null) return;
        if(resultSlider.getProgress()==od && resultTails.isChecked()==tail) return;
        syncing=true;resultSlider.setProgress(od);resultTails.setChecked(tail);syncing=false;
        updateJudge.run();
    }
    void summary(ReplayStore.Analysis item,Rejudge initial,int od,boolean tails,boolean historical,
                 LaneAcc totals,String warning) {
        closePlayer();
        Chart c=item.c;
        message(c.title.isEmpty()?"未命名谱面":c.title,"");
        summaryItem=item;chart=c;graph=null;section=null;wholeCurve=null;
        updateJudge=null;
        body.addView(text((historical?"成绩回放":"本局成绩")+"   /   "+c.keys+"K   ·   "+c.version,12,Appearance.theme.accent,true));
        LinearLayout grades=stack(false);
        if(history.chartPage()){
            LinearLayout tabs=stack(true),details=stack(false);
            summaryChart=details;
            TextView first=button("成绩",null),second=button("谱面",null);
            cell(tabs,first,34);cell(tabs,second,34);body.addView(tabs);
            body.addView(grades);body.addView(details);
            java.util.function.Consumer<Boolean> page=chartTab->{
                Appearance.button(first,!chartTab);Appearance.button(second,chartTab);
                grades.setVisibility(chartTab?View.GONE:View.VISIBLE);
                details.setVisibility(chartTab?View.VISIBLE:View.GONE);
                if(chartTab && details.getChildCount()==0)refreshSummaryRating();
                scroll.scrollTo(0,0);requestFit();
            };
            first.setOnClickListener(v->page.accept(false));
            second.setOnClickListener(v->page.accept(true));
            page.accept(false);
        }else body.addView(grades);
        if(initial!=null) conversion(grades,item,initial,od,tails);
        else{
            grades.addView(text(fmt("原成绩 %,d   ·   ACC %.4f%%",item.r.score,item.r.acc),15,Appearance.theme.gold,true));
            if(warning!=null){
                TextView note=text(warning,12,Appearance.theme.secondary,false);
                note.setSingleLine(false);grades.addView(note);
            }
        }
        if(history.summaryRows()!=0&&LaneAcc.supported(c.keys)){
            Options rows=options.withHud(history.summaryRows()|(options.flags&Options.MIDDLE_MASK));
            grades.addView(text(totals==null?"分轨记录不完整，无法统计":"分轨统计  ·  游戏原判定",12,Appearance.theme.secondary,false));
            if(totals!=null){
                LaneStrip strip=new LaneStrip(a,true);
                strip.configure(rows);strip.show(totals.stats(rows.middle()));
                grades.addView(strip,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
            }
        }
        requestFit();
    }
    private void conversion(LinearLayout grades,ReplayStore.Analysis item,Rejudge initial,int od,boolean tails){
        LinearLayout modes=stack(true);
        TextView malody=button("Malody ACC",null),osu=button("osu!mania",null);
        cell(modes,malody,34);cell(modes,osu,34);grades.addView(modes);
        LinearLayout table=stack(false);
        TextView accuracy=text("",17,Appearance.theme.gold,true),bands=text("",12,Appearance.theme.ink,false);
        for(TextView t:new TextView[]{accuracy,bands}){
            t.setHorizontallyScrolling(false);
            t.setAutoSizeTextTypeUniformWithConfiguration(dp(8),dp(t==accuracy?17:13),1,android.util.TypedValue.COMPLEX_UNIT_PX);
        }
        java.util.function.IntConsumer renderAcc=index->{
            accuracy.setText(fmt("%s    ACC %.4f%%",Replay.judgeName(index),item.r.malody.percent(index)));
            bands.setText(MalodySelector.counts(item.r,index));
        };
        MalodySelector selector=new MalodySelector(a,this,renderAcc);
        selector.bind(item.r.originalJudge());renderAcc.accept(item.r.originalJudge());
        table.addView(selector);
        table.addView(accuracy,new LinearLayout.LayoutParams(MATCH_PARENT,dp(28)));
        table.addView(bands,new LinearLayout.LayoutParams(MATCH_PARENT,dp(24)));
        grades.addView(table,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        LinearLayout odPanel=stack(false);grades.addView(odPanel);
        Runnable display=()->{
            Appearance.button(malody,malodyResult);Appearance.button(osu,!malodyResult);
            table.setVisibility(malodyResult?View.VISIBLE:View.GONE);
            odPanel.setVisibility(malodyResult?View.GONE:View.VISIBLE);
            requestFit();
        };
        malody.setOnClickListener(v->{malodyResult=true;display.run();});
        osu.setOnClickListener(v->{malodyResult=false;display.run();});
        LinearLayout controls=stack(true);
        TextView target=text("",14,Appearance.theme.accent,true);
        target.setGravity(Gravity.CENTER_VERTICAL);
        target.setHorizontallyScrolling(false);
        target.setAutoSizeTextTypeUniformWithConfiguration(dp(9),dp(14),1,android.util.TypedValue.COMPLEX_UNIT_PX);
        controls.addView(target,new LinearLayout.LayoutParams(0,dp(36),1));
        CompoundButton tail=new CardControls.Toggle(this);
        tail.setText("长条尾判");tail.setTextSize(13);tail.setTextColor(Appearance.theme.ink);tail.setChecked(tails);
        controls.addView(tail,new LinearLayout.LayoutParams(WRAP_CONTENT,dp(36)));
        odPanel.addView(controls);
        SeekBar slider=new CardControls.Slider(this);slider.setMax(100);slider.setProgress(od);
        slider.setContentDescription("目标 OD，0 至 10");
        odPanel.addView(slider,new LinearLayout.LayoutParams(MATCH_PARENT,dp(38)));
        TextView score=text("",18,Appearance.theme.gold,true),counts=text("",12,Appearance.theme.ink,false);
        counts.setSingleLine(false);counts.setLines(2);
        odPanel.addView(score);odPanel.addView(counts);
        odPanel.addView(text("ScoreV1 换算 · 仅供参考"+(item.r.transformed()?" · 变换未核对":""),11,Appearance.theme.secondary,false));
        display.run();
        class Control implements SeekBar.OnSeekBarChangeListener {
            void render(Rejudge result) {
                score.setText(fmt("%,d    ACC %.4f%%",result.score,result.accuracy));
                int[] n=result.counts;
                counts.setText(fmt("MAX %d    300 %d    200 %d\n100 %d    50 %d    MISS %d",n[0],n[1],n[2],n[3],n[4],n[5]));
            }
            void update() {
                int token=++odRequest,value=slider.getProgress();
                boolean useTail=tail.isChecked();
                target.setText(fmt("OD %.1f    ·    300 ±%d.5 ms",value/10.,64-Rejudge.windowStep(value)));
                score.setText("正在换算成绩…");counts.setText("");
                judges.execute(()->{
                    if(token!=odRequest) return;
                    try {
                        Rejudge fresh=item.score(value,useTail);
                        a.runOnUiThread(()->{if(!closed && token==odRequest && summaryItem==item) render(fresh);});
                    } catch(IOException e) {
                        a.runOnUiThread(()->{if(token==odRequest) score.setText("暂时无法按此设置换算");});
                    }
                });
            }
            public void onProgressChanged(SeekBar v,int n,boolean user){if(user){
                update();v.removeCallbacks(save);v.postDelayed(save,160);
            }}
            final Runnable save=()->{if(!closed && summaryItem==item) history.judge(slider.getProgress(),tail.isChecked());};
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){v.removeCallbacks(save);save.run();}
        }
        Control control=new Control();
        resultSlider=slider;resultTails=tail;updateJudge=control::update;
        target.setText(fmt("OD %.1f    ·    300 ±%d.5 ms",od/10.,64-Rejudge.windowStep(od)));
        control.render(initial);
        tail.setOnCheckedChangeListener((v,on)->{
            if(syncing) return;
            history.judge(slider.getProgress(),on);control.update();
        });
        slider.setOnSeekBarChangeListener(control);
        requestFit();
    }
    private static String bpm(Chart c,double speed) {
        return c.low==0?"—":Math.abs(c.high-c.low)<.01?fmt("%.1f",c.low*speed):fmt("%.1f–%.1f",c.low*speed,c.high*speed);
    }
    void pending(){message("正在读取谱面","正在确认是否有多个难度…");}
    void markCandidate(TextView option,Difficulty d,boolean current){
        option.setText((current?"✓ 当前  ·  ":"")+d.label());
        option.setTextColor(current?Appearance.theme.accent:Appearance.theme.ink);
        Appearance.interactive(option,current?Appearance.theme.active:Appearance.theme.inset,
                current?Appearance.theme.accent:Appearance.theme.edge,11);
    }
    TextView candidate(Difficulty d,boolean current) {
        TextView option=button(d.label(),v->library.load(d.file,true));
        option.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        option.setSingleLine(false);
        option.setMaxLines(3);option.setTextSize(12);
        option.setLineSpacing(dp(3),1);option.setPadding(dp(12),0,dp(12),0);
        markCandidate(option,d,current);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,dp(66));
        lp.topMargin=dp(5);
        body.addView(option,lp);requestFit();
        return option;
    }
    void message(String title,String s) {
        closePlayer();
        selectionJob++;graph=null;section=null;wholeCurve=null;
        candidateList=false;heightLabel=null;summaryItem=null;summaryChart=null;odRequest++;
        ratingRequest++;
        chart=null;
        speedBar.removeAllViews();speedBar.setVisibility(View.GONE);
        body.removeAllViews();
        requestFit();scroll.scrollTo(0,0);
        body.addView(text(title,18,Appearance.theme.ink,true));
        if(!s.isEmpty()) {
            TextView t=text(s,14,Appearance.theme.secondary,false);t.setSingleLine(false);t.setMaxLines(5);body.addView(t);
        }
    }
    void backButton() {
        if(game && library.hasGroup())
            body.addView(button("‹  返回难度列表",v->library.back()),new LinearLayout.LayoutParams(MATCH_PARENT,dp(33)));
    }
    private LinearLayout summaryChart;
    private void refreshSummaryRating(){
        if(summaryChart==null)return;
        summaryChart.removeAllViews();
        ratingRequest++;
        if(summaryChart.getVisibility()!=View.VISIBLE)return;
        Chart c=summaryItem.c;
        double speed=summaryItem.r.rate;
        rating(c,speed);
        TextView basics=text(fmt("BPM %s  ·  LN %.1f%%  ·  %d 音符",bpm(c,speed),100.*c.holds/Math.max(1,c.notes),c.notes),12,Appearance.theme.ink,true);
        basics.setHorizontallyScrolling(false);
        basics.setAutoSizeTextTypeUniformWithConfiguration(dp(8),dp(12),1,android.util.TypedValue.COMPLEX_UNIT_PX);
        summaryChart.addView(basics,new LinearLayout.LayoutParams(MATCH_PARENT,dp(30)));
        if(options.has(Options.PATTERNS))summaryChart.addView(patternBox);
        requestFit();
    }
    private void rating(Chart c,double speed) {
        int token=++ratingRequest;
        int algorithm=model;
        Chart whole=chart;
        boolean realtime=c!=whole && !options.has(Options.SLICE);
        int left=from,right=to;
        float[] fullProfile=curveSpeed==speed?wholeCurve:null;
        Options settings=options;
        boolean patterns=settings.has(Options.PATTERNS),window=settings.has(Options.WINDOW_LN);
        boolean sv=!settings.has(Options.NO_SV), composition=window && settings.has(Options.LN_COMPOSITION);
        LinearLayout groups=stack(false);
        patternBox=groups;
        boolean compare=options.has(Options.COMPARE);
        String name=realtime?"跟随游玩小窗":Rating.MODELS[algorithm];
        TextView score=text(name+"  ·  计算中…",16,Appearance.theme.ink,true);
        TextView rank=text("",20,Appearance.theme.gold,true),comparison=text("",12,Appearance.theme.accent,false);
        rank.setSingleLine(false);rank.setMaxLines(2);
        rank.setVisibility(View.GONE);comparison.setVisibility(View.GONE);
        LinearLayout resultBox=stack(false);
        resultBox.setPadding(dp(10),dp(4),dp(10),dp(4));
        resultBox.setBackground(Appearance.shape(resultBox,Appearance.theme.inset,Appearance.theme.edge,10));
        score.setAutoSizeTextTypeUniformWithConfiguration(10,16,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        resultBox.addView(rank);resultBox.addView(score);resultBox.addView(comparison);
        TextView features=text("",12,Appearance.theme.accent,true);
        features.setAutoSizeTextTypeUniformWithConfiguration(8,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        features.setVisibility(View.GONE);
        resultBox.addView(features,new LinearLayout.LayoutParams(MATCH_PARENT,dp(23)));
        if(summaryChart!=null){
            rank.setMaxLines(Integer.MAX_VALUE);
            score.setSingleLine(false);score.setMaxLines(3);
            summaryChart.addView(resultBox);
        }else body.addView(resultBox);
        if(c.notes<4 || c.keys>10) {
            score.setText(name+(c.notes<4?"  ·  音符不足":"  ·  超出计算范围"));
            return;
        }
        java.util.function.BiConsumer<Rating,float[]> paint=(result,profile)->{
            if(closed || token!=ratingRequest) return;
            if(game && whole==c && (!(patterns||sv) || !result.patterns.isEmpty()) && (settings.hud(false,state.multiplayer())||settings.hud(true))){
                // Let browsing settle. Never queue every chart from the candidate list.
                root.postDelayed(()->{
                    if(closed || !running || !foreground || token!=ratingRequest || state.playing()) return;
                    sections.execute(()->{
                        if(token!=ratingRequest) return;
                        try {Analyser.live(whole,speed,settings.liveFlags());}
                        catch(RuntimeException | LinkageError ignored) {}
                    });
                },950);
            }
            if(needsRestart){
                features.setText("KeyScope 已更新，请完全退出并重开游戏");
                features.setVisibility(View.VISIBLE);
            }
            if(patterns && !result.patterns.isEmpty()) populatePatterns(groups,result.patterns);
            String extra=(sv && result.sv?"SV   ":"")+result.composition;
            if(!needsRestart&&!extra.isEmpty()){features.setText(extra.trim());features.setVisibility(View.VISIBLE);}
            requestFit();
            // A cache hit can paint before show() constructs the new graph.
            if(profile!=null) {
                wholeCurve=profile;curveSpeed=speed;
                if(graph!=null) graph.update(profile);
            }
            if(!Double.isFinite(result.star)) {
                score.setText(name+" · "+(result.rank.isEmpty()?"超出计算范围":result.rank));
                return;
            }
            if(result.vibro && !settings.has(Options.NO_VIBRO)){
                score.setText("VIBRO   ·   震动谱，暂不评级");
                return;
            }
            if(realtime){
                score.setSingleLine(false);
                score.setMaxLines(2);
                score.setText("平均 "+LiveSections.stars(result.star,result.lnStar)+"\n"+result.model);
            } else {
                score.setText(fmt("%s %.4f ★",result.starSource(),result.star)+
                    (result.lnStar>0?fmt("  ·  LN %.2f ★",result.lnStar):"")+fmt("  ·  %.2f×",speed));
            }
            if(!result.rank.isEmpty()) {
                String estimator=realtime?"预估段位":result.model;
                SpannableString value=new SpannableString(estimator+"   "+result.rank);
                value.setSpan(new android.text.style.RelativeSizeSpan(estimator.length()>12?.58f:.7f),0,estimator.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                value.setSpan(new android.text.style.ForegroundColorSpan(Appearance.theme.secondary),0,estimator.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                rank.setText(value);
                rank.setVisibility(View.VISIBLE);
            }
        };
        // A menu score can be shown immediately while the optional pattern pass runs.
        Rating hit=whole==c?Analyser.ready(c.contentId,speed,algorithm,window,composition,false):null;
        boolean complete=hit!=null && hit.curve!=null && (!(patterns||sv) || !hit.patterns.isEmpty());
        if(hit!=null) {
            paint.accept(hit,hit.curve!=null?hit.curve:fullProfile);
            if(complete && (!compare || speed==1)) return;
        }
        ratings.execute(()->{
            if(token!=ratingRequest) return;
            boolean painted=complete;
            try {
                Rating result=complete?hit:realtime?rangeRating(whole,c,speed,patterns||sv,settings,left,right):
                    Analyser.compute(c,speed,algorithm,patterns||sv,window,composition);
                if(token!=ratingRequest) return;
                float[] computed=whole==c || realtime?result.curve:null;
                float[] profile=fullProfile!=null?fullProfile:computed;
                if(!complete) a.runOnUiThread(()->paint.accept(result,profile));
                painted=true;
                if(profile==null && settings.has(Options.GRAPH) && token==ratingRequest)
                    recoverGraph(whole,speed,token);
                if(!compare || speed==1 || token!=ratingRequest || !Double.isFinite(result.star) || (result.vibro && !settings.has(Options.NO_VIBRO))) return;
                Rating base=realtime?rangeRating(whole,c,1,false,settings,left,right):
                        Analyser.compute(c,1,algorithm,false,window);
                if(!Double.isFinite(base.star)) return;
                a.runOnUiThread(()->{
                    if(closed || token!=ratingRequest) return;
                    comparison.setText(fmt("原速 %.4f ★   ·   %.2f×  %+.4f ★",base.star,speed,result.star-base.star));
                    comparison.setVisibility(View.VISIBLE);requestFit();
                });
            } catch(RuntimeException e) {
                if(painted || token!=ratingRequest) return;
                if(fullProfile==null && settings.has(Options.GRAPH)) recoverGraph(whole,speed,token);
                a.runOnUiThread(()->{
                    if(token!=ratingRequest) return;
                    if(hit==null) score.setText(name+" · 计算失败");
                });
            }
        });
    }
    private void recoverGraph(Chart whole,double speed,int token) {
        float[] points=Analyser.profile(whole,speed);
        a.runOnUiThread(()->{
            if(closed || token!=ratingRequest || chart!=whole || graph==null) return;
            wholeCurve=points;curveSpeed=speed;
            graph.update(points);
        });
    }
    private Rating rangeRating(Chart whole,Chart part,double speed,boolean patterns,Options settings,int left,int right){
        LiveSections.Range r=Analyser.live(whole,speed,settings.liveFlags()).range(part,left,right);
        Rating full=Analyser.compute(whole,speed,0,false,false);
        boolean composition=settings.has(Options.WINDOW_LN) && settings.has(Options.LN_COMPOSITION);
        Rating details=patterns||composition?Analyser.compute(part,speed,0,patterns,composition,composition):null;
        String peak="峰值 "+LiveSections.stars(r.peak,r.lnPeak)+(r.vibro?" · 略过 VIBRO":"");
        Rating result=new Rating(r.average,r.rank,peak,details==null?"":details.patterns);
        if(details!=null){result.sv=details.sv;result.composition=details.composition;}
        result.lnStar=r.ln;
        result.curve=full.curve;
        return result;
    }
    int liveFlags(){return options.liveFlags();}
    boolean detectVibro(){return !options.has(Options.NO_VIBRO);}
    int activeModel(){return model;}
    boolean windowLn(){return options.has(Options.WINDOW_LN);}
    private Boolean modelsExpanded;
    private void modelRow(Runnable change){
        LinearLayout models=stack(true);
        for(int i:options.slots) cell(models,modelButton(i,change),32);
        LinearLayout extra=stack(false),line=null;
        int count=0;
        for(int i:Rating.PICKER) {
            if(i==options.slots[0] || i==options.slots[1] || i==options.slots[2]) continue;
            if(count++%3==0) {line=stack(true);extra.addView(line);}
            cell(line,modelButton(i,change),32);
        }
        if(modelsExpanded==null)
            modelsExpanded=model!=options.slots[0] && model!=options.slots[1] && model!=options.slots[2];
        extra.setVisibility(modelsExpanded?View.VISIBLE:View.GONE);
        TextView more=button(modelsExpanded?"精简 ▴":"更多 ▾",v->{
            boolean expand=extra.getVisibility()!=View.VISIBLE;
            modelsExpanded=expand;
            extra.setVisibility(expand?View.VISIBLE:View.GONE);
            ((TextView)v).setText(expand?"精简 ▴":"更多 ▾");
        });
        more.setPadding(0,0,0,0);more.setTextSize(12);
        models.addView(more,new LinearLayout.LayoutParams(dp(55),dp(32)));
        body.addView(models);
        body.addView(extra);
    }
    private TextView modelButton(int index,Runnable change){
        TextView b=button(Rating.MODELS[index],v->{model=index;change.run();});
        b.setPadding(0,0,0,0);b.setTextSize(index==5?10:12);
        b.setAutoSizeTextTypeUniformWithConfiguration(8,12,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        if(index==model) Appearance.button(b,true);
        return b;
    }
    private Chart section,lastWhole;
    private DifficultyGraph graph;
    private float[] wholeCurve;
    private double curveSpeed;
    private int from,to;
    private volatile int selectionJob;
    private void region(Chart full,int left,int right) {
        if(closed || chart!=full) return;
        int job=++selectionJob;
        if(left>=right) {section=null;show(full,label);return;}
        ratings.execute(()->{
            if(job!=selectionJob) return;
            try {
                Chart part=full.section(left,right);
                a.runOnUiThread(()->{
                    if(!closed && job==selectionJob && chart==full) {
                        section=part;from=left;to=right;show(full,label);
                    }
                });
            } catch(IOException ex) {
                a.runOnUiThread(()->{
                    if(!closed && job==selectionJob && chart==full)
                        Toast.makeText(a,ex.getMessage(),Toast.LENGTH_SHORT).show();
                });
            }
        });
    }
    void show(Chart full,String source) {
        if(chart!=full){
            closePlayer();
            if(game&&followKeySkin&&!state.playing())live.skinFolder(full.keys,folder->{
                if(!closed&&chart==full&&followKeySkin&&!state.playing())
                    KeySkin.prepare(a,full.keys,styleChoice(full.keys),folder);
            });
        }
        if(chart!=full || !options.has(Options.GRAPH)) {
            section=null;wholeCurve=null;selectionJob++;
        }
        Chart c=section==null?full:section;
        if(game && full.contentId!=null) lastWhole=full;
        candidateList=false;heightLabel=null;summaryItem=null;summaryChart=null;odRequest++;
        scroll.scrollTo(0,0);
        chart=full;label=source;
        speedBar.removeAllViews();speedBar.setVisibility(View.GONE);
        body.removeAllViews();
        double speed=speed(), duration=(c.last-c.first)/1000./speed;
        boolean realtime=section!=null && !options.has(Options.SLICE);
        LinearLayout song=stack(true);
        String title=c.title.isEmpty()?"未命名谱面":c.title;
        TextView songTitle=text(title,18,Appearance.theme.ink,true);
        songTitle.setSingleLine(false);songTitle.setMaxLines(2);
        song.addView(songTitle,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        TextView preview=button(section==null?"▶ 预览":"▶ 选段",v->{
            if(closed || chart!=full || (game&&state.playing())) return;
            closePlayer();
            player=new ChartPlayer(this,full,section==null?0:from,section==null?0:to,(int)Math.round(speed()*100));
            player.show();
        });
        preview.setTextSize(12);preview.setContentDescription(section==null?"播放谱面预览":"播放选段预览");
        LinearLayout.LayoutParams previewParams=new LinearLayout.LayoutParams(dp(60),dp(30));
        previewParams.setMargins(dp(3),0,dp(3),0);song.addView(preview,previewParams);
        if(game && library.hasGroup()){
            TextView back=button("‹ 换谱面",v->library.back());
            back.setTextSize(12);
            song.addView(back,new LinearLayout.LayoutParams(dp(72),dp(30)));
        }
        body.addView(song);
        String mode=section==null?source:realtime?"跟随游玩小窗":"把选段当成新谱";
        TextView version=text(c.keys+"K   ·   "+c.version+"   ·   "+mode,12,Appearance.theme.accent,true);
        version.setSingleLine(false);version.setMaxLines(2);body.addView(version);
        if(options.has(Options.AUTHORS)){
            String author=c.artist.isEmpty()?"":"曲师 "+c.artist;
            if(!c.creator.isEmpty()) author+=(author.isEmpty()?"":"   ·   ")+"谱师 "+c.creator;
            if(!author.isEmpty()) body.addView(text(author,12,Appearance.theme.secondary,false));
        }
        if(!realtime) modelRow(()->{if(game) library.rememberSort();show(full,source);});
        rating(c,speed);
        LinearLayout strip=stack(true);
        metric(strip,"BPM",bpm(c,speed));
        metric(strip,"平均 NPS",duration>0?fmt("%.1f",c.notes/duration):"—");
        metric(strip,"峰值 NPS",String.valueOf(c.peak(speed)));
        metric(strip,"长条比例",fmt("%.1f%%",c.holds*100./c.notes));
        body.addView(strip);
        String totals=fmt("%d:%02d  ·  %d 音符",(int)duration/60,(int)duration%60,c.notes);
        graph=null;
        if(options.has(Options.GRAPH)){
            LinearLayout graphTitle=stack(true);
            TextView caption=text("",11,Appearance.theme.accent,true);
            graphTitle.addView(caption,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
            if(section==null) graphTitle.addView(text(totals,11,Appearance.theme.secondary,false));
            body.addView(graphTitle);
            graph=new DifficultyGraph(this,full,caption,(l,r)->region(full,l,r),
                    section==null?0:from,section==null?0:to,speed);
            body.addView(graph,new LinearLayout.LayoutParams(MATCH_PARENT,dp(54)));
            if(curveSpeed==speed && wholeCurve!=null) graph.update(wholeCurve);
            else if(c.notes<4 || c.keys>10) graph.update(null);
        }
        if(graph==null || section!=null) body.addView(text(totals,11,Appearance.theme.secondary,false));
        if(options.has(Options.PATTERNS)) body.addView(patternBox);
        addSpeed(full,source);
        requestFit();
    }
    private void metric(LinearLayout strip,String title,String value){
        LinearLayout item=stack(false);
        TextView amount=text(value,14,Appearance.theme.ink,true),name=text(title,10,Appearance.theme.secondary,false);
        amount.setGravity(Gravity.CENTER);name.setGravity(Gravity.CENTER);
        amount.setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        item.addView(amount,new LinearLayout.LayoutParams(MATCH_PARENT,dp(22)));
        item.addView(name,new LinearLayout.LayoutParams(MATCH_PARENT,dp(18)));
        strip.addView(item,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
    }
    private void addSpeed(Chart c,String source) {
        LinearLayout header=stack(true);
        TextView current=text(fmt("%.2f×",speed()),15,Appearance.theme.accent,true);
        if(game) {
            CompoundButton follow=new CardControls.Toggle(this);
            follow.setText(!manualRate && gameHundredths==0?"跟随游戏 · 等待倍速":!manualRate && gameHundredths<0?"跟随 Turbo":"跟随游戏");
            follow.setTextColor(Appearance.theme.ink);follow.setTextSize(13);
            follow.setChecked(!manualRate);
            follow.setOnCheckedChangeListener((v,on)->{
                if(c!=chart || closed) return;
                if(!on) rate=Math.min(200,Math.max(50,(int)Math.round(speed()*100)));
                manualRate=!on;show(c,source);
            });
            header.addView(follow,new LinearLayout.LayoutParams(0,dp(36),1));
        } else header.addView(text("分析倍率",13,Appearance.theme.ink,true),new LinearLayout.LayoutParams(0,dp(36),1));
        if(game){
            current.setTooltipText("点按跟随游戏倍率");
            current.setOnClickListener(v->{
                if(c!=chart||closed)return;
                manualRate=false;show(c,source);
            });
        }
        current.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
        header.addView(current,new LinearLayout.LayoutParams(dp(76),dp(36)));
        speedBar.setVisibility(View.VISIBLE);speedBar.addView(header);
        if(game && !manualRate) return;
        LinearLayout controls=stack(true);
        SeekBar slider=new CardControls.Slider(this);
        slider.setMax(150);slider.setProgress(rate-50);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            boolean tracking;
            public void onProgressChanged(SeekBar v,int n,boolean user) {
                if(!user) return;
                current.setText(fmt("%.2f×",(n+50)/100.));
                if(!tracking) commit(n);
            }
            public void onStartTrackingTouch(SeekBar v){tracking=true;}
            public void onStopTrackingTouch(SeekBar v){tracking=false;commit(v.getProgress());}
            void commit(int n){
                if(c==chart && rate!=n+50 && !closed){rate=n+50;show(c,source);}
            }
        });
        controls.addView(button("−",v->{if(rate>50){rate--;show(c,source);}}),new LinearLayout.LayoutParams(dp(39),dp(36)));
        controls.addView(slider,new LinearLayout.LayoutParams(0,dp(42),1));
        controls.addView(button("+",v->{if(rate<200){rate++;show(c,source);}}),new LinearLayout.LayoutParams(dp(39),dp(36)));
        speedBar.addView(controls);
    }
    private LinearLayout patternBox;
    // Both modes occupy the same row as English. Keep the graph and bars fixed.
    private View patternName(String original){
        int mode=options.translation();
        String main=mode==0?original:PatternLabels.chinese(original);
        boolean dual=mode==2&&!main.equals(original);
        LinearLayout names=stack(false);
        for(int i=0;i<(dual?2:1);i++){
            String label=i==0?main:original;
            int color=i>0?Appearance.theme.secondary:Appearance.theme.ink;
            TextView line=text(label,11,color,i==0&&dual);
            line.setPadding(0,0,dp(3),0);
            line.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            line.setHorizontallyScrolling(false);
            line.setAutoSizeTextTypeUniformWithConfiguration(dp(6),dp(dual?(i==0?10:9):11),1,android.util.TypedValue.COMPLEX_UNIT_PX);
            names.addView(line,new LinearLayout.LayoutParams(MATCH_PARENT,0,i==0?1.12f:1f));
        }
        return names;
    }
    private void populatePatterns(LinearLayout box,String report) {
        if(report.isEmpty()) return;
        box.removeAllViews();
        String[] lines=report.split("\n");
        LinearLayout headline=stack(true);
        headline.addView(patternName(lines[0]),new LinearLayout.LayoutParams(0,dp(22),1));
        boolean share=options.has(Options.PATTERN_SHARE);
        if(lines.length>1) headline.addView(text(share?"合计 100%":"最高 100%",10,Appearance.theme.secondary,false));
        box.addView(headline);
        int[] tenths=PatternShare.values(lines,share);
        for(int i=1;i<lines.length;i++) {
            int divider=lines[i].lastIndexOf('|');
            if(divider<0) continue;
            float amount=tenths[i-1]/1000f;
            LinearLayout row=stack(true);
            row.addView(patternName(lines[i].substring(0,divider)),new LinearLayout.LayoutParams(0,dp(20),1));
            View bar=new View(a);
            bar.setBackground(round(Appearance.theme.pattern(i-1),3));
            FrameLayout track=new FrameLayout(a);track.setBackground(round(Appearance.theme.control,3));
            track.addView(bar,new FrameLayout.LayoutParams(Math.max(1,Math.round(dp(80)*amount)),MATCH_PARENT));
            row.addView(track,new LinearLayout.LayoutParams(dp(80),dp(5)));
            TextView percent=text(fmt("%.1f%%",100*amount),11,Appearance.theme.ink,true);
            percent.setGravity(Gravity.END|Gravity.CENTER_VERTICAL);
            row.addView(percent,new LinearLayout.LayoutParams(dp(52),dp(20)));
            box.addView(row);
        }
    }
    void tool(int id) {
        if(closed || state.playing()) return;
        open();
        if(id==1) library.requestPicker();
        else if(id==2) library.follow();
        else if(id==3) library.refresh();
    }
    void tools(View anchor) {
        new Sheet.Builder(a).setTitle("选谱工具").setItems(
            new String[]{"手动选谱","跟随游戏","刷新谱库"},(d,i)->tool(i+1)).show();
    }
    void pick() {
        if(closed || state.playing()) return;
        List<File> all=library.choices();
        if(all.isEmpty()) {
            Toast.makeText(a,"还没有找到谱面，扫描完成后请重试",Toast.LENGTH_SHORT).show();
            return;
        }
        LinearLayout content=stack(false);
        EditText query=new EditText(a);
        query.setBackground(Appearance.shape(query,Appearance.theme.inset,Appearance.theme.edge,12));query.setTextColor(Appearance.theme.ink);query.setHintTextColor(Appearance.theme.secondary);
        query.setPadding(dp(12),dp(10),dp(12),dp(10));
        query.setHint("按目录或文件名查找");query.setSingleLine();
        ListView list=new ListView(a);
        content.addView(query);content.addView(list,new LinearLayout.LayoutParams(MATCH_PARENT,Math.min(dp(380),root.getHeight()/2)));
        Sheet dialog=new Sheet.Builder(a).setTitle("选择谱面 · 手动锁定").setView(content).setNegativeButton("取消",null).create();
        ArrayList<File> filtered=new ArrayList<>();
        ArrayAdapter<String> rows=new ArrayAdapter<String>(a,0){
            public View getView(int i,View recycled,ViewGroup parent){
                TextView row=recycled instanceof TextView?(TextView)recycled:new TextView(a);
                row.setText(getItem(i));row.setTextColor(Appearance.theme.ink);row.setTextSize(14);
                row.setPadding(dp(10),dp(13),dp(10),dp(13));return row;
            }
        };
        list.setAdapter(rows);
        list.setOnItemClickListener((p,v,i,id)->{dialog.dismiss();library.load(filtered.get(i),true);});
        query.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void afterTextChanged(Editable s){}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                String term=s.toString().toLowerCase(Locale.ROOT);
                rows.setNotifyOnChange(false);rows.clear();filtered.clear();
                for(File f:all) {
                    String name=library.relativeName(f);
                    if(!name.toLowerCase(Locale.ROOT).contains(term)) continue;
                    rows.add(name);filtered.add(f);
                }
                rows.notifyDataSetChanged();
            }
        });
        query.setText("");
        picker=dialog;
        dialog.setOnDismissListener(d->{if(picker==dialog) picker=null;});
        dialog.show();
    }
}
