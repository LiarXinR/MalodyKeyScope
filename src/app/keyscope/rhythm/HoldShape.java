package app.keyscope.rhythm;

/** Finds a shaped top followed by a straight stem in an already cropped hold body. */
final class HoldShape {
    static int split(int[] spans,int top,int bottom){
        int height=bottom-top;
        if(height<8)return top;
        int middle=top+height/2,width=spans[middle];
        if(width<4)return top;
        int tolerance=Math.max(1,width/25);
        // Require a consistent shaft, not a gradient, stray pixels or an isolated bevel.
        for(int y=middle;y<top+height*3/4;y++)
            if(Math.abs(spans[y]-width)>tolerance)return top;
        int joint=middle;
        while(joint>top&&Math.abs(spans[joint-1]-width)<=tolerance)joint--;
        if(joint-top<2 || spans[top]*10>=width*9)return top;
        for(int y=top+1;y<joint;y++)
            if(spans[y]+tolerance<spans[y-1]||spans[y]>width+tolerance)return top;
        return joint;
    }
}
