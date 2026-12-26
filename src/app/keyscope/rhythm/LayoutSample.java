package app.keyscope.rhythm;

import android.content.*;
import android.graphics.*;
import android.view.View;
import java.util.Locale;

/** Lightweight settings illustration. No chart or game process needed. */
final class LayoutSample extends View {
    private final boolean live;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int white=0xffedf0fa,muted=0xffaeb9ce,mint=0xff79e4cb,gold=0xffffcc89;
    private float x,y,scale;
    private boolean compact;
    private Options options;
    private final String[] types={"Stream","Tech","Speed","Jack"};
    private static final String[] DATA={"RC","Stream|100","Tech|83","Speed|45","Jack|16"};
    private int[] amounts;
    LayoutSample(Context context,boolean live){
        super(context);this.live=live;
        setBackground(Appearance.shape(this,live?0xff0b0d16:0xff27263f,0,14));
        setContentDescription(live?"游玩小窗示例，轻点切换精简模式":"选谱卡片布局示例");
        if(live) setOnClickListener(v->{compact=!compact;invalidate();});
    }
    void update(Options o,SharedPreferences prefs){
        options=o;
        String key=live?"dan":"card";
        x=prefs.getInt(key+"X",live?990:12)/1000f;
        y=prefs.getInt(key+"Y",live?55:500)/1000f;
        scale=prefs.getInt(key+"Scale",100)/100f;
        amounts=PatternShare.values(DATA,o.has(Options.PATTERN_SHARE));
        invalidate();
    }
    private void rect(Canvas c,float x,float y,float w,float h,float r,int color){
        pen.setColor(color);c.drawRoundRect(x,y,x+w,y+h,r,r,pen);
    }
    private void text(Canvas c,String label,float x,float y,float size,int color,boolean bold){
        pen.setColor(color);pen.setTextSize(size);pen.setFakeBoldText(bold);
        c.drawText(label,x,y,pen);
    }
    @Override protected void onDraw(Canvas canvas){
        if(options==null) return;
        float w=getWidth(),h=getHeight(),gap=Math.min(w,h)*.035f;
        if(live){
            float lane=w*.092f;
            rect(canvas,w*.055f,0,lane*4,h,0,0xff03040a);
            for(int i=0;i<=4;i++)rect(canvas,w*.055f+i*lane,0,2,h,0,0xff25283c);
            for(int i=0;i<11;i++){
                int col=(i*i+i/2+1)%4;
                float left=w*.055f+col*lane+2,top=h*(.03f+i*.082f);
                if(i==2)rect(canvas,left,top,lane-4,h*.21f,2,0x66584d8b);
                rect(canvas,left,top,lane-4,h*.024f,2,white);
            }
            rect(canvas,w*.055f,h*.9f,lane*4,h*.008f,1,0xffb7a5ff);
        }
        int height=live?(compact?88:116):198+(has(Options.AUTHORS)?17:0)+(has(Options.COMPARE)?17:0)
            +(has(Options.GRAPH)?70:0)+(has(Options.PATTERNS)?84:0)+(has(Options.DETAILS)?17:0)
            +(has(Options.LN_COMPOSITION)&&has(Options.WINDOW_LN)?17:0);
        float width=live?246:320;
        float zoom=Math.min((w-2*gap)/width,(h-2*gap)/height);
        zoom=Math.min(zoom,Math.min(w/(live?530:430),h/(live?225:410))*scale);
        canvas.save();
        canvas.translate(gap+(w-2*gap-zoom*width)*x,gap+(h-2*gap-zoom*height)*y);
        canvas.scale(zoom,zoom);
        rect(canvas,0,0,width,height,14,0xff101b2a);
        if(live){
            text(canvas,"当前段    1.00×                              ↘",13,22,13,mint,true);
            text(canvas,"RC   7.82 ★    Alpha mid",13,49,17,gold,true);
            text(canvas,"LN   6.34 ★    LN 9 low",13,74,16,white,true);
            if(!compact)text(canvas,"全谱 · "+Rating.MODELS[options.slots[0]]+"    Alpha low",13,102,13,muted,false);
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
            rect(c,13+i*75,top,70,22,6,i==0?mint:0xff27354c);
            String s=i==3?"更多":Rating.MODELS[options.slots[i]];
            text(c,s,19+i*75,top+15,s.length()>8?10:12,i==0?0xff102330:white,true);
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
            text(c,"难度走势                                      2:12",13,top+18,12,mint,false);
            top+=65;
            for(int i=0;i<73;i++){
                float bar=(float)(6+Math.abs(Math.sin(i*.18)*Math.cos(i*.7))*36);
                rect(c,13+i*4,top-bar,3,bar,1,bar>37?gold:mint);
            }
            top+=5;
        }
        if(has(Options.PATTERNS)){
            text(c,"主要键型",13,top+17,12,mint,true);
            text(c,has(Options.PATTERN_SHARE)?"所示键型合计 100%":"最多的键型记为 100%",182,top+17,12,muted,false);
            top+=20;
            for(int i=0;i<types.length;i++){
                top+=16;text(c,types[i],13,top,12,white,false);
                rect(c,120,top-8,124,5,2,0xff29394b);
                rect(c,120,top-8,124*amounts[i]/1000f,5,2,Panel.COLORS[i]);
                text(c,String.format(Locale.ROOT,"%.1f%%",amounts[i]/10.),256,top,12,white,true);
            }
        }
        top+=24;
        text(c,"跟随游戏",13,top,13,white,true);
        rect(c,102,top-10,60,13,6,0xff23483f);rect(c,145,top-13,19,19,10,mint);
        text(c,"1.00×",258,top,13,mint,true);
        if(has(Options.DETAILS))text(c,"已连接游戏 · 已匹配谱面",13,top+17,12,muted,false);
    }
}
