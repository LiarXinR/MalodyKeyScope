package app.keyscope.rhythm;

import java.util.Arrays;

/** Cumulative Malody head judgements. Keep only counters and the last mutable row. */
final class LaneAcc {
    private final int[] points,count,pendingScore,pendingCount,miss,pendingMiss;
    static boolean supported(int n){return n>=4&&n<=18;}
    LaneAcc(){this(4);}
    LaneAcc(int keys){
        if(!supported(keys))throw new IllegalArgumentException();
        points=new int[keys];count=new int[keys];miss=new int[keys];
        pendingScore=new int[keys];pendingCount=new int[keys];pendingMiss=new int[keys];
    }
    int keys(){return count.length;}
    private int end;
    private int size;
    private boolean unsupported;
    int start(){return Math.max(0,end-1);}
    void reset(){
        end=size=0;unsupported=false;
        for(int[] v:new int[][]{points,count,pendingScore,pendingCount,miss,pendingMiss})Arrays.fill(v,0);
    }
    private static int num(String s,int at){return s.charAt(at)|(s.charAt(at+1)<<16);}
    boolean accept(String data){
        if(data==null||data.length()<11||data.charAt(0)!='K'||(data.length()-11)%12!=0){reset();return false;}
        int from=num(data,1),next=num(data,3),rows=num(data,5);
        if(from!=start()||rows<size||next<end||next>rows||rows>400000||next-from>128){reset();return false;}
        for(int k=0;k<keys();k++){
            points[k]-=pendingScore[k];count[k]-=pendingCount[k];
            miss[k]-=pendingMiss[k];
            pendingScore[k]=pendingCount[k]=pendingMiss[k]=0;
        }
        int prev=-1,prior=-1;
        for(int i=11;i<data.length();i+=12){
            int row=num(data,i),cell=num(data,i+2),lane=num(data,i+6),grade=num(data,i+10)&31;
            if(row<from||row>=next||row<prev||cell<0||row==prev&&cell<=prior){reset();return false;}
            prev=row;prior=cell;
            if(grade==0)continue;
            grade(lane,grade,row==next-1);
        }
        end=next;size=rows;
        return next==rows&&!unsupported;
    }
    void recorded(int lane,int grade){grade(lane,grade,false);}
    static int weight(int grade){return grade==2?100:grade==4?75:grade==8?40:grade==1?0:-1;}
    private void grade(int lane,int grade,boolean pending){
        int pointsForGrade=weight(grade);
        if(pointsForGrade<0||lane<0||lane>=keys()){unsupported=true;return;}
        points[lane]+=pointsForGrade;count[lane]++;
        if(grade==1){miss[lane]++;if(pending)pendingMiss[lane]++;}
        if(pending){pendingScore[lane]+=pointsForGrade;pendingCount[lane]++;}
    }
    boolean complete(int notes){return !unsupported&&notes>0&&total()==notes;}
    int total(){int n=0;for(int v:count)n+=v;return n;}
    double overall(){int n=0;for(int v:points)n+=v;return n/(double)total();}
    int[] snapshot(){
        int[] a=new int[keys()];
        for(int k=0;k<keys();k++)a[k]=count[k]==0?-1:(int)Math.round(points[k]*100./count[k]);
        return a;
    }

    // Snapshot belongs to the UI thread. Aggregate raw totals before rounding.
    static final class Stats {
        final int[] acc,miss;
        final int left,right,leftMiss,rightMiss;
        final boolean separateMiddle;
        final int low,high;
        Stats(int[] points,int[] count,int[] misses,int middle){
            int n=count.length,mid=n/2;
            separateMiddle=(n%2==1 && middle==0);
            acc=new int[n];miss=misses.clone();
            int lp=0,rp=0,lc=0,rc=0,lm=0,rm=0,min=10000,max=-1;
            for(int i=0;i<n;i++){
                acc[i]=percent(points[i],count[i]);
                if(count[i]>=8){min=Math.min(min,acc[i]);max=Math.max(max,acc[i]);}
                if(i<mid || (n%2==1 && i==mid && middle==1)){
                    lp+=points[i];lc+=count[i];lm+=miss[i];
                }else if(i>mid || n%2==0 || middle==2){
                    rp+=points[i];rc+=count[i];rm+=miss[i];
                }
            }
            left=percent(lp,lc);right=percent(rp,rc);leftMiss=lm;rightMiss=rm;
            low=max<0?0:Math.max(0,min-100);high=max<0?10000:Math.max(low+1,max);
        }
        private static int percent(int points,int count){
            return count==0?-1:(int)Math.round(points*100./count);
        }
        float height(int lane){
            return Math.max(0f,Math.min(1f,(acc[lane]-low)/(float)(high-low)));
        }
        boolean same(Stats b){
            return b!=null&&separateMiddle==b.separateMiddle&&left==b.left&&right==b.right&&leftMiss==b.leftMiss&&rightMiss==b.rightMiss
                &&low==b.low&&high==b.high&&Arrays.equals(acc,b.acc)&&Arrays.equals(miss,b.miss);
        }
    }
    Stats stats(int middle){return new Stats(points,count,miss,middle);}
}
