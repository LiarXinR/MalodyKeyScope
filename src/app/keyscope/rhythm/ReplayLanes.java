package app.keyscope.rhythm;

import java.io.IOException;
import java.util.Arrays;

/** One time index per lane, built off the UI thread. A seek costs one
 * binary search per lane, including when the player rewinds or restarts. */
final class ReplayLanes {
    private final int[][] times,scores,misses;
    private final int[] points,count,miss;
    private final int middle;
    private LaneAcc.Stats last;
    private int size;

    ReplayLanes(Replay record,int keys,int notes,int middle)throws IOException{
        if(!LaneAcc.supported(keys)||notes<=0||notes>1000000)throw new IOException("不支持的回放");
        this.middle=middle;
        int[] lengths=new int[keys];
        long[] events=new long[notes];
        record.visitTimedGrades((time,k,grade)->{
            int value=LaneAcc.weight(grade);
            if(size>=notes||k<0||k>=keys||value<0||time< -86400000||time>86400000)
                throw new IOException("回放判定异常");
            events[size++]=((long)time<<16)|(k<<8)|value;
            lengths[k]++;
        });
        if(size!=notes)throw new IOException("回放分轨记录不完整");
        Arrays.sort(events);
        times=new int[keys][];scores=new int[keys][];misses=new int[keys][];
        points=new int[keys];count=new int[keys];miss=new int[keys];
        for(int k=0;k<keys;k++){
            times[k]=new int[lengths[k]];
            scores[k]=new int[lengths[k]+1];misses[k]=new int[lengths[k]+1];
        }
        Arrays.fill(lengths,0);
        for(long event:events){
            int k=(int)(event>>8)&255,value=(int)event&255,i=lengths[k]++;
            times[k][i]=(int)(event>>16);
            scores[k][i+1]=scores[k][i]+value;
            misses[k][i+1]=misses[k][i]+(value==0?1:0);
        }
    }
    LaneAcc.Stats at(int position){
        boolean changed=last==null;
        for(int k=0;k<count.length;k++){
            int[] lane=times[k];
            int lo=0,hi=lane.length;
            while(lo<hi){
                int mid=(lo+hi)>>>1;
                if(lane[mid]<=position)lo=mid+1;else hi=mid;
            }
            if(lo==count[k])continue;
            changed=true;count[k]=lo;
            points[k]=scores[k][lo];miss[k]=misses[k][lo];
        }
        if(changed)last=new LaneAcc.Stats(points,count,miss,middle);
        return last;
    }
}
