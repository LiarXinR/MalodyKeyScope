package app.keyscope.rhythm;

import android.content.*;
import android.graphics.*;
import android.view.View;
import java.util.Locale;

/** Lightweight settings illustration. No chart or game process needed. */
final class LayoutSample extends View {
    private final boolean live;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private ThemeColors overlay;
    private int white,muted,mint,gold,background,halo;
    void palette(ThemeColors colors,int transparency){
        if(overlay!=colors)setBackground(Appearance.shape(this,live?0xff0b0d16:ThemeColors.from(colors.id).active,0,14));
        overlay=colors;
        halo=transparency>15?colors.halo(transparency):0;
        white=colors.ink;muted=colors.secondary;mint=colors.accent;gold=colors.gold;
        background=colors.background(live,transparency);
        invalidate();
    }
    boolean replay;
    private Options options;
    private boolean settlement,chartPage,showTabs,convert;
    void result(Options o,boolean tabs,boolean chart,boolean convert){
        settlement=true;showTabs=tabs;chartPage=tabs&&chart;this.convert=convert;
        lanes=new LaneAcc.Stats(new int[]{9900,9950,9650,9800},new int[]{100,100,100,100},
                new int[]{0,0,2,1},o.middle());
        setContentDescription(chartPage?"结算谱面示例":"结算成绩示例");
        update(o);
    }
    private LaneAcc.Stats lanes;
    private final Paint lanePen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String[] types={"Chordstream · Jumpstream","Jacks · Minijacks","Stream · Trills","Coordination · Release"};
    private static final String[] DATA={"RC","Stream|100","Tech|83","Speed|45","Jack|16"};
    private int[] amounts;
    LayoutSample(Context context,boolean live){
        super(context);this.live=live;
        palette(Appearance.gameTheme(context),Appearance.transparency(context,live));
        setContentDescription(live?"游玩小窗示例":"选谱卡片布局示例");
    }
    void update(Options o){
        options=o;
        if(live)lanes=new LaneAcc.Stats(new int[]{9812,9914,9630,9800},new int[]{100,100,100,100},new int[]{0,0,2,1},o.middle());
        amounts=PatternShare.values(DATA,o.has(Options.PATTERN_SHARE));
        invalidate();
    }
    private void rect(Canvas c,float x,float y,float w,float h,float r,int color){
        pen.setColor(color);c.drawRoundRect(x,y,x+w,y+h,r,r,pen);
    }
    private void text(Canvas c,String label,float x,float y,float size,int color,boolean bold){
        pen.setColor(color);pen.setTextSize(size);pen.setFakeBoldText(bold);
        if(halo!=0)pen.setShadowLayer(2,0,0,halo);
        c.drawText(label,x,y,pen);
        if(halo!=0)pen.clearShadowLayer();
    }
    @Override protected void onDraw(Canvas canvas){
        if(options==null) return;
        float w=getWidth(),h=getHeight(),gap=Math.min(w,h)*.035f;
        int height=live?options.hudBase()+LaneStrip.height(options):198+(has(Options.AUTHORS)?17:0)+(has(Options.COMPARE)?17:0)
            +(has(Options.GRAPH)?70:0)+(has(Options.PATTERNS)?100:0)+(has(Options.DETAILS)?17:0)
            +(has(Options.LN_COMPOSITION)&&has(Options.WINDOW_LN)?17:0);
        if(settlement)height=resultHeight();
        float width=live?246:320;
        float zoom=Math.min((w-2*gap)/width,(h-2*gap)/height);
        canvas.save();
        canvas.translate((w-zoom*width)/2,(h-zoom*height)/2);
        canvas.scale(zoom,zoom);
        rect(canvas,0,0,width,height,14,background);
        if(live){
            String rules=options.rules(24);
            text(canvas,(replay?"回放":"当前")+"   1.00×"+(rules.isEmpty()?"":"   ·   "+rules),10,21,13,mint,true);
            text(canvas,"↘",211,21,12,mint,true);
            int y=27;
            if(!has(Options.HIDE_RC)){text(canvas,"RC 7.82★   Alpha mid",10,y+18,16,gold,true);y+=24;}
            if(!has(Options.HIDE_LN)){text(canvas,"LN 6.34★   LN 9 low",10,y+18,16,white,true);y+=24;}
            canvas.translate(10,y);
            if(has(Options.LANE_ACC)&&!has(Options.LANE_BARS|Options.HAND_ACC))
                text(canvas,LaneStrip.compact(lanes),0,17,12,mint,true);
            else LaneStrip.content(canvas,lanePen,options,lanes,overlay);
        }else if(settlement)drawResult(canvas);
        else drawCard(canvas);
        canvas.restore();
    }
    private boolean has(int flag){return options.has(flag);}
    private void drawCard(Canvas c){
        text(c,"谱面分析",13,21,13,mint,true);
        text(c,"↘      收起      隐藏",193,21,12,muted,false);
        text(c,"ETERNAL DRAIN",13,46,19,white,true);
        text(c,"4K   ·   Eternal   ·   示例谱面",13,64,12,mint,true);
        int top=72;
        if(has(Options.AUTHORS)){text(c,"曲师  Sample     ·     谱师  KeyScope",13,top+10,12,muted,false);top+=17;}
        for(int i=0;i<4;i++){
            rect(c,13+i*75,top,70,22,6,i==0?mint:overlay.control);
            String s=i==3?"更多":Rating.MODELS[options.slots[i]];
            text(c,s,19+i*75,top+15,s.length()>8?10:12,i==0?overlay.inset:white,true);
        }
        top+=45;
        text(c,Rating.MODELS[options.slots[0]],13,top,13,muted,true);
        text(c,"Reform 10 high",107,top,19,gold,true);
        top+=18;
        text(c,"7.2700 ★    ·    1.00×",13,top,13,white,true);
        if(has(Options.COMPARE)){top+=17;text(c,"原速  7.2700 ★    →    当前  7.2700 ★",13,top,12,muted,false);}
        if(has(Options.LN_COMPOSITION)&&has(Options.WINDOW_LN)){top+=17;text(c,"RC 100%    Mix 0%    HB 0%    LN 0%",13,top,12,muted,false);}
        top+=21;
        text(c,"149 BPM       12.8 NPS       峰值 24       LN 0%",13,top,13,white,false);
        if(has(Options.GRAPH)){
            text(c,"难度走势",13,top+18,12,mint,true);text(c,"2:12",279,top+18,12,muted,false);
            top+=65;
            for(int i=0;i<73;i++){
                float bar=(float)(6+Math.abs(Math.sin(i*.18)*Math.cos(i*.7))*36);
                rect(c,13+i*4,top-bar,3,bar,1,bar>42*.9f?overlay.peak:mint);
            }
            top+=5;
        }
        top=patterns(c,top);
        top+=24;
        text(c,"跟随游戏",13,top,13,white,true);
        rect(c,102,top-10,60,13,6,overlay.track);rect(c,145,top-13,19,19,10,mint);
        text(c,"1.00×",258,top,13,mint,true);
        if(has(Options.DETAILS))text(c,"已连接游戏 · 已匹配谱面",13,top+17,12,muted,false);
    }
    private int patterns(Canvas c,int top){
        if(has(Options.PATTERNS)){
            text(c,"主要键型",13,top+17,12,mint,true);
            text(c,has(Options.PATTERN_SHARE)?"合计 100%":"最高 100%",240,top+17,12,muted,false);
            top+=20;
            for(int i=0;i<types.length;i++){
                top+=20;
                int mode=options.translation();
                String label=mode==0?types[i]:PatternLabels.chinese(types[i]);
                text(c,label,13,mode==2?top-8:top-2,mode==2?9:11,white,mode==2);
                if(mode==2)text(c,types[i],13,top+1,8,muted,false);
                rect(c,166,top-8,82,5,2,overlay.bar);
                rect(c,166,top-8,82*amounts[i]/1000f,5,2,overlay.pattern(i));
                text(c,String.format(Locale.ROOT,"%.1f%%",amounts[i]/10.),256,top,12,white,true);
            }
        }
        return top;
    }
    private static final float LANE_SCALE=294f/229f;
    private int resultHeight(){
        int base=76+(showTabs?36:0)+12;
        if(chartPage)return base+74+(has(Options.COMPARE)?17:0)+(has(Options.PATTERNS)?100:0)
                +(has(Options.LN_COMPOSITION)&&has(Options.WINDOW_LN)?17:0);
        return base+(convert?114:32)+(has(Options.LANE_DISPLAY)?
                22+Math.round(LaneStrip.resultHeight(options)*LANE_SCALE):0);
    }
    private void pill(Canvas c,String name,int x,int y,int width,boolean active){
        rect(c,x,y,width,28,8,active?mint:overlay.control);
        pen.setTextAlign(Paint.Align.CENTER);
        text(c,name,x+width*.5f,y+19,13,active?overlay.inset:white,true);
        pen.setTextAlign(Paint.Align.LEFT);
    }
    private void drawResult(Canvas c){
        text(c,"谱面分析",13,21,13,mint,true);
        text(c,"↘      收起      隐藏",193,21,12,muted,false);
        text(c,"ETERNAL DRAIN",13,46,19,white,true);
        text(c,"本局成绩   /   4K   ·   Eternal",13,64,12,mint,true);
        int top=76;
        if(showTabs){
            pill(c,"成绩",13,top,144,!chartPage);
            pill(c,"谱面",163,top,144,chartPage);
            top+=36;
        }
        if(chartPage){
            text(c,Rating.MODELS[options.slots[0]],13,top+19,13,muted,true);
            text(c,"Reform 10 high",107,top+19,19,gold,true);
            text(c,"7.2700 ★    ·    1.00×",13,top+40,14,white,true);
            if(has(Options.COMPARE)){top+=17;text(c,"原速  7.2700 ★    →    当前  7.2700 ★",13,top+40,12,muted,false);}
            if(has(Options.LN_COMPOSITION)&&has(Options.WINDOW_LN)){top+=17;text(c,"RC 100%    Mix 0%    HB 0%    LN 0%",13,top+40,12,muted,false);}
            text(c,"BPM 149.0   ·   LN 0.0%   ·   400 音符",13,top+65,13,white,true);
            patterns(c,top+74);
            return;
        }
        if(convert){
            pill(c,"Malody ACC",13,top,144,true);
            pill(c,"osu!mania",163,top,144,false);
            for(int i=0;i<5;i++)pill(c,String.valueOf((char)('A'+i)),13+42*i,top+34,38,i==2);
            text(c,"Pro",228,top+53,12,white,true);
            rect(c,259,top+41,42,14,7,overlay.track);rect(c,258,top+39,18,18,9,muted);
            text(c,"普通 C    ACC 98.2500%",13,top+83,17,gold,true);
            text(c,"BEST 381    COOL 16    GOOD 0    MISS 3",13,top+104,12,white,false);
            top+=114;
        }else{
            text(c,"原成绩 982,500   ·   ACC 98.2500%",13,top+21,15,gold,true);
            top+=32;
        }
        if(has(Options.LANE_DISPLAY)){
            text(c,"分轨统计  ·  游戏原判定",13,top+16,12,muted,false);
            c.save();
            c.translate(13,top+22);c.scale(LANE_SCALE,LANE_SCALE);
            LaneStrip.content(c,lanePen,options,lanes,overlay,true);
            c.restore();
        }
    }
}
