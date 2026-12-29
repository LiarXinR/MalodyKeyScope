package app.keyscope.rhythm;

import java.util.*;

/** Distance in equivalent 1x milliseconds. Independent of playback order and frame rate. */
final class ScrollTrack {
    private final double[] times,positions,speeds;
    final boolean reverse;
    // In mania, a red line switches BPM and resets inherited SV. A green
    // point on that same timestamp applies to the new timing section.
    static ScrollTrack mania(NavigableMap<Double,Double> tempo,NavigableMap<Double,Double> green,double main){
        TreeMap<Double,Double> events=new TreeMap<>();
        double base=main>0?main:1;
        for(Map.Entry<Double,Double> e:tempo.entrySet())events.put(e.getKey(),e.getValue()/base);
        for(Map.Entry<Double,Double> e:green.entrySet()){
            Map.Entry<Double,Double> red=tempo.floorEntry(e.getKey());
            double bpm=red==null?base:red.getValue();
            events.put(e.getKey(),bpm/base*Math.min(10,Math.max(.1,-100/e.getValue())));
        }
        return new ScrollTrack(events);
    }
    ScrollTrack(NavigableMap<Double,Double> events){
        times=new double[events.size()];speeds=new double[times.length];positions=new double[times.length];
        boolean backward=false;int i=0;
        for(Map.Entry<Double,Double> e:events.entrySet()){
            double v=e.getValue(),t=e.getKey();
            times[i]=t; speeds[i]=Double.isFinite(v)?Math.max(-100,Math.min(100,v)):1;
            positions[i]=i==0?t:positions[i-1]+(t-times[i-1])*speeds[i-1];
            backward|=speeds[i]<0;i++;
        }
        reverse=backward;
    }
    private int at(double t){
        int i=Arrays.binarySearch(times,t);return i<0?-i-2:i;
    }
    double distance(double t){
        int i=at(t);
        return i<0?t:positions[i]+(t-times[i])*speeds[i];
    }
    // Extrema inside an LN matter if the scrolling direction changes between its ends.
    double extreme(double t,double end,boolean high){
        double a=distance(t),b=distance(end),x=high?Math.max(a,b):Math.min(a,b);
        if(reverse)for(int i=at(t)+1;i<times.length&&times[i]<end;i++)
            x=high?Math.max(x,positions[i]):Math.min(x,positions[i]);
        return x;
    }
}
