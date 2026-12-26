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
    private static volatile Messenger game;
    private static volatile Context client;
    private static final String HOST="me.mugzone.emiria",CONNECT=SettingsReceiver.APP+".REPLAY_CONNECT";
    static void init(Context context){client=context.getApplicationContext();}
    static IBinder inbox(Context context) {
        Context app=context.getApplicationContext();
        if(receiver==null) receiver=new Messenger(new Handler(Looper.getMainLooper(),msg->{
            String[] names=app.getPackageManager().getPackagesForUid(msg.sendingUid);
            if(names!=null && Arrays.asList(names).contains(HOST)) {
                if(msg.what==PREFS) SettingsReceiver.applyChanges(app,msg.getData());
                else if(msg.replyTo!=null) game=msg.replyTo;
            }
            return true;
        }));
        return receiver.getBinder();
    }
    private static final int LIST=11,OPEN=12,AUTO=13,MUSIC=10,PREFS=14;
    private Messenger appEndpoint;
    static void pushJudge(int od,boolean tails){
        Messenger target=game;
        if(target==null) return;
        try {target.send(Message.obtain(null,PREFS,od,tails?1:0));}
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
    private static Messenger connectForRead() throws IOException {
        Context app=client;
        if(Build.VERSION.SDK_INT>=34 && app!=null) {
            CountDownLatch ready=new CountDownLatch(1);
            Messenger ack=new Messenger(new Handler(Looper.getMainLooper(),m->{
                String[] packages=app.getPackageManager().getPackagesForUid(m.sendingUid);
                if(packages!=null && Arrays.asList(packages).contains(HOST) && m.replyTo!=null){
                    game=m.replyTo;ready.countDown();
                }
                return true;
            }));
            Intent request=new Intent(CONNECT).setPackage(HOST).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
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
        Messenger target=game;
        if(target==null || !target.getBinder().isBinderAlive()) throw new IOException("请先启动 Malody V，再切回本 App读取成绩");
        return target;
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
        Messenger target=connectForRead();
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
            timeout.postDelayed(stop,30000);
            try {return reader.read(new DataInputStream(new BufferedInputStream(input)));}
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
            Messenger reply=intent.getParcelableExtra("reply",Messenger.class);
            if(reply==null) return;
            Message ack=Message.obtain(null,1);ack.replyTo=endpoint;
            try {reply.send(ack);} catch(RemoteException ignored){}
        }
    };
    private boolean registered;
    private volatile int serial,settlement;
    private int uid=-1,od=80;
    private volatile boolean showResult=true;
    private boolean tails=true,result,playback;
    private String replayKey,replayPayload;
    boolean enabled(){return showResult;}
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
    void connect(Bundle b) {
        showResult=b.getBoolean("result",true);
        tails=b.getBoolean("tails",true);od=b.getInt("od",80);
        panel.syncJudge(od,tails);
        uid=b.getInt("uid",-1);
        IBinder binder=b.getBinder("history");
        if(binder==null || uid<0) return;
        Message msg=Message.obtain(null,1);msg.replyTo=endpoint;
        appEndpoint=new Messenger(binder);
        try {appEndpoint.send(msg);}
        catch(RemoteException e){Log.w("InsightCard","History link unavailable");}
    }
    private boolean accept(Message msg) {
        if(msg.what==PREFS && uid>=0 && msg.sendingUid==uid && !panel.closed){
            if(msg.arg1>=0 && msg.arg1<=100){
                od=msg.arg1;tails=msg.arg2!=0;
                panel.syncJudge(od,tails);
            }
            return true;
        }
        if(!(msg.obj instanceof ParcelFileDescriptor)) return true;
        ParcelFileDescriptor pipe=(ParcelFileDescriptor)msg.obj;
        if(uid<0 || msg.sendingUid!=uid || panel.closed || (msg.what!=AUTO && msg.what!=LIST && msg.what!=OPEN && msg.what!=MUSIC)) {
            try {pipe.close();} catch(IOException ignored){}
            return true;
        }
        final String hash=msg.getData().getString("hash");
        final int kind=msg.what,index=msg.arg1,order=msg.arg2;
        final String query=msg.getData().getString("query","");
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
        if(!showResult) return;
        panel.message(playback?"成绩回放":"本局 OD 分析","正在核对回放与谱面…");
        int token=settlement;
        if(playback && replayKey!=null && replayPayload!=null) {
            begin(replayKey,replayPayload);
            return;
        }
        ui.postDelayed(()->{
            if(token!=settlement || resultId!=null) return;
            if(playback && replayKey!=null) begin(replayKey,replayPayload);
            else panel.message("OD 分析","未确认结算记录，可在 App 中读取已保存回放。");
        },6500);
    }
    void capture(String key,String payload,boolean watching) {
        if(!showResult || key==null || !key.matches("[a-fA-F0-9]{32}/[0-9]{10}/[0-9]{10}")) return;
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
                ReplayStore.Analysis a=store.recorded(key,payload,historical,since,()->token!=settlement);
                if(token!=settlement) return;
                Rejudge j=a.score(target,tail);
                ui.post(()->{
                    if(token!=settlement || panel.closed) return;
                    Log.i("InsightCard","Result matched");
                    panel.summary(a,j,target,tail,historical);
                });
            } catch(Exception e) {
                ui.postDelayed(()->{
                    if(token!=settlement || panel.closed) return;
                    if(retry<3 && (store.inventory.isEmpty() || (!historical && payload==null))) attempt(token,retry+1);
                    else panel.message(historical?"成绩回放":"本局 OD 分析",reason(e));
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
