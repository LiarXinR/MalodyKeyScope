package app.keyscope.rhythm;

import java.util.Map;

/** Port of Toolkit's core windows and the basic_patterns.py interval unions.
 * Only subtypes that can extend the parent window affect these four measures. */
final class Patterns {
    static final String[] NAMES={"Jack","Tech","Speed","Stream"};
    final int[] time,mask,delta,jacks,count,until=new int[4];
    final double[] sum=new double[4];
    final int n,duration,keys;
    Patterns(Chart c) {
        duration=c.last-c.first; keys=c.keys; n=c.rows.size();
        time=new int[n]; mask=new int[n]; delta=new int[n]; jacks=new int[n]; count=new int[n];
        int i=0, prev=0;
        for(Map.Entry<Integer,Integer> row:c.rows.entrySet()) {
            time[i]=row.getKey()-c.first;
            mask[i]=row.getValue();
            count[i]=Integer.bitCount(mask[i]);
            jacks[i]=Integer.bitCount(prev&mask[i]);
            if(i>0) delta[i]=4*(time[i]-time[i-1]);
            if(mask[i]!=0) prev=mask[i];
            i++;
        }
    }
    static void measure(Chart c) {
        if(c.last==c.first) return;
        Patterns p=new Patterns(c);
        for(int i=1;i<p.n;i++) p.match(i);
        for(int i=0;i<4;i++) c.coverage[i]=p.sum[i]/p.duration;
    }
    void add(int family,int from,int to) {
        to=Math.min(duration,to);
        sum[family]+=Math.max(0,to-Math.max(from,until[family]));
        until[family]=Math.max(to,until[family]);
    }
    void window(int type,int i,int len) {
        int to=i+len<n?time[i+len]:duration;
        if(type==0) to=Math.max(to,time[i]+delta[i]/2);
        add(type,time[i],to);
        int total=0;
        for(int k=i;k<i+len;k++) total+=delta[k];
        for(int k=i;k<i+len;k++) if(Math.abs(delta[k]-total/(double)len)>=5) {
            add(1,time[i],to);
            break;
        }
    }
    void match(int i) {
        if(jacks[i]>1 && delta[i]<2000) {
            boolean subtype=false;
            if(i+4<n && jacks[i+1]>0 && jacks[i+2]>0 && jacks[i+3]>0 && jacks[i+4]>0
                    && (mask[i]&mask[i+1]&mask[i+2]&mask[i+3]&mask[i+4])!=0) {
                window(0,i,5); subtype=true;
            }
            if(keys==4 && i+3<n && count[i]==4 && jacks[i+2]==0 && jacks[i+3]==0) {
                window(0,i,4); subtype=true;
            }
            if(keys==4 && i+2<n && jacks[i+1]==1 && jacks[i+2]==1
                    && (mask[i]&mask[i+1]&mask[i+2])==0) {
                window(0,i,3); subtype=true;
            }
            if(i+1<n && (jacks[i+1]==0 || (count[i]>2 && count[i+1]>1
                    && (count[i+1]<count[i] || jacks[i+1]<count[i+1])))) {
                window(0,i,2); subtype=true;
            }
            if(!subtype) window(0,i,1);
        }
        if(i+3>=n || (jacks[i]|jacks[i+1]|jacks[i+2]|jacks[i+3])!=0) return;
        if(count[i]>1 && (count[i+1]>1 || count[i+2]>1 || count[i+3]>1)) window(3,i,4);
        if(i+4<n && jacks[i+4]==0 && mask[i]!=mask[i+4] &&
            count[i]==1 && count[i+1]==1 && count[i+2]==1 && count[i+3]==1 && count[i+4]==1)
            window(2,i,5);
    }
}
