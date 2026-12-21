package app.keyscope.rhythm;

import java.util.*;
import static java.lang.Math.*;

/** 4K RC estimator from Toolkit estimator/azusa.py. No external ETT inputs. */
final class Azusa {
    private static final double[] DAN={6.562,6.957,7.459,7.939,9.095,9.473,10.162,10.782};
    private static final String[] GREEK={"Alpha","Beta","Gamma","Delta","Epsilon","Emik Zeta","Thaumiel Eta","CloverWisp Theta","Iota","Kappa"};
    private static final String[] TIERS={"low","mid/low","mid","mid/high","high"};
    private static final double[] WINDOW={140,280,560,980},WEIGHT={.34,.3,.22,.14};
    private static final double[][] QUANTILE_WEIGHT={
        {.26,.22,.10,.10,.10},{.06,.04,.02,.02,.02},{.18,.16,.08,.06,.08},
        {.10,.08,.04,.04,.04},{.16,.13,.06,.06,.06}
    };
    static double clamp(double x,double low,double high){return max(low,min(high,x));}
    static double gate(double x){return clamp(x,0,1);}
    static double pos(double x){return max(x,0);}
    static double round2(double x){return rint(x*100)/100;}
    static double q(double[] sorted,double p) {
        if(sorted.length==0) return 0;
        double idx=(sorted.length-1)*p;
        int l=(int)idx;
        return sorted[l]+(sorted[min(l+1,sorted.length-1)]-sorted[l])*(idx-l);
    }
    static double map(double v,double[][] table) {
        int y=table[0].length-1;
        if(v<=table[0][0]) return table[0][y];
        for(int i=0;i<table.length;i++) {
            double[] point=table[i];
            if(v<=point[y-1] || i+1==table.length) return point[y];
            double[] next=table[i+1];
            if(v<next[0]) return point[y]+(v-point[y-1])/(next[0]-point[y-1])*(next[y]-point[y]);
        }
        return v;
    }
    static String rank(double x) {
        if(!Double.isFinite(x)) return "";
        int step=(int)round(clamp(x,-2.4,20.4)*5);
        int base=Math.floorDiv(step+2,5);
        return (base<=0?"Intro "+(base+3):base<=10?"Reform "+base:GREEK[base-11])+" "+TIERS[step-5*base+2];
    }
    static double danNumeric(double star) {
        for(int i=0;i<DAN.length;i++) {
            double lower=i==0?1.5*DAN[0]-.5*DAN[1]:(DAN[i-1]+DAN[i])*.5;
            double upper=i==7?1.5*DAN[7]-.5*DAN[6]:(DAN[i]+DAN[i+1])*.5;
            if(star>=lower && star<upper) return round2(11+i+(star-lower)/(upper-lower));
        }
        return Double.NaN;
    }
    static double danFallback(double star) {
        return round2(star>=6.56?11+clamp((star-6.56)/.58,0,9.99):-2+13*pow(gate(star/6.56),1.72));
    }
    static String danRank(double star) {
        double value=danNumeric(star);
        if(!Double.isFinite(value)) return star<6.5?"< Alpha Low":"> CloverWisp Theta High";
        return GREEK[min(7,(int)value-11)]+" "+(value%1<1./3?"Low":value%1<2./3?"Mid":"High");
    }
    static double numeric(Chart chart,double rate,double sunnyStar,double danielStar) {
        if(chart.keys!=4 || chart.notes<80 || chart.holds>.18*chart.notes) return Double.NaN;
        Rework.Note[] notes=chart.objects.toArray(new Rework.Note[0]);
        Arrays.sort(notes,Comparator.comparingInt((Rework.Note n)->n.h).thenComparingInt(n->n.k));
        int n=notes.length,lo=0,hi=0,end=0,chords=0,previous=0;
        double[] times=new double[n],jack=new double[n],lane={-1e9,-1e9,-1e9,-1e9},hand={-1e9,-1e9};
        int[] count=new int[4];
        double[][] series=new double[5][n],states=new double[5][4];
        double[] inputs=new double[5];
        double d250=0,d500=0,scale=1/rate;
        for(int i=0;i<n;i++) times[i]=notes[i].h*scale;
        int row=1;
        for(int i=0;i<n;i++) {
            double t=times[i];
            int c=notes[i].k;
            if(i==end) {
                end++;
                while(end<n && times[end]-t<=2*scale) end++;
                row=end-i;
            }
            count[c]++;
            if(row>1) chords++;
            double da=t-(i>0?times[i-1]:-1e9);
            while(t-times[lo]>250) lo++;
            while(t-times[hi]>500) hi++;
            double v250=(i-lo+1)*4,v500=(i-hi+1)*2;
            d250+=pow(v250,1.18);d500+=pow(v500,1.12);
            double j=jack[i]=pow(190/(t-lane[c]+35),1.16);
            double stream=pow(170/(da+30),1.07),hs=pow(185/(t-hand[c/2]+42),1.08);
            double rc=abs(log(clamp(max(da,1)/max(t-(i>=2?times[i-2]:-1e9),1),.2,5))/log(2));
            double ch=pow(row,1.22)-1;
            inputs[0]=.60*stream+.30*hs+.10*j;
            inputs[1]=.48*v500/11+.27*v250/15+.25*stream;
            inputs[2]=ch*(1+.10*min(1.5,stream));
            inputs[3]=.45*rc+.10*abs(c-previous)+.25*(row>1?1+.3*(row-1):0);
            inputs[4]=j*(1+.15*ch);
            for(int w=0;w<4;w++) {
                double decay=i==0?1:exp(-da/WINDOW[w]);
                for(int k=0;k<5;k++) {
                    states[k][w]=states[k][w]*decay+inputs[k];
                    series[k][i]+=states[k][w]*WEIGHT[w];
                }
            }
            lane[c]=hand[c/2]=t;previous=c;
        }
        double peak=0,sustain=0,mid=0;
        int tail=max(8,(int)(n*.04));
        for(int k=0;k<5;k++) {
            double[] v=series[k];Arrays.sort(v);
            double sum=0;
            for(int i=n-tail;i<n;i++) sum+=v[i];
            peak+=QUANTILE_WEIGHT[0][k]*q(v,.97)+QUANTILE_WEIGHT[1][k]*q(v,.9);
            sustain+=QUANTILE_WEIGHT[2][k]*q(v,.75)+QUANTILE_WEIGHT[3][k]*sum/tail;
            mid+=QUANTILE_WEIGHT[4][k]*q(v,.5);
        }
        double density=.14*log1p(pow(d250/n,1/1.18))+.22*log1p(pow(d500/n,1/1.12));
        double raw=.52*peak+.26*sustain+.10*density+.08*mid+.04*min(3.5,pow(n/600.,.22));
        Arrays.sort(jack);Arrays.sort(count);
        double ai=(count[3]/(double)n-.25)/.75,cr=chords/(double)n,jq=q(jack,.95);
        double bonus=min(2.2,2.5*gate((cr-.4)*3.5)*gate((jq-1.25)*2.8)*gate(1-ai*8));
        double nps=n/max(1,(times[n-1]-times[0])/1000);
        double p=clamp(.82+.43*raw+bonus+clamp((nps-9)*.04,0,.35)*gate((19-nps)*.25),-2,20);
        double s=round2(clamp(2.85+1.33*sunnyStar,-2,20)),d=danNumeric(danielStar);
        if(!Double.isFinite(d)) {
            d=danFallback(danielStar);
            if(max(max(s,p),d)<14) d*=gate(rate<1?(1-rate)*.43:(rate-1)*.35);
        }
        if(!Double.isFinite(d+s)) return Double.NaN;
        double low=gate((9.61-d)/4.94),high=1-low;
        double lb=-8.317+1.536*s+.011*p+.049*d+low*(.442*pos(s-9.84)+.016*pos(p-10.4)+.235*pow(pos(7.935-s),2));
        double hb=.809*d+.057*p+.165*s+.183+gate((d-14.83)/2.667)*(-.154*pos(p-d)+.081*pos(s-d))
                +min(.25,.20*pos(jq-2.08)*pos(.24-cr)*pos(ai-.10));
        double value=lb*low+(hb+.257*pos(9.889-d))*high;
        double x=low*map(value,Calibration.LOW)+high*map(value,Calibration.HIGH);
        double ds=d-s,sp=s-p;
        double residual=4.335282-.170459*x-1.622303*pos(11-x)+1.328125*pos(12.5-x)-.042829*pos(14-x)
                -.834997*high+3.060352*high*pos(11-x)-1.744638*high*pos(12.5-x)+.409922*ds
                +.041072*sp-.388231*high*ds-.170185*high*sp+3.466868*ai-1.743778*cr-.094758*jq
                +2.626366*ai*jq+1.836357*cr*jq-2.612648*high*ai-2.493596*high*cr;
        x=map(clamp(x+clamp(residual,-1.2,1.2),-2,20),Calibration.KNOTS);
        double gt=gate(min(x-10,17.5-x)/1.5);
        double cd=x<11.5?.10:x<12.5?.20:x<16?.40:.28;
        double cs=x<11.5?.06:x<12.5?.13:x<16?.25:.17;
        return clamp(x+clamp((cd*(d-x)+cs*(s-x))*gt,-1.2,1.2),-2,20);
    }
}
