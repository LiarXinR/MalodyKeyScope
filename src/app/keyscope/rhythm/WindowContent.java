package app.keyscope.rhythm;

import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.WeakHashMap;

/** The laid-out bounds, draw area and hit targets have the same pixel size.
 * Store original dimensions once, so repeated resizes cannot accumulate rounding. */
final class WindowContent {
    private final WeakHashMap<View,Original> sizes=new WeakHashMap<>();
    private static final class Original {
        final int w,h,left,top,right,bottom,ml,mt,mr,mb,min,max;
        final float text;
        float previous=1;
        Original(View view){
            ViewGroup.LayoutParams lp=view.getLayoutParams();
            w=lp.width;h=lp.height;
            left=view.getPaddingLeft();top=view.getPaddingTop();
            right=view.getPaddingRight();bottom=view.getPaddingBottom();
            ViewGroup.MarginLayoutParams m=lp instanceof ViewGroup.MarginLayoutParams?
                (ViewGroup.MarginLayoutParams)lp:null;
            ml=m==null?0:m.leftMargin;mt=m==null?0:m.topMargin;
            mr=m==null?0:m.rightMargin;mb=m==null?0:m.bottomMargin;
            TextView t=view instanceof TextView?(TextView)view:null;
            text=t==null?0:t.getTextSize();
            min=t==null?-1:t.getAutoSizeMinTextSize();max=t==null?-1:t.getAutoSizeMaxTextSize();
        }
        int size(int px,float scale){return px>0?Math.max(1,Math.round(px*scale)):px;}
        void apply(View v,float scale,boolean outer){
            if(previous==scale) return;
            previous=scale;
            if(!outer){
                ViewGroup.LayoutParams lp=v.getLayoutParams();
                lp.width=size(w,scale);lp.height=size(h,scale);
                if(lp instanceof ViewGroup.MarginLayoutParams)
                    ((ViewGroup.MarginLayoutParams)lp).setMargins(size(ml,scale),size(mt,scale),size(mr,scale),size(mb,scale));
                v.requestLayout();
            }
            if(!(v instanceof SeekBar)) v.setPadding(size(left,scale),size(top,scale),size(right,scale),size(bottom,scale));
            if(v instanceof TextView){
                TextView t=(TextView)v;
                if(min>0 && max>min) t.setAutoSizeTextTypeUniformWithConfiguration(
                    size(min,scale),Math.max(size(min,scale)+1,size(max,scale)),1,TypedValue.COMPLEX_UNIT_PX);
                else t.setTextSize(TypedValue.COMPLEX_UNIT_PX,text*scale);
            }
        }
    }
    void apply(View view,float scale,boolean outer){
        sizes.computeIfAbsent(view,Original::new).apply(view,scale,outer);
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++) apply(group.getChildAt(i),scale,false);
        }
    }
    // The card uses a weighted scroll view. Measure the complete body at the
    // final width instead of using the height of its last scroll viewport.
    int naturalHeight(Panel p,int width){
        LinearLayout card=p.card;
        int inner=Math.max(1,width-card.getPaddingLeft()-card.getPaddingRight());
        int exact=View.MeasureSpec.makeMeasureSpec(inner,View.MeasureSpec.EXACTLY);
        int free=View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED);
        int height=card.getPaddingTop()+card.getPaddingBottom();
        for(int i=0;i<card.getChildCount();i++){
            View child=card.getChildAt(i);
            if(child.getVisibility()==View.GONE) continue;
            if(child==p.scroll) child=p.body;
            child.measure(exact,free);
            height+=child.getMeasuredHeight();
        }
        return height+2;
    }
}
