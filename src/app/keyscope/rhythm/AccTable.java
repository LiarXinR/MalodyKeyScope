package app.keyscope.rhythm;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.Locale;
import static android.view.ViewGroup.LayoutParams.*;
import static app.keyscope.rhythm.Appearance.*;

/** The card and the replay page show the same ten per-hit estimates. */
final class AccTable extends LinearLayout {
    private final boolean small;
    AccTable(Context context,Replay replay,String name,boolean small) {
        super(context);
        this.small=small;
        setOrientation(VERTICAL);
        setPadding(dp(8),dp(6),dp(8),dp(6));
        setBackground(Appearance.shape(this,INSET,EDGE,10));
        boolean known=replay.level>=0 && replay.level<5;
        String played=known?(replay.pro?"Pro ":"")+"ABCDE".charAt(replay.level)+"  ":"";
        TextView original=label(name+"  ·  "+played+percent(replay.acc),MINT,true);
        original.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        original.setSingleLine(false);
        addView(original);
        row("档位","普通","Pro",-1);
        for(int i=0;i<5;i++){
            row(String.valueOf("ABCDE".charAt(i)),percent(replay.malody.percent(i)),
                    percent(replay.malody.percent(i+5)),i==replay.level?(replay.pro?2:1):-1);
        }
        boolean mismatch=known && Math.abs(replay.malody.percent(replay.level+(replay.pro?5:0))-replay.acc)>.0001;
        TextView hint=label(mismatch?"原档换算与实绩有差异，仅供参考":"逐键估算 · Pro 待实测",mismatch?GOLD:SECONDARY,false);
        hint.setSingleLine(false);hint.setTextSize(12);hint.setGravity(Gravity.START);
        addView(hint);
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private static String percent(double value){return String.format(Locale.ROOT,"%.4f%%",value);}
    private TextView label(String s,int color,boolean bold){
        TextView t=new TextView(getContext());t.setText(s);t.setTextColor(color);t.setGravity(Gravity.CENTER);
        t.setTextSize(small?13:15);t.setIncludeFontPadding(false);t.setSingleLine();
        t.setPadding(0,dp(3),0,dp(3));
        if(bold)t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }
    private void row(String name,String normal,String pro,int highlight){
        LinearLayout line=new LinearLayout(getContext());
        addView(line,new LayoutParams(MATCH_PARENT,dp(small?24:32)));
        String[] values={name,normal,pro};
        for(int i=0;i<3;i++){
            boolean selected=i==highlight;
            TextView cell=label(values[i],selected?GOLD:i==0?SECONDARY:INK,selected || i==0);
            cell.setAutoSizeTextTypeUniformWithConfiguration(dp(9),dp(small?13:15),1,android.util.TypedValue.COMPLEX_UNIT_PX);
            if(selected)cell.setBackground(Appearance.shape(cell,CONTROL,0,7));
            line.addView(cell,new LayoutParams(0,MATCH_PARENT,i==0?.55f:1));
        }
    }
}
