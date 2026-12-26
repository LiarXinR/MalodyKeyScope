package app.keyscope.rhythm;

import java.util.*;
import java.nio.ByteBuffer;
import static java.lang.Math.*;

/** Toolkit's four-key Mixed post-processing. Keep the selected estimator's
 * star and derive the RC label from the fused numeric result. */
final class Mixed {
    private static boolean attempted,loaded;
    private static native float[] mina(int[] times,int[] masks,float rate,int keys);
    private static synchronized boolean available() {
        if(!attempted) {
            attempted=true;
            try {System.loadLibrary("mina");loaded=true;}
            catch(LinkageError | SecurityException ignored) {}
        }
        return loaded;
    }
    private static class Forest {
        static final ByteBuffer data=ByteBuffer.wrap(Base64.getDecoder().decode(String.join("",DanTrees.DATA)));
    }
    static double predict(float[] features) {return fixed(shiftedPrediction(features));}
    static double shiftedPrediction(float[] features) {
        ByteBuffer b=Forest.data.duplicate();
        float base=b.getFloat(),sum=0;
        while(b.hasRemaining()) {
            int count=b.get()&255,start=b.position(),i=start;
            while((b.get(i)&255)!=255) {
                float value=features[b.get(i)];
                i=start+7*(b.get(i+(value<=b.getFloat(i+3)?1:2))&255);
            }
            sum+=b.getFloat(i+3);
            b.position(start+count*7);
        }
        return max(1,min(20,base+sum))+1.;
    }
    static double fixed(double n) {
        if(!Double.isFinite(n)) return Double.NaN;
        return new java.math.BigDecimal(n).setScale(2,java.math.RoundingMode.HALF_UP).doubleValue();
    }
    static final class Rows {
        final int[] times,masks;
        int size;
        Rows(Chart c) {
            times=new int[c.notes];masks=new int[c.notes];
            ArrayList<Rework.Note> notes=new ArrayList<>(c.objects);
            notes.sort(Comparator.comparingInt(n->n.h));
            for(Rework.Note n:notes) {
                if(size==0 || times[size-1]!=n.h) times[size++]=n.h;
                masks[size-1]|=1<<n.k;
            }
        }
        float interlude(double rate) {
            if(size==0) return 0;
            double[] prev=new double[4],last=new double[4],strain=new double[4];
            Arrays.fill(prev,times[0]-1000000.);
            float[] values=new float[times.length];
            int count=0;
            double decayRate=(float)(log(.5)/1575.);
            for(int i=0;i<size;i++) {
                double t=times[i];
                for(int k=0;k<4;k++) if((masks[i]&(1<<k))!=0) {
                    double dj=(t-prev[k])/rate,dt=(t-prev[k^1])/rate;
                    double jack=min(230,(float)(15000/dj)),x=(float)(.02*dt);
                    double trill=max(0,(float)(300/x-300/pow(x,10)/10));
                    trill=(float)(trill*min(1,sqrt(max(0,log(dj/dt)/log(2)))));
                    double diff=(float)pow(pow(6*sqrt(trill),3)+pow(jack,3),1./3);
                    double delta=(t-last[k])/rate;
                    double decay=(float)exp(decayRate*min(200,delta));
                    double a=(float)(strain[k]*(delta>200?(float)exp(decayRate*(delta-200)):1));
                    double b=(float)(diff*diff*.01626f);
                    strain[k]=(float)(b-(b-a)*decay);
                    if(strain[k]>0) values[count++]=(float)strain[k];
                    last[k]=t;
                }
                for(int k=0;k<4;k++) if((masks[i]&(1<<k))!=0) prev[k]=t;
            }
            Arrays.sort(values,0,count);
            double weight=0,total=0;
            for(int i=0;i<count;i++){
                double w=(float)(.002+pow(max(0,(i+2500.-count)/2500.),4));
                weight+=w;total+=values[i]*w;
            }
            return count==0?0:(float)(pow(total/weight,.6f)*.4056f);
        }
    }
    static double correction(double seconds,float[] m,double value) {
        if(seconds<=300 || m==null || !Double.isFinite(value)) return 0;
        double jack=max(m[5],m[6]),stream=max(m[1],m[2]),tech=m[7],endurance=.7*m[4]+.3*m[3];
        double total=jack+stream+tech+endurance;
        if(total<=1 || max(max(jack,stream),max(tech,endurance))/total>=.45) return 0;
        return min(.5,.4*log1p((seconds-300)/60))*Azusa.gate((16-value)/6);
    }
    static float[] ratings(Rows rows,double rate,int keys) {
        if(rows.size<2 || keys<4 || keys>10 || (rows.times[rows.size-1]-rows.times[0])/rate>3600000 || !available())
            return null;
        try {return mina(Arrays.copyOf(rows.times,rows.size),Arrays.copyOf(rows.masks,rows.size),(float)rate,keys);}
        catch(LinkageError e){loaded=false;return null;}
    }
    final double seconds,comp,compRaw;
    final float[] msd;
    Mixed(Chart c,double rate,double sunny) {
        this(c,rate,sunny,false);
    }
    Mixed(Chart c,double rate,double sunny,boolean forceCompanella) {
        this(new Rows(c),rate,sunny,forceCompanella,c.keys,null);
    }
    Mixed(Rows rows,double rate,double sunny,boolean forceCompanella,int keys,float[] existing) {
        seconds=(rows.times[rows.size-1]-rows.times[0])/1000.;
        float[] m=msd=existing!=null?existing:ratings(rows,rate,keys);
        if(keys!=4 || m==null || (sunny>=9 && !forceCompanella)) {comp=compRaw=Double.NaN;return;}
        float[] v=Arrays.copyOf(m,10);
        v[8]=rows.interlude(rate);v[9]=(float)sunny;
        compRaw=shiftedPrediction(v);
        comp=fixed(compRaw);
    }
    double adjust(double value){return value-correction(seconds,msd,value);}
    String rc(double azusa,boolean mix) {
        if(!Double.isFinite(comp)) return Azusa.rank(azusa);
        double az=fixed(azusa);
        if(az<11) return Azusa.rank(fixed(.5*az+.5*comp));
        return Azusa.rank(mix?comp:azusa);
    }
}
