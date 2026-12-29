package app.keyscope.rhythm;

import android.content.Context;
import android.graphics.*;
import android.view.View;
import java.util.Locale;

/** Same drawing and reserved height in the live HUD and in settings. */
final class LaneStrip extends View {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private Options options;
    private LaneAcc.Stats values;
    private final boolean result;
    LaneStrip(Context context){this(context,false);}
    LaneStrip(Context context,boolean result){super(context);this.result=result;}
    private int designHeight(){
        return result?resultHeight(options):height(options)+4;
    }
    static int resultHeight(Options rows){
        return height(rows)+4+(rows.has(Options.LANE_BARS)?10:0);
    }
    @Override protected void onMeasure(int widthSpec,int heightSpec){
        if(!result||options==null){super.onMeasure(widthSpec,heightSpec);return;}
        int width=resolveSize(MeasureSpec.getSize(widthSpec),widthSpec);
        setMeasuredDimension(width,resolveSize(Math.round(width*designHeight()/229f),heightSpec));
    }
    static int height(Options o){
        return (o.has(Options.HAND_ACC)?24:0)+(o.has(Options.LANE_ACC)?23:0)+(o.has(Options.LANE_BARS)?32:0);
    }
    void configure(Options o){
        options=o;values=null;invalidate();
    }
    boolean show(LaneAcc.Stats data){
        if(data==values||data!=null&&data.same(values))return false;
        values=data;invalidate();return true;
    }
    @Override protected void onDraw(Canvas c){
        if(options==null||height(options)==0)return;
        c.save();
        float sx=getWidth()/229f,sy=getHeight()/(float)designHeight();
        if(result){
            float scale=Math.min(sx,sy);
            c.translate((getWidth()-229*scale)/2,(getHeight()-designHeight()*scale)/2);
            c.scale(scale,scale);
        }else c.scale(sx,sy);
        content(c,pen,options,values,Appearance.theme,result);
        c.restore();
    }
    static String compact(LaneAcc.Stats data){
        if(data==null)return "分轨 ACC    —";
        StringBuilder text=new StringBuilder("ACC   ");
        for(int i=0;i<data.acc.length;i++){
            if(i>0)text.append("  /  ");
            text.append(percent(data.acc[i],2));
        }
        return text.append(" %").toString();
    }
    private static String percent(int acc,int places){
        if(acc<0)return "—";
        if(places==0)return Integer.toString((acc+50)/100);
        return String.format(Locale.ROOT,places==2?"%.2f":"%.1f",acc/100.);
    }
    private static void label(Canvas c,Paint p,String s,float x,float y,float size,float room,int color){
        p.setColor(color);p.setTextSize(size);
        float width=p.measureText(s);
        if(width>room)p.setTextSize(size*room/width);
        c.drawText(s,x,y,p);
    }
    private static void hand(Canvas c,Paint p,float x,float y,String side,int value,int missed,ThemeColors t){
        p.setFakeBoldText(false);
        label(c,p,side,x+11,y,11,22,t.secondary);
        p.setFakeBoldText(true);
        label(c,p,percent(value,2)+(value<0?"":"%"),x+54,y,13,56,t.ink);
        if(missed>0)label(c,p,"×"+missed,x+95,y,10,24,t.warning);
    }
    private static void group(Canvas c,Paint p,int column,float y,String side,int value,int missed,ThemeColors t){
        float start=column*76;
        p.setFakeBoldText(false);
        label(c,p,side,start+7,y,10,12,t.secondary);
        p.setFakeBoldText(true);
        float room=missed>0?42:58;
        label(c,p,percent(value,2)+(value<0?"":"%"),start+14+room/2,y,12,room,t.ink);
        if(missed>0)label(c,p,"×"+missed,start+66,y,10,17,t.warning);
    }
    static void content(Canvas c,Paint p,Options o,LaneAcc.Stats data,ThemeColors t){
        content(c,p,o,data,t,false);
    }
    static void content(Canvas c,Paint p,Options o,LaneAcc.Stats data,ThemeColors t,boolean result){
        if(!o.has(Options.LANE_DISPLAY))return;
        p.setFakeBoldText(true);
        if(data==null){
            label(c,p,"分轨 ACC    —",0,16,12,225,t.accent);
            return;
        }
        boolean bars=o.has(Options.LANE_BARS),numbers=o.has(Options.LANE_ACC);
        float y=0;
        int n=data.acc.length;
        if(bars||numbers){
            float bottom=result?42:32;
            float inset=!result&&n<=5?32:0;
            float step=(226-inset)/n;
            boolean warm=t.id.equals("rose")||t.id.equals("apricot");
            p.setTextAlign(Paint.Align.CENTER);
            for(int i=0;i<n;i++){
                float x=(i+.5f)*step;
                int value=data.acc[i];
                if(bars){
                    float w=step*.37f,r=Math.min(2,w*.5f);
                    p.setColor(t.control);
                    c.drawRoundRect(x-w,6,x+w,bottom,r,r,p);
                    if(value>=0){
                        float h=3+(bottom-9)*data.height(i);
                        p.setColor(t.accent);
                        p.setAlpha(202);
                        c.drawRoundRect(x-w,bottom-h,x+w,bottom,r,r,p);
                    }
                    if(data.miss[i]>0){
                        String misses=Integer.toString(data.miss[i]);
                        float size=11,room=2*w-1;
                        p.setTextSize(size);
                        size*=Math.min(1,room/p.measureText(misses));
                        p.setTextSize(size);
                        float base=(6+bottom)*.5f-(p.ascent()+p.descent())*.5f;
                        p.setStyle(Paint.Style.STROKE);
                        p.setStrokeJoin(Paint.Join.ROUND);
                        p.setStrokeWidth(1.45f);
                        p.setColor(warm?0xff5c2531:0xfffff4ef);
                        c.drawText(misses,x,base,p);
                        p.setStyle(Paint.Style.FILL);
                        p.setColor(warm?Color.WHITE:0xffb40021);
                        c.drawText(misses,x,base,p);
                    }
                }
                if(numbers){
                    int places=n<=8?2:n<=12?1:0;
                    String txt=percent(value,places);
                    if(value>=0&&n<=5)txt+="%";
                    label(c,p,txt,x,bars?bottom+16:16,n<=5?12:n<=8?10:9,step-2,t.accent);
                }
            }
            y=(bars?bottom:0)+(numbers?23:0);
        }
        if(o.has(Options.HAND_ACC)){
            p.setTextAlign(Paint.Align.CENTER);
            p.setColor(t.edge);
            if(y>0)c.drawRect(0,y+1,225,y+1.7f,p);
            if(data.separateMiddle){
                int mid=n/2;
                c.drawRect(75,y+7,76,y+20,p);
                c.drawRect(151,y+7,152,y+20,p);
                group(c,p,0,y+18,"左",data.left,data.leftMiss,t);
                group(c,p,1,y+18,"中",data.acc[mid],data.miss[mid],t);
                group(c,p,2,y+18,"右",data.right,data.rightMiss,t);
            }else{
                c.drawRect(112,y+7,113,y+20,p);
                hand(c,p,0,y+18,"左手",data.left,data.leftMiss,t);
                hand(c,p,119,y+18,"右手",data.right,data.rightMiss,t);
            }
        }
        p.setTextAlign(Paint.Align.LEFT);p.setFakeBoldText(false);
    }
}
