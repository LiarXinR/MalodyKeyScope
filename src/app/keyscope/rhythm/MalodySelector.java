package app.keyscope.rhythm;

import android.content.Context;
import android.view.Gravity;
import android.widget.*;
import java.util.function.IntConsumer;
import static android.view.ViewGroup.LayoutParams.*;

/** A-E and Pro are independent choices. Binding a new replay is silent. */
final class MalodySelector extends LinearLayout {
    private final TextView[] letters=new TextView[5];
    private final CompoundButton pro;
    private final IntConsumer change;
    private int selected=-1;
    MalodySelector(Context context,Panel panel,IntConsumer change) {
        super(context);
        this.change=change;
        boolean small=panel!=null;
        int h=dp(small?32:44);
        setGravity(Gravity.CENTER_VERTICAL);
        if(small) pro=new CardControls.Toggle(panel);
        else {Switch sw=new Switch(context);Appearance.tint(sw);pro=sw;}
        for(int i=0;i<5;i++){
            final int letter=i;
            TextView t=letters[i]=new TextView(context);
            t.setGravity(Gravity.CENTER);t.setIncludeFontPadding(false);
            t.setText("ABCDE".substring(i,i+1));t.setTextSize(small?14:16);
            t.setOnClickListener(v->choose(letter+(pro.isChecked()?5:0)));
            LayoutParams lp=new LayoutParams(0,h,1);
            lp.setMargins(dp(2),dp(3),dp(2),dp(3));addView(t,lp);
        }
        pro.setText("Pro");pro.setTextSize(small?13:15);pro.setTextColor(Appearance.theme.ink);
        pro.setPadding(dp(6),0,pro.getPaddingRight(),0);
        addView(pro,new LayoutParams(WRAP_CONTENT,h));
        bind(2);
        pro.setOnCheckedChangeListener((v,on)->choose(selected%5+(on?5:0)));
    }
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private void choose(int index){
        if(index==selected)return;
        bind(index);change.accept(index);
    }
    void bind(int index){
        selected=index;
        pro.setChecked(index>=5);
        for(int i=0;i<5;i++)Appearance.button(letters[i],i==index%5);
    }
    static String counts(Replay replay,int index) {
        int[] n=replay.malody.counts[index];
        return "BEST "+n[0]+"   COOL "+n[1]+"   GOOD "+n[2]+"   MISS "+n[3];
    }
}
