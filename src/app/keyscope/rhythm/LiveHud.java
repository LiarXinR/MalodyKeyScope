package app.keyscope.rhythm;

import android.os.SystemClock;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import static app.keyscope.rhythm.Panel.*;

/** Lane judgements are sampled only when enabled. Ratings are prepared once per chart and rate. */
final class LiveHud {
    final WindowPlacement placement;
    private final Panel p;
    private final LinearLayout box;
    private final TextView current,rank,lnRank,compact;
    private final LaneStrip lanes;
    private int extra;
    private static final int WIDTH=246,HEIGHT=85;
    private volatile Run run;
    private String lastMode="";

    void background(int clear){
        box.setBackground(Appearance.shape(box,Appearance.theme.background(true,clear),Appearance.theme.edge,12));
        Appearance.protectText(box,clear);
    }
    LiveHud(Panel panel){
        p=panel;
        box=p.stack(false);
        box.setPadding(p.dp(10),p.dp(4),p.dp(7),p.dp(6));
        background(ThemeColors.DEFAULT_HUD);
        LinearLayout top=p.stack(true);
        current=p.text("",13,Appearance.theme.accent,true);
        top.addView(current,new LinearLayout.LayoutParams(0,p.dp(23),1));
        TextView grip=p.text("↘",12,Appearance.theme.accent,true);grip.setGravity(Gravity.CENTER);
        grip.setContentDescription("拖动缩放游玩小窗，50% 至 165%");
        top.addView(grip,new LinearLayout.LayoutParams(p.dp(39),p.dp(23)));
        box.addView(top);
        rank=p.text("",18,Appearance.theme.gold,true);
        lnRank=p.text("",16,Appearance.theme.ink,true);
        compact=p.text("",12,Appearance.theme.accent,true);
        for(TextView t:new TextView[]{current,rank,lnRank,compact}){
            t.setHorizontallyScrolling(false);
            t.setPadding(0,0,0,0);
            t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            t.setAutoSizeTextTypeUniformWithConfiguration(p.dp(7),p.dp(t==rank||t==lnRank?16:13),1,android.util.TypedValue.COMPLEX_UNIT_PX);
        }
        box.addView(rank,new LinearLayout.LayoutParams(-1,p.dp(24)));
        box.addView(lnRank,new LinearLayout.LayoutParams(-1,p.dp(24)));
        box.addView(compact,new LinearLayout.LayoutParams(-1,p.dp(23)));
        compact.setVisibility(View.GONE);
        lanes=new LaneStrip(p.a);
        box.addView(lanes,new LinearLayout.LayoutParams(-1,0,1));
        lanes.setVisibility(View.GONE);
        box.setVisibility(View.GONE);
        p.root.addView(box,new FrameLayout.LayoutParams(p.dp(WIDTH),p.dp(HEIGHT)));
        placement=new WindowPlacement(p,box,true);
        placement.bind(box,false,null);placement.bind(grip,true,null);
    }
    void fit(){placement.fit(p.dp(WIDTH),p.dp(p.laneOptions().hudBase()+extra));}
    int liveKeys(){
        Run active=run;
        return active==null?0:active.keys;
    }
    void accuracy(LaneAcc.Stats values){
        if(extra==0||run==null)return;
        if(values!=null&&values.acc.length!=liveKeys())values=null;
        boolean simple=p.laneOptions().has(Options.LANE_ACC)&&!p.laneOptions().has(Options.LANE_BARS|Options.HAND_ACC)
                &&(values==null||values.acc.length==4);
        compact.setVisibility(simple?View.VISIBLE:View.GONE);
        lanes.setVisibility(simple?View.GONE:View.VISIBLE);
        if(!lanes.show(values))return;
        if(simple)compact.setText(LaneStrip.compact(values));
    }
    void start(Chart selected,boolean replay){
        run=new Run(selected,replay);
        Options o=p.laneOptions();
        extra=LaneStrip.height(o);
        rank.setVisibility(o.has(Options.HIDE_RC)?View.GONE:View.VISIBLE);
        lnRank.setVisibility(o.has(Options.HIDE_LN)?View.GONE:View.INVISIBLE);
        lanes.configure(o);
        lanes.setVisibility(extra==0?View.GONE:View.VISIBLE);
        compact.setVisibility(View.GONE);
        compact.setText("分轨 ACC    —");
        accuracy(null);
        box.setVisibility(View.VISIBLE);fit();
        draw("waiting","实时难度",replay?"等待回放谱面":"等待本局谱面");
    }
    void stop(){run=null;box.setVisibility(View.GONE);}
    private void draw(String mode,String header,String segment){
        if(!mode.equals(lastMode)){lastMode=mode;Log.i("InsightCard","Live Dan "+mode);}
        if(run==null||run.hash.isEmpty()||mode.equals("waiting"))current.setText(header);
        lines(segment,"");
    }
    private void lines(String rc,String ln){
        rank.setText(rc);
        if(lnRank.getVisibility()==View.GONE)return;
        if(ln.isEmpty()&&rank.getVisibility()==View.GONE&&!rc.startsWith("RC "))ln=rc;
        lnRank.setText(ln);
        lnRank.setVisibility(ln.isEmpty()?View.INVISIBLE:View.VISIBLE);
    }
    void sample(String packet){
        Run current=run;
        if(current==null) return;
        if(packet==null || packet.startsWith("!") || packet.length()<33){
            draw("waiting","实时难度","等待游戏数据");
            if(current.replay&&extra>0)accuracy(null);
            current.last=null;
            return;
        }
        try {
            String[] fields=packet.split(",");
            if((fields.length!=4&&fields.length!=5) || !fields[0].matches("[0-9a-fA-F]{32}")) return;
            String hash=fields[0].toLowerCase(Locale.ROOT);
            double rate=Integer.parseInt(fields[1])/100.;
            if(rate<.05 || rate>10) return;
            if(!hash.equals(current.hash) || rate!=current.rate){
                current=run=new Run(current.selected,current.replay);
                current.hash=hash;current.rate=rate;accuracy(null);
                if(current.selected!=null&&hash.equalsIgnoreCase(current.selected.contentId))current.keys=current.selected.keys;
            }
            long wall=SystemClock.uptimeMillis();
            int position=Integer.parseInt(fields[2]);
            boolean moving="1".equals(fields[3]);
            int time=current.replay?current.clock.replay(position,moving,rate,wall)
                    :current.clock.update(position,moving,rate,wall);
            String details=p.laneOptions().rules(fields.length==5?Integer.parseInt(fields[4]):0);
            String header=(current.clock.estimated()?"估算位置":current.replay?"回放":"当前")+fmt("   %.2f×",rate)+(details.isEmpty()?"":"   ·   "+details);
            if(!header.contentEquals(this.current.getText()))this.current.setText(header);
            if(current.replay&&extra>0)current.replayAccuracy(position);
            if(!p.laneOptions().difficultyVisible()&&(current.keys>0||extra==0))return;
            if(current.sections==null){
                if(!current.loading && wall>=current.retry) current.load();
                return;
            }
            LiveSections.Part part=current.sections.at(time+current.clockOffset);
            boolean approx=current.clock.estimated();
            if(current.last==part && approx==current.estimated) return;
            current.last=part;current.estimated=approx;
            lines(part.rcLine,part.lnLine);
        } catch(NumberFormatException ignored){}
    }
    private final class Run {
        final Chart selected;
        final boolean replay;
        final LiveSections.Clock clock=new LiveSections.Clock();
        boolean loading,estimated;
        String hash="";
        double rate;
        int clockOffset;
        volatile int keys;
        long retry;
        LiveSections sections;
        LiveSections.Part last;
        String recordId;
        ReplayLanes recorded;
        void replayAccuracy(int position){
            String id=p.history.playbackKey();
            if(position==LiveSections.NO_TIME||id==null||!id.regionMatches(true,0,hash,0,32)){
                accuracy(null);return;
            }
            if(id.equals(recordId)){
                accuracy(recorded==null?null:recorded.at(position));
                return;
            }
            recordId=id;recorded=null;accuracy(null);
            String data=p.history.playbackData();
            int middle=p.laneOptions().middle();
            ReplayStore store=p.library.history();
            p.library.history(()->{
                if(run!=this)return;
                try{
                    Replay record=store.recordedFile(id,data,true,0,()->run!=this);
                    Chart chart=selected!=null&&hash.equalsIgnoreCase(selected.contentId)?
                        selected:store.currentChart(hash,()->run!=this);
                    if(run!=this||!LaneAcc.supported(chart.keys))return;
                    ReplayLanes index=new ReplayLanes(record,chart.keys,chart.notes,middle);
                    p.a.runOnUiThread(()->{
                        if(run==this&&id.equals(recordId)){keys=chart.keys;recorded=index;}
                    });
                }catch(Exception unavailable){
                    if(run==this)Log.i("InsightCard","Replay lane records unavailable");
                }
            });
        }
        Run(Chart chart,boolean replay){
            selected=chart;this.replay=replay;
        }
        void load(){
            loading=true;
            draw("loading","实时难度","正在计算分段…");
            ReplayStore store=p.library.history();
            p.library.history(()->{
                if(run!=this) return;
                try {
                    Chart chart=selected!=null && hash.equalsIgnoreCase(selected.contentId)?selected:null;
                    Chart clockChart;
                    try {clockChart=store.currentChart(hash,()->run!=this);}
                    catch(Exception unavailable){if(chart==null) throw unavailable;clockChart=chart;}
                    if(run!=this) return;
                    Chart source=chart==null?clockChart:chart;
                    p.a.runOnUiThread(()->{if(run==this)keys=source.keys;});
                    if(!p.laneOptions().difficultyVisible())return;
                    LiveSections result;
                    try {result=Analyser.live(source,rate,p.liveFlags());}
                    catch(RuntimeException | LinkageError failed){
                        // A missing file may arrive later. A deterministic engine failure
                        // must not start a fresh multi-second computation every five seconds.
                        p.a.runOnUiThread(()->{
                            if(run!=this) return;
                            loading=false;retry=Long.MAX_VALUE;
                            draw("unavailable","实时难度","分段计算未完成");
                        });
                        return;
                    }
                    int shift=source.first-clockChart.first;
                    p.a.runOnUiThread(()->{
                        if(run!=this) return;
                        clockOffset=shift;sections=result;loading=false;
                    });
                } catch(Exception | LinkageError e){
                    p.a.runOnUiThread(()->{
                        if(run!=this) return;
                        loading=false;retry=SystemClock.uptimeMillis()+5000;
                        draw("unavailable","实时难度","分段暂不可用");
                    });
                }
            });
        }
    }
}
