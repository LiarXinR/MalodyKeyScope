package app.keyscope.rhythm;

import java.io.IOException;
import java.util.*;
import static app.keyscope.rhythm.Chart.require;

/** ScoreV1 reference from the desktop od_scoring.py. All times are real ms. */
final class Rejudge {
    private static final int[] VALUE={320,300,200,100,50,0},BONUS={32,32,16,8,4,0},STEP={2,1,-8,-24,-44,-100};
    static final String[] NAMES={"MAX","300","200","100","50","MISS"};
    private final double[] w={16,64,97,127,151,188};
    final int[] counts=new int[6];
    final List<String> issues=new ArrayList<>();
    double accuracy;
    int score;
    static int windowStep(int tenths) {
        if(tenths<0 || tenths>100) throw new IllegalArgumentException("OD 超出范围");
        return (3*tenths+9)/10;
    }
    static String window(int tenths) {
        return "单点 MAX ±16.5 ms   ·   300 ±"+(64-windowStep(tenths))+".5 ms";
    }
    private int grade(double error) {
        if(error<=w[3]) for(int i=0;i<5;i++) if(Math.abs(error)<=w[i]) return i;
        return 5;
    }
    private int hold(double head,double tail,boolean broken) {
        if(tail>w[3] || tail< -w[4]) return 5;
        if(broken || head>w[3]) return 4;
        for(int i=0;i<4;i++) {
            double limit=(w[i]-.5)*(i==0?1.2:i==1?1.1:1);
            if(Math.abs(head)<=Math.floor(limit)+.5 && Math.abs(head)+Math.abs(tail)<=Math.floor(2*limit)+.5) return i;
        }
        return 4;
    }
    private static int bound(List<Double> times,double t,boolean upper) {
        int lo=0,hi=times.size();
        while(lo<hi) {
            int i=(lo+hi)>>>1;
            if(upper?times.get(i)<=t:times.get(i)<t) lo=i+1;else hi=i;
        }
        return lo;
    }
    private static final class Hit {
        int index,grade;double time;
        Hit(int i,int g,double t){index=i;grade=g;time=t;}
    }
    // Allocated only by the App's review screen, never stored in the 62-entry score cache.
    static final class Detail {
        final double[] head,release;
        final byte[] grade;
        final boolean[] broken,invalidEnd;
        final Rework.Note[] notes;
        final int[] matched=new int[4],missed=new int[4];
        final double[] sum=new double[4],absolute=new double[4];
        final boolean tails;
        final Rejudge result;
        final int malody;
        private static final String[] MALODY={"BEST","COOL","GOOD","","","MISS"};
        String judgement(int i){return (malody>=0?MALODY:NAMES)[grade[i]];}
        Detail(Chart c,Replay r,int od,boolean tails) throws IOException {
            this(c,r,od,tails,-1);
        }
        Detail(Chart c,Replay r,int od,boolean tails,int mode) throws IOException {
            malody=mode;
            this.tails=mode<0 && tails;
            notes=new Rework.Note[c.notes];grade=new byte[c.notes];
            broken=new boolean[c.notes];invalidEnd=new boolean[c.notes];
            head=new double[c.notes];release=new double[c.notes];
            Arrays.fill(head,Double.NaN);Arrays.fill(release,Double.NaN);
            if(mode<0) {
                result=new Rejudge(c,r,od,tails,this);
                return;
            }
            result=null;
            require(mode<10 && r.malody!=null && r.malody.offsets.length==c.notes,"没有对应的 Malody 逐键记录");
            Integer[] order=new Integer[c.notes];
            for(int i=0;i<c.notes;i++) order[i]=i;
            Arrays.sort(order,Comparator.comparingInt(i->c.objects.get(i).h));
            for(int i=0;i<c.notes;i++) {
                int pos=order[i],offset=r.malody.offsets[pos];
                Rework.Note n=c.objects.get(pos);
                int k=n.k,h=c.malodyHead(pos);
                notes[i]=h==n.h?n:new Rework.Note(k,h,n.t,n.hold);
                int g=3;
                if(offset!=Replay.MalodyAcc.NO_INPUT) {
                    g=Replay.MalodyAcc.band(mode,Math.abs(offset*100.0/r.judgeSpeed));
                    head[i]=offset/r.rate;
                    sum[k]+=head[i];absolute[k]+=Math.abs(head[i]);matched[k]++;
                }
                grade[i]=(byte)(g==3?5:g);
                if(g==3)missed[k]++;
            }
        }
        int closest(int time) {
            int i=lower(time);
            if(i==0) return 0;
            if(i==notes.length || time-notes[i-1].h<notes[i].h-time) return lower(notes[i-1].h);
            return i;
        }
        int lower(int time) {
            int lo=0,hi=notes.length;
            while(lo<hi){int mid=(lo+hi)>>>1;if(notes[mid].h<time)lo=mid+1;else hi=mid;}
            return lo;
        }
        int next(int index,int minimum) {
            for(int step=1;step<=notes.length;step++) {
                int i=(index+step)%notes.length;
                if(grade[i]>=minimum) return i;
            }
            return -1;
        }
        String reason(int i) {
            if(tails && notes[i].hold) {
                if(invalidEnd[i]) return Double.isFinite(release[i]) && release[i]>0?"松键过晚":"尾部无有效松键";
                if(broken[i]) return "中途断开或头部未命中";
                if(grade[i]>1) return "头尾误差超出高判定范围";
            }
            if(grade[i]==5) return Double.isFinite(head[i])?"按键超出有效判定窗":"未找到有效按键";
            return "";
        }
    }
    Rejudge(Chart c,Replay r,int tenths,boolean tails) throws IOException {
        this(c,r,tenths,tails,null);
    }
    private Rejudge(Chart c,Replay r,int tenths,boolean tails,Detail detail) throws IOException {
        require(tenths>=0 && tenths<=100,"OD 超出范围");
        for(int i=0;i<w.length;i++) w[i]=w[i]-(i==0?0:windowStep(tenths))+.5;
        ArrayList<Rework.Note> notes=new ArrayList<>(c.objects);
        notes.sort(Comparator.comparingInt(n->n.h));
        ArrayList<Hit> hits=new ArrayList<>();
        final double none=Double.POSITIVE_INFINITY;
        for(int k=0;k<4;k++) {
            ArrayList<Double> down=new ArrayList<>(),up=new ArrayList<>();
            boolean held=false;
            for(Replay.Action a:r.actions) if(a.lane==k && a.down!=held) {
                (a.down?down:up).add(a.time/r.rate);
                held=a.down;
            }
            int cursor=0;
            double previous=-none;
            for(int i=0;i<notes.size();i++) {
                Rework.Note n=notes.get(i);
                if(n.k!=k) continue;
                boolean ln=n.hold && tails;
                double h=n.h/r.rate,t=ln?n.t/r.rate:h;
                require(h>previous,"同一列有重叠音符，无法准确换算成绩");
                previous=t;
                while(cursor<down.size() && down.get(cursor)<h-w[5]) cursor++;
                double start=cursor<down.size() && down.get(cursor)<=h+w[3]?down.get(cursor++):none;
                double judged=start==none?h+w[3]:start;
                int g=grade(start-h);
                if(ln) {
                    int first=bound(up,start,false),release=bound(up,t-w[4],false);
                    boolean broken=start==none || (first<up.size() && up.get(first)<t-w[4]);
                    double end=release<up.size()?up.get(release):none;
                    if(detail!=null) {
                        detail.broken[i]=broken;
                        if(end!=none) detail.release[i]=end-t;
                    }
                    int press=bound(down,end,true)-1;
                    if(end>t+w[3] || press<0 || down.get(press)<h-w[5]) end=none;
                    g=hold(start-h,end-t,broken);
                    if(detail!=null) detail.invalidEnd[i]=end==none;
                    judged=end==none?t+w[3]:end;
                    while(cursor<down.size() && down.get(cursor)<=Math.min(judged,t)) cursor++;
                }
                if(detail!=null) {
                    detail.notes[i]=n;detail.grade[i]=(byte)g;
                    if(start!=none) {
                        detail.head[i]=start-h;
                        detail.sum[k]+=start-h;detail.absolute[k]+=Math.abs(start-h);detail.matched[k]++;
                    }
                    if(g==5) detail.missed[k]++;
                }
                hits.add(new Hit(i,g,judged));
            }
        }
        hits.sort(Comparator.comparingDouble((Hit j)->j.time).thenComparingInt(j->j.index));
        double bonus=100,points=0;
        for(Hit hit:hits) {
            int g=hit.grade;
            counts[g]++;
            bonus=Math.max(0,Math.min(100,bonus+STEP[g]));
            points+=VALUE[g]/320.+BONUS[g]*Math.sqrt(bonus)/320;
            Rework.Note n=notes.get(hit.index);
            if(issues.size()<6 && (g==5 || (tails && n.hold && g>1)))
                issues.add(String.format(Locale.ROOT,"%.3f s   ·   第 %d 列   ·   %s",n.h/1000.,n.k+1,NAMES[g]));
        }
        score=(int)Math.rint(500000*points/hits.size());
        accuracy=(300.*(counts[0]+counts[1])+200*counts[2]+100*counts[3]+50*counts[4])/(300*hits.size())*100;
    }
}
