package app.keyscope.rhythm;

import android.os.Bundle;
import android.view.*;
import android.widget.*;

/** Independent positions, expressed as fractions of the usable viewport. */
final class WindowPlacement {
    private final Panel p;
    private final View window;
    private String key;
    private final Bundle profiles=new Bundle();
    void result(boolean result){
        String next=result?"result":"card";
        if(next.equals(key))return;
        capture(profiles);
        key=next;
        restore(profiles);
        fit(width,height);
    }
    private final float min,max;
    private float x,y,scale=1;
    private float base=1;
    private int width,height;
    private final WindowContent content=new WindowContent();
    private final android.graphics.Rect visible=new android.graphics.Rect();
    private final int[] location=new int[2];
    private float applied=1;
    private int minX,minY,rangeX,rangeY;
    WindowPlacement(Panel p,View window,boolean play){
        this.p=p;this.window=window;key=play?"dan":"card";
        min=.50f;max=play?1.65f:1.4f;
        x=play||p.game?Options.LEFT/1000f:.5f;
        y=play||p.game?Options.defaultY(play)/1000f:.5f;
    }
    private float bound(float v){return Math.max(0,Math.min(1,v));}
    void restore(Bundle b) {
        if(!key.equals("dan") && b!=profiles){
            for(String name:SettingsReceiver.LAYOUT)
                if((name.startsWith("card")||name.startsWith("result")) && b.getInt(name,-1)>=0)
                    profiles.putInt(name,b.getInt(name));
        }
        int left=b.getInt(key+"X",-1),top=b.getInt(key+"Y",-1),size=b.getInt(key+"Scale",-1);
        float oldX=x,oldY=y,oldScale=scale;
        if(left>=0) x=bound(left/1000f);
        if(top>=0) y=bound(top/1000f);
        if(size>=0) scale=Math.max(min,Math.min(max,size/100f));
        if(scale!=oldScale) fit(width,height);
        else if((x!=oldX || y!=oldY) && width>0 && height>0) position(-1,-1);
    }
    void fit(int w,int h){place(w,h,-1,-1);}
    private void place(int w,int h,float left,float top){
        width=w;height=h;
        int rw=p.root.getWidth(),rh=p.root.getHeight();
        if(rw<=0 || rh<=0 || w<=0 || h<=0) return;
        p.root.getWindowVisibleDisplayFrame(visible);
        p.root.getLocationOnScreen(location);
        if(!visible.intersect(location[0],location[1],location[0]+rw,location[1]+rh))
            visible.set(location[0],location[1],location[0]+rw,location[1]+rh);
        // Use the full host drawing area. Some immersive windows report the
        // camera's safe inset even though the game is drawn behind it.
        if(p.game && rw>rh) {
            visible.left=location[0];visible.right=location[0]+rw;
        }
        int gap=p.dp(3);
        minX=visible.left-location[0]+gap;
        minY=visible.top-location[1]+gap;
        int availableW=Math.max(1,visible.width()-2*gap),availableH=Math.max(1,visible.height()-2*gap);
        // Scale the whole layout, including fonts. Persist the user's percentage
        // separately so rotation and content fitting never rewrite it.
        base=p.game?Math.max(.60f,Math.min(1f,Math.min(rw,rh)/(float)p.dp(570))):1f;
        applied=Math.min(scale*base,availableW/(float)w);
        boolean card=window==p.card,complete=card && p.chart!=null;
        if(!card) applied=Math.min(applied,availableH/(float)h);
        int pixelsW,pixelsH;
        for(int pass=0;;pass++){
            content.apply(window,applied,true);
            pixelsW=Math.min(availableW,Math.max(1,Math.round(w*applied)));
            pixelsH=complete?content.naturalHeight(p,pixelsW):Math.round(h*applied);
            if(!complete || pixelsH<=availableH || applied<=min*base || pass>=4) break;
            // Reflow at a smaller font and control size only if all rows cannot fit.
            applied=Math.max(min*base,applied*(availableH-1f)/pixelsH*.995f);
        }
        pixelsH=Math.min(availableH,Math.max(1,pixelsH));
        rangeX=availableW-pixelsW;rangeY=availableH-pixelsH;
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)window.getLayoutParams();
        lp.gravity=Gravity.TOP|Gravity.LEFT;lp.width=pixelsW;lp.height=pixelsH;
        position(left,top);
    }
    private void position(float left,float top){
        if(left>=0 && rangeX>0) x=bound((left-minX)/rangeX);
        if(top>=0 && rangeY>0) y=bound((top-minY)/rangeY);
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)window.getLayoutParams();
        lp.leftMargin=minX+Math.round(x*rangeX);lp.topMargin=minY+Math.round(y*rangeY);
        window.setLayoutParams(lp);p.root.invalidate();
    }
    private void capture(Bundle data){
        data.putInt(key+"X",Math.round(x*1000));data.putInt(key+"Y",Math.round(y*1000));
        data.putInt(key+"Scale",Math.round(scale*100));
    }
    private void save(){
        Bundle data=new Bundle();
        capture(data);
        if(p.game) SettingsReceiver.publish(p,data);
        else SettingsReceiver.applyChanges(p.a,data);
    }
    void bind(View handle,boolean resize,Runnable longPress){
        handle.setOnTouchListener(new View.OnTouchListener(){
            float downX,downY,left,top,initial;
            boolean moved;
            public boolean onTouch(View v,MotionEvent e){
                float dx=e.getRawX()-downX,dy=e.getRawY()-downY;
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        downX=e.getRawX();downY=e.getRawY();initial=applied/base;
                        left=window.getLeft();top=window.getTop();moved=false;
                        break;
                    case MotionEvent.ACTION_MOVE:
                        if(Math.hypot(dx,dy)>p.dp(4)) moved=true;
                        if(!moved) break;
                        if(resize){
                            // Project onto the diagonal, never switch axes mid-drag.
                            float delta=(dx+dy)/((width+p.dp(100))*base);
                            scale=Math.max(min,Math.min(max,initial+delta));
                            place(width,height,left,top);
                            if(v instanceof TextView) ((TextView)v).setText(Math.round(scale*100)+"%");
                        } else {
                            position(Math.max(0,left+dx),Math.max(0,top+dy));
                        }
                        break;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        if(resize && v instanceof TextView) ((TextView)v).setText("↘");
                        if(moved) save();
                        else if(e.getActionMasked()==MotionEvent.ACTION_UP){
                            if(longPress!=null && e.getEventTime()-e.getDownTime()>=ViewConfiguration.getLongPressTimeout()) longPress.run();
                            else v.performClick();
                        }
                        break;
                }
                return true;
            }
        });
    }
}
