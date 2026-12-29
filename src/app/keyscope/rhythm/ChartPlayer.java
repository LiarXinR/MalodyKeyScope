package app.keyscope.rhythm;

import android.graphics.*;
import android.os.SystemClock;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;
import static android.view.ViewGroup.LayoutParams.*;

/** Read-only preview with an independent transport. No game input or audio writes. */
final class ChartPlayer implements Choreographer.FrameCallback {
    private final Panel panel;
    private final PreviewStyle style;
    private final ScrollTrack scroll;
    private final ScrollView tools;
    private int toolsY=Integer.MIN_VALUE;
    private boolean sideTools;
    private boolean localRateChanged;
    private static final int SPEED=0,LENGTH=1,THICKNESS=2;
    private final TextView settingsButton;
    private final Chart chart;
    private final PreviewClock clock;
    private final Choreographer choreographer=Choreographer.getInstance();
    private final ReplayFrames frames=new ReplayFrames();
    private boolean showing,follow,ready,autoStart=true;
    private boolean mirror;
    private TextView mirrorButton;
    private String manualId,requestedStyle;
    private boolean skinBusy,skinAgain,liveSkin;
    private android.os.FileObserver skinObserver,descriptorObserver;
    private java.io.File watchedFolder;
    private int skinTicket;
    private final Runnable skinSaved=()->readGameSkin(skinTicket,true);
    private final View.OnLayoutChangeListener layout=(v,l,t,r,b,ol,ot,orr,ob)->place();
    private final LinearLayout root;
    private final Field field;
    private final TextView play,rateLabel,elapsed;
    private int lastSecond=-1;
    private final int accent=0xff89e5cd;
    private final float density;
    private final String duration;
    private int dp(int n){return Math.round(n*density);}
    private long now(){return SystemClock.uptimeMillis();}
    private String time(int ms){return String.format(Locale.ROOT,"%d:%02d.%d",ms/60000,ms/1000%60,ms/100%10);}
    private LinearLayout row(){
        LinearLayout row=new LinearLayout(panel.a);row.setGravity(Gravity.CENTER_VERTICAL);
        root.addView(row,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));return row;
    }
    private TextView label(LinearLayout line,String s,int size,int color,boolean stretch){
        TextView v=new TextView(panel.a);v.setText(s);v.setTextColor(color);v.setTextSize(size);
        v.setGravity(Gravity.CENTER);v.setSingleLine();v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        v.setPadding(dp(6),0,dp(6),0);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(stretch?0:WRAP_CONTENT,dp(36),stretch?1:0);
        line.addView(v,lp);return v;
    }
    private TextView button(LinearLayout line,String s,boolean strong,Runnable click){
        TextView v=label(line,s,14,strong?0xff102421:Color.WHITE,false);
        v.setMinWidth(dp(50));v.setTypeface(Typeface.DEFAULT_BOLD);
        Appearance.interactive(v,strong?accent:0xff272c38,0xff49766e,10);
        v.setOnClickListener(x->click.run());return v;
    }
    ChartPlayer(Panel panel,Chart full,int from,int to,int rate){
        this.panel=panel;chart=full;density=panel.a.getResources().getDisplayMetrics().density;
        style=panel.game?panel.previewStyle:PreviewStyle.load(panel.a);
        mirror=panel.gameMirror;
        scroll=full.osuMotion?ScrollTrack.mania(full.tempo,full.scroll,full.dominant):new ScrollTrack(full.motion);
        boolean selected=from<to;
        int left=selected?from:full.first,right=selected?to:full.last;
        clock=new PreviewClock(left-700,right+350,rate);
        duration=" / "+time(Math.max(0,right-left));
        root=new LinearLayout(panel.a);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(0xff10131c);
        root.setPadding(dp(7),dp(3),dp(7),dp(1));
        root.setClickable(true);root.setElevation(dp(6));
        root.setBackground(Appearance.shape(root,0xff10131c,0xff394252,16));
        root.setPivotX(0);root.setPivotY(0);
        LinearLayout header=row();
        button(header,"‹ 返回",false,this::dismiss);
        TextView handle=label(header,full.title.isEmpty()?"未命名谱面":full.title,14,Color.WHITE,true);
        handle.setContentDescription("拖动移动预览，"+handle.getText());
        TextView scope=label(header,full.keys+"K  ·  "+(selected?"选段":"全谱"),12,accent,false);
        settingsButton=button(header,"设置 ▾",false,this::toggleTools);
        TextView grip=label(header,"↘",15,accent,false);
        grip.setMinWidth(dp(40));grip.setContentDescription("拖动缩放卡片");
        panel.bindPreview(handle,scope,grip);
        field=new Field();
        root.addView(field,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        tools=new ScrollView(panel.a);
        tools.setVisibility(View.GONE);
        tools.setBackground(Appearance.shape(tools,0xfb191f2d,0xff384355,10));
        tools.setPivotX(0);tools.setPivotY(0);
        tools.setClickable(true);tools.setElevation(dp(6));
        LinearLayout transport=row();
        play=button(transport,"播放",true,this::toggle);
        play.setMinWidth(dp(53));
        transport.addView(new View(panel.a),new LinearLayout.LayoutParams(dp(6),1));
        elapsed=button(transport,"0:00",false,()->{clock.seek(clock.start,now());start();});
        elapsed.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);
        elapsed.setPadding(dp(2),0,dp(2),0);
        elapsed.setTooltipText(selected?"点按从选段起点重播":"点按从头重播");
        elapsed.setLayoutParams(new LinearLayout.LayoutParams(dp(56),dp(36)));
        elapsed.setHorizontallyScrolling(false);
        elapsed.setAutoSizeTextTypeUniformWithConfiguration(dp(8),dp(14),1,android.util.TypedValue.COMPLEX_UNIT_PX);
        rateLabel=label(transport,"",13,accent,false);rateLabel.setMinWidth(dp(58));
        SeekBar speed=new SeekBar(panel.a);speed.setMax(150);speed.setProgress(clock.rate-50);
        speed.setPadding(dp(8),0,dp(8),0);
        speed.setContentDescription("预览倍速，0.50 到 2.00 倍");Appearance.tint(speed);
        transport.addView(speed,new LinearLayout.LayoutParams(0,dp(36),1.6f));
        rateLabel.setOnClickListener(v->speed.setProgress(panel.previewRate(rate)-50));
        rateLabel.setTooltipText(panel.game?"点按恢复游戏倍率":"点按恢复预览初始倍率");
        speed.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar b){}
            public void onStopTrackingTouch(SeekBar b){}
            public void onProgressChanged(SeekBar b,int value,boolean user){
                clock.rate(value+50,now());setRateLabel();refresh(true);
            }
        });
        field.setOnClickListener(v->{
            if(!clock.playing&&clock.position==clock.end)start();
            else if(tools.isShown())hideTools();else toggle();
        });
        setRateLabel();refresh(true);
    }
    private void hideTools(){
        tools.setVisibility(View.GONE);
        settingsButton.setText("设置 ▾");
        place();
    }
    private void toggleTools(){
        if(tools.getVisibility()==View.VISIBLE){hideTools();return;}
        settingsButton.setText("设置 ▴");
        if(tools.getChildCount()==0)controls();
        tools.setVisibility(View.VISIBLE);
        tools.scrollTo(0,0);
        place();refresh(true);
    }
    private LinearLayout toolRow(LinearLayout menu){
        LinearLayout row=new LinearLayout(panel.a);row.setGravity(Gravity.CENTER_VERTICAL);
        menu.addView(row,new LinearLayout.LayoutParams(MATCH_PARENT,dp(36)));
        return row;
    }
    void setMirror(boolean value){
        mirror=value;
        if(mirrorButton!=null){
            mirrorButton.setText(mirror?"镜像 开":"镜像 关");
            mirrorButton.setSelected(mirror);
            mirrorButton.setTextColor(mirror?0xff102421:Color.WHITE);
            Appearance.interactive(mirrorButton,mirror?accent:0xff272c38,0xff49766e,10);
        }
        field.invalidate();
    }
    private void controls(){
        tools.removeAllViews();
        LinearLayout menu=new LinearLayout(panel.a);menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(5),dp(4),dp(5),dp(4));
        tools.addView(menu,new FrameLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        TextView drag=label(toolRow(menu),"↕  设置",13,accent,true);
        drag.setContentDescription("上下拖动设置窗口");
        drag.setOnTouchListener(new View.OnTouchListener(){
            float offset;
            public boolean onTouch(View v,MotionEvent event){
                if(!sideTools)return false;
                switch(event.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        offset=event.getRawY()-tools.getTop();
                        v.getParent().requestDisallowInterceptTouchEvent(true);
                        break;
                    case MotionEvent.ACTION_MOVE:
                        toolsY=Math.round(event.getRawY()-offset);place();break;
                    default:v.getParent().requestDisallowInterceptTouchEvent(false);
                }
                return true;
            }
        });
        adjustment(toolRow(menu),SPEED,"下落速度");
        adjustment(toolRow(menu),LENGTH,"轨道长度");
        adjustment(toolRow(menu),THICKNESS,"键厚度");
        LinearLayout rates=toolRow(menu);
        label(rates,"帧率",13,Color.WHITE,false).setMinWidth(dp(68));
        for(int fps:new int[]{30,60,0}){
            String name=fps==0?"最高":Integer.toString(fps);
            TextView option=button(rates,name,style.fps==fps,()->{
                if(style.fps==fps)return;
                style.fps=fps;style.save(panel);
                if(clock.playing)useFrameRate();
                controls();
            });
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(30),1);
            lp.setMargins(dp(2),0,dp(2),0);
            option.setLayoutParams(lp);
            option.setSelected(style.fps==fps);
            option.setContentDescription(fps==0?"跟随屏幕刷新率上限":name+" 帧每秒");
            if(fps==0)option.setTooltipText("跟随屏幕刷新率上限");
        }
        LinearLayout actions=toolRow(menu);
        TextView sv=button(actions,"SV "+(style.sv?"开":"关"),style.sv,()->{
            style.sv=!style.sv;style.save(panel);field.invalidate();controls();
        });
        sv.setLayoutParams(new LinearLayout.LayoutParams(0,dp(32),1));
        actions.addView(new View(panel.a),new LinearLayout.LayoutParams(dp(6),1));
        mirrorButton=button(actions,"",mirror,()->setMirror(!mirror));
        mirrorButton.setLayoutParams(new LinearLayout.LayoutParams(0,dp(32),1));
        mirrorButton.setTooltipText("仅本次预览生效，重新打开时跟随游戏");
        setMirror(mirror);
        actions.addView(new View(panel.a),new LinearLayout.LayoutParams(dp(8),1));
        TextView reset=button(actions,"重置轨道",false,()->{
            style.sv=true;style.fall=style.length=style.thickness=100;
            mirror=panel.gameMirror;
            style.save(panel);place();field.invalidate();controls();
        });
        reset.setLayoutParams(new LinearLayout.LayoutParams(0,dp(32),1));
    }
    private void adjustment(LinearLayout line,int option,String name){
        boolean speed=option==SPEED;
        TextView title=label(line,name,13,Color.WHITE,false);
        title.setMinWidth(dp(68));title.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        TextView value=label(line,"",13,accent,false);value.setMinWidth(dp(70));
        SeekBar slider=new SeekBar(panel.a);
        int min=speed?25:option==LENGTH?60:20,max=speed?300:option==LENGTH?140:160;
        slider.setMax(max-min);slider.setContentDescription(name);Appearance.tint(slider);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){style.save(panel);}
            public void onProgressChanged(SeekBar v,int progress,boolean user){
                if(!user)return;
                int n=progress+min;
                if(speed)style.fall=n;
                else if(option==LENGTH){style.length=n;place();}
                else style.thickness=n;
                value.setText(speed?Panel.fmt("%.2f×",n*.01):n+"%");
                field.invalidate();
            }
        });
        int n=speed?style.fall:option==LENGTH?style.length:style.thickness;
        slider.setProgress(n-min);value.setText(speed?Panel.fmt("%.2f×",n*.01):n+"%");
        line.addView(slider,new LinearLayout.LayoutParams(0,dp(36),1));
    }
    private void setRateLabel(){
        String rate=Panel.fmt("%.2f×",clock.rate/100.);
        rateLabel.setText(rate);rateLabel.setContentDescription("当前倍速 "+rate+(panel.game?"，点按恢复游戏倍率":"，点按恢复初始倍率"));
    }
    // Keep the card laid out as the sole source of placement and user zoom.
    private void place(){
        View card=panel.card;
        int w=card.getWidth(),h=card.getHeight();
        if(!showing||w<=0||h<=0)return;
        int top=card.getTop();
        Rect frame=new Rect();
        panel.root.getWindowVisibleDisplayFrame(frame);
        int[] location=new int[2];
        panel.root.getLocationOnScreen(location);
        int safeTop=Math.max(dp(3),frame.top-location[1]+dp(3));
        int safeBottom=Math.min(panel.root.getHeight(),frame.bottom-location[1])-dp(3);
        int available=safeBottom-safeTop;
        float anchor=available>h?Math.max(0,Math.min(1,(top-safeTop)/(float)(available-h))):.5f;
        if(available>h)h=Math.min(available,Math.max(h,Math.round(w*2.05f)));
        float scale=Math.min(w/(float)dp(320),h/(float)dp(360));
        // Crop only below the line. Controls keep their logical height and notes
        // keep the same px/ms as the original, uncropped playfield.
        int controls=root.getPaddingTop()+root.getPaddingBottom();
        for(int i=0;i<root.getChildCount();i++){
            View row=root.getChildAt(i);
            if(row==field||row.getVisibility()==View.GONE)continue;
            row.measure(View.MeasureSpec.makeMeasureSpec(Math.round(w/scale),View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            int fixed=row.getLayoutParams().height;
            controls+=fixed>0?fixed:row.getMeasuredHeight();
        }
        // The field retains its original extent. The former 54dp footer
        // is removed from the window instead of stretching the notes.
        int full=Math.max(1,Math.round(h/scale)-controls-dp(54));
        field.fullHeight=full;
        int height=controls+Math.round(full*.84f*style.length*.01f+density);
        if(available>0)height=Math.min(height,(int)(available/scale));
        if(available>0)top=safeTop+Math.round((available-Math.round(height*scale))*anchor);
        int left=card.getLeft();
        if(tools.getVisibility()==View.VISIBLE&&available>0){
            int margin=dp(3),gap=dp(6);
            int safeLeft=Math.max(0,frame.left-location[0])+margin;
            int safeRight=Math.min(panel.root.getWidth(),frame.right-location[0])-margin;
            int span=safeRight-safeLeft;
            if(span<=0)return;
            // These are displayed pixels. The preview's layout width is unscaled.
            int before=left-safeLeft-gap,after=safeRight-left-w-gap;
            int logical=dp(310);
            int preferred=Math.round(logical*Math.max(.8f,Math.min(1f,scale)));
            int minimum=Math.min(preferred,dp(210));
            int room=span-w-gap;
            boolean side=room>=minimum;
            int width=side?Math.min(preferred,Math.min(room,Math.max(minimum,Math.max(before,after))))
                    :Math.min(preferred,span);
            float zoom=width/(float)logical;
            tools.measure(View.MeasureSpec.makeMeasureSpec(logical,View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
            int tall=Math.min(available,Math.round(tools.getMeasuredHeight()*zoom));
            int x,y;
            sideTools=side;
            if(side){
                boolean right=after>=width||(before<width&&after>=before);
                // Only shift the preview if it is centered between two narrow gaps.
                left=Math.max(safeLeft+(right?0:width+gap),
                        Math.min(left,safeRight-w-(right?width+gap:0)));
                x=right?left+w+gap:left-width-gap;
                int extent=Math.max(1,Math.round(height*scale));
                tall=Math.min(tall,extent);
                if(toolsY==Integer.MIN_VALUE)toolsY=top+(extent-tall)/2;
                y=toolsY=Math.max(top,Math.min(toolsY,top+extent-tall));
            }else{
                // Keep the slider under the finger even when the track length changes.
                tall=Math.min(tall,Math.max(1,available/3));
                height=Math.min(height,Math.max(1,(int)((available-gap-tall)/scale)));
                int remaining=Math.max(0,available-gap-tall-Math.round(height*scale));
                boolean above=anchor>=.5f;
                int first=safeTop+(above?tall+gap:0);
                top=Math.max(first,Math.min(top,first+remaining));
                x=Math.max(safeLeft,Math.min(left,safeRight-width));
                y=above?safeTop:safeBottom-tall;
            }
            FrameLayout.LayoutParams menu=new FrameLayout.LayoutParams(logical,
                    Math.max(1,Math.round(tall/zoom)),Gravity.LEFT|Gravity.TOP);
            menu.leftMargin=x;menu.topMargin=y;
            tools.setScaleX(zoom);tools.setScaleY(zoom);
            tools.setLayoutParams(menu);
        }
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.round(w/scale),height,Gravity.LEFT|Gravity.TOP);
        lp.leftMargin=left;lp.topMargin=top;
        root.setScaleX(scale);root.setScaleY(scale);
        root.setLayoutParams(lp);
    }
    void show(){
        showing=true;
        panel.root.addView(root,new FrameLayout.LayoutParams(1,1));
        panel.root.addView(tools,new FrameLayout.LayoutParams(1,1));
        panel.card.addOnLayoutChangeListener(layout);
        panel.root.addOnLayoutChangeListener(layout);
        panel.card.setVisibility(View.INVISIBLE);
        place();
        if(panel.game)panel.refreshSettings();
        refreshSkin();
    }
    void settingsChanged(){
        if(follow!=panel.followKeySkin||!java.util.Objects.equals(manualId,panel.manualSkin(chart.keys))||
                follow&&!java.util.Objects.equals(requestedStyle,panel.styleChoice(chart.keys)))
            refreshSkin();
    }
    void refreshSkin(){
        if(!showing)return;
        stopSkinWatch();
        follow=panel.game?panel.followKeySkin:SkinUse.PREVIEW.follows(SettingsReceiver.prefs(panel.a));
        manualId=panel.manualSkin(chart.keys);
        requestedStyle=panel.styleChoice(chart.keys);
        int ticket=++skinTicket;
        if(panel.game)panel.history.clearSkin();
        skinBusy=false;skinAgain=false;liveSkin=false;
        if(!ready)root.postDelayed(()->{
            if(showing&&ticket==skinTicket&&!ready)applySkin(ticket,null);
        },5500);
        if(!follow){manual(ticket);return;}
        if(panel.game)skinObserver=observer(panel.a.getExternalFilesDir(null),"config.json",ticket);
        readGameSkin(ticket,false);
    }
    private android.os.FileObserver observer(java.io.File dir,String name,int ticket){
        if(dir==null)return null;
        try{
            android.os.FileObserver observer=new android.os.FileObserver(dir.getAbsolutePath(),
                    android.os.FileObserver.CLOSE_WRITE|android.os.FileObserver.MOVED_TO){
                @Override public void onEvent(int event,String path){
                    if(!name.equals(path))return;
                    panel.a.runOnUiThread(()->{
                        if(!showing||ticket!=skinTicket)return;
                        root.removeCallbacks(skinSaved);
                        root.postDelayed(skinSaved,120);
                    });
                }
            };
            observer.startWatching();
            return observer;
        }catch(RuntimeException ignored){return null;}
    }
    private void watchDescriptor(java.io.File folder,int ticket){
        if(java.util.Objects.equals(watchedFolder,folder))return;
        if(descriptorObserver!=null)descriptorObserver.stopWatching();
        watchedFolder=folder;
        descriptorObserver=observer(folder,"info.asm",ticket);
    }
    private void stopSkinWatch(){
        if(skinObserver!=null){skinObserver.stopWatching();skinObserver=null;}
        watchDescriptor(null,skinTicket);
        root.removeCallbacks(skinSaved);
    }
    private void readGameSkin(int ticket,boolean recheck){
        if(!showing||ticket!=skinTicket)return;
        // Do not invalidate an expensive first decode when a save event arrives.
        // Merge concurrent notifications into a single follow-up read.
        if(skinBusy){skinAgain=true;return;}
        skinBusy=true;
        if(panel.game)panel.live.skinFolder(chart.keys,live->decodeSkin(ticket,recheck,live));
        else decodeSkin(ticket,recheck,null);
    }
    private void decodeSkin(int ticket,boolean recheck,String live){
        if(!showing||ticket!=skinTicket)return;
        String style=requestedStyle;
        KeySkin.worker.execute(()->{
            KeySkin result=null;boolean success=false;
            java.io.File source=null;
            try{
                if(panel.game){
                    KeySkin.GameSkin game=KeySkin.followLocal(panel.a,chart.keys,style,live);
                    if(game!=null){source=game.folder;result=game.decoded;}
                }else result=HistoryLink.currentSkin(chart.keys,style);
                success=true;
            }catch(Exception ignored){}
            KeySkin skin=result;boolean loaded=success;
            java.io.File folder=source;
            panel.a.runOnUiThread(()->{
                if(!showing||ticket!=skinTicket)return;
                skinBusy=false;
                boolean current=folder!=null&&folder.getName().equals(live);
                // A short Unity timeout on the delayed retry must not roll a
                // confirmed current skin back to a stale saved selection.
                if(loaded&&!(recheck&&liveSkin&&live==null&&!java.util.Objects.equals(folder,watchedFolder))){
                    if(panel.game){
                        if(!recheck||!java.util.Objects.equals(folder,watchedFolder)||current&&!liveSkin)
                            android.util.Log.i("InsightCard","Preview skin source="+(current?"live":folder==null?"default":"saved"));
                        liveSkin=current||(liveSkin&&live==null);
                        watchDescriptor(folder,ticket);
                        panel.history.clearSkin();
                    }
                    if(!ready||field.skin!=skin)applySkin(ticket,skin);
                }else if(!ready&&(recheck||!panel.game))manual(ticket);
                if(skinAgain){
                    skinAgain=false;
                    readGameSkin(ticket,true);
                }else if(!recheck&&panel.game){
                    root.removeCallbacks(skinSaved);
                    root.postDelayed(skinSaved,loaded?650:220);
                }
            });
        });
    }
    private void manual(int ticket){
        if(panel.game)panel.history.skin(chart.keys,skin->applySkin(ticket,skin));
        else KeySkin.loadManualPreview(root,chart.keys,skin->applySkin(ticket,skin));
    }
    private void applySkin(int ticket,KeySkin skin){
        if(!showing||ticket!=skinTicket)return;
        field.skin=skin;field.invalidate();
        if(!ready){
            ready=true;
            if(autoStart)start();else refresh(true);
        }
    }
    void dismiss(){
        if(!showing)return;
        showing=false;skinTicket++;stopSkinWatch();pause();
        if(localRateChanged)((Preview)panel.a).applyFps(panel.a.getWindow());
        if(panel.game)panel.history.clearSkin();
        panel.card.removeOnLayoutChangeListener(layout);
        panel.root.removeOnLayoutChangeListener(layout);
        panel.root.removeView(tools);
        panel.root.removeView(root);
        if(panel.card.getVisibility()==View.INVISIBLE)panel.card.setVisibility(View.VISIBLE);
        if(panel.player==this){panel.player=null;panel.previewClosed();}
    }
    void pause(){autoStart=false;clock.pause(now());choreographer.removeFrameCallback(this);refresh(true);}
    private void useFrameRate(){
        // Only pace preview draws. Never change the host game's display mode.
        frames.reset(style.fps);
        float requested=style.fps;
        if(requested==0){
            Display display=panel.a.getWindowManager().getDefaultDisplay();
            Display.Mode current=display.getMode();
            requested=current.getRefreshRate();
            for(Display.Mode m:display.getSupportedModes()){
                if(m.getPhysicalWidth()==current.getPhysicalWidth()&&m.getPhysicalHeight()==current.getPhysicalHeight())
                    requested=Math.max(requested,m.getRefreshRate());
            }
        }
        if(!panel.game){
            ((Preview)panel.a).applyFps(panel.a.getWindow(),Math.round(requested));
            localRateChanged=true;
        }
        if(android.os.Build.VERSION.SDK_INT>=35)field.setRequestedFrameRate(requested);
        field.invalidate();
    }
    private void start(){
        if(!ready){autoStart=true;refresh(true);return;}
        clock.play(now());useFrameRate();
        choreographer.removeFrameCallback(this);choreographer.postFrameCallback(this);refresh(true);
    }
    private void toggle(){if(ready?clock.playing:autoStart)pause();else start();}
    private void refresh(boolean force){
        field.invalidate();
        int second=clock.elapsedSeconds();
        if(second!=lastSecond){
            lastSecond=second;
            String text=String.format(Locale.ROOT,"%d:%02d",second/60,second%60);
            elapsed.setText(text);
            elapsed.setContentDescription("已播放 "+text+"，点按重播");
        }
        if(force)play.setText((ready?clock.playing:autoStart)?"暂停":"播放");
    }
    @Override public void doFrame(long ns){
        if(!showing||!clock.playing)return;
        if(frames.due(ns)){
            clock.tick(ns/1_000_000L);refresh(!clock.playing);
        }
        if(clock.playing)choreographer.postFrameCallback(this);
    }
    private final class Field extends View {
        final Rework.Note[] notes=chart.objects.toArray(new Rework.Note[0]);
        final int[] last=new int[notes.length];
        final double[] positions=new double[notes.length],ends=new double[notes.length],minimum=new double[notes.length];
        final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        final boolean[] pressed=new boolean[chart.keys];
        KeySkin skin;
        float fullHeight;
        Field(){
            super(panel.a);setContentDescription("谱面预览，轻触播放或暂停，在轨道底部左右拖动调整进度");
            Arrays.sort(notes,Comparator.comparingInt(n->n.h));
            double low=Double.POSITIVE_INFINITY;
            for(int i=notes.length-1;i>=0;i--){
                Rework.Note note=notes[i];
                positions[i]=scroll.distance(note.h);
                ends[i]=note.hold?scroll.distance(note.t):positions[i];
                double min=note.hold&&scroll.reverse?scroll.extreme(note.h,note.t,false):positions[i];
                minimum[i]=low=Math.min(low,min);
            }
            int tail=Integer.MIN_VALUE;
            for(int i=0;i<notes.length;i++){
                Rework.Note n=notes[i];last[i]=tail=Math.max(tail,n.hold?n.t:n.h);
            }
        }
        private final int slop=ViewConfiguration.get(panel.a).getScaledTouchSlop();
        private float downX,downY;
        private boolean pending,dragging,resume;
        private int original;
        private String seekTime;
        private void scrub(float x){
            float span=Math.max(1,getWidth()-dp(24));
            float fraction=Math.max(0,Math.min(1,(x-dp(12))/span));
            clock.seek(clock.start+Math.round((clock.end-clock.start)*fraction),now());
            seekTime=time(clock.elapsedMillis())+duration;
            refresh(false);
            invalidate();
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(!ready)return super.onTouchEvent(e);
            int action=e.getActionMasked();
            if(action==MotionEvent.ACTION_DOWN){
                downX=e.getX();downY=e.getY();
                pending=downY>=getHeight()-Math.min(dp(38),getHeight()*.4f);
            }
            if(!pending)return super.onTouchEvent(e);
            if(action==MotionEvent.ACTION_MOVE||action==MotionEvent.ACTION_UP){
                float dx=Math.abs(e.getX()-downX),dy=Math.abs(e.getY()-downY);
                if(!dragging&&dx>slop&&dx>dy){
                    dragging=true;resume=clock.playing;pause();original=clock.position;
                }
                if(dragging)scrub(e.getX());
                if(action==MotionEvent.ACTION_UP&&!dragging){
                    pending=false;
                    if(dx<=slop&&dy<=slop)performClick();
                    return true;
                }
            }
            if(action==MotionEvent.ACTION_UP||action==MotionEvent.ACTION_CANCEL||
               action==MotionEvent.ACTION_POINTER_DOWN){
                pending=false;
                if(dragging){
                    dragging=false;
                    if(action!=MotionEvent.ACTION_UP)clock.seek(original,now());
                    if(showing&&resume&&clock.position<clock.end)start();else refresh(true);
                }
            }
            return true;
        }
        private void drawProgress(Canvas c,float w,float h){
            float pad=dp(12),y=h-dp(10);
            float fraction=(clock.position-clock.start)/(float)(clock.end-clock.start);
            float x=pad+fraction*(w-2*pad);
            box(c,0,h-dp(43),w,h,0xe810131c);
            box(c,pad,y-density,w-pad,y+density,0xff657385);
            box(c,pad,y-density,x,y+density,accent);
            ink.setColor(accent);c.drawCircle(x,y,dp(5),ink);
            ink.setColor(Color.WHITE);ink.setTextSize(dp(12));
            c.drawText(seekTime,(w-ink.measureText(seekTime))*.5f,y-dp(11),ink);
        }
        private int firstVisible(int t){
            int lo=0,hi=last.length;
            while(lo<hi){int mid=(lo+hi)>>>1;if(last[mid]>=t)hi=mid;else lo=mid+1;}
            return lo;
        }
        private void box(Canvas c,float x,float y,float r,float b,int color){
            ink.setColor(color);c.drawRect(x,y,r,b,ink);
        }
        private void sprite(Canvas c,int k,int role,float l,float y,float r,float bottom,int color){
            if(skin==null||!skin.draw(c,k,role,l,y,r,bottom))box(c,l,y,r,bottom,color);
        }
        private float noteHeight(int k,int role,float width){
            float natural=width*.24f;
            if(skin!=null){
                natural=skin.noteHeight(k,role,width);
                if(role==SkinPack.TAIL&&natural==0)return 0;
                if(role==SkinPack.HEAD)natural=Math.max(natural,skin.noteHeight(k,SkinPack.TAP,width));
                if(natural==0)natural=width*.24f;
            }
            float ratio=style.thickness*.01f;
            if(skin!=null&&skin.proportional(k,role))ratio=Math.min(1,ratio);
            return Math.max(1.5f,Math.min(width,natural)*ratio);
        }
        @Override protected void onDraw(Canvas c){
            int time=clock.position;
            float h=getHeight(),w=getWidth(),lane=Math.min(dp(85),w*.95f/chart.keys);
            if(!ready){
                ink.setColor(0xffbbc5d1);ink.setTextSize(dp(13));
                String label="正在读取皮肤…";
                c.drawText(label,(w-ink.measureText(label))*.5f,h*.5f,ink);
                return;
            }
            if(lane<1)return;
            float margin=Math.max(2,lane*style.thickness*.01f);
            float x=(w-chart.keys*lane)*.5f,right=x+lane*chart.keys,axis=h-density;
            double cursor=style.sv?scroll.distance(time):time;
            float base=fullHeight*.84f/1000f;
            float unit=base*style.fall*.01f,gap=Math.max(1,lane*.015f);
            box(c,x-2,0,right+2,h,0xff293342);
            for(int k=0;k<chart.keys;k++){
                float l=x+lane*k;
                box(c,l+.5f,0,l+lane-.5f,h,k%2==0?0xff090c12:0xff0d111a);
            }
            int from=firstVisible(time-65);
            Arrays.fill(pressed,false);
            box(c,x,axis-density,right,axis+density,accent);
            for(int i=from;i<notes.length;i++){
                Rework.Note n=notes[i];
                if((style.sv?minimum[i]:n.h)>cursor+(axis+margin)/unit)break;
                if(n.h>clock.end-350)break;
                if((n.hold?n.t:n.h)<clock.start+700)continue;
                if(time>(n.hold?n.t:n.h+65))continue;
                // Mirror the destination lane, keeping asymmetric lane artwork upright.
                int k=mirror?chart.keys-1-n.k:n.k;
                if(time>=n.h){
                    pressed[k]=true;
                    if(!n.hold&&time>n.h)continue;
                }
                float head=n.hold&&time>=n.h?axis:axis+(float)(cursor-(style.sv?positions[i]:n.h))*unit;
                float tail=n.hold?axis+(float)(cursor-(style.sv?ends[i]:n.t))*unit:head;
                float upper=Math.min(head,tail),lower=Math.max(head,tail);
                if(n.hold&&style.sv&&scroll.reverse){
                    int start=Math.max(n.h,time);
                    upper=axis+(float)(cursor-scroll.extreme(start,n.t,true))*unit;
                    lower=axis+(float)(cursor-scroll.extreme(start,n.t,false))*unit;
                }
                if(upper>h+margin||lower<0)continue;
                float l=x+k*lane+gap,r=l+lane-2*gap;
                // Timestamps mark bottom edges. On short holds the head covers
                // the stem and tail instead of being squeezed to fit the gap.
                if(n.hold){
                    float stemInset=0;
                    float height=noteHeight(k,SkinPack.TAIL,r-l);
                    // Join the stem behind the centre of a separate end sprite.
                    // Its bottom edge can be transparent (e.g. an X).
                    if(skin!=null&&height>0)upper=Math.min(upper,tail-height*.5f);
                    if(skin!=null&&skin.proportional(k,SkinPack.HEAD)&&head>=tail){
                        float headHeight=noteHeight(k,SkinPack.HEAD,r-l);
                        lower-=headHeight*.5f;
                        stemInset=skin.stemInset(k,r-l,headHeight);
                    }
                    sprite(c,k,SkinPack.BODY,l+stemInset,Math.max(-h,upper),r-stemInset,Math.min(2*h,lower),0xff949eae);
                    if(tail>=0&&tail<=h+margin){
                        if(height>0)sprite(c,k,SkinPack.TAIL,l+stemInset,tail-height,r-stemInset,tail,0xffd3deeb);
                    }
                }
                if(head>=0&&head<=h+margin){
                    int role=n.hold?SkinPack.HEAD:SkinPack.TAP;
                    sprite(c,k,role,l,head-noteHeight(k,role,r-l),r,head,Color.WHITE);
                }
            }
            for(int k=0;k<chart.keys;k++){
                float l=x+k*lane+gap;
                if(pressed[k])box(c,l,axis-2*density,l+lane-2*gap,axis+2*density,accent);
            }
            if(dragging)drawProgress(c,w,h);
            else if(!clock.playing&&clock.position==clock.end){
                String end="播放结束  ·  点按重播";
                ink.setTextSize(dp(14));
                float half=ink.measureText(end)*.5f,cx=w*.5f,cy=h*.5f;
                ink.setColor(0xf0253040);
                c.drawRoundRect(cx-half-dp(12),cy-dp(19),cx+half+dp(12),cy+dp(19),dp(9),dp(9),ink);
                ink.setColor(Color.WHITE);
                c.drawText(end,cx-half,cy-(ink.ascent()+ink.descent())*.5f,ink);
            }
        }
    }
}
