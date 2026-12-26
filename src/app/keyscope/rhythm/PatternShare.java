package app.keyscope.rhythm;

/** Convert the displayed bars to tenths of a percent, keeping a total of 100.0. */
final class PatternShare {
    static int[] values(String[] report,boolean share){
        int[] values=new int[Math.max(0,report.length-1)];
        int total=0;
        for(int i=0;i<values.length;i++){
            String row=report[i+1];
            int divider=row.lastIndexOf('|');
            if(divider<0) continue;
            values[i]=Math.round(10*Float.parseFloat(row.substring(divider+1)));
            total+=values[i];
        }
        if(!share || total==0) return values;
        int left=1000;
        int[] remainder=new int[values.length];
        for(int i=0;i<values.length;i++){
            int n=values[i]*1000;
            remainder[i]=n%total;
            values[i]=n/total;
            left-=values[i];
        }
        while(left-->0){
            int max=0;
            for(int i=1;i<values.length;i++) if(remainder[i]>remainder[max]) max=i;
            values[max]++;
            remainder[max]=-1;
        }
        return values;
    }
}
