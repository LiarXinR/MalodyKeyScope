package app.keyscope.rhythm;

import android.app.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.function.IntConsumer;
import static android.view.ViewGroup.LayoutParams.*;
import static app.keyscope.rhythm.Panel.fmt;

/** App-only replay viewer. The playhead moves independently of the static score page. */
final class ReplayScreen extends ReplayPlayback {
    private final Dialog dialog;
    private KeySkin skin;
    private boolean skinReady;
    void setSkin(KeySkin next){
        if(closed)return;
        skin=next;skinReady=true;play.setEnabled(true);
        sheet.invalidate();cursor.invalidate();
    }
    private void sprite(Canvas c,int lane,int kind,float l,float t,float r,float bottom,int color){
        if(skin==null||!skin.draw(c,lane,kind,l,t,r,bottom))rect(c,l,t,r,bottom,color);
    }
    private final Rejudge.Detail reference;
    private final double referenceRate;
    private final float d;
    private final IntConsumer exit;
    private final Sheet sheet;
    private final Cursor cursor;
    private final TextView clock,page,info,zoom;
    private final ReplayDifficulty difficulty;
    private final String endTime;
    private final SeekBar seek;
    private int shownNote=-1;
    private int painted=-1;
    private boolean resumeDrag;
    private int dp(int x){return Math.round(x*d);}
    private LinearLayout row(LinearLayout parent){
        LinearLayout view=new LinearLayout(app);
        view.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(view,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        return view;
    }
    private TextView label(LinearLayout row,String s,int size,int color,boolean fill) {
        TextView view=new TextView(app);
        view.setText(s);view.setTextSize(size);view.setTextColor(color);view.setSingleLine();
        view.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(view,new LinearLayout.LayoutParams(fill?0:WRAP_CONTENT,dp(42),fill?1:0));
        return view;
    }
    private TextView button(LinearLayout row,String text,View.OnClickListener click) {
        TextView view=label(row,text,14,0xfff5f6fa,false);
        view.setGravity(Gravity.CENTER);view.setPadding(dp(10),0,dp(10),0);
        Appearance.button(view,false);view.setOnClickListener(click);
        ((LinearLayout.LayoutParams)view.getLayoutParams()).setMargins(dp(3),dp(3),dp(3),dp(3));
        return view;
    }
    ReplayScreen(Preview a,ReplayStore.Analysis item,Rejudge.Detail notes,Rejudge.Detail ref,double secondRate,
                 int index,ExecutorService worker,java.util.concurrent.CompletableFuture<LiveSections> difficultyTask,IntConsumer exit) {
        super(a,item,notes,index,worker);reference=ref;referenceRate=secondRate;
        endTime=" / "+stamp(book.end);
        this.exit=exit;
        d=a.getResources().getDisplayMetrics().density;
        dialog=new Dialog(app,android.R.style.Theme_Material_NoActionBar_Fullscreen);
        LinearLayout root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Appearance.theme.canvas);root.setPadding(dp(8),dp(4),dp(8),dp(4));
        LinearLayout header=row(root);
        button(header,"‹ 返回",v->dismiss());
        TextView title=label(header,"  "+(notes.malody>=0?Replay.judgeName(notes.malody)+"  ·  ":"")+item.c.title+"    /    "+item.c.version,16,Appearance.theme.ink,true);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        difficulty=new ReplayDifficulty(a);
        difficulty.bind(difficultyTask);
        boolean narrow=a.getResources().getConfiguration().screenWidthDp<640;
        if(narrow) root.addView(difficulty,new LinearLayout.LayoutParams(MATCH_PARENT,dp(26)));
        else header.addView(difficulty,new LinearLayout.LayoutParams(dp(224),dp(42)));
        page=label(header,"",13,Appearance.theme.secondary,false);
        zoom=button(header,"2.5 秒 / 栏",v->{
            book.span=book.span==2500?1500:book.span==1500?4000:2500;
            ((TextView)v).setText(fmt("%.1f 秒 / 栏",book.span/1000.));painted=-1;update();
        });
        FrameLayout paper=new FrameLayout(app);
        sheet=new Sheet();cursor=new Cursor();
        paper.addView(sheet);paper.addView(cursor);
        root.addView(paper,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
        LinearLayout readout=row(root);
        info=label(readout,"",14,Appearance.theme.ink,true);
        clock=label(readout,"",14,Appearance.theme.gold,false);
        seek=new SeekBar(app);Appearance.tint(seek);seek.setMax(book.end-book.start);
        root.addView(seek,new LinearLayout.LayoutParams(MATCH_PARENT,dp(32)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onStartTrackingTouch(SeekBar v){resumeDrag=book.playing;pause();tracking=true;}
            public void onProgressChanged(SeekBar v,int progress,boolean user){
                if(user) go(progress+book.start,-1);
            }
            public void onStopTrackingTouch(SeekBar v){tracking=false;if(resumeDrag) start();}
        });
        LinearLayout controls=row(root);
        play=button(controls,"▶ 播放",v->{if(book.playing) pause();else start();});
        Appearance.button(play,true);
        button(controls,"从头",v->go(book.start,0));
        button(controls,"上页",v->go(Math.max(book.start,book.origin()-book.width()),-1));
        button(controls,"下页",v->{if(book.page()+1<book.pages()) go(book.origin()+book.width(),-1);});
        label(controls,fmt("   %.2f×   ·   从下往上，逐栏向右",book.rate),13,Appearance.theme.secondary,true);
        music=button(controls,"配乐中",v->toggleMusic());
        music.setOnLongClickListener(v->{chooseMusic();return true;});
        if(a.getResources().getDisplayMetrics().widthPixels/d<500) {
            zoom.setText("缩放");play.setTextSize(12);
            for(int i=0;i<controls.getChildCount();i++) controls.getChildAt(i).setPadding(dp(5),0,dp(5),0);
        }
        dialog.setContentView(root);
        play.setEnabled(false);
        dialog.setOnDismissListener(unused->release());
    }
    void show(){
        dialog.show();
        Window w=window=dialog.getWindow();
        app.applyFps(w);
        w.setLayout(MATCH_PARENT,MATCH_PARENT);
        w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY |
                View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION);
        update();loadMusic(null);
    }
    void dismiss(){dialog.dismiss();release();}
    private void release(){
        if(closed) return;
        closePlayback();exit.accept(selected);
    }
    private static String stamp(int ms){
        int t=Math.abs(ms),sec=t/1000%60,part=t%1000;
        return (ms<0?"−":"")+(t/60000)+(sec<10?":0":":")+sec+
            (part<10?".00":part<100?".0":".")+part;
    }
    private static String result(Rejudge.Detail d,int i){
        return d.judgement(i)+(Double.isFinite(d.head[i])?fmt("  %+.1f ms",d.head[i]):"  未按")+
            (d.tails && d.notes[i].hold?(d.invalidEnd[i]?"   松键未匹配":fmt("   松键 %+.1f ms",d.release[i])):"");
    }
    @Override void update(){
        difficulty.seek(book.position);
        if(book.page()!=painted) {
            painted=book.page();sheet.invalidate();
            page.setText(fmt("%d / %d 页   ",book.page()+1,book.pages()));
        }
        if(!tracking) seek.setProgress(book.position-book.start);
        clock.setText(stamp(book.position)+endTime);
        if(selected!=shownNote){
            shownNote=selected;
            Rework.Note n=notes.notes[selected];
            info.setText(fmt("第 %d 列    %s    %s",n.k+1,source.c.snap(n.h),result(notes,selected))+
                (reference==null?"":"    参照 "+result(reference,selected)));
        }
        cursor.invalidate();
    }
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private float cell(){return sheet.getWidth()/(float)book.columns;}
    private float track(){return Math.min(cell()*.72f,dp(184));}
    private float x(int col){return cell()*(col+.5f)-track()/2;}
    private float y(int col,double time){
        return sheet.getHeight()-dp(22)-(float)((time-book.origin()-col*book.span)*(sheet.getHeight()-dp(36))/book.span);
    }
    private void rect(Canvas c,float l,float t,float r,float b,int color){
        paint.setColor(color);c.drawRect(l,t,r,b,paint);
    }
    private final class Sheet extends View {
        Sheet(){super(app);setClickable(true);setContentDescription("分栏回放谱面，点音符查看判定");}
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            book.columns=Math.max(1,Math.min(5,w/dp(185)));
            painted=-1;post(()->{if(!closed) update();});
        }
        @Override protected void onDraw(Canvas c){
            c.drawColor(Color.BLACK);
            if(!skinReady){
                paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(13*d);paint.setColor(0xffbbc5d1);
                c.drawText("正在读取皮肤…",getWidth()*.5f,getHeight()*.5f,paint);
                return;
            }
            paint.setTextSize(11*d);paint.setTextAlign(Paint.Align.CENTER);
            for(int col=0;col<book.columns;col++) {
                int start=book.origin()+col*book.span;
                if(start>=book.end) break;
                int limit=start+book.span;
                float l=x(col),r=l+track(),w=track()/4,top=y(col,limit),bottom=y(col,start);
                if(top>=bottom) return;
                rect(c,l,top,r,bottom,0xff090a0c);
                for(int k=0;k<=4;k++) rect(c,l+w*k-d*.4f,top,l+w*k+d*.4f,bottom,k==0||k==4?0xff717478:0xff292c31);
                paint.setColor(0xffbcbec3);
                c.drawText(stamp(start),l+track()*.5f,getHeight()-6*d,paint);
                c.save();c.clipRect(l,top-4*d,r,bottom+4*d);
                grid(c,col,start,limit);
                int first=book.firstVisible(start-2100),last=notes.lower(limit+2100);
                for(int i=first;i<last;i++){
                    Rework.Note n=notes.notes[i];
                    if(n.hold && n.h<limit && n.t>=start) {
                        float p=l+n.k*w;
                        float inset=skin==null?w*.1f:d+skin.stemInset(n.k,w-2*d,2*skin.half(n.k,w-2*d,Math.min(w*.45f,6*d)));
                        float tail=y(col,n.t);
                        sprite(c,n.k,SkinPack.BODY,p+inset,tail,p+w-inset,y(col,n.h),0xff8e9093);
                        float end=skin==null?1.6f*d:skin.tailHalf(n.k,w-2*inset);
                        if(n.t<limit&&end>0)sprite(c,n.k,SkinPack.TAIL,p+(skin==null?d:inset),tail-end,p+w-(skin==null?d:inset),tail+end,0xffececec);
                    }
                }
                for(int i=first;i<last;i++) {
                    Rework.Note n=notes.notes[i];
                    float p=l+n.k*w,at=y(col,n.h);
                    if(n.h>=start && n.h<limit) {
                        float half=Math.min(w*.12f,4*d);
                        if(skin!=null)half=skin.half(n.k,w-2*d,Math.min(w*.45f,6*d));
                        sprite(c,n.k,n.hold?SkinPack.HEAD:SkinPack.TAP,p+d,at-half,p+w-d,at+half,Color.WHITE);
                        if(notes.grade[i]==5) rect(c,p+d,at-half,p+3*d,at+half,0xffff6464);
                    }
                    marks(c,col,start,limit,i,notes,book.rate,p+w*.1f,p+w*(reference==null?.9f:.46f),0xffffba36);
                    if(reference!=null) marks(c,col,start,limit,i,reference,referenceRate,p+w*.54f,p+w*.9f,0xffed84c1);
                }
                c.restore();
            }
        }
        private void marks(Canvas c,int col,int start,int end,int i,Rejudge.Detail detail,double rate,float l,float r,int ink) {
            Rework.Note n=detail.notes[i];
            double hit=n.h+detail.head[i]*rate;
            if(hit>=start && hit<end) {
                float at=y(col,hit);
                rect(c,l,at-1.6f*d,r,at+1.6f*d,0xff181818);
                rect(c,l,at-.8f*d,r,at+.8f*d,ink);
            }
            double tail=n.t+detail.release[i]*rate;
            if(!detail.invalidEnd[i] && tail>=start && tail<end) {
                float at=y(col,tail);
                rect(c,l,at-d,r,at+d,ink);
                rect(c,(l+r)/2-d,at-d,(l+r)/2+d,at+d,Color.BLACK);
            }
        }
        private void grid(Canvas c,int col,int start,int end) {
            Chart chart=source.c;
            int first=chart.segment(start);
            if(first<0) return;
            int budget=512;
            for(int j=first;j<chart.beats.size() && budget-->0;j++) {
                Chart.Beat b=chart.beats.get(j);
                double from=j==first?start:b.start;
                if(from>=end) break;
                double to=j+1<chart.beats.size()?Math.min(end,chart.beats.get(j+1).start):end;
                if(b.ms<8) continue;
                for(double q=Math.ceil(b.position(from)*4-1e-7);budget-->0;q++) {
                    double t=b.start+(q/4-b.phase)*b.ms;
                    if(!Double.isFinite(t) || t>=to) break;
                    float at=y(col,t);
                    float half=(q%4==0?.65f:.4f)*d;
                    rect(c,x(col),at-half,x(col)+track(),at+half,q%4==0?0xff52555a:q%2==0?0xff303237:0xff1e2024);
                }
            }
        }
        float dx,dy;
        @Override public boolean onTouchEvent(MotionEvent e) {
            if(!skinReady)return false;
            if(e.getActionMasked()==MotionEvent.ACTION_DOWN){dx=e.getX();dy=e.getY();}
            if(e.getActionMasked()==MotionEvent.ACTION_UP) {
                if(Math.abs(e.getX()-dx)>45*d) {
                    int prev=book.origin()+book.width()*(e.getX()>dx?-1:1);
                    if(prev>=book.start && prev<book.end) go(prev,-1);
                    return true;
                }
                int col=Math.min(book.columns-1,Math.max(0,(int)(dx/cell())));
                int start=book.origin()+col*book.span;
                if(start>=book.end) return true;
                int t=start+Math.round((getHeight()-dp(22)-dy)*book.span/Math.max(1,getHeight()-dp(36)));
                int lane=(int)Math.floor((dx-x(col))*4/track());
                pause();
                int index=lane>=0 && lane<4?book.nearest(lane,t):notes.closest(t);
                if(lane>=0 && lane<4 && Math.abs(y(col,notes.notes[index].h)-dy)<18*d) t=notes.notes[index].h;
                go(t,index);performClick();
            }
            return true;
        }
        @Override public boolean performClick(){super.performClick();return true;}
    }
    private final class Cursor extends View {
        Cursor(){super(app);}
        @Override protected void onDraw(Canvas c){
            if(!skinReady)return;
            int col=book.column();
            float at=y(col,book.position),l=x(col),r=l+track();
            rect(c,l-5*d,at-d*.8f,r+5*d,at+d*.8f,0xfffac164);
            rect(c,l-5*d,at-3*d,l,at+3*d,0xffffce76);
            if(!book.playing) {
                Rework.Note n=notes.notes[selected];
                int delta=n.h-book.origin();
                if(delta>=0 && delta<book.width()){
                    int band=delta/book.span;
                    float w=track()/4,px=x(band)+n.k*w,py=y(band,n.h);
                    paint.setColor(0xffffbf50);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.8f*d);
                    c.drawRect(px,py-6*d,px+w,py+6*d,paint);paint.setStyle(Paint.Style.FILL);
                }
            }
        }
    }
}
