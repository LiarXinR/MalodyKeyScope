package app.keyscope.rhythm;

import java.util.*;

/** Use chart milliseconds throughout, regardless of the game playback rate. */
final class LiveSections {
    static final int NO_TIME=-100000000;
    static final class Clock {
        private int last=NO_TIME;
        private long anchor;
        private double now;
        private boolean playing;
        boolean estimated(){return last==NO_TIME;}
        // A replay reports an absolute position, even across pauses and seeks.
        // Repeated samples must not advance like a gap between live key presses.
        int replay(int position,boolean moving,double rate,long wall){
            last=position;
            if(position==NO_TIME) return update(NO_TIME,moving,rate,wall);
            now=position;anchor=wall;playing=moving;
            return position;
        }
        int update(int event,boolean moving,double rate,long wall){
            if(playing) now+=(wall-anchor)*rate;
            if(event!=NO_TIME && event!=last){
                now=event;last=event;
            }
            playing=moving;anchor=wall;
            return (int)Math.round(now);
        }
    }
    static String stars(double rc,double ln){
        return String.format(Locale.ROOT,ln>0?"RC %.2f★  LN %.2f★":"RC %.2f★",rc,ln);
    }
    static final class Part {
        final int from,to;
        final double star,ln;
        final String rank,rcLine,lnLine;
        final boolean vibro;
        Part(String row,int shift){
            String[] fields=row.split("\\t",-1);
            from=Integer.parseInt(fields[0])-shift;to=Integer.parseInt(fields[1])-shift;
            star=Double.parseDouble(fields[2]);
            double rawLn=Double.parseDouble(fields[3]);
            ln=fields[5].isEmpty() || fields[5].equals("—")?0:rawLn;
            if(from>=to || !Double.isFinite(star+rawLn) || star<0 || rawLn<0) throw new IllegalArgumentException();
            vibro="1".equals(fields[6]);
            String rc=fields[7].equals("0")?"休息":fields[4];
            String lnText=fields[5].equals("—")?"LN —":fields[5];
            String label=rc+(lnText.isEmpty()?"":(rc.isEmpty()?"":" / ")+lnText);
            rank=vibro?"VIBRO":label.isEmpty()?"暂无段位":label;
            rcLine=vibro?"VIBRO":String.format(Locale.ROOT,"RC %.2f★   %s",star,rc.isEmpty()?"暂无段位":rc);
            String tier=lnText.startsWith("LN ")?lnText.substring(3):lnText;
            lnLine=vibro || lnText.isEmpty()?"":ln>0?
                    String.format(Locale.ROOT,"LN %.2f★   %s",ln,tier):"LN —";
        }
        String summary(){return vibro?"VIBRO":stars(star,ln)+"   ·   "+rank;}
    }
    final List<Part> parts=new ArrayList<>();
    static final class Range {
        final double average,peak,ln,lnPeak;
        final String rank;
        final boolean vibro;
        Range(double average,double peak,double ln,double lnPeak,String rank,boolean vibro){
            this.average=average;this.peak=peak;this.ln=ln;this.lnPeak=lnPeak;this.rank=rank;this.vibro=vibro;
        }
    }
    private static String rank(int keys,double rc,double ln){
        String label=SunnyRanks.rank(keys,0,rc);
        if(keys==4 && ln>=4.832) label+=" / "+SunnyRanks.ln4(ln);
        if(keys==6 && ln>=3.53) label+=" / "+SunnyRanks.ln6(ln);
        if(keys==7 && ln>=4.836) label+=" / "+SunnyRanks.ln7(ln);
        return label;
    }
    // Intersect the original selection with display intervals. Ignore VIBRO
    // for numerical ratings, and count only LN-bearing intervals for LN.
    Range range(Chart selected,int from,int to){
        double sum=0,peak=0,lnSum=0,lnPeak=0;
        long duration=0,lnDuration=0;
        Part only=null;
        int count=0;
        boolean vibro=false,placeholder=false;
        for(Part part:parts){
            int overlap=Math.min(to,part.to)-Math.max(from,part.from);
            if(overlap<=0) continue;
            if(part.vibro){vibro=true;continue;}
            placeholder|=part.rank.endsWith("LN —");
            sum+=overlap*part.star;duration+=overlap;peak=Math.max(peak,part.star);
            if(part.ln>0){lnDuration+=overlap;lnSum+=part.ln*overlap;lnPeak=Math.max(lnPeak,part.ln);}
            only=part;count++;
        }
        if(count==0 && vibro) return new Range(Double.NaN,0,0,0,"VIBRO",true);
        if(count==0) throw new IllegalArgumentException();
        if(count==1) return new Range(only.star,only.star,only.ln,only.ln,only.rank,vibro);
        double average=sum/duration,ln=lnDuration==0?0:lnSum/lnDuration;
        return new Range(average,peak,ln,lnPeak,rank(selected.keys,average,ln)+(placeholder && ln==0?" / LN —":""),vibro);
    }
    LiveSections(String data,int shift){
        for(String row:data.split("\\n")){
            Part part=new Part(row,shift);
            if(!parts.isEmpty() && parts.get(parts.size()-1).to!=part.from) throw new IllegalArgumentException();
            parts.add(part);
        }
    }
    Part at(int time){
        int left=0,right=parts.size()-1;
        while(left<right){
            int mid=(left+right)>>>1;
            if(time<parts.get(mid).to)right=mid;else left=mid+1;
        }
        return parts.get(left);
    }
}
