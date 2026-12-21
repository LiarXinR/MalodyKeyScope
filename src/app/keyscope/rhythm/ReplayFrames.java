package app.keyscope.rhythm;

/** Gates display callbacks without making the playback clock depend on frame count. */
final class ReplayFrames {
    static final int[] TARGETS={60,120,144};
    static int target(int saved,float maximum){
        for(int fps:TARGETS) if(saved==fps) return fps;
        return maximum>=143.5f?144:maximum>=119.5f?120:60;
    }
    private long period,next;
    void reset(int fps){
        period=Math.round(1_000_000_000d/fps);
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
