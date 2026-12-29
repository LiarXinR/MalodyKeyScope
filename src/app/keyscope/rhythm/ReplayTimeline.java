package app.keyscope.rhythm;

import android.content.Context;
import android.graphics.*;
import android.view.*;
import java.util.function.IntConsumer;

/** White key faces mark chart time. Outlined ticks mark observed input time. */
final class ReplayTimeline extends View {
    private static final int WHITE=0xffffffff;
    private static final String[] LANES={"1","2","3","4"};
    private int errorIndex=-1;
    private String errorA,errorB;
    private static final float KEY_ASPECT=56f/160f, GAP=5f/165f;
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float d;
    private final IntConsumer select;
    private Rejudge.Detail a,b;
    private double rateA,rateB;
    private int current,first,last,center;
    private final int[] worst=new int[180],density=new int[180];
    private int peak;
    private int[] lastTail,spacing;
    private boolean scrubbing;
    private Chart chart;
    private KeySkin skin;
    // null is a valid result (built-in white bars), not a loading state.
    private boolean skinReady;
    void waitForSkin(){skinReady=false;invalidate();}
    void setSkin(KeySkin next){
        skin=next;skinReady=true;invalidate();
    }
    private void sprite(Canvas c,int key,int kind,float l,float r,float t,float b,int color){
        if(skin==null||!skin.draw(c,key,kind,l,t,r,b))block(c,l,r,t,b,color);
    }
    private String[] intervals;
    ReplayTimeline(Context context,IntConsumer select) {
        super(context);this.select=select;
        d=getResources().getDisplayMetrics().density;
        setClickable(true);
        setContentDescription("纵向四轨时间轴，点按音符看判定，左侧为相邻两组音符的节奏间隔");
    }
    void clear(){a=b=null;chart=null;intervals=null;lastTail=spacing=null;invalidate();}
    void bind(Chart chart,Rejudge.Detail a,Rejudge.Detail b,double rateA,double rateB) {
        if(chart!=this.chart || this.a==null || (this.a.malody<0)!=(a.malody<0)) {
            this.chart=chart;intervals=new String[a.notes.length];
            for(int i=1;i<a.notes.length;i++) if(a.notes[i].h!=a.notes[i-1].h)
                intervals[i]=chart.interval(a.notes[i-1].h,a.notes[i].h);
        }
        this.a=a;this.b=b;this.rateA=rateA;this.rateB=rateB;errorIndex=-1;
        first=a.notes[0].h;last=first+1;peak=1;
        lastTail=new int[a.notes.length];
        spacing=new int[a.notes.length];
        java.util.Arrays.fill(spacing,Integer.MAX_VALUE);
        int[] previous={-1,-1,-1,-1};
        for(int i=0;i<a.notes.length;i++) {
            Rework.Note n=a.notes[i];
            last=lastTail[i]=Math.max(last,n.hold?n.t:n.h);
            int prior=previous[n.k];
            if(prior>=0) {
                int distance=n.h-a.notes[prior].h;
                spacing[prior]=Math.min(spacing[prior],distance);
                spacing[i]=distance;
            }
            previous[n.k]=i;
        }
        java.util.Arrays.fill(worst,-1);java.util.Arrays.fill(density,0);
        for(int i=0;i<a.notes.length;i++) {
            int j=(int)((a.notes[i].h-first)*1L*(worst.length-1)/(last-first));
            worst[j]=Math.max(worst[j],a.grade[i]);
            peak=Math.max(peak,++density[j]);
        }
    }
    void focus(int i){current=i;center=a.notes[i].h;invalidate();}
    void follow(int index,int time){current=index;center=time;invalidate();}
    private float top(){return d*43;}
    private float bottom(){return getHeight()-d*27;}
    private float left(){return (getWidth()-lane()*4)/2;}
    private float right(){return left()+lane()*4;}
    private float lane(){return Math.min(86*d,(getWidth()-Math.min(120*d,getWidth()*.32f))/4);}
    private float axis(){return top()+.68f*(bottom()-top());}
    private float scale(){return -(bottom()-top())/880;}
    private float pos(double t){return axis()+(float)(t-center)*scale();}
    private float cross(int k){return left()+k*lane();}
    private void rect(Canvas canvas,float x,float y,float endX,float endY,int color) {
        pen.setColor(color);canvas.drawRect(x,y,endX,endY,pen);
    }
    private void block(Canvas canvas,float l,float r,float start,float end,int color) {
        float p=Math.min(start,end),q=Math.max(start,end);
        rect(canvas,l,p,r,q,color);
    }
    private void overview(Canvas canvas) {
        float w=getWidth()-24*d,step=w/density.length;
        float cursor=12*d+w*Math.max(0,Math.min(last-first,center-first))/(last-first);
        for(int i=0;i<density.length;i++) if(density[i]>0) {
            float x=12*d+i*step;
            int ink=worst[i]==5?0xffff8585:worst[i]>=3?0xffce9e71:x>cursor?0xff515151:0xffc0c0c0;
            rect(canvas,x,(28-18*density[i]/(float)peak)*d,x+step*.77f,31*d,ink);
        }
        rect(canvas,cursor-d,6*d,cursor+d,34*d,WHITE);
    }
    @Override protected void onDraw(Canvas canvas) {
        if(a==null || lane()<=0) return;
        pen.setTextAlign(Paint.Align.CENTER);
        pen.setColor(0xff101010);
        canvas.drawRoundRect(0,0,getWidth(),getHeight(),12*d,12*d,pen);
        if(!skinReady){
            pen.setColor(0xffbbc5d1);pen.setTextSize(13*d);
            canvas.drawText("正在读取皮肤…",getWidth()*.5f,getHeight()*.5f,pen);
            return;
        }
        overview(canvas);
        float l=left(),r=right(),y=top(),z=bottom(),line=axis();
        float p=y,q=z;
        pen.setTextSize(11*d);pen.setTextAlign(Paint.Align.CENTER);
        rect(canvas,l,y,r,z,Color.BLACK);
        for(int k=0;k<=4;k++) {
            float c=cross(k);
            if(k==0 || k==4) block(canvas,c-.35f*d,c+.35f*d,p,q,0xff303030);
            if(k==4) break;
            pen.setColor(k==a.notes[current].k?WHITE:0xff888888);
            canvas.drawText(LANES[k],c+lane()*.5f,z+17*d,pen);
        }
        drawGrid(canvas,l,r,y,z);
        if(l>92*d) {
            if(errorIndex!=current){
                errorIndex=current;
                errorA=error(a.head[current]);
                errorB=b==null?null:error(b.head[current]);
            }
            pen.setTextAlign(Paint.Align.LEFT);
            side(canvas,a,"当前",r+14*d,line-(b==null?0:32*d));
            if(b!=null) side(canvas,b,"参照",r+14*d,line+32*d);
        }
        canvas.save();canvas.clipRect(l,y,r,z);
        block(canvas,l,r,line-d*.6f,line+d*.6f,0xff808080);
        // The visible window spans 880 chart ms. Include early/late markers
        // at both rates and any long notes extending into the viewport.
        int margin=100+(int)Math.ceil(200*Math.max(rateA,rateB));
        int start=center-282-margin;
        int from=a.lower(start),to=a.lower(center+599+margin);
        while(from>0 && lastTail[from-1]>=start) from--;
        for(int i=from;i<to;i++) if(a.notes[i].hold) draw(canvas,i,true);
        for(int i=from;i<to;i++) if(i!=current) draw(canvas,i,false);
        draw(canvas,current,false);
        for(int i=from;i<to;i++) if(i!=current) markers(canvas,i);
        markers(canvas,current);
        canvas.restore();
    }
    private void drawGrid(Canvas canvas,float l,float r,float y,float z) {
        double from=center+(z-axis())/scale(),to=center+(y-axis())/scale();
        int initial=chart.segment(from);
        if(initial<0) return;
        int budget=512;
        for(int j=initial;j<chart.beats.size() && budget-->0;j++) {
            Chart.Beat point=chart.beats.get(j);
            double begin=j==initial?from:point.start;
            double end=j+1<chart.beats.size()?Math.min(to,chart.beats.get(j+1).start):to;
            if(begin>=to) break;
            if(point.ms<8 || end<=begin) continue;
            double quarter=Math.ceil(point.position(begin)*4-1e-7);
            for(;budget-->0;quarter++) {
                double t=point.start+(quarter/4-point.phase)*point.ms;
                if(!Double.isFinite(t) || t>=end) break;
                float at=pos(t);
                if(at<y || at>z) continue;
                boolean beat=quarter%4==0;
                float w=beat?.7f*d:.4f*d;
                rect(canvas,l,at-w,r,at+w,beat?0xff545454:quarter%2==0?0xff303030:0xff191919);
            }
        }
        pen.setTextSize(11*d);pen.setTextAlign(Paint.Align.RIGHT);
        float prevLabel=z+18*d;
        int active=a.lower(center);
        for(int i=Math.max(1,a.lower((int)from));i<a.notes.length && a.notes[i-1].h<to;i++) {
            String label=intervals[i];
            if(label==null || label.isEmpty()) continue;
            float head=pos(a.notes[i].h),previous=pos(a.notes[i-1].h);
            float mid=(head+previous)*.5f;
            if(mid>z-6*d || mid<y+6*d || prevLabel-mid<14*d) continue;
            prevLabel=mid;
            float x=l-6*d;
            int ink=i==active?WHITE:0xff9f9f9f;
            rect(canvas,x,head,x+2*d,head+d,ink);
            rect(canvas,x,head,x+.55f*d,Math.min(z,previous),ink);
            rect(canvas,x,previous-d,x+2*d,previous,ink);
            pen.setColor(ink);canvas.drawText(label,x-4*d,mid+4*d,pen);
        }
    }
    private static String error(double value){
        return Double.isFinite(value)?Panel.fmt("%+.1f ms",value):"—";
    }
    private void side(Canvas canvas,Rejudge.Detail data,String name,float x,float y) {
        pen.setTextSize(11*d);pen.setColor(0xffaaaaaa);
        canvas.drawText(name,x,y-15*d,pen);
        pen.setTextSize(17*d);pen.setFakeBoldText(true);pen.setColor(WHITE);
        canvas.drawText(data.judgement(current),x,y+5*d,pen);
        pen.setFakeBoldText(false);pen.setTextSize(12*d);pen.setColor(WHITE);
        canvas.drawText(data==a?errorA:errorB,x,y+22*d,pen);
    }
    private void draw(Canvas canvas,int i,boolean body) {
        Rework.Note n=a.notes[i];
        float width=lane(),c=cross(n.k),gap=width*GAP*.5f;
        float l=Math.round(c+gap),r=Math.round(c+width-gap),h=pos(n.h),t=pos(n.t);
        // Preserve the reference key proportions except when a jack would merge.
        float half=Math.max(1f,Math.min((r-l)*KEY_ASPECT,spacing[i]*Math.abs(scale())-gap*2)*.5f);
        if(skin!=null)half=skin.half(n.k,r-l,Math.max(1,Math.min((r-l)*.5f,spacing[i]*Math.abs(scale())*.47f)));
        float inset=skin==null||!n.hold?0:skin.stemInset(n.k,r-l,half*2);
        if(body) {
            sprite(canvas,n.k,SkinPack.BODY,l+inset,r-inset,t,h,0xff878787);
            return;
        }
        if(n.hold){
            float end=skin==null?half*.6f:skin.tailHalf(n.k,r-l-inset*2);
            if(end>0)sprite(canvas,n.k,SkinPack.TAIL,l+inset,r-inset,t-end,t+end,WHITE);
        }
        sprite(canvas,n.k,n.hold?SkinPack.HEAD:SkinPack.TAP,l,r,Math.round(h-half),Math.round(h+half),WHITE);
    }
    private void markers(Canvas canvas,int i) {
        float c=cross(a.notes[i].k),w=lane();
        if(i==current){
            float at=pos(a.notes[i].h);
            block(canvas,c+d,c+w*.09f,at-2*d,at+2*d,0xff202020);
            block(canvas,c+w*.91f,c+w-d,at-2*d,at+2*d,0xff202020);
        }
        marker(canvas,a,i,rateA,c+w*.1f,c+w*(b==null?.9f:.48f),0xffffc44e);
        if(b!=null) marker(canvas,b,i,rateB,c+w*.52f,c+w*.9f,0xffef93cb);
    }
    private void tick(Canvas canvas,float l,float r,float at,int color,boolean tail) {
        block(canvas,l,r,at-2.5f*d,at+2.5f*d,Color.BLACK);
        block(canvas,l+d,r-d,at-1.25f*d,at+1.25f*d,color);
        if(tail) block(canvas,(l+r)*.5f-1.8f*d,(l+r)*.5f+1.8f*d,at-1.4f*d,at+1.4f*d,Color.BLACK);
    }
    private void marker(Canvas canvas,Rejudge.Detail data,int i,double rate,float l,float r,int ink) {
        Rework.Note note=data.notes[i];
        boolean present=Double.isFinite(data.head[i]);
        float at=pos(note.h+(present?data.head[i]*rate:0));
        if(Double.isFinite(data.release[i]) && !data.invalidEnd[i])
            tick(canvas,l,r,pos(note.t+data.release[i]*rate),ink,true);
        if(present) tick(canvas,l,r,at,ink,false);
        if(!present || (r-l>=26*d && spacing[i]*Math.abs(scale())>28*d)) {
            float mid=(l+r)*.5f;
            float x=mid,y=at;
            if(present) y+=10*d;
            pen.setTextAlign(Paint.Align.CENTER);pen.setTextSize(9*d);pen.setFakeBoldText(true);
            String grade=data.judgement(i);
            float pad=pen.measureText(grade)*.5f+2*d;
            rect(canvas,x-pad,y-5.6f*d,x+pad,y+5.6f*d,0xf0191919);
            pen.setColor(data.grade[i]==5?0xffff8787:WHITE);
            canvas.drawText(grade,x,y+3.2f*d,pen);pen.setFakeBoldText(false);
        }
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        if(!skinReady || a==null || lane()<=0) return false;
        int action=event.getActionMasked();
        if(action==MotionEvent.ACTION_DOWN) {
            scrubbing=event.getY()<=39*d;
            if(scrubbing) getParent().requestDisallowInterceptTouchEvent(true);
        }
        if(scrubbing && action!=MotionEvent.ACTION_CANCEL) {
            float f=Math.max(0,Math.min(1,(event.getX()-12*d)/(getWidth()-24*d)));
            int i=a.closest(first+Math.round((last-first)*f));
            if(i!=current) select.accept(i);
        } else if(action==MotionEvent.ACTION_UP) {
            float offset=event.getX()-left();
            int k=Math.max(0,Math.min(3,(int)(offset/lane())));
            int t=center+Math.round((event.getY()-axis())/scale());
            int best=-1,dist=1500;
            Rejudge.Detail target=b!=null && offset/ lane()-k>.5f?b:a;
            double rate=target==a?rateA:rateB;
            int from=a.lower(t-2900);
            while(from>0 && lastTail[from-1]>=t-2900) from--;
            int near=-1;
            double pixels=8*d;
            for(int i=from;i<a.notes.length && a.notes[i].h<=t+2900;i++) {
                Rework.Note n=a.notes[i];
                if(n.k!=k) continue;
                double gap=Math.abs((n.h+target.head[i]*rate-t)*scale());
                if(gap<pixels) {pixels=gap;near=i;}
                if(n.hold && !target.invalidEnd[i]) {
                    gap=Math.abs((n.t+target.release[i]*rate-t)*scale());
                    if(gap<pixels) {pixels=gap;near=i;}
                }
            }
            for(int i=from;i<a.notes.length && a.notes[i].h<=t+dist;i++) {
                Rework.Note n=a.notes[i];
                if(n.k!=k) continue;
                int gap=n.hold && t>=n.h && t<=n.t?0:Math.abs(n.h-t);
                if(gap<dist){best=i;dist=gap;}
            }
            select.accept(near>=0?near:best<0?a.closest(t):best);
            performClick();
        }
        if(action==MotionEvent.ACTION_UP || action==MotionEvent.ACTION_CANCEL) {
            getParent().requestDisallowInterceptTouchEvent(false);scrubbing=false;
        }
        return true;
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
