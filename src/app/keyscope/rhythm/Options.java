package app.keyscope.rhythm;

import java.util.Arrays;

final class Options {
    static final int ENABLED=1, COMPARE=2, GRAPH=4, PATTERNS=8, AUTHORS=16, DETAILS=32;
    static final int WINDOW_LN=64, DISABLE_LIVE_DAN=128, SLICE=256, DISABLE_REPLAY_DAN=512;
    static final int LN_COMPOSITION=1024, NO_VIBRO=2048, NO_SV=4096;
    static final int FIXED_WINDOW=8192, NO_LIVE_VIBRO=16384;
    // 0 retains the previous default on upgrades. The ordered broadcast
    // already transports flags between the settings and game processes.
    private static final int THREAD_SHIFT=15, THREAD_MASK=7<<THREAD_SHIFT;
    static final int NO_ROOM_CARD=1<<18, NO_ROOM_HUD=1<<19;
    static final int PATTERN_SHARE=1<<20, LANE_ACC=1<<21;
    static final int LANE_BARS=1<<22, HAND_ACC=1<<23;
    static final int LANE_DISPLAY=LANE_ACC|LANE_BARS|HAND_ACC;
    static final int HIDE_RC=1<<26,HIDE_LN=1<<27,HIDE_JUDGE=1<<28,HIDE_CONST=1<<29;
    static final int TRANSLATION_MASK=3<<30;
    int translation(){int mode=flags>>>30;return mode==3?0:mode;}
    Options withTranslation(int mode){
        if(mode<0||mode>2)throw new IllegalArgumentException();
        return new Options(order(),(flags&~TRANSLATION_MASK)|(mode<<30));
    }
    static final int HUD_ROWS=HIDE_RC|HIDE_LN|HIDE_JUDGE|HIDE_CONST;
    boolean difficultyVisible(){return (flags&(HIDE_RC|HIDE_LN))!=(HIDE_RC|HIDE_LN);}
    int hudBase(){return 37+(has(HIDE_RC)?0:24)+(has(HIDE_LN)?0:24);}
    String rules(int bits){
        int grade=(bits&15)-1;
        String judge=has(HIDE_JUDGE)||grade<0||grade>=10?"":(grade>=5?"Pro ":"判定 ")+"ABCDE".charAt(grade%5);
        return judge+(!has(HIDE_CONST)&&(bits&16)!=0?(judge.isEmpty()?"Const":"   ·   Const"):"");
    }
    static final int MIDDLE_MASK=3<<24;
    static final int HUD_CONTENT=HUD_ROWS|LANE_DISPLAY|MIDDLE_MASK;
    Options withHud(int rows){
        return new Options(order(),(flags&~HUD_CONTENT)|(rows&HUD_CONTENT));
    }
    static int resultRows(boolean numbers,boolean bars,boolean hands){
        return (numbers?LANE_ACC:0)|(bars?LANE_BARS:0)|(hands?HAND_ACC:0);
    }
    int middle(){return Math.min(2,(flags&MIDDLE_MASK)>>>24);}
    Options withMiddle(int side){
        if(side<0||side>2)throw new IllegalArgumentException();
        return new Options(order(),(flags&~MIDDLE_MASK)|(side<<24));
    }
    int threads(){
        int n=(flags&THREAD_MASK)>>>THREAD_SHIFT;
        return n>=1 && n<=4?n:Runtime.getRuntime().availableProcessors()>=4?2:1;
    }
    Options withThreads(int n) {
        if(n<1 || n>4) throw new IllegalArgumentException();
        return new Options(order(),(flags&~THREAD_MASK)|(n<<THREAD_SHIFT));
    }
    int liveFlags(){return flags&(FIXED_WINDOW|NO_LIVE_VIBRO);}
    static final boolean DEFAULT_CHART_PAGE=false;
    static final int DEFAULTS=ENABLED|COMPARE|GRAPH|PATTERNS|AUTHORS|DETAILS|WINDOW_LN|LN_COMPOSITION|SLICE;
    static final int LEFT=12, CARD_Y=945, HUD_Y=500;
    static int defaultY(boolean play){return play?HUD_Y:CARD_Y;}
    final int[] slots;
    final int flags;
    Options(String order,int flags) {
        this.flags=flags;
        slots=new int[]{1,0,2};
        if(order==null || order.length()!=3) return;
        int mask=0;
        for(int i=0;i<3;i++) {
            int n=order.charAt(i)-'0';
            if(n<0 || n>=Rating.MODELS.length || (mask&(1<<n))!=0) return;
            mask|=1<<n;
        }
        for(int i=0;i<3;i++) slots[i]=order.charAt(i)-'0';
    }
    boolean has(int flag){return (flags & flag)!=0;}
    static int migrate(int flags,boolean split){
        return !split && (flags&DISABLE_LIVE_DAN)!=0?flags|DISABLE_REPLAY_DAN:flags;
    }
    static int migrate(int flags,boolean split,boolean roomSplit){
        flags=migrate(flags,split);
        return !roomSplit && (flags&DISABLE_LIVE_DAN)!=0?flags|NO_ROOM_HUD:flags;
    }
    boolean roomCard(){return has(ENABLED) && !has(NO_ROOM_CARD);}
    boolean hud(boolean replay){
        return hud(replay,false);
    }
    boolean hud(boolean replay,boolean room){
        return has(ENABLED) && !has(replay?DISABLE_REPLAY_DAN:room?NO_ROOM_HUD:DISABLE_LIVE_DAN);
    }
    String order(){return ""+slots[0]+slots[1]+slots[2];}
    Options withSlot(int slot,int model) {
        int[] copy=slots.clone();
        for(int i=0;i<3;i++) if(copy[i]==model) copy[i]=slots[slot];
        copy[slot]=model;
        return new Options(""+copy[0]+copy[1]+copy[2],flags);
    }
    int selected(Options previous,int current) {
        return Arrays.equals(slots,previous.slots)?current:slots[0];
    }
}
