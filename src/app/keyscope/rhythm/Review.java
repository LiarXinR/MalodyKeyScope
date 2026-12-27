package app.keyscope.rhythm;

import java.util.*;
import java.io.IOException;

/** Activity-owned LRU. A and B stay pinned while older unselected entries are evicted. */
final class Review {
    static final int LIMIT=8;
    String host="";
    private final LinkedHashMap<String,ReplayStore.Analysis> items=new LinkedHashMap<>(16,.75f,true);
    ReplayStore.Analysis a,b;
    int note;
    List<ReplayStore.Analysis> recent() {
        List<ReplayStore.Analysis> list=new ArrayList<>(items.values());
        Collections.reverse(list);
        return list;
    }
    int size(){return items.size();}
    ReplayStore.Analysis get(String id){return items.get(id);}
    Chart matchingChart(Replay manual) {
        for(ReplayStore.Analysis row:recent())
            if(manual.md5!=null && manual.md5.equalsIgnoreCase(row.r.md5)) return row.c;
        return null;
    }
    boolean contains(String id){return items.containsKey(id);}
    void clear(){a=b=null;items.clear();note=0;}
    void select(ReplayStore.Analysis item,boolean compare) throws IOException {
        String id=item.r.identity();
        ReplayStore.Analysis saved=items.get(id);
        if(saved!=null) item=saved;
        if(compare) {
            if(!sameChart(a,item)) throw new IOException("请选择与当前成绩完全相同的谱面和难度");
            if(item==a) throw new IOException("请选择另一条成绩进行对比");
            b=item;
        } else {
            if(item==b) b=a;
            if(!sameChart(item,b)) b=null;
            if(a!=item) note=0;
            a=item;
        }
        items.put(id,item);
        long bytes=0;
        for(ReplayStore.Analysis row:items.values()) bytes+=weight(row);
        Iterator<ReplayStore.Analysis> it=items.values().iterator();
        while((items.size()>LIMIT || bytes>32L*1024*1024) && it.hasNext()) {
            ReplayStore.Analysis row=it.next();
            if(row==a || row==b) continue;
            it.remove();bytes-=weight(row);
        }
    }
    private static long weight(ReplayStore.Analysis row) {
        return 32768L+row.r.bytes()+40L*row.r.actions.size()+100L*row.c.notes;
    }
    static boolean sameChart(ReplayStore.Analysis a, ReplayStore.Analysis b) {
        return a!=null && b!=null && a.r.md5!=null && a.r.md5.equalsIgnoreCase(b.r.md5) &&
            a.c.notes==b.c.notes;
    }
    static boolean aligned(ReplayStore.Analysis a, ReplayStore.Analysis b) {
        return sameChart(a,b) && !a.r.transformed() && !b.r.transformed();
    }
    static final class Changes {
        int better,worse,recovered,lost;
        private final byte[] current,reference;
        Changes(byte[] current,byte[] reference) {
            if(current.length!=reference.length) throw new IllegalArgumentException();
            this.current=current;this.reference=reference;
            for(int i=0;i<current.length;i++) {
                if(current[i]<reference[i]) {better++;if(reference[i]==5) recovered++;}
                if(current[i]>reference[i]) {worse++;if(current[i]==5) lost++;}
            }
        }
        int next(int index,boolean improved) {
            for(int step=1;step<=current.length;step++) {
                int i=(index+step)%current.length;
                if(improved?current[i]<reference[i]:current[i]>reference[i]) return i;
            }
            return -1;
        }
    }
    /** Retain only the most recent two detailed timelines. */
    static final class Details {
        private ReplayStore.Analysis source;
        private int step;
        private Rejudge.Detail detail;
        Rejudge.Detail load(ReplayStore.Analysis item,int od,boolean tails) throws IOException {
            if(item==null){source=null;detail=null;return null;}
            if(item!=source || detail==null || detail.tails!=tails || step!=Rejudge.windowStep(od)) {
                detail=new Rejudge.Detail(item.c,item.r,od,tails);
                step=Rejudge.windowStep(od);source=item;
            }
            return detail;
        }
    }
}
