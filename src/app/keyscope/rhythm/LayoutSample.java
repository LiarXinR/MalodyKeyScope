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
    private Options options;
    private final String[] types={"Stream","Tech","Speed","Jack"};
    private static final String[] DATA={"RC","Stream|100","Tech|83","Speed|45","Jack|16"};
    private int[] amounts;
    LayoutSample(Context context,boolean live){
        super(context);this.live=live;
        palette(Appearance.gameTheme(context),Appearance.transparency(context,live));
        setContentDescription(live?"游玩小窗示例":"选谱卡片布局示例");
    }
    void update(Options o){
        options=o;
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
        int height=live?85:198+(has(Options.AUTHORS)?17:0)+(has(Options.COMPARE)?17:0)
            +(has(Options.GRAPH)?70:0)+(has(Options.PATTERNS)?84:0)+(has(Options.DETAILS)?17:0)
            +(has(Options.LN_COMPOSITION)&&has(Options.WINDOW_LN)?17:0);
        float width=live?246:320;
        float zoom=Math.min((w-2*gap)/width,(h-2*gap)/height);
        canvas.save();
        canvas.translate((w-zoom*width)/2,(h-zoom*height)/2);
        canvas.scale(zoom,zoom);
        rect(canvas,0,0,width,height,14,background);
        if(live){
            text(canvas,"当前段    1.00×                              ↘",13,22,13,mint,true);
            text(canvas,"RC   7.82 ★    Alpha mid",13,49,17,gold,true);
            text(canvas,"LN   6.34 ★    LN 9 low",13,74,16,white,true);
        }else drawCard(canvas);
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
        if(has(Options.PATTERNS)){
            text(c,"主要键型",13,top+17,12,mint,true);
            text(c,has(Options.PATTERN_SHARE)?"所示键型合计 100%":"最多的键型记为 100%",182,top+17,12,muted,false);
            top+=20;
            for(int i=0;i<types.length;i++){
                top+=16;text(c,types[i],13,top,12,white,false);
                rect(c,120,top-8,124,5,2,overlay.bar);
                rect(c,120,top-8,124*amounts[i]/1000f,5,2,overlay.pattern(i));
                text(c,String.format(Locale.ROOT,"%.1f%%",amounts[i]/10.),256,top,12,white,true);
            }
        }
        top+=24;
        text(c,"跟随游戏",13,top,13,white,true);
        rect(c,102,top-10,60,13,6,overlay.track);rect(c,145,top-13,19,19,10,mint);
        text(c,"1.00×",258,top,13,mint,true);
        if(has(Options.DETAILS))text(c,"已连接游戏 · 已匹配谱面",13,top+17,12,muted,false);
    }
}
