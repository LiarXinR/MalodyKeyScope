package app.keyscope.rhythm;

import android.os.SystemClock;
import android.util.Log;
import android.view.*;
import android.widget.*;
import java.util.Locale;
import static app.keyscope.rhythm.Panel.*;

/** Only the chart clock is sampled during play. Ratings are prepared once per chart and rate. */
final class LiveHud {
    final WindowPlacement placement;
    private final Panel p;
    private final LinearLayout box;
    private final TextView current,rank,lnRank,whole;
    private static final int WIDTH=246,HEIGHT=116,COMPACT_HEIGHT=85;
    private volatile Run run;
    private String lastMode="";
    private boolean compact;

    LiveHud(Panel panel){
        p=panel;
        box=p.stack(false);
        box.setPadding(p.dp(10),p.dp(4),p.dp(7),p.dp(6));
        box.setBackground(Appearance.shape(box,0xef101a27,0xff36495c,12));
        LinearLayout top=p.stack(true);
        current=p.text("",13,CYAN,true);
        top.addView(current,new LinearLayout.LayoutParams(0,p.dp(23),1));
        TextView grip=p.text("↘",12,CYAN,true);grip.setGravity(Gravity.CENTER);
        grip.setContentDescription("拖动缩放游玩小窗，50% 至 165%");
        top.addView(grip,new LinearLayout.LayoutParams(p.dp(39),p.dp(23)));
        box.addView(top);
        rank=p.text("",18,Appearance.GOLD,true);
        lnRank=p.text("",16,WHITE,true);
        whole=p.text("",12,MUTED,false);
        whole.setSingleLine(false);whole.setMaxLines(2);
        for(TextView t:new TextView[]{current,rank,lnRank,whole}){
            // Single-line TextView enables horizontal scrolling, defeating auto-size.
            t.setHorizontallyScrolling(false);
            t.setPadding(0,0,0,0);
            t.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
            t.setAutoSizeTextTypeUniformWithConfiguration(p.dp(7),p.dp(t==rank||t==lnRank?16:t==current?13:12),1,android.util.TypedValue.COMPLEX_UNIT_PX);
        }
        box.addView(rank,new LinearLayout.LayoutParams(-1,p.dp(24)));
        box.addView(lnRank,new LinearLayout.LayoutParams(-1,p.dp(24)));
        box.addView(whole,new LinearLayout.LayoutParams(-1,p.dp(31)));
        box.setVisibility(View.GONE);
        p.root.addView(box,new FrameLayout.LayoutParams(p.dp(WIDTH),p.dp(HEIGHT)));
        placement=new WindowPlacement(p,box,true);
        box.setOnClickListener(v->{
            compact=!compact;whole.setVisibility(compact?View.GONE:View.VISIBLE);fit();
        });
        placement.bind(box,false,null);placement.bind(grip,true,null);
    }
    void fit(){placement.fit(p.dp(WIDTH),p.dp(compact?COMPACT_HEIGHT:HEIGHT));}
    void start(Chart selected,int algorithm,boolean window,boolean replay){
        run=new Run(selected,algorithm,window,replay);
        box.setVisibility(View.VISIBLE);fit();
        draw("waiting","实时难度",replay?"等待回放谱面":"等待本局谱面","按实际倍率计算");
    }
    void stop(){run=null;box.setVisibility(View.GONE);}
    private void draw(String mode,String header,String segment,String all){
        if(!mode.equals(lastMode)){lastMode=mode;Log.i("InsightCard","Live Dan "+mode);}
        current.setText(header);rank.setText(segment);whole.setText(all);
        lnRank.setText("");
        lnRank.setVisibility(View.INVISIBLE);
    }
    void sample(String packet){
        Run current=run;
        if(current==null) return;
        if(packet==null || packet.startsWith("!") || packet.length()<33){
            if(!"waiting".equals(lastMode)) draw("waiting","实时难度","等待游戏数据","尚未读到当前谱面");
            current.last=null;
            return;
        }
        try {
            String[] fields=packet.split(",");
            if(fields.length!=4 || !fields[0].matches("[0-9a-fA-F]{32}")) return;
            String hash=fields[0].toLowerCase(Locale.ROOT);
            double rate=Integer.parseInt(fields[1])/100.;
            if(rate<.05 || rate>10) return;
            if(!hash.equals(current.hash) || rate!=current.rate){
                current=run=new Run(current.selected,current.algorithm,current.window,current.replay);
                current.hash=hash;current.rate=rate;
            }
            long wall=SystemClock.uptimeMillis();
            int position=Integer.parseInt(fields[2]);
            boolean moving="1".equals(fields[3]);
            int time=current.replay?current.clock.replay(position,moving,rate,wall)
                    :current.clock.update(position,moving,rate,wall);
            if(current.sections==null){
                if(!current.loading && wall>=current.retry) current.load();
                return;
            }
            LiveSections.Part part=current.sections.at(time+current.clockOffset);
            boolean approx=current.clock.estimated();
            if(current.last==part && approx==current.estimated) return;
            current.last=part;current.estimated=approx;
            String header=(approx?"估算位置":current.replay?"回放":"当前")+fmt("   %.2f×",rate);
            draw(approx?"estimated":"synced",header,part.rcLine,current.all);
            // Reserve both rows even for rests, Vibro and sections with no LN.
            if(!part.lnLine.isEmpty()){
                lnRank.setText(part.lnLine);
                lnRank.setVisibility(View.VISIBLE);
            }
        } catch(NumberFormatException ignored){}
    }
    private final class Run {
        final Chart selected;
        final int algorithm;
        final boolean window,replay;
        final LiveSections.Clock clock=new LiveSections.Clock();
        boolean loading,estimated;
        String hash="",all;
        double rate;
        int clockOffset;
        long retry;
        LiveSections sections;
        LiveSections.Part last;
        Run(Chart chart,int model,boolean window,boolean replay){
            selected=chart;algorithm=model;this.window=window;this.replay=replay;
        }
        void load(){
            loading=true;
            draw("loading","实时难度","正在计算分段…","全谱 · "+Rating.MODELS[algorithm]);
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
                    // Only the full-map label is shown here. No display graph or pattern pass.
                    Rating rating=Analyser.candidate(source,rate,algorithm,window,p.detectVibro(),()->run!=this);
                    if(run!=this || rating==null) return;
                    LiveSections result;
                    try {result=Analyser.live(source,rate,p.liveFlags());}
                    catch(RuntimeException | LinkageError failed){
                        // A missing file may arrive later. A deterministic engine failure
                        // must not start a fresh multi-second computation every five seconds.
                        p.a.runOnUiThread(()->{
                            if(run!=this) return;
                            loading=false;retry=Long.MAX_VALUE;
                            draw("unavailable","实时难度","分段计算未完成","换谱或切换倍率后重试");
                        });
                        return;
                    }
                    int shift=source.first-clockChart.first;
                    String name=rating.model.startsWith("Sunny") || rating.model.contains("→ Sunny")?"Sunny":Rating.MODELS[algorithm];
                    String label=rating.vibro && p.detectVibro()?"全谱 · VIBRO":"全谱 · "+name+"  "+(rating.rank.isEmpty()?fmt("%.2f ★",rating.star):rating.rank);
                    p.a.runOnUiThread(()->{
                        if(run!=this) return;
                        all=label;clockOffset=shift;sections=result;loading=false;
                    });
                } catch(Exception | LinkageError e){
                    p.a.runOnUiThread(()->{
                        if(run!=this) return;
                        loading=false;retry=SystemClock.uptimeMillis()+5000;
                        draw("unavailable","实时难度","分段暂不可用","正在等待谱面数据");
                    });
                }
            });
        }
    }
}
