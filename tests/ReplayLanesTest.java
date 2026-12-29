package app.keyscope.rhythm;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/** Pass complete local .mrv samples. No replay data is stored with this test. */
public class ReplayLanesTest {
    public static void main(String[] args)throws Exception{
        for(String sample:args){
            Replay replay=new Replay(Files.readAllBytes(Path.of(sample)));
            ArrayList<int[]> hits=new ArrayList<>();
            replay.visitTimedGrades((time,lane,grade)->hits.add(new int[]{time,lane,grade}));
            assert !hits.isEmpty();
            int keys=Math.max(4,1+hits.stream().mapToInt(e->e[1]).max().getAsInt());
            int end=hits.stream().mapToInt(e->e[0]).max().getAsInt();
            for(int middle=0;middle<3;middle++){
                ReplayLanes index=new ReplayLanes(replay,keys,hits.size(),middle);
                for(int time:new int[]{-86400000,hits.get(0)[0],end/2,end,end/3,0,end}){
                    LaneAcc expected=new LaneAcc(keys);
                    for(int[] e:hits)if(e[0]<=time)expected.recorded(e[1],e[2]);
                    assert index.at(time).same(expected.stats(middle));
                    assert index.at(time)==index.at(time);
                }
                LaneAcc totals=new LaneAcc(keys);
                replay.visitGrades(totals::recorded);
                assert index.at(end).same(totals.stats(middle));
                try{
                    new ReplayLanes(replay,keys,hits.size()+1,middle);
                    throw new AssertionError("accepted incomplete grades");
                }catch(IOException expected){}
            }
        }
        System.out.println("PASS replay lane tests for "+args.length+" samples");
    }
}
