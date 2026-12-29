package app.keyscope.rhythm;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import static app.keyscope.rhythm.Chart.require;

/** Local .mrv reader, limited to score, timing and 4K gameplay records. */
final class Replay {
    static final int LIMIT=16*1024*1024;
    static final String TOO_LARGE="回放文件超过 16 MiB 上限";
    // Replays include frame data. A long course can be much larger than its chart.
    static byte[] read(InputStream stream,long size) throws IOException {
        try(InputStream in=stream) {
            require(size<=LIMIT,TOO_LARGE);
            if(size>0) {
                byte[] bytes=new byte[(int)size];
                new DataInputStream(in).readFully(bytes);
                require(in.read()==-1,"回放大小已变化，请重试");
                return bytes;
            }
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            byte[] buf=new byte[16384];
            for(int n;(n=in.read(buf))!=-1;){
                require(out.size()+n<=LIMIT,TOO_LARGE);
                out.write(buf,0,n);
            }
            return out.toByteArray();
        }
    }
    private static final String BAD="回放损坏或字段格式不支持";
    private static final class Fields {
        final byte[] data;
        final int end;
        int pos,field,type,start;
        long value;
        Fields(byte[] bytes,int from,int to){data=bytes;pos=from;end=to;}
        long varint() throws IOException {
            long result=0;
            for(int shift=0;shift<=63;shift+=7) {
                require(pos<end,BAD);
                int b=data[pos++]&255;
                require(shift<63 || b<=1,BAD);
                result|=(long)(b&127)<<shift;
                if(b<128) return result;
            }
            throw new IOException(BAD);
        }
        boolean next() throws IOException {
            if(pos==end) return false;
            long key=varint();
            require(key>=8 && key<=0xffffffffL,BAD);
            field=(int)(key>>>3);type=(int)(key&7);
            if(type==0) value=varint();
            else {
                long len=type==2?varint():type==1?8:type==5?4:-1;
                require(len>=0 && len<=end-pos,BAD);
                start=pos;pos+=(int)len;
            }
            return true;
        }
        Fields child() throws IOException {require(type==2,BAD);return new Fields(data,start,pos);}
        int number() throws IOException {require(type==0,BAD);return (int)value;}
        float decimal() throws IOException {
            require(type==5,BAD);
            int v=0;
            for(int i=0;i<4;i++) v|=(data[start+i]&255)<<(8*i);
            float x=Float.intBitsToFloat(v);
            require(Float.isFinite(x),BAD);
            return x;
        }
    }
    private final byte[] raw;
    // The chart identifier normally precedes the frame stream. A partial
    // header is sufficient to filter candidates, never to accept a score.
    static String chartHeader(byte[] bytes,int length) throws IOException {
        Fields f=new Fields(bytes,0,length);
        while(f.next()) if(f.field==5) {
            require(f.type==2 && f.pos-f.start==32,BAD);
            return new String(bytes,f.start,32,StandardCharsets.US_ASCII);
        }
        return "";
    }
    String md5;
    long scoreTime;
    int mods,score,combo,pauses;
    double rate,acc;
    int judgeSpeed=100;
    int level;
    boolean pro;
    MalodyAcc malody;
    static final class MalodyAcc {
        // Ordinary A-E, followed by Pro A-E. Turbo scales the chart-time limits.
        static final int[][] WINDOWS={{65,105,150},{55,95,140},{45,85,130},{37,77,122},{29,69,114},
                {56,96,130},{46,86,120},{36,76,110},{28,68,102},{20,60,94}};
        final int[] totals=new int[10];
        final int[][] counts=new int[10][4];
        static final int NO_INPUT=Integer.MIN_VALUE;
        final int[] offsets;
        MalodyAcc(){this(0);}
        MalodyAcc(int notes){offsets=new int[notes];}
        void record(int position,int offset,int speed) {
            offsets[position]=offset;
            add(offset,offset==NO_INPUT,speed);
        }
        int count;
        static int band(int index,double error) {
            int[] w=WINDOWS[index];
            return error<w[0]?0:error<w[1]?1:error<w[2]?2:3;
        }
        static final int[] WEIGHTS={100,75,40,0};
        static int weight(int index,double error){return WEIGHTS[band(index,error)];}
        void add(int offset,boolean noInput,int speed) {
            double error=noInput?Double.POSITIVE_INFINITY:Math.abs(offset*100.0/speed);
            for(int i=0;i<totals.length;i++) {
                int j=band(i,error);
                totals[i]+=WEIGHTS[j];counts[i][j]++;
            }
            count++;
        }
        double percent(int index){return count==0?100:totals[index]/(double)count;}
    }
    int originalJudge(){return level>=0 && level<5?level+(pro?5:0):2;}
    static String judgeName(int index){return (index>=5?"Pro ":"普通 ")+"ABCDE".charAt(index%5);}
    private final int[] heads=new int[4];
    final List<Action> actions=new ArrayList<>();
    Replay() {raw=null;}
    String id;
    String identity() throws IOException {
        if(id==null && raw!=null) {
            try {id=ChartMatcher.digest(raw);}
            catch(java.security.NoSuchAlgorithmException ex){throw new IOException("无法核对回放");}
        }
        require(id!=null && id.matches("[0-9a-f]{32}"),"回放标识无效");
        return id;
    }
    int bytes(){return raw==null?0:raw.length;}
    static final class Action {
        final int time,lane;final boolean down;
        Action(int t,int k,boolean d){time=t;lane=k;down=d;}
    }
    Replay(byte[] raw) throws IOException {
        require(raw.length<=LIMIT,TOO_LARGE);
        this.raw=raw;
        Fields f=new Fields(raw,0,raw.length);
        boolean saved=false,speed=false;
        while(f.next()) {
            if(f.field==5) {
                require(f.type==2 && f.pos-f.start==32,BAD);
                md5=new String(raw,f.start,32,StandardCharsets.US_ASCII);
                require(md5.matches("[0-9a-fA-F]{32}"),BAD);
            } else if(f.field==8) {
                Fields s=f.child();
                require(!saved,BAD);saved=true;
                while(s.next()) switch(s.field) {
                    case 1:require(s.number()==0,"仅支持 Key 模式");break;
                    case 2:mods=s.number();break;
                    case 4:level=s.number();break;
                    case 5:score=s.number();break;
                    case 6:combo=s.number();break;
                    case 11:acc=s.decimal();break;
                    case 12:scoreTime=Integer.toUnsignedLong(s.number());break;
                    case 16:pro=s.number()!=0;break;
                    case 18:float completed=s.decimal();require(completed==0 || completed==1,"回放未完成全谱");break;
                }
            } else if(f.field==10) {
                Fields j=f.child();
                while(j.next()) if(j.field==1){rate=j.decimal();speed=true;}
            }
        }
        require(saved && md5!=null && combo>=0 && score>=0,BAD);
        // Turbo preserves real-time windows by scaling the chart clock thresholds.
        // Dash/Rush keep chart thresholds fixed, tightening real-time windows.
        if(speed) judgeSpeed=(int)Math.round(100*rate);
        else rate=(mods&32)!=0?1.5:(mods&16)!=0?1.2:(mods&256)!=0?.8:1;
        require(rate>=.05 && rate<=10,"无效回放倍率");
    }
    Chart match(byte[] bytes) throws Exception {
        require(md5!=null && raw!=null,"这条成绩已匹配谱面。要换回放，请先选择 .mrv 文件");
        byte[] digest=MessageDigest.getInstance("MD5").digest(bytes);
        for(int i=0;i<16;i++)
            require(Integer.parseInt(md5.substring(2*i,2*i+2),16)==(digest[i]&255),"谱面内容与回放时的版本不匹配");
        Chart c=Chart.parse(bytes,true);
        require(c.keys==4,"目前只支持换算 4K 谱面的 OD 成绩");
        decode(c);
        return c;
    }
    // Touch telemetry can continue after the last playable frame before pause.
    // Accept an earlier live frame only when key-down, next chart head and
    // score are all present. The original per-lane count check remains mandatory.
    private boolean resumed(Fields frame,int time,Chart chart,int[][] lanes,int[] heads,int before,int held)throws IOException{
        int pressed=0,hits=0;boolean scored=false;
        while(frame.next())if(frame.field==3){
            Fields cell=frame.child();
            while(cell.next()){
                if(cell.field==1){
                    int k=cell.number();if(k<0||k>3)return false;
                    pressed|=1<<k;
                }else if(cell.field==31){
                    int k=0,kind=0,grade=0;
                    Fields hit=cell.child();
                    while(hit.next()){
                        if(hit.field==1)k=hit.number();
                        if(hit.field==2)kind=hit.number();
                        if(hit.field==3)grade=hit.number()&31;
                    }
                    if(k<0||k>3||kind!=1||grade<2||(pressed&(1<<k))==0)return false;
                    if((mods&4)!=0)k=3-k;
                    int bit=1<<k;
                    if(((before|held|hits)&bit)!=0||heads[k]>=lanes[k].length)return false;
                    int pos=lanes[k][heads[k]];
                    if(Math.abs((long)time-chart.malodyHead(pos))*100>150L*judgeSpeed)return false;
                    hits|=bit;
                }else if(cell.field==41){cell.number();scored=true;}
                else if(cell.field!=2&&cell.field!=11&&cell.field!=12&&cell.field!=21&&cell.field!=32&&
                        (cell.field<42||cell.field>45))return false;
            }
        }
        return hits!=0&&scored;
    }
    // Keep the original judgement stream. During a resume countdown only
    // track the physical keys until the clock returns to the pause point.
    // Use recorded judgement indices, already in play order even with Flip.
    // Read the complete file so a final chord after the last HUD poll is included.
    void visitGrades(java.util.function.BiConsumer<Integer,Integer> consumer) throws IOException {
        visitTimedGrades((time,lane,grade)->consumer.accept(lane,grade));
    }
    interface TimedGrade {void hit(int time,int lane,int grade)throws IOException;}
    void visitTimedGrades(TimedGrade consumer) throws IOException {
        require(raw!=null,BAD);
        Fields file=new Fields(raw,0,raw.length);
        int rows=0;
        while(file.next())if(file.field==9){
            Fields row=file.child();
            int seq=0,time=0;
            // Field order is not guaranteed. Read the clock before visiting hits.
            while(row.next())if(row.field==1)time=row.number();
            row=file.child();
            while(row.next()){
                if(row.field==2)seq=row.number();
                if(row.field!=3)continue;
                Fields cell=row.child();
                while(cell.next())if(cell.field==31){
                    Fields hit=cell.child();
                    int lane=0,timing=0;
                    while(hit.next()){
                        if(hit.field==1)lane=hit.number();
                        if(hit.field==3)timing=hit.number();
                    }
                    if((timing&31)!=0)consumer.hit(time,lane,timing&31);
                }
            }
            require(rows<400000&&rows++==seq,BAD);
        }
    }
    void decode(Chart c) throws IOException {
        actions.clear();pauses=0;malody=null;
        int[][] indices=new int[4][];
        Arrays.fill(heads,0);
        for(Rework.Note n:c.objects) heads[n.k]++;
        for(int k=0;k<4;k++) indices[k]=new int[heads[k]];
        Arrays.fill(heads,0);
        for(int i=0;i<c.objects.size();i++) {
            int k=c.objects.get(i).k;
            indices[k][heads[k]++]=i;
        }
        // Keep the chart's original index so chords and interleaved lanes stay aligned.
        for(int k=0;k<4;k++) {
            int[] lane=indices[k];
            for(int i=1;i<lane.length;i++) if(c.objects.get(lane[i]).h<c.objects.get(lane[i-1]).h) {
                indices[k]=Arrays.stream(lane).boxed().sorted(Comparator.comparingInt(j->c.objects.get(j).h))
                        .mapToInt(Integer::intValue).toArray();
                break;
            }
        }
        MalodyAcc converted=new MalodyAcc(c.notes);
        Arrays.fill(heads,0);
        int held=0,beforePause=0,guard=0,high=Integer.MIN_VALUE,prev=high,index=0,inputs=0;
        boolean recovering=false,clockJitter=false,earlyResume=false;
        boolean onlyTouches=true,sawTouch=false,scoreUpdate=false;
        Fields row=new Fields(raw,0,raw.length);
        while(row.next()) if(row.field==9) {
            Fields f=row.child();
            int time=0,seq=0;
            while(f.next()) {
                if(f.field==1) time=f.number();
                if(f.field==2) seq=f.number();
            }
            require(index<400000 && seq==index++,"回放记录序号不连续或记录过多");
            // Some starts record only touch positions before the countdown
            // clock resets. No key, judgement or score is being replayed.
            if(time<prev && time<0 && onlyTouches && sawTouch && pauses==0 && high<c.first) {
                high=prev=Integer.MIN_VALUE;
                clockJitter=false;
            }
            // A short backwards timestamp in touch telemetry alone has no
            // effect on the ordered key stream. Never discard scoring inputs.
            if(time>=high) clockJitter=false;
            if(time<prev && !recovering && guard==0 && (long)high-time<=25)
                clockJitter=true;
            if(time<prev && !clockJitter) {
                require(!scoreUpdate || converted.count>0,"暂停前有计分记录但缺少音符判定");
                require(!recovering && guard==0 && ++pauses<=256,"暂停时按键状态不明");
                beforePause=held;
                recovering=true;
            }
            prev=time;
            int atBoundary=0;
            if(recovering && time<high && ((long)high-time)*100<=150L*judgeSpeed
                    && resumed(row.child(),time,c,indices,heads,beforePause,held)){
                // Retain the recorded note times. Other lanes may still have
                // a newer touch at the pause edge, so retain their release time.
                releaseMissing(beforePause & ~held,high);
                guard=held & ~beforePause;
                held&=beforePause;
                high=time;recovering=false;earlyResume=true;
            }
            if(recovering && time>=high) {
                // Re-gripping the same lane continues the original press. If
                // released and not re-gripped, the song was frozen at high.
                if(time==high) atBoundary=beforePause;
                else releaseMissing(beforePause & ~held,high);
                // A new key held solely for the countdown cannot hit a note.
                guard=held & ~beforePause;
                held&=beforePause;
                recovering=false;
            }
            int guarded=guard;
            f=row.child();
            while(f.next()) if(f.field==3) {
                Fields cell=f.child();
                while(cell.next()) {
                    int tag=cell.field;
                    if(tag==21) sawTouch=true;
                    else onlyTouches=false;
                    if(tag>=41 && tag<=45) scoreUpdate=true;
                    if(clockJitter) require(tag==21,"回放时间倒退期间存在按键或判定");
                    if(recovering) require(tag==1||tag==2||tag==11||tag==12||tag==21||tag==32,
                            "暂停恢复时出现额外判定或无法核对的记录");
                    if(tag==1 || tag==2) {
                        int k=cell.number();
                        require(k>=0 && k<4 && ++inputs<=400000,"按键列号或数量不支持");
                        if((mods&4)!=0) k=3-k;
                        int bit=1<<k;
                        if((guard&bit)!=0){if(tag==2) guard&=~bit;continue;}
                        if((atBoundary&bit)!=0) {
                            // A re-grip exactly at catch-up also joins the original hold.
                            atBoundary&=~bit;
                            if(tag==1){held|=bit;continue;}
                        }
                        if(tag==1) guarded&=~bit;
                        held=tag==1?held|bit:held&~bit;
                        if(!recovering) actions.add(new Action(time,k,tag==1));
                    } else if(tag==31) {
                        int k=0,timing=0,interaction=0;
                        Fields hit=cell.child();
                        while(hit.next()) {
                            if(hit.field==1) k=hit.number();
                            if(hit.field==2) interaction=hit.number();
                            if(hit.field==3) timing=hit.number();
                        }
                        if((mods&4)!=0) k=3-k;
                        require(k>=0 && k<4 && (guarded&(1<<k))==0,"判定列号或暂停状态异常");
                        int grade=timing&31;
                        if(grade!=0) {
                            require(heads[k]<indices[k].length,"各列判定数与原谱不符，可能存在变换或记录不全");
                            int pos=indices[k][heads[k]++];
                            converted.record(pos,grade==1 && interaction==0?MalodyAcc.NO_INPUT:time-c.malodyHead(pos),judgeSpeed);
                        }
                    }
                }
            }
            if(atBoundary!=0) releaseMissing(atBoundary & ~held,high);
            high=Math.max(high,time);
        }
        require(!recovering && guard==0 && !actions.isEmpty(),"按键记录缺失或暂停恢复不完整");
        // Malody may stop recording at the final missed or dropped LN head.
        // A silent tail is safe only after all inputs have been released.
        int lastHead=Integer.MIN_VALUE;
        for(Rework.Note n:c.objects) {
            heads[n.k]--;
            lastHead=Math.max(lastHead,n.h);
        }
        require(high>=(held==0?lastHead:c.last)-190*rate,"回放未覆盖谱面结尾");
        for(int n:heads) require(n==0,"各列判定数与原谱不符，可能存在变换或记录不全");
        if(earlyResume)actions.sort(Comparator.comparingInt(a->a.time));
        malody=converted;
    }
    private void releaseMissing(int released,int time) {
        for(int k=0;k<4;k++) if((released & (1<<k))!=0)
            actions.add(new Action(time,k,false));
    }
    boolean transformed(){return (mods&~(1|8|16|32|64|256|512|1024))!=0;}
}
