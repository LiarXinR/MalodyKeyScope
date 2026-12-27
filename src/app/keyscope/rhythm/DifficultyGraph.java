package app.keyscope.rhythm;

import android.graphics.*;
import android.view.*;
import android.widget.TextView;
import static app.keyscope.rhythm.Panel.*;

/** The x axis always stays on the full chart, even when a selection is active. */
final class DifficultyGraph extends View {
    interface Selection { void select(int from,int to); }
    private final Panel panel;
    private final Chart full;
    private final TextView caption;
    private final Selection select;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final double rate;
    private float[] curve;
    private boolean finished;
    private int from,to;
    private float x0,x1,previousX;
    private long lastTap=-1000;
    private boolean armed,dragging,doubleTap;
    DifficultyGraph(Panel panel,Chart chart,TextView caption,Selection select,int left,int right,double rate) {
        super(panel.a);this.panel=panel;full=chart;this.caption=caption;this.select=select;
        this.rate=rate;from=left;to=right;armed=left<right;
        setBackground(panel.round(Appearance.theme.inset,8));setClickable(true);
        title();
    }
    void update(float[] points){
        finished=true;
        curve=points;
        title();
        invalidate();
    }
    private String stamp(int t){
        long ms=Math.round((t-full.first)/rate);
        return fmt("%d:%04.1f",ms/60000,(ms%60000)/1000.);
    }
    private void title(){
        if(curve==null){
            String message=finished?"难度走势暂不可用":"正在计算难度走势…";
            caption.setText(armed?message+" · 双击返回全谱":message);
            setContentDescription(caption.getText());
            return;
        }
        setContentDescription("全谱难度曲线，高难段用不同颜色标出。双击后左右拖动选段，再次双击返回全谱");
        caption.setText(!armed?"难度走势 · 双击选段":from>=to?"拖动选段 · 双击退出":
            stamp(from)+"  –  "+stamp(to)+"    ·    双击返回全谱");
    }
    private int time(float x){
        return full.first+Math.round(Math.max(0,Math.min(1,x/getWidth()))*(full.last-full.first));
    }
    private float x(int t){return (t-full.first)*getWidth()/(float)Math.max(1,full.last-full.first);}
    @Override protected void onDraw(Canvas canvas){
        if(curve==null) return;
        int n=curve.length;
        float max=.001f;
        for(float point:curve) max=Math.max(max,point);
        float step=(float)getWidth()/n,h=getHeight();
        for(int i=0;i<n;i++){
            float f=curve[i]/max;
            ink.setColor(f>.9f?Appearance.theme.peak:Appearance.theme.accent);
            canvas.drawRect(i*step,h-4-Math.max(1,(h-9)*f),(i+.84f)*step,h-4,ink);
        }
        if(!armed)return;
        float l=dragging?Math.min(x0,x1):from<to?x(from):0;
        float r=dragging?Math.max(x0,x1):from<to?x(to):getWidth();
        ink.setColor(Appearance.theme.light?0xbaffffff:0xba06111e);canvas.drawRect(0,0,l,h,ink);canvas.drawRect(r,0,getWidth(),h,ink);
        ink.setColor(Appearance.theme.light?0x25b96b00:0x40ffe3a1);canvas.drawRect(l,0,r,h,ink);
        ink.setColor(Appearance.theme.gold);canvas.drawRect(l,0,l+panel.dp(2),h,ink);canvas.drawRect(r-panel.dp(2),0,r,h,ink);
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(curve==null && !armed && !doubleTap) return false;
        float pos=Math.max(0,Math.min(getWidth(),e.getX()));
        switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:
                x0=x1=pos;dragging=false;
                doubleTap=e.getEventTime()-lastTap<ViewConfiguration.getDoubleTapTimeout() &&
                    Math.abs(previousX-pos)<panel.dp(45);
                if(doubleTap) {armed=!armed;lastTap=-1000;title();invalidate();}
                if(armed || doubleTap) getParent().requestDisallowInterceptTouchEvent(true);
                break;
            case MotionEvent.ACTION_MOVE:
                if(curve!=null && armed && Math.abs(pos-x0)>panel.dp(4)) {
                    x1=pos;dragging=true;invalidate();
                    caption.setText(stamp(time(Math.min(x0,x1)))+"  –  "+stamp(time(Math.max(x0,x1)))+"    ·    松手分析");
                }
                break;
            case MotionEvent.ACTION_UP:
                getParent().requestDisallowInterceptTouchEvent(false);
                if(dragging){
                    dragging=false;lastTap=-1000;
                    int a=time(Math.min(x0,pos)),b=time(Math.max(x0,pos));
                    if(a<b) select.select(a,b);
                } else if(doubleTap){
                    if(!armed && from<to) select.select(0,0);
                } else {lastTap=e.getEventTime();previousX=pos;performClick();}
                title();invalidate();break;
            case MotionEvent.ACTION_CANCEL:
                dragging=false;lastTap=-1000;title();invalidate();break;
        }
        return true;
    }
}
