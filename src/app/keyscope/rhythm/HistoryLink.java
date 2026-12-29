package app.keyscope.rhythm;

import android.content.*;
import android.app.BroadcastOptions;
import android.os.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Local two-way link. Both sides verify the sending UID and only the host
 * opens its files. There is no remote file path parameter. */
final class HistoryLink {
    private static Messenger receiver;
    private static final class Link {
        final String host;
        final Messenger target;
        Link(String host,Messenger target){this.host=host;this.target=target;}
    }
    private static volatile Link game;
    private static volatile Context client;
    private static final String CONNECT=SettingsReceiver.APP+".REPLAY_CONNECT";
    static void init(Context context){client=context.getApplicationContext();}
    static IBinder inbox(Context context) {
        Context app=context.getApplicationContext();
        if(receiver==null) receiver=new Messenger(new Handler(Looper.getMainLooper(),msg->{
            String host=GameHosts.sender(app,msg.sendingUid);
            if(host==null) return true;
            if(msg.what==SKIN && msg.replyTo!=null && host.equals(GameHosts.last(app))){
                Messenger reply=msg.replyTo;int keys=msg.arg1,ticket=msg.arg2;
                if(keys<1||keys>18)return true;
                String id=KeySkin.active(app,keys);
                KeySkin.worker.execute(()->{
                    try(ParcelFileDescriptor f=id.isEmpty()?null:ParcelFileDescriptor.open(KeySkin.file(app,id),ParcelFileDescriptor.MODE_READ_ONLY)){
                        Message answer=Message.obtain(null,SKIN,keys,ticket,f);
                        answer.getData().putString("skinId",id);
                        reply.send(answer);
                    }catch(IOException|RuntimeException|RemoteException failed){
                        try{reply.send(Message.obtain(null,SKIN,keys,ticket));}catch(RemoteException ignored){}
                    }
                });
                return true;
            }
            if(msg.what==PREFS && host.equals(GameHosts.last(app))) {
                Bundle changes=msg.getData();
                if(changes.containsKey("issueKind")){
                    try{
                        Issue kind=Issue.valueOf(changes.getString("issueKind",""));
                        Diagnostics.record(app,changes.getBoolean("issueReplay")?Issue.Area.GAME_REPLAY:Issue.Area.GAME_RESULT,kind);
                    }catch(IllegalArgumentException ignored){}
                }else SettingsReceiver.applyChanges(app,changes);
            } else if(msg.what==1 && msg.replyTo!=null) {
                game=new Link(host,msg.replyTo);
                SharedPreferences.Editor edit=SettingsReceiver.prefs(app).edit();
                if(!host.equals(GameHosts.last(app)))
                    edit.remove("readerStatus").remove("readerTime").remove("lastMatch");
                edit.putString(GameHosts.KEY,host).putInt("moduleBuild",msg.arg1)
                    .putLong("request",System.currentTimeMillis()).apply();
            }
            return true;
        }));
        return receiver.getBinder();
    }
    private static final int LIST=11,OPEN=12,AUTO=13,MUSIC=10,PREFS=14,DISPLAY=15,STORAGE=16;
    private static boolean queued;
    // All callers are on the main thread. Coalesce slider events without delaying
    // a continuous drag until the finger is lifted.
    static void pushSettings(){
        if(queued || client==null) return;
        queued=true;
        new Handler(Looper.getMainLooper()).postDelayed(()->{
            queued=false;
            Context app=client;
            String host=GameHosts.last(app);
            if(host.isEmpty()) return;
            Link link=game;
            if(link!=null && host.equals(link.host)){
                Message update=Message.obtain(null,DISPLAY);
                update.setData(SettingsReceiver.snapshot(app));
                try {link.target.send(update);return;} catch(RemoteException ignored){}
            }
            // The App may have restarted while the game is still visible in split screen.
            if(Build.VERSION.SDK_INT>=34) try {
                Intent i=new Intent(CONNECT).setPackage(host).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra("refreshDisplay",true);
                app.sendBroadcast(i,null,BroadcastOptions.makeBasic().setShareIdentityEnabled(true)
                    .setDeferralPolicy(BroadcastOptions.DEFERRAL_POLICY_NONE).toBundle());
            } catch(RuntimeException ignored){}
        },32);
    }
    private Messenger appEndpoint;
    static void pushJudge(int od,boolean tails){
        Link link=game;
        if(link==null) return;
        try {link.target.send(Message.obtain(null,PREFS,od,tails?1:0));}
        catch(RemoteException ignored){}
    }
    boolean sendPreferences(Bundle data){
        if(appEndpoint==null) return false;
        Message m=Message.obtain(null,PREFS);m.setData(data);
        try {appEndpoint.send(m);return true;} catch(RemoteException ignored){return false;}
    }
    int targetOd(){return od;}
    boolean useTails(){return tails;}
    void judge(int value,boolean tail){
        od=value;tails=tail;
        Bundle b=new Bundle();b.putInt("od",value);b.putBoolean("tails",tail);
        SettingsReceiver.publish(panel,b);
    }
    private final ReplayStore.Index indexCache=new ReplayStore.Index();
    private interface Reader<T> {T read(DataInputStream in) throws Exception;}
    // The game can be frozen while its binder is still alive. Ask the system to
    // deliver a user-initiated connection request before writing to the pipe.
    // The broadcast carries no path, hash, replay, or file descriptor.
    private static Link connectForRead() throws IOException {
        Context app=client;
        String host=app==null?"":GameHosts.last(app);
        if(host.isEmpty()) throw new IOException("请先打开要联动的 Malody V，再返回这里读取成绩");
        if(Build.VERSION.SDK_INT>=34) {
            CountDownLatch ready=new CountDownLatch(1);
            Messenger ack=new Messenger(new Handler(Looper.getMainLooper(),m->{
                if(m.what==1 && m.replyTo!=null && host.equals(GameHosts.sender(app,m.sendingUid))
                        && host.equals(GameHosts.last(app))){
                    game=new Link(host,m.replyTo);ready.countDown();
                }
                return true;
            }));
            Intent request=new Intent(CONNECT).setPackage(host).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra("reply",ack);
            try {
                BroadcastOptions options=BroadcastOptions.makeBasic().setShareIdentityEnabled(true)
                    .setDeferralPolicy(BroadcastOptions.DEFERRAL_POLICY_NONE);
                app.sendBroadcast(request,null,options.toBundle());
                if(!ready.await(2500,TimeUnit.MILLISECONDS))
                    throw new IOException("游戏端未响应，请切到 Malody 再返回，更新后请重启游戏");
            } catch(InterruptedException ex) {
                Thread.currentThread().interrupt();throw new IOException("读取已取消");
            } catch(SecurityException ex){throw new IOException("系统未允许回放联动");}
        }
        Link link=game;
        if(link==null || !host.equals(link.host) || !link.target.getBinder().isBinderAlive())
            throw new IOException("请先打开 Malody V（"+GameHosts.label(app,host)+"），再切回 App 读取成绩");
        return link;
    }
    static void music(String hash,OutputStream sink,java.util.function.BooleanSupplier cancelled) throws Exception {
        request(MUSIC,0,hash,in->{
            String problem=in.readUTF();
            if(!problem.isEmpty()) throw new IOException(problem);
            int left=in.readInt();
            if(left<=0 || left>ReplayStore.AUDIO_LIMIT) throw new IOException("音乐长度无效");
            byte[] block=new byte[65536];
            while(left>0) {
                if(cancelled.getAsBoolean()) throw new IOException("已退出预览");
                int n=Math.min(left,block.length);
                in.readFully(block,0,n);sink.write(block,0,n);left-=n;
            }
            return null;
        });
    }
    static long ratingBytes(boolean clear,String host)throws Exception{
        if(client==null || host.isEmpty() || !host.equals(GameHosts.last(client)))throw new IOException("请先连接游戏");
        return request(STORAGE,clear?1:0,host,in->{
            String error=in.readUTF();if(!error.isEmpty())throw new IOException(error);
            return in.readLong();
        });
    }
    static ReplayStore.Page page(int offset,String chart,String query,int order) throws Exception {
        return request(LIST,offset,chart,query,order,ReplayStore.Page::receive);
    }
    static ReplayStore.Analysis open(ReplayStore.Row row) throws Exception {
        return request(OPEN,row.index,row.id,in->ReplayStore.receive(in,null));
    }
    static ReplayStore.Analysis request(Replay manual) throws Exception {
        return request(AUTO,0,manual==null?null:manual.md5,in->ReplayStore.receive(in,manual));
    }
    private static <T> T request(int kind,int index,String hash,Reader<T> reader) throws Exception {
        return request(kind,index,hash,"",0,reader);
    }
    private static <T> T request(int kind,int index,String hash,String query,int order,Reader<T> reader) throws Exception {
        Link link=connectForRead();
        Messenger target=link.target;
        ParcelFileDescriptor[] pipe=ParcelFileDescriptor.createPipe();
        try(ParcelFileDescriptor.AutoCloseInputStream input=new ParcelFileDescriptor.AutoCloseInputStream(pipe[0])) {
            try(ParcelFileDescriptor writer=pipe[1]) {
                Message msg=Message.obtain(null,kind,index,order);
                msg.obj=writer;
                if(hash!=null) msg.getData().putString("hash",hash);
                if(!query.isEmpty()) msg.getData().putString("query",query);
                try {target.send(msg);} catch(RemoteException ex){throw new IOException("游戏已断开，请重新启动 Malody");}
            }
            Handler timeout=new Handler(Looper.getMainLooper());
            java.util.concurrent.atomic.AtomicBoolean expired=new java.util.concurrent.atomic.AtomicBoolean();
            Runnable stop=()->{expired.set(true);try {input.close();} catch(Exception ignored){}};
            timeout.postDelayed(stop,kind==CURRENT_SKIN?3000:30000);
            try {
                T value=reader.read(new DataInputStream(new BufferedInputStream(input)));
                if(!link.host.equals(GameHosts.last(client))) throw new IOException("成绩来源已切换，请重新读取");
                return value;
            }
            catch(EOFException ex){throw new IOException("回放联动中断，更新后请重启游戏");}
            catch(IOException ex){
                if(expired.get()) throw new IOException("在游戏里查找谱面超时，请重试");
                throw ex;
            }
            finally {timeout.removeCallbacks(stop);}
        }
    }

    private final Panel panel;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Messenger endpoint;
    private final BroadcastReceiver connection=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){
            if(Build.VERSION.SDK_INT<34 || panel.closed || !CONNECT.equals(intent.getAction())) return;
            if(uid<0 || getSentFromUid()!=uid || !SettingsReceiver.APP.equals(getSentFromPackage())) return;
            if(intent.getBooleanExtra("refreshDisplay",false)){panel.refreshSettings();return;}
            Messenger reply=intent.getParcelableExtra("reply",Messenger.class);
            if(reply==null) return;
            Message ack=Message.obtain(null,1);ack.replyTo=endpoint;
            try {reply.send(ack);} catch(RemoteException ignored){}
        }
    };
    private boolean registered;
    private volatile int serial,settlement;
    private int uid=-1,od=80;
    private volatile boolean showResult=true,summaryEnabled=true,summaryChart=Options.DEFAULT_CHART_PAGE;
    private volatile int summaryRows=Options.LANE_DISPLAY;
    boolean chartPage(){return summaryChart;}
    int summaryRows(){return summaryRows;}
    private boolean tails=true,result,playback;
    private String replayKey,replayPayload;
    boolean needsPlayback(){return summaryEnabled||panel.replayLanes();}
    String playbackKey(){return playing&&playback?replayKey:null;}
    String playbackData(){return replayPayload;}
    boolean enabled(){return summaryEnabled;}
    boolean conversion(){return showResult;}
    private volatile boolean playing;
    private long started;
    private String resultId;
    HistoryLink(Panel panel) {
        this.panel=panel;
        endpoint=new Messenger(new Handler(Looper.getMainLooper(),this::accept));
        if(Build.VERSION.SDK_INT>=34) {
            try {
                panel.a.registerReceiver(connection,new IntentFilter(CONNECT),Context.RECEIVER_EXPORTED);
                registered=true;
            } catch(RuntimeException ex){Log.w("InsightCard","History receiver unavailable");}
        }
    }
    void settings(Bundle b) {
        showResult=b.getBoolean("result",true);
        summaryEnabled=b.getBoolean("summaryEnabled",showResult);
        summaryChart=b.getBoolean("summaryChart",Options.DEFAULT_CHART_PAGE);
        summaryRows=Options.resultRows(b.getBoolean("summaryNumbers",true),
            b.getBoolean("summaryBars",true),b.getBoolean("summaryHands",true));
        tails=b.getBoolean("tails",true);od=b.getInt("od",80);
        panel.syncJudge(od,tails);
    }
    void connect(Bundle b) {
        uid=b.getInt("uid",-1);
        IBinder binder=b.getBinder("history");
        appEndpoint=null;
        if(binder==null || uid<0) return;
        Message msg=Message.obtain(null,1);msg.arg1=GameHosts.BUILD;msg.replyTo=endpoint;
        appEndpoint=new Messenger(binder);
        try {appEndpoint.send(msg);Log.i("InsightCard","Companion connected: "+panel.a.getPackageName());}
        catch(RemoteException e){Log.w("InsightCard","History link unavailable");}
    }
    private static final int SKIN=17,SCAN_SKINS=18,READ_SKIN=19,CURRENT_SKIN=20;
    static KeySkin currentSkin(int keys,String style)throws Exception{
        return request(CURRENT_SKIN,keys,null,style,0,in->in.readBoolean()?KeySkin.read(in,keys):null);
    }
    static List<GameSkins.Item> skins()throws Exception{
        return request(SCAN_SKINS,0,null,in->{
            String why=in.readUTF();if(!why.isEmpty())throw new IOException(why);
            int n=in.readInt();SkinPack.check(n>=0&&n<=GameSkins.LIMIT,"皮肤列表异常");
            List<GameSkins.Item> items=new ArrayList<>();
            for(int i=0;i<n;i++)items.add(new GameSkins.Item(in));
            items.sort(Comparator.comparingInt((GameSkins.Item v)->v.keys).thenComparing(v->v.title,String.CASE_INSENSITIVE_ORDER));
            return items;
        });
    }
    static void readSkin(String id,OutputStream out)throws Exception{
        request(READ_SKIN,0,id,in->{
            String why=in.readUTF();if(!why.isEmpty())throw new IOException(why);
            SkinPack.copy(in,out,64<<20);return null;
        });
    }
    private java.util.function.Consumer<KeySkin> skinCallback;
    private int skinTicket,skinKeys;
    private String savedSkinId;
    private KeySkin savedSkin;
    void clearSkin(){skinTicket++;skinCallback=null;}
    void skin(int keys,java.util.function.Consumer<KeySkin> cb){
        clearSkin();
        String id=panel.manualSkin(keys);
        if("".equals(id)){savedSkin=null;cb.accept(null);return;}
        if(savedSkin!=null&&savedSkin.keys==keys&&savedSkinId!=null&&savedSkinId.equals(id)){
            cb.accept(savedSkin);return;
        }
        skinKeys=keys;skinCallback=cb;
        int ticket=skinTicket;
        requestSkin(ticket);
        ui.postDelayed(()->{
            if(ticket!=skinTicket||skinCallback==null||panel.closed)return;
            panel.refreshSettings();
            ui.postDelayed(()->requestSkin(ticket),350);
        },650);
        ui.postDelayed(()->finishSkin(ticket,null,null),2300);
    }
    private void requestSkin(int ticket){
        if(ticket!=skinTicket||skinCallback==null||panel.closed||appEndpoint==null)return;
        Message m=Message.obtain(null,SKIN,skinKeys,ticket);m.replyTo=endpoint;
        try{appEndpoint.send(m);}catch(RemoteException ignored){}
    }
    private void finishSkin(int ticket,String id,KeySkin skin){
        if(ticket!=skinTicket||skinCallback==null||panel.closed)return;
        if(skin!=null){savedSkinId=id;savedSkin=skin;}
        java.util.function.Consumer<KeySkin> cb=skinCallback;
        clearSkin();cb.accept(skin);
    }
    private boolean accept(Message msg) {
        if(msg.what==DISPLAY && uid>=0 && msg.sendingUid==uid && !panel.closed) {
            panel.pushedSettings(msg.getData());
            return true;
        }
        if(msg.what==PREFS && uid>=0 && msg.sendingUid==uid && !panel.closed){
            if(msg.arg1>=0 && msg.arg1<=100){
                od=msg.arg1;tails=msg.arg2!=0;
                panel.syncJudge(od,tails);
            }
            return true;
        }
        if(msg.what==SKIN&&msg.obj==null&&uid>=0&&msg.sendingUid==uid&&msg.arg1==skinKeys){
            finishSkin(msg.arg2,null,null);return true;
        }
        if(!(msg.obj instanceof ParcelFileDescriptor)) return true;
        ParcelFileDescriptor pipe=(ParcelFileDescriptor)msg.obj;
        if(msg.what==SKIN && uid>=0 && msg.sendingUid==uid && !panel.closed &&
            msg.arg2==skinTicket && msg.arg1==skinKeys && skinCallback!=null){
            int ticket=skinTicket,keys=msg.arg1;
            String id=msg.getData().getString("skinId");
            KeySkin.worker.execute(()->{
                try{
                    KeySkin skin=KeySkin.read(new ParcelFileDescriptor.AutoCloseInputStream(pipe),keys);
                    panel.a.runOnUiThread(()->finishSkin(ticket,id,skin));
                }catch(IOException|RuntimeException failed){
                    panel.a.runOnUiThread(()->finishSkin(ticket,null,null));
                }
            });
            return true;
        }
        if(uid<0 || msg.sendingUid!=uid || panel.closed || (msg.what!=AUTO && msg.what!=LIST && msg.what!=OPEN && msg.what!=MUSIC && msg.what!=STORAGE && msg.what!=SCAN_SKINS && msg.what!=READ_SKIN && msg.what!=CURRENT_SKIN)) {
            try {pipe.close();} catch(IOException ignored){}
            return true;
        }
        final String hash=msg.getData().getString("hash");
        final int kind=msg.what,index=msg.arg1,order=msg.arg2;
        final String query=msg.getData().getString("query","");
        if(kind==CURRENT_SKIN){
            panel.live.skinFolder(index,folder->KeySkin.worker.execute(()->{
                try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new ParcelFileDescriptor.AutoCloseOutputStream(pipe)))){
                    if(!playing&&!panel.closed&&index>=1&&index<=18)KeySkin.current(panel.a,index,query,folder,out);
                }catch(Exception ignored){}
            }));
            return true;
        }
        if(kind==SCAN_SKINS||kind==READ_SKIN){
            KeySkin.worker.execute(()->{
                try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new ParcelFileDescriptor.AutoCloseOutputStream(pipe)))){
                    if(playing){out.writeUTF("请在游玩结束后识别皮肤");return;}
                    GameSkins.serve(panel.a.getExternalFilesDir(null),kind==READ_SKIN?(hash==null?"":hash):null,out);
                }catch(IOException|RuntimeException ignored){}
            });
            return true;
        }
        if(kind==STORAGE){
            panel.library.history(()->{
                try(DataOutputStream out=new DataOutputStream(new ParcelFileDescriptor.AutoCloseOutputStream(pipe))){
                    if(playing || !panel.a.getPackageName().equals(hash)) {out.writeUTF("请在游戏主菜单操作");return;}
                    File[] files=new File(panel.a.getCacheDir(),"keyscope-ratings").listFiles();
                    long bytes=0;
                    if(files!=null)for(File f:files){
                        if(!f.isFile() || !f.getName().endsWith(".bin"))continue;
                        long n=f.length();if(index==0 || f.delete()) bytes+=n;
                    }
                    out.writeUTF("");out.writeLong(bytes);
                }catch(IOException ignored){}
            });
            return true;
        }
        int ticket=++serial;
        ReplayStore store=panel.library.history();
        panel.library.history(()->{
            try(DataOutputStream out=new DataOutputStream(new BufferedOutputStream(new ParcelFileDescriptor.AutoCloseOutputStream(pipe)))) {
                ReplayStore.Analysis item=null;
                ReplayStore.Page list=null;
                try {
                    if(playing) throw new IOException("游玩或播放回放时暂停历史分析");
                    if(kind==MUSIC) {
                        File music=store.music(hash,()->serial!=ticket);
                        try(FileInputStream in=new FileInputStream(music)) {
                            int left=(int)in.getChannel().size();
                            if(left<=0 || left>ReplayStore.AUDIO_LIMIT) throw new IOException("音频过大");
                            out.writeUTF("");out.writeInt(left);
                            byte[] block=new byte[65536];
                            while(left>0 && ticket==serial && !panel.closed) {
                                int n=in.read(block,0,Math.min(block.length,left));
                                if(n<0) return;
                                out.write(block,0,n);left-=n;
                            }
                            if(left==0) Log.i("InsightCard","Preview music ready");
                        }
                        return;
                    }
                    if(kind==LIST) list=store.page(index,hash,indexCache,query,order,()->serial!=ticket);
                    else if(kind==OPEN) item=store.select(index,hash,()->serial!=ticket);
                    else item=hash==null?store.latest(null,0,()->serial!=ticket):store.analyze(null,hash,()->serial!=ticket);
                } catch(Exception e) {out.writeUTF(reason(e));return;}
                if(list!=null){list.write(out);Log.i("InsightCard","History list ready");return;}
                ReplayStore.write(out,item);
                Log.i("InsightCard","History matched");
            } catch(IOException ignored) {}
        });
        return true;
    }
    private static String reason(Exception e) {
        return e.getClass()==IOException.class && e.getMessage()!=null?e.getMessage():"回放读取失败，文件可能仍在保存";
    }
    void scene(CardState.Scene scene) {
        if(scene==CardState.Scene.OTHER) return;
        settlement++;resultId=null;
        result=scene==CardState.Scene.RESULT;
        if(scene==CardState.Scene.PLAY || scene==CardState.Scene.REPLAY) {
            boolean replay=scene==CardState.Scene.REPLAY;
            if(!playing || playback!=replay) {
                started=System.currentTimeMillis();
                replayKey=replayPayload=null;
            }
            playback=replay;
            playing=true;serial++;
            return;
        }
        playing=false;
        if(!result) {
            started=0;
            playback=false;
            replayKey=replayPayload=null;
            return;
        }
        if(!enabled()) return;
        panel.message(playback?"成绩回放":"本局成绩","正在核对回放与谱面…");
        int token=settlement;
        if(playback && replayKey!=null && replayPayload!=null) {
            begin(replayKey,replayPayload);
            return;
        }
        ui.postDelayed(()->{
            if(token!=settlement || resultId!=null) return;
            if(playback && replayKey!=null) begin(replayKey,replayPayload);
            else panel.message("成绩换算","未确认结算记录，可在 App 中读取已保存回放。");
        },6500);
    }
    void capture(String key,String payload,boolean watching) {
        if(!(watching?needsPlayback():enabled()) || key==null || !key.matches("[a-fA-F0-9]{32}/[0-9]{10}/[0-9]{10}")) return;
        if(watching) {
            if(!playing || !playback) return;
            replayKey=key;replayPayload=payload;
            Log.i("InsightCard",payload==null?"Playback identity ready":"Playback record ready");
        } else if(result && resultId==null) {
            if(playback && replayKey!=null && !key.equalsIgnoreCase(replayKey)) begin(replayKey,replayPayload);
            else begin(key,payload);
        }
    }
    private void begin(String key,String payload) {
        resultId=key;
        replayPayload=payload;
        Log.i("InsightCard",payload==null?"Result identity ready":"Result record ready");
        attempt(settlement,0);
    }
    private void attempt(int token,int retry) {
        if(token!=settlement || panel.closed) return;
        String key=resultId,payload=replayPayload;
        long since=started;
        boolean historical=playback;
        ReplayStore store=panel.library.history();
        final int target=od;final boolean tail=tails;
        panel.library.history(()->{
            if(token!=settlement) return;
            try {
                Replay file=store.recordedFile(key,payload,historical,since,()->token!=settlement);
                Chart chart=store.currentChart(file.md5,()->token!=settlement);
                ReplayStore.Analysis a=new ReplayStore.Analysis(file,chart);
                if(token!=settlement)return;
                LaneAcc totals=null;
                if(summaryRows!=0&&LaneAcc.supported(chart.keys)){
                    LaneAcc meter=new LaneAcc(chart.keys);
                    try{
                        file.visitGrades(meter::recorded);
                        if(meter.complete(chart.notes))totals=meter;
                    }catch(IOException incomplete){ /* Keep the score and chart available. */ }
                }
                LaneAcc complete=totals;
                Rejudge score=null;
                String note=null;
                if(showResult){
                    try{
                        if(chart.keys!=4)throw new IOException("目前只支持换算 4K 谱面的 OD 成绩");
                        file.decode(chart);
                        score=a.score(target,tail);
                    }catch(IOException unavailable){
                        note=reason(unavailable);
                    }
                }
                Rejudge j=score;
                String warning=note;
                ui.post(()->{
                    if(token!=settlement || panel.closed) return;
                    Log.i("InsightCard","Result matched");
                    panel.summary(a,j,target,tail,historical,complete,warning);
                });
            } catch(Exception e) {
                ui.postDelayed(()->{
                    if(token!=settlement || panel.closed) return;
                    if(retry<3 && (store.inventory.isEmpty() || (!historical && payload==null))) attempt(token,retry+1);
                    else{
                        Bundle issue=new Bundle();
                        issue.putString("issueKind",Issue.classify(e).name());
                        issue.putBoolean("issueReplay",historical);
                        sendPreferences(issue);
                        panel.message(historical?"成绩回放":"本局成绩",reason(e));
                    }
                },600L*(retry+1));
            }
        });
    }
    void pause(){settlement++;ui.removeCallbacksAndMessages(null);}
    void close(){
        pause();serial++;uid=-1;
        if(registered){panel.a.unregisterReceiver(connection);registered=false;}
    }
}
