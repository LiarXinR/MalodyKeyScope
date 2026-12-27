package app.keyscope.rhythm;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.widget.CompoundButton;
import android.widget.SeekBar;

/** Android theme drawables keep their intrinsic pixel size. Draw within the
 * scaled card row while retaining the native accessibility and input logic. */
final class CardControls {
    static final class Toggle extends CompoundButton {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        Toggle(Panel p){
            super(p.a,null,0);
            setButtonDrawable(null);setBackground(null);
            setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            setPadding(0,0,p.dp(51),0);
            setSingleLine();setIncludeFontPadding(false);
            setClickable(true);setFocusable(true);
        }
        @Override public CharSequence getAccessibilityClassName(){return "android.widget.Switch";}
        @Override protected void onDraw(Canvas canvas){
            super.onDraw(canvas);
            float h=Math.min(getHeight()*.56f,getPaddingRight()*.4f);
            float x=getWidth()-2*h,y=(getHeight()-h)*.5f;
            ink.setColor(isChecked()?Appearance.theme.accent:0xff485668);
            canvas.drawRoundRect(x,y,x+2*h,y+h,h/2,h/2,ink);
            ink.setColor(isChecked()?Appearance.theme.inset:0xffe6ebf1);
            canvas.drawCircle(x+(isChecked()?1.5f:.5f)*h,y+h/2,h*.37f,ink);
        }
    }
    static final class Slider extends SeekBar {
        private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
        Slider(Panel p){
            super(p.a);
            setThumb(null);setBackground(null);setSplitTrack(false);
            setPadding(p.dp(12),0,p.dp(12),0);
            setLayoutDirection(LAYOUT_DIRECTION_LTR);
        }
        @Override protected synchronized void onDraw(Canvas canvas){
            float y=getHeight()*.5f,r=getHeight()*.20f,t=Math.max(1,getHeight()*.05f);
            float l=getPaddingLeft(),right=getWidth()-getPaddingRight();
            float x=l+(right-l)*getProgress()/Math.max(1,getMax());
            ink.setColor(Appearance.theme.bar);
            canvas.drawRoundRect(l,y-t,right,y+t,t,t,ink);
            ink.setColor(Appearance.theme.accent);
            canvas.drawRoundRect(l,y-t,x,y+t,t,t,ink);
            canvas.drawCircle(x,y,r,ink);
        }
    }
}
