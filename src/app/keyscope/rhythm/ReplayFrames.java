package app.keyscope.rhythm;

/** Gates display callbacks without making the playback clock depend on frame count. */
final class ReplayFrames {
    static final int[] TARGETS={30,60,90,120,144};
    static int target(int saved,float maximum){
        for(int fps:TARGETS) if(saved==fps) return fps;
        return maximum>0?Math.max(1,Math.round(maximum)):60;
    }
    private long period,next;
    void reset(int fps){
        period=fps<=0?0:Math.round(1_000_000_000d/fps);
        next=0;
    }
    boolean due(long vsync){
        // Allow small timing jitter at e.g. 59.94 Hz. Stay on the original
        // cadence when the refresh rate is not an exact multiple of the target.
        if(vsync+500_000L<next) return false;
        if(next==0 || vsync-next>=period) next=vsync;
        next+=period;
        return true;
    }
}
