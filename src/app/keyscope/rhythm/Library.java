package app.keyscope.rhythm;

import android.os.*;
import android.util.Log;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

/** Only enumerate the game's external files/chart tree. OPEN is evidence of
 * a read, not a selection event. Collapse bursts and label uncertain results. */
final class Library {
    private final File root;
    private final Panel panel;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=background("InsightCharts");
    // Keep expensive estimates off the file/selection queue. Only feed the pool
    // one chart per lane, so large folders never pin every parsed chart in RAM.
    private final ThreadPoolExecutor estimates=new ThreadPoolExecutor(1,4,15,TimeUnit.SECONDS,new LinkedBlockingQueue<>(),job->{
        Thread t=new Thread(job,"InsightCandidates");
        t.setPriority(Thread.NORM_PRIORITY-2);
        return t;
    });
    void setThreads(int count){
        estimates.setCorePoolSize(Math.max(1,Math.min(4,count)));
    }
    private final ExecutorService scanner=background("InsightScan");
    static ExecutorService background(String name) {
        return Executors.newSingleThreadExecutor(job->{
            Thread t=new Thread(job,name);
            t.setPriority(Thread.NORM_PRIORITY-2);
            return t;
        });
    }
    private final Map<File,FileObserver> watches=new HashMap<>();
    private final ArrayList<File> files=new ArrayList<>();
    private final ConcurrentHashMap<File,Long> ignore=new ConcurrentHashMap<>();
    private final LinkedHashSet<File> batch=new LinkedHashSet<>();
    private final Runnable settle=this::settle;
    private volatile int generation;
    private volatile int request;
    private boolean stopped,scanning;
    private boolean suspended,dirty,restartMenu;
    private boolean inBrowser;
    private volatile boolean room;
    private final ChartMatcher matcher=new ChartMatcher();
    private final ExecutorService history=background("InsightHistory");
    private final ChartMatcher historyLookup=new ChartMatcher();
    private volatile List<File> inventory=Collections.emptyList();
    private volatile File preferred;
    ReplayStore history() {
        List<File> list=inventory;
        if(preferred!=null && list.contains(preferred)) {
            list=new ArrayList<>(list);
            Collections.swap(list,0,list.indexOf(preferred));
        }
        return new ReplayStore(root,list,historyLookup);
    }
    void history(Runnable work) {history.execute(work);}
    private String roomKey;
    private boolean pickAfterScan;
    private final Selection selection=new Selection();
    private ChartPaths paths;
    private String currentPath;
    private int missScans;
    private long nextMissScan;
    private boolean scanAgain;
    private final Runnable scanChanges=()->{
        if(stopped) return;
        if(suspended){dirty=true;return;}
        if(scanning) scanAgain=true;
        else scan();
    };
    private void scheduleChanges(){
        ui.removeCallbacks(scanChanges);
        ui.postDelayed(scanChanges,550);
    }
    private void scanDone(){
        scanning=false;
        if(scanAgain){scanAgain=false;scheduleChanges();}
    }
    private List<File> recent=Collections.emptyList();
    private List<Difficulty> menu;
    private boolean byStar,descending;
    private double menuRate;
    private boolean computing;
    private final Map<Difficulty,android.widget.TextView> options=new HashMap<>();
    // Worker-owned and bounded by note count as well as entry count.
    private final LinkedHashMap<File,Chart> cache=new LinkedHashMap<>(16,.75f,true);
    private int cachedNotes;
    private String lastDiagnostic="";
    private int missingSamples;
    Library(Panel panel,File dir) {
        this.panel=panel;
        estimates.allowCoreThreadTimeOut(true);
        root=dir==null?null:new File(dir,"chart");
    }
    private static boolean supported(String name) {
        String s=name.toLowerCase(Locale.ROOT);
        return s.endsWith(".mc") || s.endsWith(".osu");
    }
    void scan() {
        if(scanning) return;
        stopped=false;
        scanning=true;
        int token=generation;
        panel.status("正在扫描本地谱库…");
        scanner.execute(()->{
            Set<File> watched=new HashSet<>();
            List<File> found=new ArrayList<>(), dirs=new ArrayList<>();
            boolean partial=false;
            try {
                if(root==null || !root.isDirectory() || !root.getCanonicalFile().equals(root.getAbsoluteFile()))
                    throw new IOException("找不到 files/chart");
                ArrayDeque<File> queue=new ArrayDeque<>();
                queue.add(root);
                while(!queue.isEmpty() && !Thread.currentThread().isInterrupted()) {
                    if(token!=generation) return;
                    if(dirs.size()>=6000 || found.size()>=30000) {partial=true;break;}
                    File dir=queue.remove();
                    dirs.add(dir);
                    File[] entries=dir.listFiles();
                    if(entries==null) {partial=true;continue;}
                    boolean charts=false;
                    for(File f:entries) {
                        if(f.getName().startsWith(".")) continue;
                        if(f.isDirectory()) {
                            if(f.getCanonicalFile().equals(f.getAbsoluteFile())) queue.add(f);
                        } else if(supported(f.getName()) && f.isFile() && f.getCanonicalFile().equals(f.getAbsoluteFile())) {
                            found.add(f); charts=true;
                        }
                    }
                    if((charts || dir.equals(root)) && watched.size()<2048) {
                        watched.add(dir);
                        if(!watches.containsKey(dir)) observe(dir,token);
                    }
                    else if(charts) partial=true;
                }
                if(token!=generation) return;
                watches.entrySet().removeIf(e->{
                    if(watched.contains(e.getKey())) return false;
                    e.getValue().stopWatching();
                    return true;
                });
                Collections.sort(found,(x,y)->x.getPath().compareToIgnoreCase(y.getPath()));
                String summary=found.isEmpty()?"chart 中未找到 .mc / .osu":
                        found.size()+" 张谱  ·  "+watches.size()+" 个监听目录"+(partial?"  ·  部分扫描":"");
                Log.i("InsightCard",summary);
                String notice=found.isEmpty()?summary:partial?"谱库扫描未完成":"";
                ChartPaths index=new ChartPaths(root,found);
                ui.post(()->{if(token==generation) {
                    scanDone();
                    paths=index;
                    files.clear();files.addAll(found);panel.status(notice);
                    inventory=found;
                    if(room && roomKey!=null) matchRoom(roomKey);
                    if(pickAfterScan) {pickAfterScan=false;panel.pick();}
                    if(currentPath!=null && !room && selection.visible) selected(currentPath);
                    if(!batch.isEmpty()) scheduleSettle();
                    else if(!recent.isEmpty()) {
                        List<File> updated=group(recent);
                        updated.retainAll(new HashSet<>(files));
                        if(!updated.equals(recent)) {
                            remember(updated);
                            if(updated.isEmpty()) leaveSelection();
                            else if(selection.showingMenu) showMenu();
                        }
                    }
                }});
            } catch(Exception e) {
                ui.post(()->{if(token==generation) {
                    scanDone();
                    panel.status("无法读取 files/chart，请检查下载目录");
                    if(!batch.isEmpty()) scheduleSettle();
                }});
            }
        });
    }
    @SuppressWarnings("deprecation")
    private void observe(File dir,int token) {
        FileObserver observer=new FileObserver(dir.getAbsolutePath(),FileObserver.OPEN |
                FileObserver.CREATE | FileObserver.MOVED_TO | FileObserver.CLOSE_WRITE) {
            @Override public void onEvent(int event,String path) {
                if(room || path==null || path.contains("/") || path.startsWith(".")) return;
                File file=new File(dir,path);
                if((event&FileObserver.OPEN)==0){
                    // New song folders are often moved into chart/ in a single rename.
                    // A file write is not a selection. Recheck only the latest Unity path.
                    if(!dir.equals(root) && !supported(path)) return;
                    if((event&FileObserver.CREATE)!=0 && supported(path)) return;
                    ui.post(()->{
                        if(stopped || token!=generation || room) return;
                        if(supported(path)){
                            worker.execute(()->{
                                Chart old=cache.remove(file);
                                if(old!=null) cachedNotes-=old.notes;
                            });
                            if(recent.contains(file)) {
                                menu=null;
                                if(selection.showingMenu) {
                                    if(suspended) restartMenu=true;
                                    else showMenu();
                                }
                            }
                            if(file.equals(selection.confirmed) && !selection.showingMenu && !selection.locked())
                                selection.confirmed=null;
                        }
                        scheduleChanges();
                    });
                    return;
                }
                if(!supported(path)) return;
                if(file.equals(historyLookup.reading)) return;
                // Consume only our own OPEN, not every game read in the next 800 ms.
                Long until=ignore.remove(file);
                if(until!=null && SystemClock.uptimeMillis()<until) return;
                ui.post(()->{if(!stopped && token==generation) opened(file);});
            }
        };
        observer.startWatching();
        watches.put(dir,observer);
    }
    private void opened(File file) {
        if(suspended || !inBrowser || room || panel.state.playing()) return;
        if(!selection.visible || !selection.acceptOpen(file)) {
            // A song may open its files just before the next Unity sample.
            // Keep a short fallback in case the new path cannot be resolved.
            if(!selection.visible || (selection.confirmed!=null && !file.getParentFile().equals(selection.confirmed.getParentFile()))) {
                if(deferred.size()<150) deferred.add(file);
                ui.removeCallbacks(expireDeferred);
                ui.postDelayed(expireDeferred,1200);
            }
            return;
        }
        if("unmatched path".equals(lastDiagnostic) && missScans<=3) return;
        currentPath=null;
        if(batch.isEmpty()) {
            request++;
            panel.pending();
        }
        if(batch.size()<150) batch.add(file);
        scheduleSettle();
    }
    private void scheduleSettle() {
        ui.removeCallbacks(settle);
        ui.postDelayed(settle,300);
    }
    private void cancelBatch() {
        ui.removeCallbacks(settle);
        batch.clear();
    }
    private final Set<File> deferred=new LinkedHashSet<>();
    private final Runnable expireDeferred=deferred::clear;
    private void recoverDeferred() {
        if(deferred.isEmpty() || !selection.visible) return;
        request++;
        batch.addAll(deferred);
        deferred.clear();
        panel.pending();
        scheduleSettle();
    }
    void scene(CardState.Scene scene) {
        if(stopped) return;
        boolean next=scene==CardState.Scene.ROOM;
        if(next!=room) leaveSelection();
        room=next;
        inBrowser=room || scene==CardState.Scene.SELECTION;
        if(inBrowser) return;
        deferred.clear();
        leaveSelection();
    }
    void resume() {
        suspended=dirty=restartMenu=false;
        leaveSelection();
        scan();
    }
    void suspend(){
        suspended=true;
        if(selection.showingMenu && (computing || menu==null)){
            restartMenu=true;
            request++;
        }
    }
    void resumeExisting(){
        suspended=false;
        if(dirty){dirty=false;scheduleChanges();}
        if(restartMenu && selection.showingMenu) showMenu();
        restartMenu=false;
    }
    void updateMenu(boolean recalculate){
        if(!selection.showingMenu) return;
        if(suspended){restartMenu=true;return;}
        if(recalculate || menu==null) showMenu();
        else renderMenu();
    }
    private int roomRetries;
    private final Runnable retryRoom=()->{
        if(!stopped && room && roomKey!=null && selection.visible && selection.confirmed==null && !selection.showingMenu)
            scan();
    };
    void leaveSelection() {
        ui.removeCallbacks(retryRoom);
        roomRetries=0;
        missScans=0;
        roomKey=null;
        currentPath=null;
        missingSamples=0;
        lastDiagnostic="";
        selection.reset();
        cancelBatch();
        request++;
        remember(Collections.emptyList());
        panel.message("等待选谱","进入歌曲详情或确认房间谱面后自动读取。");
    }
    void diagnostic(String status) {
        if(!status.equals(lastDiagnostic) || status.equals("matched")) {
            lastDiagnostic=status;
            Log.i("InsightCard","Scene selection "+status);
            String detail=status.equals("room matched")?"多人难度已匹配":status.equals("room download")?"等待下载":
                    status.equals("room lookup")?"匹配房间谱面":status.equals("room missing")?"等待本地谱面":
                    status.equals("matched")?"难度已匹配":status.equals("closed")?"等待详情":
                    status.equals("pending")?"等待难度":status.equals("unmatched path")?"路径未匹配":"候选模式 "+status;
            panel.selectionStatus(status,detail);
        }
    }
    void selected(String path) {
        if(stopped || !inBrowser || panel.state.playing()) return;
        if("\nclosed".equals(path)) {
            if(selection.visible) {leaveSelection();panel.detailClosed();}
            deferred.clear();
            diagnostic("closed");
            return;
        }
        if(path==null || path.startsWith("\n!")) {
            if(++missingSamples>=3 && selection.visible) {leaveSelection();panel.detailClosed();}
            diagnostic(path==null?"pending":path.substring(2));
            return;
        }
        if(!selection.visible) panel.detailShown();
        selection.visible=true;
        if(room) {
            missingSamples=0;
            if(path.equals(roomKey)) return;
            if(!path.matches("[@?][0-9a-f]{32}/[0-9]{10}")) {diagnostic("room format");return;}
            boolean downloaded=roomKey!=null && roomKey.startsWith("?") && path.startsWith("@");
            leaveSelection();
            selection.visible=true;
            roomKey=path;
            if(path.startsWith("?")) {
                panel.message("多人选谱 · 等待下载","请在游戏内下载房间谱面，下载完成后自动分析。");
                diagnostic("room download");
                return;
            }
            panel.message("多人选谱","正在匹配本地谱面…");
            diagnostic("room lookup");
            if(downloaded) scan();
            else if(!scanning) matchRoom(path);
            return;
        }
        if("\nvisible".equals(path)) {
            if(++missingSamples>=2 && selection.confirmed!=null) {
                selection.follow();
                currentPath=null;
                request++;
                remember(Collections.emptyList());
                panel.message("等待确认难度","正在读取当前谱面…");
            }
            if(selection.confirmed==null) recoverDeferred();
            diagnostic("pending");
            return;
        }
        missingSamples=0;
        boolean changed=!path.equals(currentPath);
        if(!changed && selection.confirmed!=null && !scanning) return;
        if(changed) missScans=0;
        currentPath=path;
        // A new installation can create files/chart after the initial scan.
        File f=paths==null?null:paths.resolveSelection(path);
        if(f==null) {
            diagnostic("unmatched path");
            if(changed && !selection.locked()){
                cancelBatch();
                request++;
                remember(Collections.emptyList());
                panel.message("正在查找新谱","正在更新本地谱库，下载完成后会自动重试。");
            }
            if(selection.confirmed!=null) {
                selection.reset();
                selection.visible=true;
                request++;
                remember(Collections.emptyList());
            }
            // Unity polls the visible selection. Bound retries even if a chart is
            // absent or the download finishes during an earlier directory scan.
            long now=SystemClock.uptimeMillis();
            if(!scanning && missScans<3 && now>=nextMissScan){
                nextMissScan=now+(1500L<<missScans++);
                scan();
            } else if(!scanning && missScans==3){
                missScans++;
                if(!selection.locked()) panel.message("未找到对应谱面","请确认下载已完成。长按标题可以刷新谱库或手动选谱。");
                recoverDeferred();
            }
            return;
        }
        missScans=0;
        nextMissScan=0;
        diagnostic("matched");
        if(!selection.confirm(f)){
            if(selection.showingMenu && changed)
                options.forEach((d,v)->panel.markCandidate(v,d,d.file.equals(selection.confirmed)));
            return;
        }
        deferred.clear();
        Log.i("InsightCard","Scene selection changed");
        cancelBatch();
        load(f,false);
    }
    private void matchRoom(String key) {
        if(key.startsWith("?")) return;
        int id=++request;
        ArrayList<File> snapshot=new ArrayList<>(files);
        worker.execute(()->{
            File file=matcher.find(root,snapshot,key.substring(1,33),Long.parseLong(key.substring(34)),()->id!=request);
            ui.post(()->{
                if(id!=request || !room || !key.equals(roomKey)) return;
                if(file==null) {
                    diagnostic("room missing");
                    panel.message("多人选谱","未找到相同文件。请在游戏内下载，完成后会重新匹配。");
                    if(roomRetries<3) ui.postDelayed(retryRoom,3000L<<roomRetries++);
                } else if(selection.confirm(file)) {
                    diagnostic("room matched");
                    load(file,false);
                }
            });
        });
    }
    void requestPicker() {
        if(scanning) {pickAfterScan=true;return;}
        panel.pick();
    }
    private List<File> group(Collection<File> observed) {
        Set<File> folders=new HashSet<>();
        for(File file:observed) folders.add(file.getParentFile());
        if(folders.size()!=1) return new ArrayList<>(observed);
        LinkedHashSet<File> group=new LinkedHashSet<>();
        for(File f:files) if(folders.contains(f.getParentFile()) &&
                (!root.equals(f.getParentFile()) || observed.contains(f))) group.add(f);
        group.addAll(observed);
        return new ArrayList<>(group);
    }
    private void remember(List<File> group) {
        if(!group.equals(recent)) {menu=null;options.clear();}
        recent=group;
    }
    private void settle() {
        if(batch.isEmpty() || stopped || scanning || !inBrowser || !selection.visible) return;
        List<File> opened=new ArrayList<>(batch);
        batch.clear();
        remember(group(opened));
        if(opened.size()==1) load(opened.get(0),false);
        else showMenu();
    }
    boolean hasGroup() {return !recent.isEmpty();}
    void back() {
        if(stopped || !hasGroup()) return;
        cancelBatch();
        selection.browse(recent.get(0));
        showMenu();
    }
    private void showMenu() {
        selection.showingMenu=true;
        int id=++request;
        menuRate=panel.speed();
        if(menu!=null) {rateMenu(menu,id);return;}
        panel.message("正在整理难度列表","正在读取难度名称和 NPS…");
        List<File> group=recent;
        worker.execute(()->{
            ArrayList<Difficulty> rows=new ArrayList<>();
            for(File f:group) {
                if(id!=request) return;
                Chart c;
                String problem=null;
                try {c=readChart(f);}
                catch(Exception e) {c=new Chart();problem=Chart.problem(e);}
                rows.add(new Difficulty(f,c,problem));
            }
            ui.post(()->{if(id==request) {
                menu=rows;
                rateMenu(rows,id);
            }});
        });
    }
    boolean restoreSort(boolean byModel,boolean reverse){
        boolean changed=byStar!=byModel || descending!=reverse;
        byStar=byModel;descending=reverse;
        return changed;
    }
    void rememberSort(){panel.saveSort(byStar,descending);}
    void sortBy(boolean algorithm) {
        if(menu==null || !selection.showingMenu) return;
        byStar=algorithm;rememberSort();
        rateMenu(menu,++request);
    }
    void reverse() {
        if(menu==null || !selection.showingMenu) return;
        descending=!descending;rememberSort();
        renderMenu();
    }
    void rateChanged() {
        if(selection.showingMenu && menuRate!=panel.speed()) showMenu();
    }
    private void renderMenu() {
        menu.sort(Difficulty.order(byStar,descending));
        panel.menuHeader(menu.size(),byStar,descending,computing,menuRate);
        options.clear();
        for(Difficulty d:menu) options.put(d,panel.candidate(d,d.file.equals(selection.confirmed)));
    }
    private void rateMenu(List<Difficulty> rows,int id) {
        MenuBatch batch=new MenuBatch(id);
        for(Difficulty d:rows) {
            if(d.problem!=null || (d.rate==batch.speed && d.algorithm==batch.algorithm &&
                    d.window==batch.window && d.detectVibro==batch.detect)) continue;
            Rating cached=Analyser.summary(d.contentId,batch.speed,batch.algorithm,batch.window,batch.detect);
            if(cached!=null) {
                d.apply(cached,batch.algorithm,batch.speed,batch.window,batch.detect);
                continue;
            }
            d.star=d.numeric=Double.NaN;d.rank="";d.fallback=false;d.algorithm=-1;d.waiting=batch.analyse;
            batch.pending.add(d);
        }
        batch.remaining=batch.pending.size();
        computing=batch.analyse && batch.remaining>0;
        renderMenu();
        if(computing) panel.menuProgress(batch.speed,rows.size()-batch.remaining,rows.size());
        for(int i=0;i<(batch.analyse?estimates.getCorePoolSize():1);i++) batch.next();
    }
    private final class MenuBatch {
        final int id,algorithm=panel.activeModel();
        final double speed=menuRate;
        final boolean analyse=byStar,window=panel.windowLn(),detect=panel.detectVibro();
        final ArrayDeque<Difficulty> pending=new ArrayDeque<>();
        int remaining;
        MenuBatch(int id){this.id=id;}
        // The UI owns the deque, row state and remaining count.
        void next() {
            if(id!=request || pending.isEmpty()) return;
            Difficulty d=pending.removeFirst();
            worker.execute(()->{
                if(id!=request) return;
                // NPS order is complete already. Only consult the local cache.
                Rating saved=Analyser.saved(d.contentId,speed,algorithm,window,detect);
                if(saved!=null || !analyse){
                    ui.post(()->finish(d,saved));
                    return;
                }
                Chart chart;
                try {chart=readChart(d.file);}
                catch(Exception e){ui.post(()->finish(d,null));return;}
                if(id!=request) return;
                if(!Objects.equals(d.contentId,chart.contentId)){
                    // A download replaced this difficulty after the metadata pass.
                    ui.post(()->{if(id==request){menu=null;showMenu();}});
                    return;
                }
                try {
                    estimates.execute(()->{
                        if(id!=request) return;
                        Rating value=null;
                        try {
                            if(chart.notes>=4 && chart.keys<=10)
                                value=Analyser.candidate(chart,speed,algorithm,window,detect,()->id!=request);
                        } catch(RuntimeException | LinkageError ignored) {}
                        Rating result=value;
                        ui.post(()->finish(d,result));
                    });
                } catch(RejectedExecutionException closed) { /* activity destroyed */ }
            });
        }
        void finish(Difficulty d,Rating result) {
            if(id!=request) return;
            if(result!=null || analyse) d.apply(result,algorithm,speed,window,detect);
            android.widget.TextView option=options.get(d);
            if(option!=null) panel.markCandidate(option,d,d.file.equals(selection.confirmed));
            if(--remaining==0){
                computing=false;
                if(byStar) renderMenu();
                else panel.menuReady(speed);
            } else {
                if(analyse) panel.menuProgress(speed,menu.size()-remaining,menu.size());
                next();
            }
        }
    }
    private void cache(File f,Chart c) {
        if(c.notes>32000) return;
        while(cachedNotes+c.notes>32000 || cache.size()>=16) {
            cachedNotes-=cache.remove(cache.keySet().iterator().next()).notes;
        }
        cache.put(f,c);
        cachedNotes+=c.notes;
    }
    private Chart readChart(File f) throws IOException {
        Chart c=cache.get(f);
        if(c!=null && (f.length()!=c.sourceSize || f.lastModified()!=c.sourceTime)){
            cache.remove(f);cachedNotes-=c.notes;c=null;
        }
        if(c==null) {
            long stamp=f.lastModified();
            byte[] bytes=readFile(f);c=Chart.parse(bytes);
            c.sourceSize=bytes.length;c.sourceTime=stamp;
            try {c.contentId=ChartMatcher.digest(bytes);} catch(java.security.NoSuchAlgorithmException ignored){}
            cache(f,c);
        }
        return c;
    }
    private byte[] readFile(File f) throws IOException {
        String base=root.getAbsolutePath()+File.separator;
        if(!f.getCanonicalPath().startsWith(base) || !f.getCanonicalFile().equals(f.getAbsoluteFile())
                || !f.isFile() || !supported(f.getName())) throw new IOException("谱面已移动或不存在，请刷新。");
        if(f.length()>Chart.LIMIT) throw new Chart.TooLarge();
        long until=SystemClock.uptimeMillis()+800;
        ignore.put(f,until);
        try {return Chart.read(new FileInputStream(f));}
        finally {ui.postDelayed(()->ignore.remove(f,until),850);}
    }
    void refresh() {
        menu=null;
        worker.execute(()->{cache.clear();cachedNotes=0;matcher.clear();});
        scan();
        follow();
    }
    void follow() {
        if(stopped) return;
        request++;
        selection.follow();
        panel.live.recheck();
        if(room && roomKey!=null && roomKey.startsWith("@")) {
            panel.message("多人选谱","正在匹配本地谱面…");
            if(!scanning) matchRoom(roomKey);
            return;
        }
        if(room && roomKey!=null) {
            panel.message("多人选谱 · 等待下载","请在游戏内下载房间谱面，下载完成后自动分析。");
            return;
        }
        if(!batch.isEmpty()) {scheduleSettle();return;}
        if(currentPath!=null) selected(currentPath);
        if(selection.confirmed!=null) return;
        if(recent.size()==1) load(recent.get(0),false);
        else if(!recent.isEmpty()) showMenu();
        else {
            request++;
            panel.message("等待游戏读取谱面","切换歌曲或难度，长按标题可手动选谱。");
        }
    }
    void load(File f,boolean manual) {
        if(stopped) return;
        if(!manual) preferred=f;
        if(manual) {
            selection.lock(f);
            cancelBatch();
        }
        selection.showingMenu=false;
        options.clear();
        if(!recent.contains(f) || selection.confirmed!=null && !manual)
            remember(group(Collections.singletonList(f)));
        final int id=++request;
        String source=manual?"手动锁定":room?"多人选谱":f.equals(selection.confirmed)?"当前选中":"请核对难度";
        panel.message("正在分析",f.getName());
        worker.execute(()->{
            try {
                if(id!=request) return;
                Chart result=readChart(f);
                ui.post(()->{if(id==request && !stopped) panel.show(result,source);});
            } catch(Exception e) {
                ui.post(()->{if(id==request && !stopped) {
                    panel.message("此谱暂不能分析",Chart.problem(e));
                    panel.backButton();
                }});
            }
        });
    }
    String relativeName(File f) {
        return f.getAbsolutePath().substring(root.getAbsolutePath().length()+1);
    }
    List<File> choices() {
        LinkedHashSet<File> all=new LinkedHashSet<>();
        if(menu!=null) for(Difficulty d:menu) all.add(d.file);
        all.addAll(recent);
        all.addAll(files);
        return new ArrayList<>(all);
    }
    void stop() {
        suspended=dirty=restartMenu=false;
        pickAfterScan=false;
        ui.removeCallbacks(scanChanges);
        scanAgain=false;missScans=0;nextMissScan=0;
        generation++;request++;stopped=true;scanning=false;
        worker.execute(()->{cache.clear();cachedNotes=0;});
        inBrowser=false;
        deferred.clear();
        missingSamples=0;
        lastDiagnostic="";
        cancelBatch();
        selection.reset();
        currentPath=null;
        scanner.execute(()->{
            for(FileObserver w:watches.values()) w.stopWatching();
            watches.clear();ignore.clear();
        });
    }
    void close() {stop(); estimates.shutdownNow();scanner.shutdown();worker.shutdown();history.shutdownNow();}
}
