package app.keyscope.rhythm;

import android.content.Context;
import android.graphics.Typeface;
import android.widget.TextView;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;


/** Both replay viewers use the same prepared timeline and chart-time coordinates. */
final class ReplayDifficulty extends TextView {
    private CompletableFuture<LiveSections> pending;
    private LiveSections sections;
    private LiveSections.Part shown;
    private int position;

    ReplayDifficulty(Context context){
        super(context);
        setTextColor(Appearance.theme.gold);
        setTypeface(Typeface.DEFAULT_BOLD);
        setTextSize(14);
        setSingleLine();
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        setAutoSizeTextTypeUniformWithConfiguration(9,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
    }
    static CompletableFuture<LiveSections> prepare(ReplayStore.Analysis item,Executor worker,int flags){
        return CompletableFuture.supplyAsync(()->Analyser.live(item.c,item.r.rate,flags),worker);
    }
    void bind(CompletableFuture<LiveSections> task){
        if(pending==task) return;
        pending=task;sections=null;shown=null;
        setText("正在计算分段难度…");
        task.whenCompleteAsync((result,error)->{
            if(pending!=task) return;
            if(error!=null){setText("当前段难度暂不可用");return;}
            sections=result;seek(position);
        },getContext().getMainExecutor());
    }
    void seek(int ms){
        position=ms;
        if(sections==null) return;
        LiveSections.Part part=sections.at(ms);
        if(shown==part) return;
        shown=part;
        setText("当前段   "+part.summary());
    }
}
