package app.keyscope.rhythm;

import java.util.*;
import static java.lang.Math.*;

/**
 * Sunny Rework port of Toolkit algorithm/rework/xxy_algorithm.py
 * (Leo_Black, Sunnyxxy Star-Rating-Rebirth, see assets/LICENSE-Toolkit.txt).
 * Compute only at breakpoints. All times are milliseconds after speed scaling.
 */
final class Rework {
    static final class Note {
        final int k,h,t;
        final boolean hold;
        Note(int k,int h,int t) {this(k,h,t,t>=0);}
        Note(int k,int h,int t,boolean hold) {this.k=k;this.h=h;this.t=t;this.hold=hold;}
    }
    private static final double[][] CROSS={
        {}, {.075,.075}, {.125,.05,.125}, {.125,.125,.125,.125},
        {.175,.25,.05,.25,.175}, {.175,.25,.175,.175,.25,.175},
        {.225,.35,.25,.05,.25,.35,.225}, {.225,.35,.25,.225,.225,.25,.35,.225},
        {.275,.45,.35,.25,.05,.25,.35,.45,.275},
        {.275,.45,.35,.25,.275,.275,.25,.35,.45,.275},
        {.325,.55,.45,.35,.25,.05,.25,.35,.45,.55,.325}
    };
    private int K,T,N;
    private boolean daniel;
    // Toolkit daniel_algorithm.py shares the sparse grids with Sunny, but
    // keeps the first note, treats all notes as taps and fixes OD at 9.
    static double daniel(Chart c,double rate) {
        if(c.keys!=4 || c.notes<4 || !(rate>0)) return Double.NaN;
        Rework calculation=new Rework();
        calculation.daniel=true;
        return calculation.compute(c,rate);
    }
    private double x;
    private Note[] seq;
    private int[] b,a,all,heads,hits,used;
    private double[][] delta;
    private final List<List<Note>> lanes=new ArrayList<>();
    private final ArrayList<Note> tails=new ArrayList<>();

    static double stars(Chart chart,double rate) {
        if(chart.keys<1 || chart.keys>10 || chart.notes<4 || !(rate>0)
                || chart.od>21 || chart.od< -1) return Double.NaN;
        return new Rework().compute(chart,rate);
    }
    private static int lower(int[] arr,int val) {
        int l=0,r=arr.length;
        while(l<r) {int i=(l+r)>>>1; if(arr[i]<val) l=i+1; else r=i;}
        return l;
    }
    private static int[] unique(int[] arr,int count) {
        Arrays.sort(arr,0,count);
        int n=0;
        for(int i=0;i<count;i++) if(n==0 || arr[n-1]!=arr[i]) arr[n++]=arr[i];
        return Arrays.copyOf(arr,n);
    }
    private int[] corners(int... shifts) {
        int[] tmp=new int[2+hits.length*shifts.length];
        tmp[0]=0;tmp[1]=T;
        int n=2;
        for(int time:hits) for(int shift:shifts) {
            int t=time+shift;
            if(t>=0 && t<=T) tmp[n++]=t;
        }
        return unique(tmp,n);
    }
    private static double interp(int[] grid,double[] v,int time) {
        int i=lower(grid,time);
        if(i==0 || grid[i]==time) return v[i];
        return v[i-1]+(v[i]-v[i-1])/(grid[i]-grid[i-1])*(time-grid[i-1]);
    }
    private static double[] smooth(int[] grid,double[] v,int width,boolean avg) {
        int n=grid.length;
        double[] prefix=new double[n],out=new double[n];
        for(int i=1;i<n;i++) prefix[i]=prefix[i-1]+(grid[i]-grid[i-1])*v[i-1];
        int lo=0,hi=0;
        for(int i=0;i<n;i++) {
            int from=max(grid[0],grid[i]-width),to=min(grid[n-1],grid[i]+width);
            while(lo+1<n && grid[lo+1]<from) lo++;
            while(hi+1<n && grid[hi+1]<to) hi++;
            double area=prefix[hi]+v[hi]*(to-grid[hi])-(prefix[lo]+v[lo]*(from-grid[lo]));
            out[i]=avg?area/(to-from):area*.001;
        }
        return out;
    }
    private void prepare(Chart c,double rate) {
        K=c.keys;
        x=.3*sqrt((64.5-ceil((daniel?9:c.od)*3))/500);
        x=min(x,.6*(x-.09)+.09);
        double scale=1/rate;
        Note[] sorted=new Note[c.notes];
        int j=0;
        for(Note note:c.objects) sorted[j++]=new Note(note.k,(int)floor(note.h*scale),
                daniel?-1:note.t>=0?(int)floor(note.t*scale):note.t);
        Arrays.sort(sorted,Comparator.comparingInt((Note n)->n.h).thenComparingInt(n->n.k));
        // Upstream Sunny unconditionally discards the first sorted note.
        seq=daniel?sorted:Arrays.copyOfRange(sorted,1,sorted.length);
        for(int k=0;k<K;k++) lanes.add(new ArrayList<>());
        heads=new int[seq.length];
        for(int i=0;i<seq.length;i++) {
            Note n=seq[i];
            heads[i]=n.h;
            lanes.get(n.k).add(n);
            if(n.t>=0) tails.add(n);
            T=max(T,max(n.h,n.t)+1);
        }
        hits=Arrays.copyOf(heads,heads.length+tails.size());
        j=heads.length;
        for(Note n:tails) hits[j++]=n.t;
        Arrays.sort(hits);
        b=corners(0,501,-499,1);
        a=corners(0,1000,-1000);
        all=corners(0,501,-499,1,1000,-1000);
        N=b.length;
    }
    private double[] anchor() {
        used=new int[N];
        delta=new double[K][N];
        for(Note n:seq) {
            int h=max(n.h,0),end=n.t<0?n.h:min(n.t,T-1);
            int right=n.t<0?n.h+150:min(n.t+150,T-1);
            if(daniel) {right=min(right,T-1);h=n.h;}
            int p=lower(b,max(n.h-150,0)),q=lower(b,right);
            for(int i=p;i<q;i++) used[i]|=1<<n.k;
            double[] row=delta[n.k];
            for(int i=lower(b,h-400);i<N && b[i]<end+400;i++) {
                int d=b[i]<h?b[i]-h:b[i]-end;
                row[i]+=b[i]>=h && b[i]<end?3.75+min(end-h,1500)/150.:3.75-(3.75/160000)*d*d;
            }
            if(daniel && h<0) row[0]+=h<=-400?3.75:3.75/160000*h*h;
        }
        double[] out=new double[N],values=new double[K];
        for(int i=0;i<N;i++) {
            for(int k=0;k<K;k++) values[k]=delta[k][i];
            Arrays.sort(values);
            double walk=0,total=0;
            for(int k=K-1;k>0 && values[k-1]>0;k--) {
                double ratio=.5-values[k-1]/values[k];
                walk+=values[k]*(1-4*ratio*ratio); total+=values[k];
            }
            double r=walk/max(total,1e-9),v=r-.22;
            out[i]=1+min(r-.18,5*v*v*v);
        }
        return out;
    }
    private double[] jacks() {
        double[] num=new double[N],den=new double[N];
        for(int k=0;k<K;k++) {
            Arrays.fill(delta[k],1e9);
            double[] strain=new double[N];
            List<Note> lane=lanes.get(k);
            for(int j=1;j<lane.size();j++) {
                int l=lane.get(j-1).h,r=lane.get(j).h;
                if(l==r) continue;
                double dt=.001*(r-l);
                double val=1/dt/(dt+.11*pow(x,.25))*(1-7e-5*pow(.15+abs(dt-.08),-4));
                int lo=lower(b,l),hi=lower(b,r);
                Arrays.fill(strain,lo,hi,val); Arrays.fill(delta[k],lo,hi,dt);
            }
            strain=smooth(b,strain,500,false);
            for(int i=0;i<N;i++) {
                double weight=1/delta[k][i];
                num[i]+=pow(max(strain[i],0),5)*weight; den[i]+=weight;
            }
        }
        for(int i=0;i<N;i++) num[i]=pow(num[i]/max(den[i],1e-9),.2);
        return num;
    }
    private double[] cross() {
        double[] base=new double[N],prev=new double[N];
        for(int k=0;k<=K;k++) {
            double coeff=CROSS[K][k];
            double[] fast=new double[N];
            int start=Integer.MIN_VALUE;
            for(Note n:seq) {
                if(n.k!=k-1 && n.k!=k) continue;
                int l=start; start=n.h;
                if(l==Integer.MIN_VALUE || l==start) continue;
                double d=.001*(start-l);
                int lo=lower(b,l),hi=lower(b,start);
                if(lo==hi) continue;
                int active=used[lo]|used[hi];
                boolean incomplete=k==0 || k==K || ((active>>(k-1))&3)!=3;
                double val=.16*pow(max(x,d),-2)*coeff*(incomplete?1-coeff:1);
                double fc=max(0,.4*pow(max(d,max(.06,.75*x)),-2)-80)*coeff;
                for(int i=lo;i<hi;i++) {base[i]+=val;fast[i]=fc;}
            }
            for(int i=0;i<N;i++) base[i]+=sqrt(prev[i]*fast[i]);
            prev=fast;
        }
        return smooth(b,base,500,false);
    }
    private double[] coordination() {
        double[] raw=new double[a.length];
        for(int j=0;j<a.length;j++) {
            int i=lower(b,a[j]),prior=-1;
            double factor=1;
            for(int k=0;k<K;k++) if((used[i]&(1<<k))!=0) {
                if(prior>=0) {
                    double u=delta[prior][i],v=delta[k][i],mx=max(u,v);
                    double d=abs(u-v)+.4*max(0,mx-.11);
                    if(d<.07) factor*=min(1,(d<.02?.75:.65+5*d)+.5*mx);
                }
                prior=k;
            }
            raw[j]=factor;
        }
        return smooth(a,raw,250,true);
    }
    // Integrate the sparse long-note occupancy at each head time.
    private double[] lnArea() {
        TreeMap<Integer,Double> diff=new TreeMap<>();
        for(Note n:tails) {
            diff.merge(min(n.h+60,n.t),1.3,Double::sum);
            diff.merge(min(n.h+120,n.t),1.-1.3,Double::sum);
            diff.merge(n.t,-1.,Double::sum);
        }
        double occupancy=0,area=0;
        int prev=heads[0];
        double[] result=new double[heads.length];
        for(int i=0;i<heads.length;i++) {
            while(!diff.isEmpty() && diff.firstKey()<=heads[i]) {
                Map.Entry<Integer,Double> e=diff.pollFirstEntry();
                area+=(e.getKey()-prev)*min(occupancy,2.5+.5*occupancy);
                prev=e.getKey(); occupancy+=e.getValue();
            }
            result[i]=area+(heads[i]-prev)*min(occupancy,2.5+.5*occupancy);
        }
        return result;
    }
    private double[] press(double[] anchor) {
        double[] raw=new double[N],ln=lnArea();
        double spike=1000*pow(.02*(4/x-24),.25);
        for(int j=1;j<heads.length;j++) {
            int l=heads[j-1],r=heads[j];
            int lo=lower(b,l),hi=lower(b,r);
            if(r==l) {
                if(l>=0) raw[lo]+=spike;
                continue;
            }
            double dt=.001*(r-l),bpm=7.5/dt;
            double booster=bpm>160 && bpm<360?1+1.7e-7*(bpm-160)*pow(bpm-360,2):1;
            if(daniel) {
                bpm=min(bpm,420);
                booster=1+.1/(1+exp(-.06*(bpm-175)))+
                    (bpm>=200 && bpm<=350?.3*(1-exp(-.02*(bpm-200))):0);
            }
            double gap=dt<2*x/3?dt-x/2:x/6;
            double inc=pow(.08/x*(1-24/x*gap*gap),.25)/dt*max(booster,1+.006*(ln[j]-ln[j-1]));
            for(int i=lo;i<hi;i++) raw[i]+=min(inc*anchor[i],max(inc,2*inc-10));
        }
        return smooth(b,raw,500,false);
    }
    private double[] releases() {
        tails.sort(Comparator.comparingInt(n->n.t));
        double[] raw=new double[N];
        double lastIntensity=0;
        int last=-1;
        for(Note n:tails) {
            List<Note> lane=lanes.get(n.k);
            int lo=0,hi=lane.size();
            while(lo<hi) {int mid=(lo+hi)>>>1;if(lane.get(mid).h<n.h) lo=mid+1;else hi=mid;}
            int next=lo+1<lane.size()?lane.get(lo+1).h:1000000000;
            double ih=.001*abs(n.t-n.h-80)/x,it=.001*abs(next-n.t-80)/x;
            double intensity=2/(2+exp(-5*(ih-.75))+exp(-5*(it-.75)));
            if(last>=0 && last<n.t) {
                double value=.08/sqrt(.001*(n.t-last))/x*(1+.8*(lastIntensity+intensity));
                Arrays.fill(raw,lower(b,last),lower(b,n.t),value);
            }
            lastIntensity=intensity;last=n.t;
        }
        return smooth(b,raw,500,false);
    }
    static final class Sample {
        final double strain,weight;
        Sample(double d,double w){strain=d;weight=w;}
    }
    private double compute(Chart c,double rate) {
        prepare(c,rate);
        if(T<=0 || N<2 || N>160000 || all.length>230000) return Double.NaN;
        double[] anchor=anchor(),j=jacks(),aa=coordination();
        delta=null;
        double[] cross=cross(),p=press(anchor),r=releases();
        Sample[] samples=new Sample[all.length];
        for(int i=0;i<all.length;i++) {
            int t=all[i],bin=max(0,lower(b,daniel?t+1:t)-1),q=b[bin];
            int count=lower(heads,q+500)-lower(heads,q-500);
            int count2=lower(hits,q+500)-lower(hits,q-500);
            int keys=max(Integer.bitCount(used[bin]),1);
            double A=interp(a,aa,t),J=interp(b,j,t),X=interp(b,cross,t);
            double P=interp(b,p,t),R=interp(b,r,t);
            double coord=pow(A,3./keys);
            double S=pow(.4*pow(coord*min(J,8+.85*J),1.5)+
                    .6*pow(pow(A,2./3)*(.8*P+R*35/(count+8)),1.5),2./3);
            double d=2.7*sqrt(S)*pow(coord*X/(X+S+1),1.5)+S*.27;
            double gap=(all[min(i+1,all.length-1)]-all[max(0,i-1)])/2.;
            samples[i]=new Sample(d,count2*gap);
        }
        Arrays.sort(samples,Comparator.comparingDouble(s->s.strain));
        double total=0,sum=0;
        for(Sample s:samples){total+=s.weight;sum+=pow(s.strain,5)*s.weight;}
        if(total<=0) return Double.NaN;
        double[] targets={.815,.825,.835,.845,.915,.925,.935,.945};
        double cumulative=0,sr=.55*pow(sum/total,.2);
        int idx=0;
        for(Sample s:samples) {
            cumulative+=s.weight;
            while(idx<targets.length && cumulative/total>=targets[idx]) {
                sr+=s.strain*(idx<4?.94*.2:.88*.25)/4;
                idx++;
            }
        }
        double totalNotes=seq.length;
        for(Note n:tails) totalNotes+=.5*min(n.t-n.h,1000)/200.;
        sr*=totalNotes/(totalNotes+60);
        return .975*(sr<=9?sr:9+(sr-9)/1.2);
    }
}
