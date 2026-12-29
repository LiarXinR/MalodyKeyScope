package app.keyscope.rhythm;

import android.content.*;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.*;
import static android.view.ViewGroup.LayoutParams.*;
import static app.keyscope.rhythm.Panel.*;

/** Home screen of the existing launcher activity. Only Options crosses into the game. */
final class Dashboard {
    private static final String[] TABS={"选谱卡片","成绩回放","联动检查","游玩小窗","通用设置"};
    private boolean editReplayHud;
    private static final String[] SHORT={"卡片","回放","联动","小窗","设置"};
    private final boolean sidebar;
    private TextView notice,restartNotice;
    private LayoutSample sample;
    private CardPreview cardPreview;
    private final ScrollView previewScroll;
    private Switch master;
    private int accent(){return Appearance.theme.accent;}
    private int active(){return Appearance.theme.active;}
    private static final int REPLAY=8;
    private final Preview a;
    private final ExecutorService worker;
    private final LinearLayout page,tabs;
    private final ScrollView scroll;
    private final SharedPreferences prefs;
    private final boolean wide;
    private Options options;
    private int tab,od;
    private boolean followLatest=true;
    private volatile int request;
    private boolean tails;
    private Replay replay;
    private String result="打开 .mrv 回放后，会自动在游戏里查找对应的谱面。";
    private TextView report,retryMatch;
    private int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
    private LinearLayout layout(boolean row) {
        LinearLayout l=new LinearLayout(a);
        l.setOrientation(row?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        return l;
    }
    private GradientDrawable bg(int color,int radius) {
        GradientDrawable d=new GradientDrawable();
        d.setCornerRadius(dp(radius));d.setColor(color);return d;
    }
    private TextView label(LinearLayout parent,String s,int size,int color,boolean bold) {
        TextView t=new TextView(a);
        t.setText(s);t.setTextSize(size);t.setTextColor(color);
        if(bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setIncludeFontPadding(false);t.setPadding(0,dp(5),0,dp(5));t.setLineSpacing(dp(3),1);
        if(parent!=null) parent.addView(t);
        return t;
    }
    private LinearLayout section(String title) {
        return section(page,title);
    }
    private LinearLayout section(LinearLayout parent,String title) {
        LinearLayout box=layout(false);
        box.setBackground(Appearance.shape(box,Appearance.theme.surface,Appearance.theme.edge,18));
        box.setPadding(dp(17),dp(12),dp(17),dp(14));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
        lp.topMargin=dp(14);
        parent.addView(box,lp);
        if(title!=null)label(box,title,17,Appearance.theme.ink,true).setPadding(0,dp(3),0,dp(10));
        return box;
    }
    private void divider(LinearLayout parent){
        View line=new View(a);line.setBackgroundColor(Appearance.theme.edge);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,Math.max(1,dp(1)/2));
        lp.setMargins(0,dp(9),0,dp(9));parent.addView(line,lp);
    }
    private TextView action(LinearLayout parent,String title,boolean active,View.OnClickListener listener) {
        TextView v=label(null,title,14,Appearance.theme.ink,true);
        Appearance.button(v,active);
        v.setMaxLines(2);v.setPadding(dp(3),0,dp(3),0);
        v.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        v.setGravity(Gravity.CENTER);v.setOnClickListener(listener);
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,dp(44),1);
        lp.setMargins(dp(3),dp(4),dp(3),dp(4));parent.addView(v,lp);
        return v;
    }
    private Switch tailSwitch;
    private SeekBar odSlider;
    private TextView odValue;
    private final Runnable[] layouts=new Runnable[2];
    private final SharedPreferences.OnSharedPreferenceChangeListener changed=(p,key)->{
        if(GameHosts.KEY.equals(key)) {
            sourceChanged();
            return;
        }
        if("moduleBuild".equals(key))refreshRestart();
        if("od".equals(key) || "tails".equals(key)) refreshJudge();
        if(tab==2 && ("readerTime".equals(key) || "request".equals(key))) refreshConnection();
        if("flags".equals(key) || "order".equals(key)) updateSample();
        if(cardPreview!=null && key!=null && (key.startsWith("summary")||key.equals("result")))cardPreview.refresh();
        if((tab==0 || tab==3) && key!=null && (key.startsWith("dan") || key.startsWith("card")))
            for(Runnable update:layouts) if(update!=null) update.run();
    };
    private void placement(LinearLayout box,boolean play){
        String key=play?"dan":"card",name=play?"游玩小窗":"分析卡片";
        int max=play?165:140;
        LinearLayout heading=row(box);
        TextView title=label(null,name,15,Appearance.theme.ink,true);
        heading.addView(title,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        TextView value=label(heading,"",14,accent(),true);
        SeekBar size=new SeekBar(a);size.setMax(max-50);Appearance.tint(size);
        size.setContentDescription(name+"大小，50% 到 "+max+"%");
        box.addView(size,new LinearLayout.LayoutParams(MATCH_PARENT,dp(40)));
        LinearLayout row=layout(true);box.addView(row);
        String[] names={"左上","右上",play?"左中":"左下",play?"右中":"右下","重置"};
        int[] left={Options.LEFT,990,Options.LEFT,990,Options.LEFT};
        int bottom=Options.defaultY(play);
        int[] top={55,55,bottom,bottom,bottom};
        TextView[] choices=new TextView[5];
        for(int i=0;i<5;i++){
            int pos=i;
            choices[i]=action(row,names[i],false,v->{
                SharedPreferences.Editor edit=prefs.edit().putInt(key+"X",left[pos]).putInt(key+"Y",top[pos]);
                if(pos==4) edit.putInt(key+"Scale",100);
                edit.apply();
                HistoryLink.pushSettings();
            });
            choices[i].setSingleLine();choices[i].setPadding(0,0,0,0);
            choices[i].setContentDescription(name+" · "+names[i]);
        }
        Runnable refresh=()->{
            int scale=Math.max(50,Math.min(max,prefs.getInt(key+"Scale",100)));
            int x=prefs.getInt(key+"X",left[4]),y=prefs.getInt(key+"Y",top[4]);
            size.setProgress(scale-50);
            String position=!play && x==12 && y==500?"左侧居中":"自定义";
            for(int i=0;i<4;i++){
                boolean selected=x==left[i] && y==top[i];
                if(selected) position=names[i];
                if(choices[i].isSelected()!=selected) Appearance.button(choices[i],selected);
            }
            value.setText(position+"   ·   "+scale+"%");
        };
        layouts[play?1:0]=()->{refresh.run();updateSample();};refresh.run();
        size.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int value,boolean user){
                if(user) {prefs.edit().putInt(key+"Scale",value+50).apply();HistoryLink.pushSettings();}
            }
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
        });
    }
    private void refreshJudge(){
        int value=prefs.getInt("od",80);boolean on=prefs.getBoolean("tails",true);
        if(value==od && on==tails) return;
        od=value;tails=on;
        if(tab==1 && odSlider!=null && tailSwitch!=null){
            odSlider.setProgress(od);tailSwitch.setChecked(tails);
            odValue.setText(fmt("目标 OD  %.1f\n%s",od/10.,Rejudge.window(od)));
            if(!malodyMode) score();
        }
    }
    private Switch setting(LinearLayout parent,String text,boolean checked){
        Switch sw=new Switch(a);
        Appearance.tint(sw);sw.setText(text);sw.setTextSize(15);sw.setTextColor(Appearance.theme.ink);sw.setMinHeight(dp(48));
        sw.setChecked(checked);
        parent.addView(sw,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        return sw;
    }
    private Switch toggle(LinearLayout parent,String text,int flag) {
        Switch sw=setting(parent,text,flag==0?tails:options.has(flag));
        sw.setOnCheckedChangeListener((v,on)->{
            if(flag==0) {
                if(tails==on) return;
                tails=on;prefs.edit().putBoolean("tails",on).apply();HistoryLink.pushJudge(od,tails);score();return;
            }
            options=new Options(options.order(),on?options.flags|flag:options.flags&~flag);
            SettingsReceiver.save(a,options);
        });
        if(flag==0) tailSwitch=sw;
        return sw;
    }
    Dashboard(Preview a,ExecutorService worker,int initial,boolean expanded) {
        paletteOpen=expanded;
        this.a=a;this.worker=worker;
        review=a.getLastNonConfigurationInstance() instanceof Review?(Review)a.getLastNonConfigurationInstance():new Review();
        followLatest=review.a==null;
        prefs=SettingsReceiver.prefs(a);
        String host=GameHosts.last(a);
        if(!host.equals(review.host)){review.clear();followLatest=true;review.host=host;}
        prefs.registerOnSharedPreferenceChangeListener(changed);
        options=SettingsReceiver.read(a);
        tails=prefs.getBoolean("tails",true);od=prefs.getInt("od",80);
        int widthDp=a.getResources().getConfiguration().screenWidthDp;
        int heightDp=a.getResources().getConfiguration().screenHeightDp;
        sidebar=ThemeColors.sidebar(widthDp,heightDp);
        wide=widthDp-(sidebar?186:0)>=740;
        LinearLayout main=layout(sidebar);
        main.setBackgroundColor(Appearance.theme.canvas);
        LinearLayout side=sidebar?layout(false):main;
        if(sidebar){
            side.setBackgroundColor(Appearance.theme.light?Appearance.theme.surface:0xff151723);
            side.setPadding(dp(14),dp(18),dp(14),dp(15));
            main.addView(side,new LinearLayout.LayoutParams(dp(186),MATCH_PARENT));
        }
        LinearLayout header=row(side);header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(sidebar?3:14),dp(sidebar?4:6),dp(sidebar?3:12),dp(5));
        ImageView icon=new ImageView(a);
        icon.setImageResource(a.getApplicationInfo().icon);
        header.addView(icon,new LinearLayout.LayoutParams(dp(36),dp(36)));
        LinearLayout brand=layout(false);
        brand.setPadding(dp(9),0,0,0);
        header.addView(brand,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        TextView name=label(brand,"KeyScope",18,Appearance.theme.ink,true);
        name.setPadding(0,0,0,0);
        String version="";
        try { version="v"+a.getPackageManager().getPackageInfo(a.getPackageName(),0).versionName; }
        catch(android.content.pm.PackageManager.NameNotFoundException ignored) {}
        TextView ver=label(brand,version,11,Appearance.theme.secondary,false);ver.setPadding(0,0,0,0);
        tabs=layout(!sidebar);
        if(sidebar){
            ScrollView nav=new ScrollView(a);
            nav.addView(tabs);
            side.addView(nav,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        }
        master=toggle(sidebar?side:header,"游戏联动",Options.ENABLED);
        if(!sidebar) master.setLayoutParams(new LinearLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT));
        scroll=new ScrollView(a);page=layout(false);
        scroll.setVerticalScrollBarEnabled(false);scroll.addView(page);
        LinearLayout workspace=layout(true);
        workspace.addView(scroll,new LinearLayout.LayoutParams(0,MATCH_PARENT,1));
        previewScroll=new ScrollView(a);
        previewScroll.setVisibility(View.GONE);
        previewScroll.setVerticalScrollBarEnabled(false);
        workspace.addView(previewScroll,new LinearLayout.LayoutParams(0,MATCH_PARENT,1.18f));
        if(sidebar) main.addView(workspace,new LinearLayout.LayoutParams(0,MATCH_PARENT,1));
        else {
            main.addView(workspace,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
            tabs.setBackgroundColor(Appearance.theme.surface);tabs.setPadding(dp(4),dp(2),dp(4),dp(2));
            main.addView(tabs,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        }
        FrameLayout root=new FrameLayout(a);
        root.setBackgroundColor(Appearance.theme.canvas);
        root.setOnApplyWindowInsetsListener((v,i)->{
            int l=i.getSystemWindowInsetLeft(),t=i.getSystemWindowInsetTop(),r=i.getSystemWindowInsetRight(),b=i.getSystemWindowInsetBottom();
            DisplayCutout cut=i.getDisplayCutout();
            if(cut!=null){
                l=Math.max(l,cut.getSafeInsetLeft());r=Math.max(r,cut.getSafeInsetRight());
                t=Math.max(t,cut.getSafeInsetTop());b=Math.max(b,cut.getSafeInsetBottom());
            }
            v.setPadding(l,t,r,b);return i;
        });
        root.addView(main,new FrameLayout.LayoutParams(Math.min(dp(1300),dp(widthDp)),MATCH_PARENT,Gravity.CENTER_HORIZONTAL));
        a.setContentView(root);
        if(initial==5){initial=4;paletteOpen=true;}
        select(initial>=0 && initial<TABS.length?initial:review.a==null?0:1);
    }
    int currentTab(){return tab;}
    Review retained(){return review;}
    private void select(int index) {
        closeInline();
        skinRequest++;skinLoading=false;
        replaySkin=null;
        cardPreview=null;
        previewScroll.removeAllViews();
        previewScroll.scrollTo(0,0);
        previewScroll.setVisibility(View.GONE);
        tab=index;sample=null;notice=null;Arrays.fill(layouts,null);Arrays.fill(examples,null);
        page.removeAllViews();tabs.removeAllViews();scroll.scrollTo(0,0);
        LinearLayout utilities=tabs;
        for(int i:ThemeColors.navigation(sidebar)){
            if(sidebar && (i==0 || i==4)){
                TextView group=label(tabs,i==0?"分析工具":"应用",12,Appearance.theme.secondary,true);
                group.setPadding(dp(12),dp(24),0,dp(7));
            }
            boolean small=i==2||i==4;
            if(sidebar&&i==4)utilities=row(tabs);
            TextView t=label(null,sidebar&&!small?TABS[i]:SHORT[i],small?13:sidebar?16:13,tab==i?accent():Appearance.theme.secondary,tab==i);
            t.setSingleLine(true);t.setHorizontallyScrolling(false);
            t.setAutoSizeTextTypeUniformWithConfiguration(10,sidebar?16:13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
            t.setSelected(tab==i);t.setContentDescription(TABS[i]);
            if(small)t.setTooltipText(TABS[i]);
            t.setGravity(sidebar&&!small?Gravity.CENTER_VERTICAL:Gravity.CENTER);
            t.setPadding(dp(sidebar&&!small?13:2),0,dp(sidebar&&!small?7:2),0);
            t.setOnClickListener(v->{if(tab!=i)select(i);else scroll.smoothScrollTo(0,0);});
            Appearance.interactive(t,tab==i?active():small?Appearance.theme.inset:0,0,12);
            LinearLayout.LayoutParams lp=small?new LinearLayout.LayoutParams(sidebar?0:dp(48),dp(46),sidebar?1:0):
                sidebar?new LinearLayout.LayoutParams(MATCH_PARENT,dp(48)):new LinearLayout.LayoutParams(0,dp(46),1);
            lp.setMargins(dp(1),dp(3),dp(1),dp(3));
            (small?utilities:tabs).addView(t,lp);
        }
        int margin=sidebar?24:wide?18:12;
        page.setPadding(dp(margin),dp(sidebar?20:4),dp(margin),dp(30));
        LinearLayout title=row(page);title.setGravity(Gravity.CENTER_VERTICAL);
        TextView heading=label(null,TABS[tab],sidebar?28:22,Appearance.theme.ink,true);
        title.addView(heading,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        if(tab==0){
            TextView open=label(title,"打开谱面预览",13,accent(),true);
            open.setGravity(Gravity.CENTER);open.setPadding(dp(12),0,dp(12),0);open.setMinHeight(dp(42));
            Appearance.interactive(open,active(),Appearance.theme.track,12);
            open.setOnClickListener(v->a.startActivity(new Intent(a,Preview.class).putExtra("preview",true)));
        }
        if(tab==3) label(title,"LiveDan",14,accent(),true);
        restartNotice=label(page,"KeyScope 已更新。请完全退出并重开 Malody V，让分析模块生效。无需重装游戏。",14,Appearance.theme.gold,true);
        restartNotice.setBackground(bg(Appearance.theme.surface,12));
        restartNotice.setPadding(dp(12),dp(9),dp(12),dp(9));refreshRestart();
        if(tab==0 || tab==3){
            notice=label(page,"",13,Appearance.theme.gold,false);
            settings();updateSample();
        }else if(tab==1) files();else if(tab==2) checks();else general();
    }
    private void refreshRestart(){
        int build=prefs.getInt("moduleBuild",0);
        if(restartNotice!=null)restartNotice.setVisibility(build>0&&build<GameHosts.BUILD&&!GameHosts.last(a).isEmpty()?View.VISIBLE:View.GONE);
    }
    private void updateSample(){
        if(notice!=null){
            notice.setText("游戏联动已关闭，仍可预览和调整设置。");
            notice.setVisibility(options.has(Options.ENABLED)?View.GONE:View.VISIBLE);
        }
        if(cardPreview!=null)cardPreview.refresh();
        if(sample!=null){
            sample.replay=tab==3&&editReplayHud;
            sample.update(sample.replay?options.withHud(SettingsReceiver.replayRows(a)):options);
        }
    }
    private void choice(LinearLayout box,String title,String[] choices,int selected,java.util.function.IntConsumer change){
        TextView anchor=label(box,"",15,Appearance.theme.ink,false);
        anchor.setGravity(Gravity.CENTER_VERTICAL);anchor.setMinHeight(dp(50));
        Appearance.interactive(anchor,0,0,10);
        int[] current={selected};
        Runnable paint=()->{
            String value=choices[current[0]]+"  ›";
            android.text.SpannableString s=new android.text.SpannableString(title+"    "+value);
            s.setSpan(new android.text.style.ForegroundColorSpan(accent()),s.length()-value.length(),s.length(),0);
            anchor.setText(s);
        };
        paint.run();
        anchor.setOnClickListener(v->{
            LinearLayout list=layout(false);list.setPadding(dp(6),dp(6),dp(6),dp(6));
            ScrollView sv=new ScrollView(a);sv.addView(list);
            int w=Math.min(dp(225),Math.max(dp(150),v.getWidth()));
            PopupWindow menu=new PopupWindow(sv,w,WRAP_CONTENT,true);
            menu.setOutsideTouchable(true);menu.setElevation(dp(10));
            menu.setBackgroundDrawable(Appearance.shape(list,Appearance.theme.surface,Appearance.theme.edge,16));
            for(int i=0;i<choices.length;i++){
                int n=i;boolean on=current[0]==i;
                TextView item=label(list,choices[i]+(on?"    ✓":""),15,on?accent():Appearance.theme.ink,on);
                item.setMinHeight(dp(47));item.setGravity(Gravity.CENTER_VERTICAL);item.setPadding(dp(13),dp(7),dp(8),dp(7));
                Appearance.interactive(item,on?active():0,0,10);
                item.setOnClickListener(t->{current[0]=n;change.accept(n);paint.run();menu.dismiss();updateSample();});
            }
            menu.showAsDropDown(v,0,0,Gravity.END);
        });
    }
    private void segmentModes(LinearLayout box){
        TextView hint=label(null,"",13,Appearance.theme.secondary,false);
        String[] hints={"沿用小窗分段，查看选段的平均难度和峰值。","用当前算法单独计算选段的星数和段位，短片段的估计可能偏低。"};
        int index=options.has(Options.SLICE)?1:0;
        choice(box,"选段计算方式",new String[]{"跟随游玩小窗","把选段当成新谱"},index,i->{
            options=new Options(options.order(),i==1?options.flags|Options.SLICE:options.flags&~Options.SLICE);
            SettingsReceiver.save(a,options);hint.setText(hints[i]);
        });
        hint.setText(hints[index]);box.addView(hint);
    }
    private void defaultOnSwitch(LinearLayout box,String title,int disabled){
        Switch sw=setting(box,title,!options.has(disabled));
        sw.setOnCheckedChangeListener((v,on)->{
            options=new Options(options.order(),on?options.flags&~disabled:options.flags|disabled);
            SettingsReceiver.save(a,options);
        });
    }
    private Options hudEditOptions(){
        return editReplayHud?options.withHud(SettingsReceiver.replayRows(a)):options;
    }
    private void saveHudOptions(Options next){
        if(editReplayHud){
            prefs.edit().putInt(SettingsReceiver.REPLAY_ROWS,next.flags&Options.HUD_CONTENT).apply();
            HistoryLink.pushSettings();
        }else{
            options=next;
            SettingsReceiver.save(a,options);
        }
        updateSample();
    }
    private void hudSwitch(LinearLayout parent,String name,int bit){
        boolean hide=(bit&Options.HUD_ROWS)!=0;
        Switch control=setting(parent,name,hudEditOptions().has(bit)!=hide);
        control.setOnCheckedChangeListener((v,checked)->{
            Options current=hudEditOptions();
            saveHudOptions(new Options(current.order(),checked!=hide?current.flags|bit:current.flags&~bit));
        });
    }
    private void hudControls(LinearLayout box){
        box.removeAllViews();
        LinearLayout modes=row(box);
        action(modes,"游玩时",!editReplayHud,v->{editReplayHud=false;hudControls(box);});
        action(modes,"观看回放时",editReplayHud,v->{editReplayHud=true;hudControls(box);});
        hudSwitch(box,"RC 单点难度",Options.HIDE_RC);
        hudSwitch(box,"LN 长条难度",Options.HIDE_LN);
        hudSwitch(box,"当前判定",Options.HIDE_JUDGE);
        hudSwitch(box,"Const 提示",Options.HIDE_CONST);
        divider(box);
        label(box,"分轨 ACC（实验）",15,Appearance.theme.ink,true);
        hudSwitch(box,"分轨 ACC 数字",Options.LANE_ACC);
        hudSwitch(box,"分轨柱形图",Options.LANE_BARS);
        hudSwitch(box,"左右手统计",Options.HAND_ACC);
        choice(box,"奇数键中间轨",new String[]{"单独统计","计入左手","计入右手"},hudEditOptions().middle(),
            i->saveHudOptions(hudEditOptions().withMiddle(i)));
        label(box,editReplayHud?"按回放进度累计原始判定。跳转时同步更新，无法核对时显示 —。":
            "4K–18K 按轨道位置分组。柱内数字为该轨漏键数。结算内容在「选谱卡片」中单独设置。",13,Appearance.theme.secondary,false);
        updateSample();
    }
    private Switch summarySetting(LinearLayout parent,String label,String key){
        if(!prefs.contains("summaryEnabled"))
            prefs.edit().putBoolean("summaryEnabled",prefs.getBoolean("result",true)).apply();
        Switch control=setting(parent,label,prefs.getBoolean(key,key.equals("summaryChart")?Options.DEFAULT_CHART_PAGE:true));
        control.setOnCheckedChangeListener((v,on)->{
            prefs.edit().putBoolean(key,on).apply();
            HistoryLink.pushSettings();
        });
        return control;
    }
    // Keep the controls alive when a group closes. Expanding it must not
    // reapply defaults, switch replay mode or send new settings to the game.
    private final Map<String,Boolean> openGroups=new HashMap<>();
    private LinearLayout group(LinearLayout parent,String title,String hint,boolean initiallyOpen){
        return group(parent,title,hint,initiallyOpen,null);
    }
    private LinearLayout group(LinearLayout parent,String title,String hint,boolean initiallyOpen,
                               java.util.function.Consumer<Boolean> afterToggle){
        String key=tab+"/"+title;
        LinearLayout card=section(parent,null);
        card.setPadding(dp(14),0,dp(14),0);
        ((LinearLayout.LayoutParams)card.getLayoutParams()).topMargin=dp(10);
        LinearLayout header=row(card);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setMinimumHeight(dp(52));
        Appearance.interactive(header,0,0,12);
        TextView name=label(header,title,16,Appearance.theme.ink,true);
        name.setPadding(0,dp(8),dp(8),dp(8));
        TextView note=label(null,hint,12,Appearance.theme.secondary,false);
        note.setGravity(Gravity.END);note.setSingleLine(true);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(note,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        TextView mark=label(header,"",19,accent(),false);
        mark.setGravity(Gravity.CENTER);mark.setMinWidth(dp(30));
        LinearLayout body=layout(false);
        body.setPadding(0,0,0,dp(14));
        card.addView(body,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        Runnable paint=()->{
            boolean open=openGroups.getOrDefault(key,initiallyOpen);
            body.setVisibility(open?View.VISIBLE:View.GONE);
            note.setVisibility(open?View.INVISIBLE:View.VISIBLE);
            mark.setText(open?"−":"＋");
            header.setContentDescription(title+(open?"，收起":"，"+hint+"，展开"));
        };
        header.setOnClickListener(v->{
            boolean expand=body.getVisibility()!=View.VISIBLE;
            openGroups.put(key,expand);
            paint.run();
            if(afterToggle!=null)afterToggle.accept(expand);
        });
        paint.run();
        return body;
    }
    // The preview pane has its own scroll range for short screens. Changes
    // to the height of settings on the left never shift the sample.
    private void settings() {
        LinearLayout left=page,right=page;
        boolean hud=tab==3;
        if(wide){
            right=layout(false);
            int margin=page.getPaddingLeft();
            page.setPadding(margin,page.getPaddingTop(),dp(8),page.getPaddingBottom());
            right.setPadding(dp(8),page.getPaddingTop(),margin,page.getPaddingBottom());
            previewScroll.addView(right);
            previewScroll.setVisibility(View.VISIBLE);
        }
        if(wide&&!hud){
            cardPreview=new CardPreview(section(right,"卡片预览"),true);
        }else{
            LinearLayout show=group(right,hud?"小窗预览":"卡片预览","查看显示效果",wide);
            sample=new LayoutSample(a,hud);
            show.addView(sample,new LinearLayout.LayoutParams(MATCH_PARENT,dp(hud?190:292)));
        }
        if(hud){
            LinearLayout when=group(left,"显示时机","单人、多人、回放",false);
            defaultOnSwitch(when,"单人游玩时显示",Options.DISABLE_LIVE_DAN);
            defaultOnSwitch(when,"多人游玩时显示小窗",Options.NO_ROOM_HUD);
            defaultOnSwitch(when,"观看回放时显示",Options.DISABLE_REPLAY_DAN);
            LinearLayout content=group(left,"小窗内容","难度、判定、分轨 ACC",true);
            hudControls(content);
            LinearLayout segments=group(right,"分段分析","自适应分段、Vibro",false);
            defaultOnSwitch(segments,"自适应分段",Options.FIXED_WINDOW);
            label(segments,"根据难度变化切段，分别估算单点和长条。关闭后每秒更新，取前 2 秒和后 1 秒。",13,Appearance.theme.secondary,false);
            defaultOnSwitch(segments,"标记 Vibro 段",Options.NO_LIVE_VIBRO);
            label(segments,"遇到密集的单列连打时，用 VIBRO 代替该段的段位。",13,Appearance.theme.secondary,false);
            placement(group(right,"位置与大小","默认位置、缩放",false),true);
            LinearLayout guide=group(right,"如何看小窗","标记与操作",false);
            label(guide,"RC  单点      /      LN  长条",15,accent(),true);
            label(guide,"难度按当前段显示，ACC 从开局累计。Const 仅在启用时显示。拖动窗口移动位置，拖动右上角调整大小。",13,Appearance.theme.secondary,false);
            return;
        }
        LinearLayout box=group(left,"常用算法","三个快捷位置",true);
        slots(row(box));
        label(box,"点按更换。首位是默认算法，卡片会记住上次选择。",13,Appearance.theme.secondary,false);
        LinearLayout display=group(left,"选谱显示","走势、倍率、键型",true);
        defaultOnSwitch(display,"多人选谱时显示卡片",Options.NO_ROOM_CARD);
        toggle(display,"难度走势与选段分析",Options.GRAPH);
        toggle(display,"原速与当前倍率对比",Options.COMPARE);
        toggle(display,"主要键型与占比",Options.PATTERNS);
        choice(display,"参考翻译",new String[]{"关闭","只显示中文","中英双行"},options.translation(),i->{
            options=options.withTranslation(i);SettingsReceiver.save(a,options);
        });
        defaultOnSwitch(display,"最多的键型记为 100%",Options.PATTERN_SHARE);
        label(display,"关闭后，卡片上列出的键型占比合计为 100%。",13,Appearance.theme.secondary,false);
        toggle(display,"曲师和谱师",Options.AUTHORS);
        toggle(display,"谱面匹配状态",Options.DETAILS);
        LinearLayout settlementBox=group(left,"结算分析","换算、分轨、谱面页",false,open->{
            if(wide)cardPreview.settlement(open);
        });
        if(wide)cardPreview.editingResult=settlementBox.getVisibility()==View.VISIBLE;
        summarySetting(settlementBox,"显示结算卡片","summaryEnabled");
        summarySetting(settlementBox,"成绩换算","result");
        summarySetting(settlementBox,"分轨 ACC","summaryNumbers");
        summarySetting(settlementBox,"分轨柱形图","summaryBars");
        summarySetting(settlementBox,"左右手 ACC","summaryHands");
        summarySetting(settlementBox,"谱面页","summaryChart");
        label(settlementBox,"结算先显示成绩。开启谱面页后，可切到第二页查看段位、星数、BPM 和键型。结算卡片可单独拖动和缩放。",13,Appearance.theme.secondary,false);
        if(!wide)cardPreview=new CardPreview(group(settlementBox,"结算预览","查看示例",false),false);
        placement(group(right,"位置与大小","默认位置、缩放",false),false);
        LinearLayout segments=group(left,"分析偏好","选段、计算线程",false);
        segmentModes(segments);
        divider(segments);
        choice(segments,"候选谱面计算",new String[]{"1 线程","2 线程","3 线程","4 线程"},options.threads()-1,i->{
            options=options.withThreads(i+1);SettingsReceiver.save(a,options);
        });
        label(segments,"只影响按算法排序时同时分析的谱面数。发热时可选 1 线程。",13,Appearance.theme.secondary,false);
        box=group(left,"长条与整谱识别","LN、Vibro、SV",false);
        Switch improve=setting(box,"改进 Sunny LN 估计",options.has(Options.WINDOW_LN));
        label(box,"跳过纯单点和长条稀少的部分，单独计算长条星数与段位。Proj7k 保留自己的评级。",13,Appearance.theme.secondary,false);
        Switch breakdown=toggle(box,"分析谱面 LN 成分",Options.LN_COMPOSITION);
        breakdown.setEnabled(improve.isChecked());
        improve.setOnCheckedChangeListener((v,on)->{
            options=new Options(options.order(),on?options.flags|Options.WINDOW_LN:options.flags&~Options.WINDOW_LN);
            breakdown.setEnabled(on);
            SettingsReceiver.save(a,options);
        });
        label(box,"开启上方的改进估计后，卡片可显示 LN、HB、Mix、RC 各部分的音符占比。",13,Appearance.theme.secondary,false);
        divider(box);
        defaultOnSwitch(box,"整谱 Vibro 识别",Options.NO_VIBRO);
        label(box,"识别高速震动谱。全谱命中时隐藏预估段位，小窗单独识别每一段。",13,Appearance.theme.secondary,false);
        defaultOnSwitch(box,"SV 变速识别",Options.NO_SV);
        label(box,"根据滚速变化标记变速谱。",13,Appearance.theme.secondary,false);

    }
    private final class CardPreview {
        private final boolean includeSelection;
        private final LayoutSample selection,result;
        private final LinearLayout tiles;
        private final TextView[] tabs=new TextView[4];
        private final TextView hint;
        private boolean fitsPair,chart,editingResult;
        private int mode;
        CardPreview(LinearLayout parent,boolean includeSelection){
            this.includeSelection=includeSelection;
            mode=includeSelection?0:2;
            LinearLayout nav=row(parent);
            String[] names={"并排","选谱","结算成绩","结算谱面"};
            for(int i=includeSelection?0:2;i<names.length;i++){
                int index=i;
                tabs[i]=action(nav,names[i],false,v->{mode=index;chart=index==3;refresh();});
            }
            tiles=row(parent);
            selection=new LayoutSample(a,false);
            result=new LayoutSample(a,false);
            if(includeSelection)tiles.addView(selection,new LinearLayout.LayoutParams(0,MATCH_PARENT,1));
            tiles.addView(result,new LinearLayout.LayoutParams(0,MATCH_PARENT,1));
            result.setOnClickListener(v->{
                chart=!chart;
                if(mode!=0)mode=chart?3:2;
                refresh();
            });
            hint=label(parent,"",12,Appearance.theme.secondary,false);
            if(includeSelection)tiles.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
                boolean fits=r-l>=dp(450);
                if(fitsPair!=fits){fitsPair=fits;v.post(this::refresh);}
            });
            refresh();
        }
        void settlement(boolean open){
            editingResult=open;
            previewScroll.scrollTo(0,0);
            if(mode!=0)mode=open?2:1;
            chart=false;
            refresh();
        }
        void refresh(){
            boolean tabsOn=prefs.getBoolean("summaryChart",Options.DEFAULT_CHART_PAGE);
            boolean convert=prefs.getBoolean("result",true);
            boolean enabled=prefs.getBoolean("summaryEnabled",convert);
            if(!tabsOn){chart=false;if(mode==3)mode=2;}
            int active=mode==0&&!fitsPair?(editingResult?2:1):mode;
            for(int i=0;i<tabs.length;i++)if(tabs[i]!=null){
                boolean hide=i==0&&!fitsPair || i==3&&!tabsOn || !includeSelection&&!tabsOn;
                tabs[i].setVisibility(hide?View.GONE:View.VISIBLE);
                if(tabs[i].isSelected()!=(active==i))Appearance.button(tabs[i],active==i);
            }
            boolean pair=active==0;
            selection.setVisibility(active<=1?View.VISIBLE:View.GONE);
            result.setVisibility(active==1?View.GONE:View.VISIBLE);
            ((LinearLayout.LayoutParams)result.getLayoutParams()).setMarginStart(pair?dp(10):0);
            tiles.getLayoutParams().height=dp(!includeSelection?278:pair?330:410);
            tiles.requestLayout();
            int rows=Options.resultRows(prefs.getBoolean("summaryNumbers",true),
                    prefs.getBoolean("summaryBars",true),prefs.getBoolean("summaryHands",true));
            selection.update(options);
            result.result(options.withHud(rows|(options.flags&Options.MIDDLE_MASK)),tabsOn,chart,convert);
            result.setClickable(tabsOn);
            result.setContentDescription((chart?"结算谱面":"结算成绩")+"示例"+(tabsOn?"，点按切换页面":""));
            hint.setText(active==1?"示例数据，实际评级请打开谱面预览。":!enabled?"结算卡片已关闭，仍可预览布局。":
                    tabsOn?"示例数据，点结算卡片切换成绩与谱面。":"示例数据，调整设置可查看显示效果。");
        }
    }
    private boolean paletteOpen;
    boolean paletteExpanded(){return paletteOpen;}
    private final LayoutSample[] examples=new LayoutSample[2];
    private void refreshExamples(){
        ThemeColors theme=Appearance.gameTheme(a);
        for(int i=0;i<examples.length;i++)if(examples[i]!=null)
            examples[i].palette(theme,Appearance.transparency(a,i==1));
    }
    private void modes(LinearLayout parent,boolean game){
        String key=game?ThemeColors.GAME_MODE:ThemeColors.MODE;
        String section=game?"游戏内显示模式":"App 显示模式";
        label(parent,section,15,Appearance.theme.ink,true);
        String selected=prefs.getString(key,ThemeColors.DARK);
        String[] ids={ThemeColors.DARK,ThemeColors.LIGHT,ThemeColors.AUTO};
        String[] titles={"深色",game?"柔和浅色":"浅色",game?"跟随 App":"跟随系统"};
        TextView[] controls=new TextView[3];
        LinearLayout buttons=row(parent);
        for(int i=0;i<ids.length;i++){
            String mode=ids[i];
            TextView button=action(buttons,titles[i],selected.equals(mode),v->{
                if(mode.equals(prefs.getString(key,ThemeColors.DARK)))return;
                prefs.edit().putString(key,mode).apply();
                HistoryLink.pushSettings();
                if(!game){a.recreate();return;}
                for(int j=0;j<controls.length;j++){
                    Appearance.button(controls[j],ids[j].equals(mode));
                    controls[j].setContentDescription(section+"，"+titles[j]+(ids[j].equals(mode)?"，已选":""));
                }
                refreshExamples();
            });
            controls[i]=button;
            button.setContentDescription(section+"，"+titles[i]+(selected.equals(mode)?"，已选":""));
        }
    }
    private void applyTheme(ThemeColors palette){
        if(palette==Appearance.theme)return;
        prefs.edit().putString(ThemeColors.KEY,palette.id).apply();
        Appearance.theme=palette;
        Appearance.tint(master);
        HistoryLink.pushSettings();
        int y=scroll.getScrollY(),current=tab;
        select(current);
        if(y>0)scroll.post(()->{if(tab==current)scroll.scrollTo(0,y);});
        page.announceForAccessibility("已应用"+palette.name);
    }
    private void palette(LinearLayout parent){
        int available=a.getResources().getConfiguration().screenWidthDp-(sidebar?186:0);
        int columns=ThemeColors.columns(sidebar&&wide?(Math.min(available,1114)-64)/2:available,a.getResources().getConfiguration().fontScale);
        LinearLayout line=null;
        for(int i=0;i<ThemeColors.ALL.length;i++){
            if(i%columns==0)line=row(parent);
            ThemeColors item=(Appearance.theme.light?ThemeColors.DAY:ThemeColors.ALL)[i];
            boolean chosen=item==Appearance.theme;
            LinearLayout tile=layout(true);
            tile.setGravity(Gravity.CENTER_VERTICAL);
            tile.setPadding(dp(sidebar?14:9),dp(8),dp(8),dp(8));
            tile.setMinimumHeight(dp(sidebar?70:54));
            tile.setFocusable(true);tile.setSelected(chosen);
            tile.setContentDescription(item.name+(chosen?"，当前主题":""));
            Appearance.interactive(tile,chosen?item.active:Appearance.theme.inset,chosen?item.accent:Appearance.theme.edge,14);
            int diameter=dp(sidebar?30:22);
            View swatch=new View(a);
            GradientDrawable circle=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{item.accent,item.accent,item.track});
            circle.setShape(GradientDrawable.OVAL);swatch.setBackground(circle);
            tile.addView(swatch,new LinearLayout.LayoutParams(diameter,diameter));
            TextView name=label(null,item.name,15,chosen?item.accent:Appearance.theme.ink,chosen);
            name.setPadding(dp(sidebar?11:7),0,0,0);
            tile.addView(name,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
            if(chosen)label(tile,"✓",16,item.accent,true);
            tile.setOnClickListener(v->applyTheme(item));
            LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,WRAP_CONTENT,1);
            cell.setMargins(i%columns==0?0:dp(4),dp(5),i%columns==columns-1?0:dp(4),dp(5));
            line.addView(tile,cell);
        }
    }
    private void themeSettings(){
        LinearLayout box=layout(false);
        box.setBackground(Appearance.shape(box,Appearance.theme.surface,Appearance.theme.edge,18));
        box.setPadding(dp(14),dp(3),dp(14),dp(3));
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
        lp.topMargin=dp(12);page.addView(box,lp);
        LinearLayout top=row(box);
        top.setGravity(Gravity.CENTER_VERTICAL);top.setMinimumHeight(dp(52));top.setFocusable(true);
        Appearance.interactive(top,0,0,12);
        TextView title=label(null,"主题色",16,Appearance.theme.ink,true);
        top.addView(title,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
        View dot=new View(a);dot.setBackground(bg(accent(),9));
        top.addView(dot,new LinearLayout.LayoutParams(dp(14),dp(14)));
        TextView value=label(top,"",14,accent(),true);
        LinearLayout list=layout(false);box.addView(list,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        modes(list,false);
        palette(list);
        divider(list);
        modes(list,true);
        showExamples(list,wide);
        Runnable paint=()->{
            list.setVisibility(paletteOpen?View.VISIBLE:View.GONE);
            value.setText("  "+Appearance.theme.name+(paletteOpen?"   −":"   ＋"));
            top.setContentDescription("主题色，"+Appearance.theme.name+(paletteOpen?"，收起":"，展开"));
        };
        paint.run();top.setOnClickListener(v->{paletteOpen=!paletteOpen;paint.run();});
    }
    private void showExamples(LinearLayout parent,boolean columns){
        LinearLayout samples=layout(columns);
        parent.addView(samples,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        for(int i=0;i<2;i++){
            boolean live=i==1;
            String title=(live?"小窗":"卡片")+"背景透明度";
            String key=live?ThemeColors.HUD_CLEAR:ThemeColors.CARD_CLEAR;
            LinearLayout group=layout(false);
            LinearLayout.LayoutParams lp=columns?new LinearLayout.LayoutParams(0,WRAP_CONTENT,live?1:1.15f):
                    new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
            if(live&&columns)lp.setMarginStart(dp(16));
            lp.topMargin=dp(8);
            samples.addView(group,lp);
            LinearLayout heading=row(group);
            heading.addView(label(null,title,14,Appearance.theme.ink,true),new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
            int percent=Appearance.transparency(a,live);
            TextView value=label(heading,percent+"%",14,accent(),true);
            SeekBar slider=new SeekBar(a);
            Appearance.tint(slider);slider.setMax(ThemeColors.MAX_CLEAR);slider.setProgress(percent);
            slider.setContentDescription(title);
            group.addView(slider,new LinearLayout.LayoutParams(MATCH_PARENT,dp(40)));
            LayoutSample example=new LayoutSample(a,live);
            examples[i]=example;
            example.update(options);
            group.addView(example,new LinearLayout.LayoutParams(MATCH_PARENT,dp(columns?(wide?338:280):live?116:300)));
            slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
                public void onProgressChanged(SeekBar s,int clear,boolean user){
                    if(!user)return;
                    value.setText(clear+"%");
                    prefs.edit().putInt(key,clear).apply();
                    example.palette(Appearance.gameTheme(a),clear);
                    HistoryLink.pushSettings();
                }
                public void onStartTrackingTouch(SeekBar s){}
                public void onStopTrackingTouch(SeekBar s){}
            });
        }
    }
    private int skinRequest;
    private boolean skinLoading;
    private KeySkin replaySkin;
    void skinChanged(){
        if(tab!=1||timeline==null||renderedA==null)return;
        int token=++skinRequest;
        skinLoading=true;
        // The full-screen sheet and the inline view always represent the
        // same 4K replay. Update both from one read, without moving the clock.
        KeySkin.loadReplay(timeline,4,replaySkin,next->{
            if(token!=skinRequest||tab!=1||a.isDestroyed()||a.isFinishing())return;
            skinLoading=false;
            replaySkin=next;
            timeline.setSkin(next);
            inlinePlay.setEnabled(true);
            if(screen!=null)screen.setSkin(next);
        });
    }
    private void general(){
        LinearLayout left=page;
        themeSettings();
        LinearLayout playback=section(left,"显示偏好");
        int[] limits=new int[ReplayFrames.TARGETS.length+1];
        System.arraycopy(ReplayFrames.TARGETS,0,limits,1,limits.length-1);
        String[] labels=new String[limits.length];labels[0]="无上限 · 跟随屏幕";
        int current=0;
        for(int i=1;i<limits.length;i++){
            labels[i]=limits[i]+" FPS";
            if(limits[i]==a.frameLimit())current=i;
        }
        choice(playback,"App 帧率",labels,current,i->a.setTargetFps(limits[i]));
        label(playback,"限制回放预览帧率，并为 App 请求合适的刷新率。实际帧率受屏幕和省电设置影响，不改变游戏帧率。",13,Appearance.theme.secondary,false);
        LinearLayout skins=section(left,"音符皮肤");
        for(SkinUse use:SkinUse.values()){
            LinearLayout controls=row(skins);
            Switch follow=setting(controls,use.title+"跟随游戏",use.follows(prefs));
            follow.setLayoutParams(new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
            follow.setOnCheckedChangeListener((v,on)->{
                prefs.edit().putBoolean(use.followKey,on).apply();
                if(use==SkinUse.PREVIEW)HistoryLink.pushSettings();else skinChanged();
            });
            TextView manage=action(controls,"管理皮肤",false,v->a.skins(use).show(null));
            manage.setContentDescription("管理"+use.title+"皮肤");
            manage.setLayoutParams(new LinearLayout.LayoutParams(dp(82),dp(40)));
        }
        label(skins,"皮肤只需导入一次。两处可分别选择样式，开启跟随后优先使用游戏保存的皮肤。",13,Appearance.theme.secondary,false);
        LinearLayout tools=section(left,"本机工具");
        action(row(tools),"免 Root 安装与迁移",false,v->a.startActivity(new Intent(a,InstallTools.class)));
        action(row(tools),"数据与空间管理",false,v->a.startActivity(new Intent(a,InstallTools.class).putExtra("space",true)));
        label(left,"在本机查看示例谱，或打开 .mc / .osu 文件分析，无需启动游戏。",13,Appearance.theme.secondary,false);
        LinearLayout buttons=row(left);
        action(buttons,"打开谱面预览",false,v->a.startActivity(new Intent(a,Preview.class).putExtra("preview",true)));
        action(buttons,"恢复默认设置",false,v->new Sheet.Builder(a)
                .setTitle("恢复默认设置？")
                .setMessage("将重置算法、计算线程、选段分析、识别开关、候选排序、卡片与小窗、显示模式、主题色、背景透明度、App 帧率、预览轨道、皮肤跟随、OD 和长条尾判。\n\n保留谱面、历史成绩、回放文件和缓存。")
                .setNegativeButton("取消",null)
                .setPositiveButton("确认恢复",(dialog,which)->restoreDefaults()).show());
    }
    private void restoreDefaults(){
        // Write explicit window defaults so an already running game resets too.
        options=new Options(null,Options.DEFAULTS);
        prefs.edit().remove(SettingsReceiver.REPLAY_ROWS).putString("order",options.order()).putInt("flags",options.flags).putBoolean("splitHud",true).putBoolean("splitRoom",true)
            .putInt("cardX",Options.LEFT).putInt("cardY",Options.CARD_Y).putInt("cardScale",100)
            .putInt("danX",Options.LEFT).putInt("danY",Options.HUD_Y).putInt("danScale",100)
            .putInt("candidateModel",options.slots[0]).putBoolean("candidateByModel",false)
            .putBoolean("candidateDesc",false).putBoolean("result",true)
            .putBoolean("summaryEnabled",true).remove("summaryChart").remove("summaryNumbers").remove("summaryBars").remove("summaryHands")
            .putInt("resultX",Options.LEFT).putInt("resultY",Options.CARD_Y).putInt("resultScale",100).putInt("menuHeight",454)
            .putInt("od",80).putBoolean("tails",true).remove("followKeySkin").remove("fallSpeed").remove("laneWidth").remove("laneLength").remove("judgeLine").remove("noteThickness").remove("chartPreviewFps").remove("previewSv").remove("appFps").remove("malodyAcc").remove(ThemeColors.KEY).remove(ThemeColors.MODE)
            .remove(SkinUse.PREVIEW.followKey).remove(SkinUse.REPLAY.followKey)
            .remove(ThemeColors.GAME_MODE).remove(ThemeColors.CARD_CLEAR).remove(ThemeColors.HUD_CLEAR).apply();
        boolean rebuild=Appearance.theme.light;
        Appearance.loadTheme(a);Appearance.tint(master);
        a.loadTargetFps();
        refreshJudge();
        HistoryLink.pushJudge(od,tails);
        difficultySource=null;
        master.setChecked(true);select(4);
        HistoryLink.pushSettings();
        if(rebuild)a.recreate();
        toast("已恢复默认设置");
    }
    private void slots(LinearLayout row) {
        row.removeAllViews();
        for(int i=0;i<3;i++) {
            int slot=i;
            action(row,Rating.MODELS[options.slots[i]]+"  ▾",i==0,v->{
                int selected=-1;
                for(int n=0;n<Rating.PICKER.length;n++) {
                    int id=Rating.PICKER[n];
                    if(options.slots[slot]==id) selected=n;
                }
                LinearLayout choices=layout(false);
                choices.setPadding(dp(3),dp(4),dp(3),dp(4));
                ScrollView scroller=new ScrollView(a);scroller.addView(choices);
                android.app.Dialog dialog=new android.app.Dialog(a);
                dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
                LinearLayout sheet=layout(false);
                sheet.setBackground(Appearance.shape(sheet,Appearance.theme.surface,Appearance.theme.edge,22));
                sheet.setPadding(dp(14),dp(12),dp(14),dp(10));
                label(sheet,"第 "+(slot+1)+" 个常用算法"+(slot==0?"  ·  默认":""),18,Appearance.theme.ink,true);
                sheet.addView(scroller,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
                TextView cancel=label(sheet,"取消",16,accent(),true);
                cancel.setMinHeight(dp(46));cancel.setGravity(Gravity.CENTER);
                Appearance.interactive(cancel,active(),0,12);
                cancel.setOnClickListener(vv->dialog.dismiss());
                dialog.setContentView(sheet);
                dialog.getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0));
                for(int n=0;n<Rating.PICKER.length;n++){
                    int id=Rating.PICKER[n];
                    LinearLayout option=layout(false);
                    option.setPadding(dp(10),dp(6),dp(10),dp(8));
                    Appearance.interactive(option,selected==n?Appearance.theme.active:Appearance.theme.surface,selected==n?accent():Appearance.theme.edge,12);
                    label(option,Rating.MODELS[id]+(selected==n?"    ✓":""),16,accent(),true);
                    label(option,Rating.GUIDE[id],14,Appearance.theme.ink,false);
                    option.setOnClickListener(view->{
                        options=options.withSlot(slot,id);SettingsReceiver.save(a,options);
                        dialog.dismiss();slots(row);
                    });
                    LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
                    lp.bottomMargin=dp(6);choices.addView(option,lp);
                }
                dialog.show();
                android.content.res.Configuration cfg=a.getResources().getConfiguration();
                dialog.getWindow().setLayout(dp(Math.min(520,cfg.screenWidthDp-26)),dp(Math.min(740,Math.round(cfg.screenHeightDp*.84f))));
            });
        }
    }
    private TextView requestTime,readerState,matchTime,moduleBuild;
    private long updated;
    private String gameVersion;
    private String checkTime(long time){
        return time<=0 || time<updated?"暂无记录":java.text.DateFormat.getDateTimeInstance().format(new Date(time));
    }
    private void refreshConnection(){
        if(requestTime==null) return;
        int build=prefs.getInt("moduleBuild",0);
        boolean known=!GameHosts.last(a).isEmpty();
        moduleBuild.setText("分析模块    "+(!known||build<=0?"等待连接":build==GameHosts.BUILD?
            "已同步":"待重启 · 完全退出再打开游戏即可同步。"));
        moduleBuild.setTextColor(known && build!=GameHosts.BUILD?Appearance.theme.gold:Appearance.theme.ink);
        requestTime.setText("上次收到游戏设置请求    "+checkTime(prefs.getLong("request",0)));
        int state=prefs.getLong("readerTime",0)>=updated?prefs.getInt("readerStatus",0):0;
        String note=GameSupport.message(state);
        if(GameHosts.last(a).isEmpty()) note="请先打开要联动的游戏";
        else if("未找到".equals(gameVersion)) note="未找到 Malody V";
        else if(!options.has(Options.ENABLED)) note="游戏联动已关闭，可点顶部开关恢复";
        readerState.setText(note);
        readerState.setTextColor(!"未找到".equals(gameVersion) && options.has(Options.ENABLED)
            && (state==GameSupport.CONNECTED || state==GameSupport.MATCHED)?accent():Appearance.theme.gold);
        matchTime.setText("上次成功匹配谱面    "+checkTime(prefs.getLong("lastMatch",0)));
    }
    private void checks() {
        LinearLayout box=section("游戏连接");
        String host=GameHosts.last(a);
        label(box,"上次联动    "+GameHosts.label(a,host),16,accent(),true);
        try {
            android.content.pm.PackageInfo game=a.getPackageManager().getPackageInfo(host.isEmpty()?GameHosts.ROOT:host,0);
            gameVersion=game.versionName;
            updated=Math.max(game.lastUpdateTime,a.getPackageManager().getPackageInfo(a.getPackageName(),0).lastUpdateTime);
        } catch(Exception e){gameVersion="未找到";updated=Long.MAX_VALUE;}
        if(!host.isEmpty()) label(box,"Malody V    "+gameVersion,16,Appearance.theme.ink,true);
        moduleBuild=label(box,"",14,Appearance.theme.ink,false);
        if(GameHosts.portable(a,host)){
            TextView loader=label(box,"联动加载器    正在核对…",15,accent(),true);
            TextView manage=action(row(box),"管理加载器",false,v->a.startActivity(
                new Intent(a,InstallTools.class).putExtra("upgrade",host)));
            worker.execute(()->{
                String version=GameHosts.loaderVersion(a,host);
                a.runOnUiThread(()->{
                    if(a.isDestroyed()||!loader.isAttachedToWindow())return;
                    boolean current=GamePackage.LOADER_VERSION.equals(version);
                    loader.setText("联动加载器    "+(version==null?"未识别，请检查游戏来源":version+
                        (current?"  ·  已是最新，无需重装游戏":"  →  "+GamePackage.LOADER_VERSION+"  ·  可更新")));
                    loader.setTextColor(current?accent():Appearance.theme.gold);
                    if(version!=null&&!current)manage.setText("更新联动加载器");
                });
            });
        }
        requestTime=label(box,"",14,Appearance.theme.ink,false);
        label(box,"设置自动同步。切回游戏时会再核对一次。选中具体难度后，下方会记录匹配时间。",14,Appearance.theme.secondary,false);
        divider(box);
        label(box,"最近的选谱识别结果",16,Appearance.theme.ink,true);
        readerState=label(box,"",15,accent(),true);
        matchTime=label(box,"",14,Appearance.theme.ink,false);
        refreshConnection();
        label(box,"这里只显示游戏和模块更新后的记录。想核对当前难度，可在「卡片设置」中开启「显示谱面匹配和连接状态」。",14,Appearance.theme.secondary,false);
        LinearLayout report=section("问题反馈");
        label(report,"本机保留最近 40 条错误类型。报告包含版本、联动状态和部分设置，不含账号、谱名、文件路径或回放内容。预览后可自行保存，不自动发送。",14,Appearance.theme.secondary,false);
        action(row(report),"预览诊断报告",false,v->a.previewReport());
        action(row(report),"清空错误记录",false,v->new Sheet.Builder(a)
            .setTitle("清空近期错误记录？").setMessage("保留联动状态、设置和已导出的报告。")
            .setNegativeButton("取消",null).setPositiveButton("清空",(d,w)->{
                Diagnostics.clear(a);Toast.makeText(a,"错误记录已清空",Toast.LENGTH_SHORT).show();
            }).show());
        LinearLayout help=section("卡片怎么用");
        label(help,"Root 版在 LSPosed 中只勾选 Malody V。免 Root 实验版直接打开即可。两版共用设置，成绩跟随最近一次连接的游戏。\n\n卡片在主菜单自动收起，进入选谱时展开。点过「隐藏」后，双击游戏左上角即可恢复。\n\n拖动标题可以移动卡片。长按标题或收起后的小按钮，可以选谱、跟随游戏或刷新谱库。\n\n单份谱面上限 4 MiB，本地回放上限 16 MiB，不计音频和背景。超过 4 MiB 的回放需要游戏已保存本地文件。",14,Appearance.theme.secondary,false);
    }
    private void sourceChanged(){
        String host=GameHosts.last(a);
        if(host.equals(review.host)) return;
        review.host=host;
        if(historyDialog!=null) historyDialog.dismiss();
        if(screen!=null) screen.dismiss();
        request++;scoring++;listToken++;offset=0;historyQuery="";
        followLatest=true;manualB=false;replay=null;
        closeInline();review.clear();detailA=new Review.Details();detailB=new Review.Details();
        clearOutput();
        if(tab==1 || tab==2) select(tab);
    }
    private final Review review;
    private Review.Details detailA=new Review.Details(),detailB=new Review.Details();
    private Rejudge.Detail left,right;
    private ReplayTimeline timeline;
    private ReplayDifficulty difficulty;
    private ReplayStore.Analysis difficultySource;
    private CompletableFuture<LiveSections> difficultyTask;
    private int difficultyFlags;
    private ReplayScreen screen;
    private Sheet comparisonDialog,historyDialog;
    private LinearLayout reviewPanel,statPanel,compareRow,changesRow;
    private LinearLayout accBox;
    private Replay accCurrent;
    private MalodySelector judgeSelector;
    private TextView lowGrade,timelineMode,dialogResult;
    private boolean malodyMode;
    private int selectedJudge=2;
    private Review.Changes changes;
    private TextView slot,focus,detailText,referenceText,stats,description,summaryA,summaryB,delta;
    private SeekBar scrub;
    private volatile int scoring,listToken;
    private boolean manualB;
    private int offset,historyOrder;
    private String historyQuery="";
    private LinearLayout row(LinearLayout parent) {
        LinearLayout line=layout(true);parent.addView(line);return line;
    }
    private void files() {
        LinearLayout box=section("历史成绩");
        label(box,"成绩来源    "+GameHosts.label(a,GameHosts.last(a)),14,accent(),true);
        LinearLayout buttons=row(box);
        action(buttons,"全部成绩",true,v->browse(false,offset));
        action(buttons,"跟随最新",false,v->linked(null));
        action(buttons,"最近 5 局",false,v->browse(false,0,false,true));
        action(buttons,"回放缓存",false,v->browse(true,0));
        slot=label(box,"",14,Appearance.theme.ink,true);
        compareRow=row(box);
        LinearLayout local=row(box);
        action(local,"打开 .mrv",false,v->manual(false));
        action(local,"全屏预览",true,v->fullscreen());
        action(local,"清空缓存",false,v->{
            request++;scoring++;listToken++;followLatest=false;manualB=false;replay=null;
            closeInline();review.clear();detailA=new Review.Details();detailB=new Review.Details();
            clearOutput();publish("已清空 App 内存缓存，游戏中的回放仍保留。");
        });
        report=label(box,result,13,Appearance.theme.secondary,false);
        retryMatch=label(box,"重新匹配谱面",15,accent(),true);
        retryMatch.setMinHeight(dp(44));
        retryMatch.setOnClickListener(v->{if(replay!=null) linked(replay);});
        retryMatch.setVisibility(replay==null?View.GONE:View.VISIBLE);
        LinearLayout selector=layout(false);
        LinearLayout modes=row(selector);
        TextView malody=action(modes,"Malody ACC",true,null);
        TextView mania=action(modes,"osu!mania",false,null);
        accBox=layout(false);selector.addView(accBox);
        judgeSelector=new MalodySelector(a,null,index->{selectedJudge=index;score();});
        accBox.addView(judgeSelector);
        LinearLayout config=layout(false);selector.addView(config);
        label(config,"按 osu!mania stable 的 ScoreV1 规则换算，仅供参考。游戏里的原成绩会保留。",13,Appearance.theme.secondary,false);
        TextView value=label(config,fmt("目标 OD  %.1f\n%s",od/10.,Rejudge.window(od)),15,accent(),true);
        SeekBar slider=new SeekBar(a);Appearance.tint(slider);slider.setMax(100);slider.setProgress(od);
        odSlider=slider;odValue=value;
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar v,int n,boolean user){
                if(!user) return;
                od=n;value.setText(fmt("目标 OD  %.1f\n%s",od/10.,Rejudge.window(od)));
                prefs.edit().putInt("od",od).apply();HistoryLink.pushJudge(od,tails);score();
            }
            public void onStartTrackingTouch(SeekBar v){}
            public void onStopTrackingTouch(SeekBar v){}
        });
        config.addView(slider,new LinearLayout.LayoutParams(MATCH_PARENT,dp(44)));
        toggle(config,"长条尾判",0);
        label(config,"开启后同时判定按下和松开，关闭后只看按下时机。两局对比使用相同的 OD 和长条设置，调整后同步到结算卡片。",13,Appearance.theme.secondary,false);
        LinearLayout out=section("判定结果");
        Sheet[] switcher=new Sheet[1];
        java.util.function.Consumer<Boolean> display=useMalody->{
            malodyMode=useMalody;
            Appearance.button(malody,useMalody);Appearance.button(mania,!useMalody);
            accBox.setVisibility(useMalody?View.VISIBLE:View.GONE);
            config.setVisibility(useMalody?View.GONE:View.VISIBLE);
            if(switcher[0]!=null)switcher[0].resize();
        };
        malody.setOnClickListener(v->{if(!malodyMode){prefs.edit().putBoolean("malodyAcc",true).apply();display.accept(true);score();}});
        mania.setOnClickListener(v->{if(malodyMode){prefs.edit().putBoolean("malodyAcc",false).apply();display.accept(false);score();}});
        display.accept(prefs.getBoolean("malodyAcc",true));
        summaryA=label(out,"",16,accent(),true);
        summaryB=label(out,"",16,Appearance.theme.gold,true);
        delta=label(out,"",14,Appearance.theme.ink,true);
        description=label(out,"",13,Appearance.theme.secondary,false);
        dialogResult=label(selector,"",14,accent(),true);
        reviewPanel=section(null);
        reviewPanel.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(ot>0&&ob>ot&&v==reviewPanel&&v.getVisibility()==View.VISIBLE&&left!=null&&t!=ot&&scroll.getScrollY()>0)
                scroll.scrollBy(0,t-ot);
        });
        LinearLayout header=row(reviewPanel);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView name=label(null,"回放时间轴",17,Appearance.theme.ink,true);
        name.setSingleLine();
        name.setAutoSizeTextTypeUniformWithConfiguration(11,17,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        header.addView(name,new LinearLayout.LayoutParams(0,dp(44),1));
        timelineMode=action(header,"成绩换算",true,v->{
            if(inline!=null)inline.pause();
            if(selector.getParent() instanceof ViewGroup)((ViewGroup)selector.getParent()).removeView(selector);
            switcher[0]=new Sheet.Builder(a).setTitle("成绩换算").content(selector).setNegativeButton("完成",null).show();
            switcher[0].setOnDismissListener(d->switcher[0]=null);
        });
        int available=a.getResources().getConfiguration().screenWidthDp;
        timelineMode.setLayoutParams(new LinearLayout.LayoutParams(dp(available<365?94:112),dp(42)));
        timelineMode.setSingleLine();
        TextView skinButton=action(header,"皮肤",false,v->{if(inline!=null)inline.pause();a.skins(SkinUse.REPLAY).show(null);});
        LinearLayout.LayoutParams skinSize=new LinearLayout.LayoutParams(dp(56),dp(42));
        skinSize.leftMargin=dp(6);skinButton.setLayoutParams(skinSize);
        difficulty=new ReplayDifficulty(a);
        reviewPanel.addView(difficulty,new LinearLayout.LayoutParams(MATCH_PARENT,dp(30)));
        LinearLayout transport=row(reviewPanel);
        inlinePlay=action(transport,"▶ 播放",true,v->playInline());
        inlinePlay.setEnabled(false);
        inlineMusic=action(transport,"配乐",false,v->{
            if(inline==null){prepareInline();return;}
            inline.toggleMusic();
        });
        inlineMusic.setOnLongClickListener(v->{
            prepareInline();if(inline!=null) inline.chooseMusic();return true;
        });
        action(transport,"从头",false,v->{if(inline!=null) inline.go(inline.book.start,0);else focusNote(0);});
        action(transport,"全屏预览",false,v->fullscreen());
        focus=label(reviewPanel,"",15,Appearance.theme.ink,true);
        detailText=noteDetails();
        referenceText=noteDetails();
        // Reserve the same height for taps and holds. Each replay has two
        // lines for the press/release and one for a judgement explanation.
        focus.setLines(2);
        focus.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        timeline=new ReplayTimeline(a,this::focusNote);
        reviewPanel.addView(timeline,new LinearLayout.LayoutParams(MATCH_PARENT,dp(548)));
        scrub=new SeekBar(a);Appearance.tint(scrub);
        scrub.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar v,int n,boolean user){
                if(user && left!=null) {
                    int t=left.notes[0].h+n;
                    if(inline!=null) inline.go(t,left.closest(t));
                    else focusNote(left.closest(t));
                }
            }
            boolean resume;
            public void onStartTrackingTouch(SeekBar v){
                if(inline==null) return;
                resume=inline.book.playing;inline.pause();inline.tracking=true;
            }
            public void onStopTrackingTouch(SeekBar v){
                if(inline==null) return;
                inline.tracking=false;if(resume) inline.start();
            }
        });
        reviewPanel.addView(scrub,new LinearLayout.LayoutParams(MATCH_PARENT,dp(36)));
        LinearLayout step=row(reviewPanel);
        action(step,"上一键",false,v->focusNote(review.note-1));
        action(step,"下一键",false,v->focusNote(review.note+1));
        lowGrade=action(step,"下个 ≤200",false,v->jump(2));
        action(step,"下个 MISS",false,v->jump(5));
        changesRow=row(reviewPanel);
        action(changesRow,"下一处进步",false,v->jumpChange(true));
        action(changesRow,"下一处退步",false,v->jumpChange(false));
        label(reviewPanel,"长按「配乐」可手动选音乐。左侧数字表示相邻两组音符的间隔。亮线是正拍，细线细分到 16 分。黄线表示当前按下，粉线表示参照，断线表示松开。",13,Appearance.theme.secondary,false);
        statPanel=section("分轨 ACC 与按键误差");
        stats=label(statPanel,"",14,Appearance.theme.ink,false);
        label(statPanel,"负数表示按早了，正数表示按晚了。平均误差只统计匹配到的按键，按游玩时的倍速换算。MISS 按最终判定统计。",13,Appearance.theme.secondary,false);
        clearOutput();
        if(review.a!=null) score();
        if(followLatest) linked(null);
    }
    private void manual(boolean compare) {
        manualB=compare;
        a.choose(REPLAY);
    }
    private void clearOutput() {
        renderedA=renderedB=null;
        left=right=null;
        difficultySource=null;difficultyTask=null;
        if(tab!=1) return;
        summaryA.setText("等待载入成绩");summaryB.setVisibility(View.GONE);
        accCurrent=null;
        delta.setVisibility(View.GONE);description.setText("");
        reviewPanel.setVisibility(View.GONE);statPanel.setVisibility(View.GONE);
        timeline.clear();
        slotsInfo();
    }
    private void slotsInfo() {
        if(tab!=1) return;
        slot.setText("已缓存 "+review.size()+" / "+Review.LIMIT+(review.a==null?"  ·  选择一条成绩开始复盘":"\n当前成绩   "+title(review.a))+
            (review.b==null?"":"\n参照成绩   "+title(review.b)));
        compareRow.removeAllViews();
        if(review.a==null) return;
        action(compareRow,review.b==null?"对比同谱成绩":"更换参照",true,v->browse(false,0,true));
        if(review.b!=null) {
            action(compareRow,"交换两局",false,v->use(review.b,false));
            action(compareRow,"取消对比",false,v->{review.b=null;score();});
        } else action(compareRow,"导入参照 .mrv",false,v->manual(true));
    }
    private void toast(String s){Toast.makeText(a,s,Toast.LENGTH_SHORT).show();}
    private static String date(long time) {
        return time<=0?"时间未知":new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.ROOT).format(new Date(time));
    }
    private static String title(ReplayStore.Analysis item) {
        return item.c.title+"  /  "+item.c.version+"   ·   "+date(item.r.scoreTime*1000L);
    }
    private void browse(boolean cache,int from) {
        browse(cache,from,false);
    }
    private void browse(boolean cache,int from,boolean same) {
        browse(cache,from,same,false);
    }
    private void browse(boolean cache,int from,boolean same,boolean latest) {
        if(inline!=null) inline.pause();
        String filter=same?review.a.r.md5:null;
        LinearLayout box=layout(false);
        box.setPadding(dp(14),dp(12),dp(14),dp(4));box.setBackgroundColor(Appearance.theme.canvas);
        TextView caption=label(box,cache?"回放缓存":"历史成绩",18,Appearance.theme.ink,true);
        if(same) label(box,"选择同一难度的另一次游玩作参照，查看哪些键进步了、哪些键新增了 MISS。",14,Appearance.theme.secondary,false);
        LinearLayout tools=row(box);
        EditText search=new EditText(a);
        search.setSingleLine(true);search.setTextSize(15);
        search.setBackground(Appearance.shape(search,Appearance.theme.inset,Appearance.theme.edge,12));search.setPadding(dp(12),0,dp(8),0);
        search.setTextColor(Appearance.theme.ink);search.setHintTextColor(Appearance.theme.secondary);
        search.setHint("搜索曲名、难度、曲师");
        search.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(100)});
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setText(same?"":historyQuery);
        search.setSelection(search.length());
        tools.addView(search,new LinearLayout.LayoutParams(0,dp(54),3));
        tools.setVisibility(same||latest?View.GONE:View.VISIBLE);
        LinearLayout nav=row(box);
        if(latest) nav.setVisibility(View.GONE);
        ScrollView list=new ScrollView(a);LinearLayout rows=layout(false);list.addView(rows);
        box.addView(list,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        Sheet dialog=new Sheet.Builder(a).setView(box).setNegativeButton("关闭",null).create();
        dialog.show();
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE |
                WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN);
        android.util.DisplayMetrics dm=a.getResources().getDisplayMetrics();
        dialog.getWindow().setLayout(Math.min(dp(720),dm.widthPixels),Math.min(dp(770),(int)(dm.heightPixels*.9)));
        class Browser {
            boolean inCache;
            final Runnable refresh=()->{if(dialog.isShowing()) show(inCache,0);};
            void controls(){
                while(tools.getChildCount()>1) tools.removeViewAt(1);
                action(tools,"清除",false,v->search.setText(""));
                action(tools,new String[]{"最近 ▾","曲名 ↑","曲名 ↓"}[historyOrder],historyOrder!=0,v->{
                    new Sheet.Builder(a).setTitle("成绩排序")
                        .setSingleChoiceItems(new String[]{"最近成绩优先","曲名升序","曲名降序"},historyOrder,(d,i)->{
                            d.dismiss();historyOrder=i;offset=0;controls();show(inCache,0);
                        }).show();
                });
            }
            void show(boolean cached,int page) {
                search.removeCallbacks(refresh);
                inCache=cached;
                final String term=same||latest?"":search.getText().toString().trim();
                final int sort=same||latest?0:historyOrder;
                if(!same && !latest) historyQuery=term;
                int token=++listToken;
                rows.removeAllViews();nav.removeAllViews();list.scrollTo(0,0);
                action(nav,same?"同谱记录":"游戏记录",!cached,v->show(false,0));
                action(nav,"已缓存 "+review.size(),cached,v->show(true,0));
                if(cached){
                    List<ReplayStore.Analysis> recent=review.recent();
                    String[] words=ReplayStore.fold(term).split("\\s+");
                    recent.removeIf(item->(same && !filter.equalsIgnoreCase(item.r.md5)) ||
                        (!term.isEmpty() && !new ReplayStore.Title(item.c).has(words)));
                    if(sort!=0) {
                        java.text.Collator collator=java.text.Collator.getInstance(Locale.CHINA);
                        collator.setStrength(java.text.Collator.PRIMARY);
                        recent.sort((u,v)->ReplayStore.titleOrder(u.c.title,v.c.title,sort,collator));
                    }
                    caption.setText("回放缓存   ·   "+recent.size()+" 条");
                    if(recent.isEmpty()) label(rows,"没有符合条件的缓存记录",14,Appearance.theme.ink,false);
                    for(ReplayStore.Analysis item:recent) {
                        Replay r=item.r;
                        entry(null,item,r.id,item.c.title,item.c.version,r.scoreTime*1000L,r.score,r.acc,r.rate,"");
                    }
                    label(rows,"缓存保留在内存中，最多 8 份。大文件会先淘汰较早的记录，保留当前和参照成绩。",14,Appearance.theme.secondary,false);
                    return;
                }
                caption.setText(same?"正在查找同一谱面的记录…":
                        (sort!=0 || !term.isEmpty()?"正在检索全库，首次建立索引需要一点时间…":"正在读取历史成绩…"));
                worker.execute(()->{
                    if(token!=listToken) return;
                    try {
                        ReplayStore.Page data=HistoryLink.page(page,filter,term,sort);
                        a.runOnUiThread(()->{
                            if(token!=listToken || !dialog.isShowing() || a.isDestroyed()) return;
                            if(same && (review.a==null || !filter.equalsIgnoreCase(review.a.r.md5))) {
                                dialog.dismiss();toast("当前谱面已改变，请重新选择参照");return;
                            }
                            int start=data.offset;
                            if(latest) {
                                caption.setText("最近 "+Math.min(5,data.rows.size())+" 局  ·  按保存时间");
                                for(ReplayStore.Row r:data.rows.subList(0,Math.min(5,data.rows.size())))
                                    entry(r,null,r.id,r.title,r.difficulty,r.when,r.points,r.acc,r.rate,r.problem);
                                return;
                            }
                            if(!same) offset=start;
                            caption.setText((same?"同谱成绩":"历史成绩")+fmt("  ·  %d 条",data.total)+
                                (data.total>8?fmt("    第 %d / %d 页",1+start/8,(data.total+7)/8):""));
                            if(start>0) action(nav,"上一页",false,v->show(false,start-8));
                            if(start+8<data.total) action(nav,"下一页",false,v->show(false,start+8));
                            if(!same && data.total==0) label(rows,"没有符合条件的成绩，试试缩短关键词。",15,Appearance.theme.ink,false);
                            if(same && (data.total==0 || data.total==1 && data.rows.get(0).id.equals(review.a.r.id)))
                                label(rows,"还没有其他同谱成绩。可以再打一局，或导入同一张谱的回放。",15,accent(),false);
                            for(ReplayStore.Row r:data.rows) entry(r,null,r.id,r.title,r.difficulty,r.when,r.points,r.acc,r.rate,r.problem);
                        });
                    } catch(Exception e) {
                        a.runOnUiThread(()->{
                            if(token!=listToken || !dialog.isShowing()) return;
                            caption.setText("历史成绩");
                            Diagnostics.error(a,Issue.Area.HISTORY,e);
                            label(rows,reason(e)+"。可以切换到已缓存记录或手动导入文件。",15,Appearance.theme.secondary,false);
                        });
                    }
                });
            }
            void entry(ReplayStore.Row row,ReplayStore.Analysis item,String id,String name,String diff,long when,int points,double acc,double rate,String error) {
                boolean active=review.a!=null && id.equals(review.a.r.id),other=review.b!=null && id.equals(review.b.r.id);
                LinearLayout card=layout(false);card.setBackground(bg(active?Appearance.theme.active:other?(Appearance.theme.light?0xffffedda:0xff45382c):Appearance.theme.surface,12));
                card.setPadding(dp(12),dp(5),dp(12),dp(5));
                LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);
                lp.topMargin=dp(8);rows.addView(card,lp);
                label(card,(active?"当前   ":other?"参照   ":"")+(name.isEmpty()?"未匹配谱面":name)+(diff.isEmpty()?"":"  /  "+diff),15,Appearance.theme.ink,true);
                label(card,date(when)+(id.isEmpty()?"":fmt("    %,d    %.4f%%    %.2f×",points,acc,rate))+
                    (item==null && review.contains(id)?"   ·   已缓存":""),13,Appearance.theme.secondary,false);
                if(!error.isEmpty()){label(card,error,13,Appearance.theme.gold,false);return;}
                LinearLayout line=row(card);
                if(!same || active) action(line,active?"当前成绩":"查看成绩",active,v->{dialog.dismiss();open(row,item,false);});
                String hash=item!=null?item.r.md5:row.hash;
                if(review.a!=null && !active && hash.equalsIgnoreCase(review.a.r.md5))
                    action(line,other?"参照成绩":"设为参照",other || same,v->{dialog.dismiss();open(row,item,true);});
            }
        }
        Browser browser=new Browser();
        if(!same && !latest) {
            browser.controls();
            search.addTextChangedListener(new android.text.TextWatcher(){
                public void beforeTextChanged(CharSequence s,int start,int count,int after){}
                public void onTextChanged(CharSequence s,int start,int before,int count){}
                public void afterTextChanged(android.text.Editable content){
                    listToken++;offset=0;
                    search.removeCallbacks(browser.refresh);search.postDelayed(browser.refresh,320);
                }
            });
            search.setOnEditorActionListener((v,action,event)->{
                if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH) return false;
                android.view.inputmethod.InputMethodManager ime=(android.view.inputmethod.InputMethodManager)
                    a.getSystemService(Context.INPUT_METHOD_SERVICE);
                ime.hideSoftInputFromWindow(v.getWindowToken(),0);
                browser.show(browser.inCache,0);return true;
            });
        }
        historyDialog=dialog;
        if(same) comparisonDialog=dialog;
        dialog.setOnDismissListener(d->{
            if(historyDialog==dialog) historyDialog=null;
            if(comparisonDialog==dialog) comparisonDialog=null;
            listToken++;search.removeCallbacks(browser.refresh);
        });
        browser.show(cache,from);
    }
    private ReplayPlayback inline;
    private ReplayStore.Analysis renderedA,renderedB;
    private TextView inlinePlay,inlineMusic;
    private void prepareInline() {
        if(inline!=null || left==null || review.a==null) return;
        request++;
        inline=new ReplayPlayback(a,review.a,left,review.note,worker){
            @Override void update(){
                if(inline!=this || left!=notes) return;
                if(review.note!=selected) describeNote(selected);
                difficulty.seek(book.position);
                timeline.follow(selected,book.position);
                if(!tracking) scrub.setProgress(book.position-notes.notes[0].h);
            }
        };
        inline.play=inlinePlay;inline.music=inlineMusic;
        inline.loadMusic(null);
    }
    private void playInline(){
        request++;
        prepareInline();
        if(inline==null) return;
        if(inline.book.playing) inline.pause();else inline.start();
    }
    private void closeInline(){
        if(inline==null) return;
        inline.closePlayback();inline=null;inlineMusic.setText("配乐");
    }
    private void fullscreen() {
        if(left==null || review.a==null){toast("请先打开可换算成绩的 4K 回放");return;}
        if(screen!=null) return;
        closeInline();
        request++;
        screen=new ReplayScreen(a,review.a,left,right,right==null?1:review.b.r.rate,review.note,worker,difficultyTask,
            i->{screen=null;if(!a.isDestroyed() && !a.isFinishing()) focusNote(i);});
        if(!skinLoading&&replaySkin!=null)screen.setSkin(replaySkin);
        screen.show();
        if(!skinLoading)skinChanged();
    }
    void paused(){if(screen!=null) screen.pause();if(inline!=null) inline.pause();}
    void destroy(){prefs.unregisterOnSharedPreferenceChangeListener(changed);request++;scoring++;listToken++;skinRequest++;closeInline();if(screen!=null) screen.dismiss();}
    void resumed() {
        refreshJudge();
        if(tab==1)skinChanged();
        if(screen!=null) return;
        if(tab==1 && followLatest) {
            if(inline==null) linked(null);
            else refreshAfterPlayback();
        }
        if(tab==2) select(2);
    }
    // Keep paused audio (including a manually chosen track) on the same play.
    // A newly saved play must still take over when following the game.
    private void refreshAfterPlayback(){
        int token=++request;
        ReplayPlayback paused=inline;
        worker.execute(()->{
            if(request!=token) return;
            try {
                ReplayStore.Analysis latest=HistoryLink.request(null);
                a.runOnUiThread(()->{
                    if(request!=token || tab!=1 || inline!=paused || !followLatest || a.isDestroyed()) return;
                    if(!latest.r.id.equals(paused.source.r.id)) accept(latest,false,true);
                });
            } catch(Exception e) {
                a.runOnUiThread(()->{
                    if(token==request && tab==1 && inline==paused && !a.isDestroyed())
                        {Diagnostics.error(a,Issue.Area.HISTORY,e);publish("暂时无法刷新最近成绩，已保留当前回放。");}
                });
            }
        });
    }
    private String reason(Exception e) {
        if(e instanceof Chart.TooLarge) return "所选文件超过 4 MiB 上限";
        return e.getClass()==java.io.IOException.class && e.getMessage()!=null?e.getMessage():"无法读取，请检查文件和游戏连接";
    }
    private void publish(String s){
        result=s;
        if(tab==1){
            report.setText(s);
            retryMatch.setVisibility(replay==null || s.startsWith("正在")?View.GONE:View.VISIBLE);
        }
    }
    private void open(ReplayStore.Row row,ReplayStore.Analysis item,boolean compare) {
        if(item==null) item=review.get(row.id);
        if(item!=null) use(item,compare);
        else load(()->HistoryLink.open(row),compare,false,null);
    }
    private void linked(Replay manual) {
        Chart cached=manual==null?null:review.matchingChart(manual);
        load(()->{
            if(cached!=null) {
                manual.decode(cached);
                return new ReplayStore.Analysis(manual,cached);
            }
            return HistoryLink.request(manual);
        },manual!=null && manualB,manual==null,manual);
    }
    private void load(Callable<ReplayStore.Analysis> task,boolean compare,boolean automatic,Replay manual) {
        closeInline();
        int id=++request;
        followLatest=automatic;
        publish(manual==null?"正在读取成绩并匹配谱面…":"正在查找回放对应的谱面…");
        worker.execute(()->{
            if(id!=request) return;
            try {
                ReplayStore.Analysis item=task.call();
                a.runOnUiThread(()->{
                    if(id==request && !a.isDestroyed()) accept(item,compare,automatic);
                });
            } catch(Exception e) {
                a.runOnUiThread(()->{
                    if(id!=request || a.isDestroyed()) return;
                    android.util.Log.w("InsightCard","History request failed "+e.getClass().getSimpleName());
                    Diagnostics.error(a,Issue.Area.MATCH,e);
                    publish(reason(e)+(manual!=null?"。请确认游戏里有原谱，再点「重新匹配谱面」。":"")+
                        (review.a==null?"":"  ·  保留上次分析"));
                });
            }
        });
    }
    private void use(ReplayStore.Analysis item,boolean compare) {
        request++;accept(item,compare,false);
    }
    private void accept(ReplayStore.Analysis item,boolean compare,boolean automatic) {
        try {
            ReplayStore.Analysis previous=review.a;
            review.select(item,compare);
            // A pending "latest" request can finish after the cached list was drawn.
            if(previous!=review.a && comparisonDialog!=null && comparisonDialog.isShowing()) {
                comparisonDialog.dismiss();
                toast("当前成绩已改变，请重新选择参照");
            }
            followLatest=automatic;replay=null;manualB=false;
            publish(review.b!=null?"两局分别按游玩时的倍速换算。":
                (automatic?"自动跟随最新一局。":"点「跟随最新」恢复自动跟随。")+"点「最近 5 局」可切换记录。");
            score();
        } catch(Exception e){Diagnostics.error(a,Issue.Area.MATCH,e);publish(reason(e));}
    }
    void read(int code,Uri uri) {
        if(code==ReplayPlayback.AUDIO){
            if(screen!=null) screen.loadMusic(uri);else if(inline!=null) inline.loadMusic(uri);
            return;
        }
        if(code!=REPLAY) return;
        followLatest=false;
        if(tab!=1) select(1);
        int id=++request;
        replay=null;boolean compare=manualB;
        publish("正在检查文件类型…");
        worker.execute(()->{
            try {
                byte[] bytes=a.importFile(uri,true);
                Replay parsed=new Replay(bytes);
                parsed.identity();
                a.runOnUiThread(()->{
                    if(id!=request || a.isDestroyed()) return;
                    ReplayStore.Analysis cached=review.get(parsed.id);
                    if(cached!=null) use(cached,compare);
                    else {replay=parsed;linked(parsed);}
                });
            } catch(Exception e) {
                a.runOnUiThread(()->{
                    if(id==request && !a.isDestroyed()) {
                        Diagnostics.error(a,Issue.Area.IMPORT,e);
                        String message=reason(e);
                        toast(message);publish(message+(review.a==null?"":"  ·  保留上次分析"));
                    }
                });
            }
        });
    }
    private void score() {
        int token=++scoring,target=od;boolean useTail=tails;
        final ReplayStore.Analysis first=review.a,second=review.b;
        if(tab!=1 || first==null) return;
        // Keep the scroll extent and playback clock intact until the new
        // judgements are ready. Never retain another replay's timeline.
        boolean same=left!=null && first==renderedA && second==renderedB;
        if(!same){
            closeInline();slotsInfo();summaryA.setText("正在换算成绩…");
            summaryB.setVisibility(View.GONE);delta.setVisibility(View.GONE);description.setText("");
            left=right=null;
            reviewPanel.setVisibility(View.GONE);statPanel.setVisibility(View.GONE);
        }
        if(accCurrent!=first.r) {
            accCurrent=first.r;
            selectedJudge=accCurrent.originalJudge();
        }
        judgeSelector.bind(selectedJudge);
        int mode=malodyMode?selectedJudge:-1;
        Review.Details aCache=detailA,bCache=detailB;
        worker.execute(()->{
            if(token!=scoring) return;
            try {
                Rejudge.Detail x=mode<0?aCache.load(first,target,useTail):new Rejudge.Detail(first.c,first.r,target,false,mode);
                if(token!=scoring) return;
                Rejudge.Detail y=mode<0?bCache.load(second,target,useTail):
                        second==null?null:new Rejudge.Detail(second.c,second.r,target,false,mode);
                a.runOnUiThread(()->{
                    if(token!=scoring || tab!=1 || a.isDestroyed()) return;
                    render(x,y,target,x.tails);
                });
            } catch(Exception e) {
                a.runOnUiThread(()->{
                    if(token!=scoring || tab!=1 || a.isDestroyed()) return;
                    Diagnostics.error(a,Issue.Area.SCORE,e);
                    if(same)toast("换算失败，保留上次结果。"+reason(e));
                    else summaryA.setText(reason(e));
                });
            }
        });
    }
    private static String line(String name,Rejudge j,double rate) {
        int[] n=j.counts;
        return fmt("%s    %,d    ·    ACC %.4f%%    ·    %.2f×\nMAX %d    300 %d    200 %d    100 %d    50 %d    MISS %d",
            name,j.score,j.accuracy,rate,n[0],n[1],n[2],n[3],n[4],n[5]);
    }
    private static String original(String name,Replay r) {
        return fmt("%s  原成绩 %s   %,d   ·   ACC %.4f%%   ·   %d 连击   ·   暂停恢复 %d 次",name,Replay.judgeName(r.originalJudge()),r.score,r.acc,r.combo,r.pauses)
            +(r.transformed()?"   ·   变换未核对":"");
    }
    private static String lanes(String name,Rejudge.Detail d) {
        StringBuilder s=new StringBuilder();
        int[] sum=new int[4],total=new int[4];
        int[] points=d.malody>=0?new int[]{100,75,40,0,0,0}:new int[]{300,300,200,100,50,0};
        for(int i=0;i<d.notes.length;i++){
            int k=d.notes[i].k;sum[k]+=points[d.grade[i]];total[k]+=points[0];
        }
        for(int k=0;k<4;k++) {
            int count=d.matched[k];
            String acc=total[k]==0?"—":fmt("%.2f%%",100.*sum[k]/total[k]);
            s.append(fmt("%s  第 %d 列   ·   ACC %s   ·   %s   ·   MISS %d\n",name,k+1,acc,
                count==0?"无匹配按键":fmt("均值 %+.1f    绝对均值 %.1f ms",d.sum[k]/count,d.absolute[k]/count),d.missed[k]));
        }
        return s.toString().trim();
    }
    private TextView noteDetails() {
        TextView t=label(reviewPanel,"",15,Appearance.theme.ink,true);
        t.setAutoSizeTextTypeUniformWithConfiguration(10,15,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        t.setBackground(bg(Appearance.theme.inset,8));
        t.setPadding(dp(10),dp(6),dp(10),dp(6));
        t.setLayoutParams(new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        return t;
    }
    private void render(Rejudge.Detail x,Rejudge.Detail y,int target,boolean useTail) {
        boolean opened=review.a!=renderedA;
        renderedA=review.a;renderedB=review.b;
        left=x;right=Review.aligned(review.a,review.b)?y:null;
        // Fixed dp/sp bounds prevent autosizing itself from moving the timeline.
        float sp=a.getResources().getDisplayMetrics().scaledDensity;
        focus.setHeight(Math.round(42*sp)+dp(12));
        int lines=review.a.c.holds>0?3:2;
        int height=Math.round(lines*21*sp)+dp(12+3*lines);
        detailText.setHeight(height);
        referenceText.setHeight(height);
        referenceText.setVisibility(right==null?View.GONE:View.VISIBLE);
        Replay r=review.a.r;
        changes=right==null?null:new Review.Changes(x.grade,right.grade);
        changesRow.setVisibility(changes==null?View.GONE:View.VISIBLE);
        int mode=x.malody;
        String judge=mode<0?fmt("osu!mania  OD %.1f   ·   %s",target/10.,useTail?"长条尾判 开":"长条尾判 关"):
                "Malody  "+Replay.judgeName(mode);
        lowGrade.setText(mode<0?"下个 ≤200":"下个 GOOD / MISS");
        timelineMode.setText((mode<0?fmt("OD %.1f",target/10.):"Malody "+Replay.judgeName(mode).replace("普通 ",""))+"  ▾");
        timelineMode.setContentDescription("成绩换算  ·  "+judge);
        dialogResult.setText(mode<0?fmt("当前成绩    %,d    ·    ACC %.4f%%    ·    MISS %d",x.result.score,x.result.accuracy,x.result.counts[5]):
            fmt("当前成绩    ACC %.4f%%    ·    MISS %d",r.malody.percent(mode),r.malody.counts[mode][3]));
        summaryA.setText(judge+"\n"+(mode<0?line("当前",x.result,r.rate):malodyLine("当前",r,mode)));
        description.setText(original("当前",r));
        stats.setText(lanes("当前",x));
        if(y!=null) {
            Replay t=review.b.r;
            summaryB.setVisibility(View.VISIBLE);delta.setVisibility(View.VISIBLE);
            summaryB.setText(mode<0?line("参照",y.result,t.rate):malodyLine("参照",t,mode));
            if(changes==null) delta.setText("存在未确认的变换，仅并列展示。时间轴显示当前成绩。");
            else if(mode>=0) delta.setText(fmt("当前相比参照    ACC %+.4f 个百分点    MISS %+d\n判定提升 %d 键，其中挽回 %d 个 MISS\n判定下降 %d 键，其中新增 %d 个 MISS",
                    r.malody.percent(mode)-t.malody.percent(mode),r.malody.counts[mode][3]-t.malody.counts[mode][3],
                    changes.better,changes.recovered,changes.worse,changes.lost));
            else delta.setText(fmt("当前相比参照    分数 %+,d    ACC %+.4f 个百分点    MISS %+d\n"+
                    "判定提升 %d 键，其中挽回 %d 个 MISS\n判定下降 %d 键，其中新增 %d 个 MISS",
                x.result.score-y.result.score,x.result.accuracy-y.result.accuracy,x.result.counts[5]-y.result.counts[5],
                changes.better,changes.recovered,changes.worse,changes.lost)+
                (Math.abs(r.rate-t.rate)>.0001?"\n两次倍率不同，时间轴已按同一谱面位置对齐。":""));
            description.append("\n"+original("参照",t));
            stats.append("\n\n"+lanes("参照",y));
        }
        reviewPanel.setVisibility(View.VISIBLE);statPanel.setVisibility(View.VISIBLE);
        if(difficultySource!=review.a || difficultyFlags!=options.liveFlags()){
            difficultyFlags=options.liveFlags();
            difficultySource=review.a;
            difficultyTask=ReplayDifficulty.prepare(review.a,worker,difficultyFlags);
        }
        difficulty.bind(difficultyTask);
        timeline.bind(review.a.c,x,right,r.rate,right==null?1:review.b.r.rate);
        if(opened){
            if(replaySkin==null){
                timeline.waitForSkin();
                inlinePlay.setEnabled(false);
            }
            skinChanged();
        }
        scrub.setMax(Math.max(1,x.notes[x.notes.length-1].h-x.notes[0].h));
        if(inline!=null && inline.source==review.a){
            inline.rejudge(x);
            describeNote(inline.selected);
            inline.update();
        }else focusNote(review.note);
    }
    private static String malodyLine(String name,Replay r,int mode) {
        return fmt("%s    ACC %.4f%%    ·    %.2f×\n",name,r.malody.percent(mode),r.rate)+MalodySelector.counts(r,mode);
    }
    private static String time(int ms) {
        return (ms<0?"−":"")+fmt("%02d:%02d.%03d",Math.abs(ms)/60000,Math.abs(ms)/1000%60,Math.abs(ms)%1000);
    }
    private static String error(double value) {
        if(!Double.isFinite(value)) return "未匹配";
        return fmt("%+.1f ms",value)+(value<0?" 早":value>0?" 晚":"");
    }
    private static String input(int note,double offset,double rate) {
        return Double.isFinite(offset)?time((int)Math.round(note+offset*rate))+"  "+error(offset):"未匹配";
    }
    private static String inspect(String name,Rejudge.Detail d,int i,double rate) {
        String reason=d.reason(i);
        return name+"   "+d.judgement(i)+"    按下 "+input(d.notes[i].h,d.head[i],rate)+
            (d.tails && d.notes[i].hold?"\n松开 "+(d.invalidEnd[i]?"无有效松键":input(d.notes[i].t,d.release[i],rate)):"")+
            (reason.isEmpty()?"":"\n"+reason);
    }
    private void focusNote(int index) {
        if(left==null) return;
        int i=Math.max(0,Math.min(left.notes.length-1,index));
        if(inline!=null){
            inline.pause();inline.go(left.notes[i].h,i);
        }
        describeNote(i);
        difficulty.seek(left.notes[i].h);
        timeline.focus(i);scrub.setProgress(left.notes[i].h-left.notes[0].h);
    }
    private void describeNote(int i) {
        review.note=i;
        Rework.Note n=left.notes[i];
        Chart c=review.a.c;
        int before=left.lower(n.h)-1;
        String rhythm=c.snap(n.h);
        if(!c.beats.isEmpty()) {
            Chart.Beat beat=c.beats.get(c.segment(n.h+.999));
            rhythm+=fmt("    ·    BPM %.1f",60000/beat.ms);
            if(before>=0) {
                int start=left.notes[before].h;
                rhythm+="    ·    距上一组 "+c.interval(start,n.h)+fmt("（%d ms）",n.h-start);
            }
        }
        focus.setText(fmt("%s    ·    第 %d 列    ·    %d / %d\n%s",time(n.h)+(n.hold?" – "+time(n.t):""),n.k+1,i+1,left.notes.length,rhythm));
        detailText.setText(inspect("当前",left,i,review.a.r.rate));
        if(right!=null) referenceText.setText(inspect("参照",right,i,review.b.r.rate));
    }
    private void jumpChange(boolean improved) {
        if(changes==null || left==null) return;
        int i=changes.next(review.note,improved);
        if(i>=0) focusNote(i);
        else toast(improved?"没有判定提升的键":"没有判定下降的键");
    }
    private void jump(int minimum) {
        if(left==null) return;
        int index=left.next(review.note,minimum);
        if(index<0) toast(minimum==5?"当前没有 MISS":left.malody>=0?"当前没有 GOOD 或 MISS":"当前没有 200 及以下判定");
        else focusNote(index);
    }
}
