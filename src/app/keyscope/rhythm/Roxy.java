package app.keyscope.rhythm;

import java.util.*;
import static java.lang.Math.*;
import static app.keyscope.rhythm.Azusa.*;
import static app.keyscope.rhythm.RoxyData.*;

/** Toolkit estimator/roxy.py, 4K RC, default OD handling and no ETT input. */
final class Roxy {
    private static double fixed(double x,int places) {
        if(!Double.isFinite(x)) return Double.NaN;
        return new java.math.BigDecimal(x).setScale(places,java.math.RoundingMode.HALF_UP).doubleValue();
    }
    private static final double[] WEIGHTS={.22,.18,.16,.16,.12,.11,.05};
    private static final double[] BURST={220,260,300,260,450,1200,30000};
    private static final double[] SUSTAIN={1600,2200,1800,2400,3200,10000,120000};
    private static final double[] MIX={.78,.80,.88,.82,.70,.58,.35};
    private final double[] features=new double[111];
    private double duration,breaks,breakDensity,nps,chord,three,overlap,rotation,q10,fast,anchor,imbalance,bias,gap;
    private double rawAgg,logRaw,pre,raw,structural;
    private int rows,taps;
    double value=Double.NaN,azusa;
    boolean inScope(){return value>=11 && value<17;}
    boolean preferAzusa(double other) {
        double diff=azusa-value;
        boolean screen=bias<=.006 && diff>=.25 || anchor>=.72 && diff<=-.55 || value>=11 && azusa<11;
        return screen && (bias<=.003 && other-value>=.4 || anchor>=.78 && other-value<=-.7 || value>=11 && other<11);
    }
    static Roxy evaluate(Chart chart,double speed) {
        return evaluate(chart,speed,null);
    }
    static Roxy evaluate(Chart chart,double speed,Mixed correction) {
        Roxy model=new Roxy();
        if(chart.keys!=4 || chart.holds>.18*chart.notes || chart.notes-chart.holds<80) return model;
        // Canonicalize the timestamps before every branch, including references.
        Chart ref=new Chart();
        ref.keys=4;ref.od=9;ref.notes=chart.notes;ref.holds=chart.holds;
        double start=chart.objects.get(0).h/speed;
        int[] times=new int[ref.notes-ref.holds],masks=new int[times.length],rowTimes=new int[times.length];
        for(Rework.Note n:chart.objects) {
            int t=(int)floor(n.h/speed-start+1000);
            int end=!n.hold?-1:(int)floor(n.t/speed-start+1000);
            ref.objects.add(new Rework.Note(n.k,t,end,n.hold));
        }
        ref.objects.sort(Comparator.comparingInt((Rework.Note n)->n.h).thenComparingInt(n->n.k));
        int k=0,r=0;
        for(Rework.Note n:ref.objects) {
            if(n.hold) continue;
            if(k>=times.length) return model;
            times[k++]=n.h;
            if(r==0 || n.h-rowTimes[r-1]>2) rowTimes[r++]=n.h;
            masks[r-1]|=1<<n.k;
        }
        if(r<2 || k!=times.length) return model;
        model.rows=r;model.taps=k;
        model.curve(rowTimes,masks,times);
        model.structure();
        double sunny=ref.rework(1),daniel=ref.daniel(1);
        if(!Double.isFinite(sunny+daniel)) return model;
        double refAzusa=numeric(ref,1,sunny,daniel);
        model.azusa=fixed(correction==null?refAzusa:correction.adjust(refAzusa),2);
        model.value=model.predict(danNumeric(daniel));
        if(correction!=null) model.value=correction.adjust(model.value);
        return model;
    }
    private static double g(double x,double lo,double hi){return gate((x-lo)/(hi-lo));}
    private static double inv(double x,double lo,double hi){return 1-g(x,lo,hi);}
    private static double strain(double dt,double base,double offset,double p){return min(8,pow(base/max(16,dt+offset),p));}
    private static double entropy(int[] counts,int total,int bits) {
        if(total==0) return 0;
        double sum=0;
        for(int count:counts) if(count>0) {
            double p=(double)count/total;
            sum-=p*log(p);
        }
        return gate(sum/(bits*log(2)));
    }
    private void curve(int[] time,int[] mask,int[] tapsAt) {
        double active=0;
        for(int i=1;i<rows;i++) {
            int dt=time[i]-time[i-1];
            active+=min(1000,dt);
            if(dt>1000) breaks++;
        }
        duration=active/1000;
        breakDensity=breaks/max(duration/60,1);
        nps=taps/max(duration,1);
        double course=g(duration,90,300)*(1-.25*g(breakDensity,.006,.018));
        double[][] streams=new double[7][rows];
        double[] burst=new double[7],sustain=new double[7],input=new double[7];
        double[] local=new double[rows],section=new double[rows],handTimes=new double[rows*2],handState=new double[2];
        int[] columnCount=new int[4],lane=new int[4],hand=new int[2],prevHand=new int[2];
        int[] masks=new int[16],trans=new int[256];
        int from=0,to=0,one=0,four=0,lastMask=0,handEvents=0,same=0,sec=-1,lastSection=-1;
        double previous=1000,ema=0;
        for(int i=0;i<rows;i++) {
            int t=time[i],m=mask[i],size=Integer.bitCount(m);
            double dt=i==0?1000:t-time[i-1];
            if(size>=2) chord++;
            if(size>=3) three++;
            double handIn=0,handMax=0,handSum=0,events=0,shared=0;
            for(int h=0;h<2;h++) {
                int hm=m&(h==0?3:12);
                if(hm==0) {handState[h]*=exp(-dt/8000);continue;}
                double delta=1000,rot=0;
                if(prevHand[h]!=0) {
                    handTimes[handEvents++]=delta=t-hand[h];
                    if((hm&prevHand[h])==0) {rot=1;rotation++;} else shared+=.5;
                }
                double rate=strain(delta,180,40,1.08);
                handState[h]=handState[h]*exp(-delta/8000)+rate;
                handMax=max(handMax,rate);handSum+=rate;events++;
                handIn=max(handIn,.70*strain(delta,180,38,1.10)+.30*rot*strain(delta,205,45,1.05));
                hand[h]=t;prevHand[h]=hm;
            }
            overlap+=shared;
            double jack=0,anchorRow=0;
            for(int c=0;c<4;c++) if((m&(1<<c))!=0) {
                if(columnCount[c]++>0) {
                    double delta=t-lane[c];same++;
                    anchorRow=max(anchorRow,inv(delta,220,260));
                    fast+=inv(delta,120,150);
                    jack=max(jack,strain(delta,185,35,1.18));
                }
                lane[c]=t;
            }
            anchor+=anchorRow;
            masks[m]++;
            if(i>0) trans[(lastMask<<4)|m]++;
            while(time[from]<t-750) {
                masks[mask[from]]--;
                if(from>0) trans[(mask[from-1]<<4)|mask[from]]--;
                from++;
            }
            while(to<taps && tapsAt[to]<=t) to++;
            while(tapsAt[one]<=t-1000) one++;
            while(tapsAt[four]<=t-4000) four++;
            double chordSize=(size-1)/3.;
            double rhythm=min(2,abs(log((dt+24)/(previous+24))/log(2)))/2;
            input[0]=.55*strain(dt,155,30,1.06)+.30*handMax+.15*handSum/events;
            input[1]=handIn;
            input[2]=jack*(1+.2*chordSize+.15*anchorRow);
            input[3]=chordSize*(.55*input[2]+.30*shared+.15*handIn);
            input[4]=.32*rhythm+.24*entropy(masks,i-from+1,4)+.24*entropy(trans,i-max(1,from)+1,8)+(m==lastMask?0:.2);
            input[5]=(.40*log1p(to-one)+.35*log1p((to-four)/4.))/log(24)+.25*max(handState[0],handState[1]);
            input[6]=input[5]*course;
            for(int j=0;j<7;j++) {
                burst[j]=burst[j]*exp(-dt/BURST[j])+input[j];
                sustain[j]=sustain[j]*exp(-dt/SUSTAIN[j])+input[j];
                streams[j][i]=MIX[j]*burst[j]+(1-MIX[j])*sustain[j];
                local[i]+=WEIGHTS[j]*streams[j][i];
            }
            int bucket=(t-time[0])/400;
            if(bucket!=lastSection) {sec++;lastSection=bucket;}
            ema=i==0?local[i]:ema+.15*(local[i]-ema);
            section[sec]=max(section[sec],ema);
            previous=dt;lastMask=m;
        }
        double weighted=0;
        for(int i=0;i<7;i++) weighted+=WEIGHTS[i]*summary(streams[i],40+7*i);
        Arrays.sort(section,0,sec+1);
        double total=0,w=1,den=0;
        for(int j=sec;j>=0;j--){total+=section[j]*w;den+=w;w*=.9;}
        rawAgg=.80*weighted+.20*total/den;
        Arrays.sort(local);
        double q97=q(local,.97);
        gap=gate((q97-q(local,.75))/max(1e-6,q97));
        double left=columnCount[0]+columnCount[1],right=columnCount[2]+columnCount[3];
        bias=abs(left-right)/max(left,right);
        Arrays.sort(columnCount);
        imbalance=(columnCount[3]-columnCount[0])/(double)taps;
        chord/=rows;three/=rows;anchor/=rows;overlap/=rows;
        rotation/=max(1,handEvents);fast/=max(1,same);
        Arrays.sort(handTimes,0,handEvents);
        q10=q(Arrays.copyOf(handTimes,handEvents),.1);
    }
    private double summary(double[] v,int offset) {
        Arrays.sort(v);
        int count=(int)ceil(rows*.04);
        double tail=0,pm=0;
        for(int j=0;j<rows;j++) {
            pm+=pow(v[j],2.4);
            if(j>=rows-count) tail+=v[j];
        }
        pm=pow(pm/rows,1./2.4);tail/=count;
        double total=.30*q(v,.97)+.22*q(v,.90)+.18*tail+.15*q(v,.75)+.10*pm+.05*q(v,.50);
        put(offset,total,q(v,.97),q(v,.90),q(v,.75),q(v,.50),tail,pm);
        return total;
    }
    private void put(int index,double... args) {
        for(double f:args) features[index++]=f;
    }
    private void structure() {
        logRaw=log1p(rawAgg);
        pre=clamp(-2+(logRaw-3.9947)*22/(7.5454-3.9947),-2.5,21);
        put(30,
            .75*g(chord,.48,.68)*g(overlap,.75,1.25)*inv(nps,19,23)*inv(imbalance,.06,.12),
            .65*g(rotation,.68,.86)*inv(q10,100,130)*inv(chord,.25,.42)*inv(overlap,.65,.95),
            -.55*g(chord,.78,.90)*g(three,.18,.38)*inv(fast,.55,.75),
            -.70*g(duration,240,480)*g(breakDensity,.006,.018)*g(gap,.35,.75)*inv(nps,12,18),
            .30*g(duration,240,600)*inv(breakDensity,.004,.012)*inv(gap,.15,.45)*g(nps,15,21),
            .35*g(chord,.35,.52)*g(rotation,.62,.80)*inv(q10,90,125),
            -.25*g(chord,.58,.75)*inv(rotation,.45,.62),
            .30*g(anchor,.18,.38)*g(fast,.25,.55)*inv(chord,.65,.85),
            .25*g(bias,.25,.55)*g(nps,12,20));
        double sum=0;
        for(int i=30;i<39;i++) sum+=features[i];
        features[39]=clamp(sum,-1.25,1.25);
        raw=pre+features[39];
        structural=round2(map(raw,KNOTS));
        put(25,logRaw,rawAgg,pre,raw,structural);
        put(89,duration,breaks,breakDensity,nps,chord,three,overlap,rotation,q10,fast,anchor,imbalance,bias,gap,rows,taps);
        put(105,log1p(nps),log1p(duration),chord*fast,chord*overlap,rotation/(q10+1),breakDensity*gap);
    }
    private double predict(double daniel) {
        if(!Double.isFinite(azusa)) return Double.NaN;
        if(azusa>=16.8 && !Double.isFinite(daniel)) daniel=max(structural,azusa-.10);
        boolean hasDaniel=Double.isFinite(daniel);
        // The trained model masks Sunny, filling missing predictions with
        // the upper median of the remaining rounded reference values.
        double a=floor(azusa+.5),r=floor(structural+.5);
        double d=hasDaniel?floor(daniel+.5):max(a,r);
        double[] ordered={a,d,r};Arrays.sort(ordered);
        double s=ordered[1];
        put(0,a,1,s,0,d,hasDaniel?1:0,r,1,ordered[0],ordered[2],(a+d+r+s)/4,s,ordered[2]-ordered[0],
            a-d,abs(a-d),a-s,abs(a-s),a-r,abs(a-r),d-s,abs(d-s),d-r,abs(d-r),s-r,abs(s-r));
        double base=BETA[0];
        for(int i=0;i<features.length;i++) {
            double x=i>=25 && i<105?fixed(features[i],4):features[i];
            double z=(x-MEAN[i])/(SCALE[i]==0?1:SCALE[i]);
            if(i==30) {double off=abs(MEAN[i]/SCALE[i]);z=clamp(z,-off,off);}
            base+=BETA[i+1]*z;
        }
        base=clamp(base,-2,30);
        double diff=structural-.15-base;
        if(diff>0 && diff<=.35) base+=diff*g(structural,12.25,14);
        if(azusa>=17 && nps>=25 && chord>=.70 && q10<=95) {
            double p=.20*g(nps,27,38)+.14*g(chord,.78,.92)+.10*g(three,.45,.72)
                    +.20*g(features[54],17.5,21.8)+.16*g(features[61],12.4,15.6)
                    +.14*inv(q10,70,110)+.06*g(duration,50,100);
            double pressure=g(p,.22,.46);
            double activation=gate(pressure*g(azusa,17,18)+(hasDaniel?.5:1)*g(p,.25,.4)*g(azusa,17.5,18.2));
            if(activation>0) {
                double confidence=pressure*g(azusa,17,20);
                double ref=azusa-.45+.25*confidence;
                double target=16.65+1.55*confidence+.35*g(raw,6,17)+.25*g(nps,35,45);
                base=max(base,clamp(target+pos(ref-target)*activation,16.8,min(18.65,azusa+.30)));
            }
        }
        double ag=azusa-base,dg=hasDaniel?daniel-base:0,sg=structural-base;
        double[] gaps={ag,dg,sg,abs(ag),abs(dg),ag*chord,ag*rotation,ag/(q10+1),dg*chord,sg*g(nps,12,24)};
        double correction=GAP_BETA[0];
        for(int i=0;i<gaps.length;i++) correction+=GAP_BETA[i+1]*(gaps[i]-GAP_MEAN[i])/GAP_SCALE[i];
        base=clamp(base+.33*clamp(correction,-.30,.30),-2,30);
        base=fixed(clamp(base+.05*g(azusa-base,.35,.95),-2,30),2);
        return fixed(base+.4*(azusa-base),2);
    }
}
