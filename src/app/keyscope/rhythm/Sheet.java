package app.keyscope.rhythm;

import android.app.Dialog;
import android.content.*;
import android.view.*;
import android.widget.*;
import android.graphics.drawable.ColorDrawable;
import static android.view.ViewGroup.LayoutParams.*;
import static app.keyscope.rhythm.Appearance.*;

/** In-app choices share the same layout on narrow phones and tablets. */
final class Sheet extends Dialog {
    private final LinearLayout frame,body;
    private final float density;
    private boolean fill;
    private int dp(int n){return Math.round(n*density);}
    private Sheet(Context c){
        super(c);
        density=c.getResources().getDisplayMetrics().density;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        frame=new LinearLayout(c);frame.setOrientation(LinearLayout.VERTICAL);
        frame.setBackground(shape(frame,theme.surface,theme.edge,22));
        frame.setPadding(dp(18),dp(16),dp(18),dp(12));
        body=new LinearLayout(c);body.setOrientation(LinearLayout.VERTICAL);
        getWindow().setBackgroundDrawable(new ColorDrawable(0));
        getWindow().setDimAmount(.54f);
        setCanceledOnTouchOutside(true);
    }
    private TextView line(LinearLayout parent,String name,int sp,int color){
        TextView t=new TextView(getContext());t.setText(name);t.setTextSize(sp);t.setTextColor(color);
        t.setLineSpacing(dp(3),1);t.setPadding(dp(3),dp(5),dp(3),dp(7));
        parent.addView(t,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));
        return t;
    }
    private void row(LinearLayout parent,String label,String sub,int style,Runnable task){
        boolean danger=style==2;
        LinearLayout r=new LinearLayout(getContext());r.setOrientation(LinearLayout.VERTICAL);
        r.setGravity(Gravity.CENTER_VERTICAL);r.setMinimumHeight(dp(48));r.setPadding(dp(12),dp(4),dp(12),dp(4));
        interactive(r,danger?(theme.light?0xffffedf0:0xff402535):style==1?theme.active:style==3?0:theme.control,danger?(theme.light?0xfff5b8c4:0xff733747):style==1?theme.track:theme.light?theme.edge:0,13);
        TextView name=line(r,label,15,danger?theme.warning:style==1?theme.accent:style==3?theme.secondary:theme.ink);
        name.setTypeface(null,1);
        if(sub!=null&&!sub.isEmpty())line(r,sub,13,theme.secondary).setPadding(dp(3),0,dp(3),dp(6));
        else if(style==3||style==2)name.setGravity(Gravity.CENTER);
        r.setFocusable(true);
        r.setOnClickListener(v->{dismiss();if(task!=null)task.run();});
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT);lp.topMargin=dp(8);parent.addView(r,lp);
    }
    @Override public void show(){
        super.show();resize();
    }
    void resize(){
        if(!isShowing())return;
        android.util.DisplayMetrics dm=getContext().getResources().getDisplayMetrics();
        int w=Math.min(dp(490),dm.widthPixels-dp(28)),h=(int)(dm.heightPixels*.87);
        frame.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.AT_MOST));
        getWindow().setLayout(w,fill?h:Math.min(h,frame.getMeasuredHeight()));
    }
    static final class Builder {
        private final Sheet s;
        private View custom;
        private String cancel="取消";
        private Runnable onCancel;
        Builder(Context c){s=new Sheet(c);}
        Builder setTitle(String name){s.line(s.frame,name,19,theme.ink).setTypeface(null,1);return this;}
        Builder setMessage(String text){s.line(s.body,text,14,theme.secondary);return this;}
        Builder content(View v){s.body.addView(v,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT));return this;}
        Builder setView(View v){custom=v;s.fill=true;return this;}
        Builder item(String name,String sub,int style,Runnable action){s.row(s.body,name,sub,style,action);return this;}
        Builder setNegativeButton(String text,DialogInterface.OnClickListener l){
            cancel=text;if(l!=null)onCancel=()->l.onClick(s,BUTTON_NEGATIVE);return this;
        }
        Builder setNeutralButton(String text,DialogInterface.OnClickListener l){return item(text,null,0,()->l.onClick(s,BUTTON_NEUTRAL));}
        Builder setPositiveButton(String text,DialogInterface.OnClickListener l){
            return item(text,null,text.startsWith("删除")||text.startsWith("清空")?2:1,()->l.onClick(s,BUTTON_POSITIVE));
        }
        Builder setItems(String[] items,DialogInterface.OnClickListener l){return setSingleChoiceItems(items,-1,l);}
        Builder setSingleChoiceItems(String[] items,int selected,DialogInterface.OnClickListener l){
            for(int i=0;i<items.length;i++){
                int index=i;
                String[] parts=items[i].split("\\n",2);
                item(parts[0]+(i==selected?"    ✓":""),parts.length==2?parts[1]:null,i==selected?1:0,()->l.onClick(s,index));
            }
            return this;
        }
        Sheet create(){
            if(custom!=null)s.frame.addView(custom,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
            else{
                ScrollView sc=new ScrollView(s.getContext());sc.addView(s.body);
                s.frame.addView(sc,new LinearLayout.LayoutParams(MATCH_PARENT,WRAP_CONTENT,1));
            }
            s.row(s.frame,cancel,null,3,onCancel);s.setContentView(s.frame);return s;
        }
        Sheet show(){Sheet dialog=create();dialog.show();return dialog;}
    }
}
