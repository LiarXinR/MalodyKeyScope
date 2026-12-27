package app.keyscope.rhythm;

import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import rikka.shizuku.Shizuku;
import static app.keyscope.rhythm.GameManifest.check;

final class Migration {
    static final int BACKUP=81,RESTORE=82,CHECK=83,RECOVERY=86;
    private static final String WARNING="不保证可以完整备份，请自行记录设置参数或手动完整备份。";
    private final InstallTools a;
    String selected;
    private final Shizuku.OnRequestPermissionResultListener listener;
    Migration(InstallTools tools){
        a=tools;
        listener=(code,grant)->{if(code==97)a.show(grant==0?"Shizuku 已授权，请继续选择操作":"未授予 Shizuku 权限");};
        Shizuku.addRequestPermissionResultListener(listener);
    }
    void close(){Shizuku.removeRequestPermissionResultListener(listener);}
    void draw(){
        a.heading("数据迁移 · Shizuku");
        a.text("首次迁移请先启动 Shizuku，并在系统设置中强行停止要操作的游戏。备份包含曲库、皮肤、音效、收藏、本地成绩、回放和可导出的游戏偏好，不含登录信息。",14,Appearance.theme.secondary);
        a.text(WARNING,14,Appearance.theme.gold);
        a.text("备份未加密，请保存到本地安全位置。恢复会整组替换，不能合并。请先另存目标游戏的备份。",14,Appearance.theme.gold);
        a.text("可切到后台，在通知栏查看进度。正式替换前可暂停、继续或停止。暂停期间请勿结束任务。完成前请保持游戏关闭，勿结束 KeyScope 或 Shizuku。",14,Appearance.theme.secondary);
        if(Build.VERSION.SDK_INT>=33&&a.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=0)
            a.button("允许通知栏显示迁移进度",()->a.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"},98));
        a.button("备份游戏数据",()->choose(BACKUP));
        a.button("校验手机备份",()->a.pick(CHECK));
        a.button("恢复到指定游戏",()->choose(RESTORE));
        a.backupButton();recoveryButton();
    }
    private void choose(int code){
        try {
            check(Shizuku.pingBinder(),"请先启动 Shizuku，然后重新打开此页面");
            if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED){Shizuku.requestPermission(97);return;}
            PackageManager pm=a.getPackageManager();
            ArrayList<String> ids=new ArrayList<>(),labels=new ArrayList<>();
            Intent launcher=new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for(ResolveInfo item:pm.queryIntentActivities(launcher,0)){
                String name=item.activityInfo.packageName;
                if(!"me.mugzone.emiria.MainActivity".equals(item.activityInfo.name)||ids.contains(name))continue;
                if(!name.equals(GameHosts.ROOT)&&!name.equals(GameHosts.LAB)&&!GameHosts.custom(a,name))continue;
                ids.add(name);labels.add(item.loadLabel(pm)+"\n"+name);
            }
            check(!ids.isEmpty(),"未找到可迁移的游戏，请确认已安装并启动一次");
            new Sheet.Builder(a).setTitle(code==BACKUP?"选择备份来源":code==RECOVERY?"查看哪份游戏数据？":"选择恢复目标")
                .setItems(labels.toArray(new String[0]),(d,i)->{
                    selected=ids.get(i);
                    if(code==RECOVERY){manage(selected,TransferService.LIST,null);return;}
                    if(code==BACKUP)confirmSpace(selected);
                    else a.pick(code);
                }).show();
        }catch(Exception|LinkageError e){a.show(e.getMessage()==null?"请更新并启动 Shizuku":e.getMessage());}
    }
    private void confirmSpace(String target){
        GameBackup.Space[] plan=new GameBackup.Space[1];
        a.task("正在检查游戏状态并估算备份空间…",()->{
            String[] bytes={null};
            int count=call(a,TransferService.PREFLIGHT,null,target,null,null,GameBackup.NONE,bytes);
            plan[0]=new GameBackup.Space(count,Long.parseLong(bytes[0]));
            return "已统计 "+count+" 个文件，尚未创建备份。";
        },()->{
            GameBackup.Space space=plan[0];
            File primary=a.getExternalFilesDir(null);
            long free=primary==null?-1:primary.getUsableSpace();
            boolean low=free>=0&&free<space.recommended;
            String detail=target+"\n\n游戏文件    "+space.count+" 个 · "+size(space.bytes)
                +"\n建议预留    "+size(space.recommended)
                +"\n本机可用    "+(free<0?"无法读取":size(free))
                +"\n\n"+(low?"本机还差约 "+size(space.recommended-free)+"，请清理空间或选择其他存储。":
                "按未压缩大小估算，已留出打包余量。若保存到其他位置，请确认该处空间足够。")
                +"\n\n"+WARNING;
            new Sheet.Builder(a).setTitle(low?"本机空间不足":"确认备份空间").setMessage(detail)
                .item(low?"选择其他存储位置":"已确认，选择保存位置",null,1,
                    ()->a.dest(BACKUP,"KeyScope-"+target+"-"+System.currentTimeMillis()+".zip","application/zip"))
                .show();
        });
    }
    void selected(int code,Uri uri){
        if(code!=CHECK&&selected==null){a.show("请重新选择要操作的游戏");return;}
        MigrationJob.begin(a,code==CHECK?MigrationJob.CHECK:code==BACKUP?MigrationJob.SAVE:MigrationJob.REVIEW,uri,selected,null);
    }
    static int transfer(Context a,int code,Uri uri,String target,String from,byte[] expected,GameBackup.Progress progress)throws Exception{
        return call(a,code,uri,target,from,expected,progress,null);
    }
    void recoveryButton(){a.button("找回旧数据与清理暂存",()->choose(RECOVERY));}
    private String size(long n){return android.text.format.Formatter.formatFileSize(a,n);}
    private void manage(String target,int op,String row){
        String[] records={""};
        a.task(op==TransferService.LIST?"正在统计暂存数据…":op==TransferService.UNDO?"正在找回，请保持游戏关闭…":"正在清理选中的暂存记录…",()->{
            call(a,op,null,target,row,null,GameBackup.NONE,records);
            return op==TransferService.UNDO?"已找回，刚才的数据也已保留。":op==TransferService.REMOVE?"已清理选中的暂存记录。":"统计完成";
        },()->{
            Sheet.Builder sheet=new Sheet.Builder(a).setTitle("恢复记录").setMessage(target+"\n"+
                (records[0].isEmpty()?"没有暂存数据。":"旧数据来自恢复前的目标游戏，不含卸载前未备份的文件。"));
            String[] rows=records[0].split("\n");
            Arrays.sort(rows,Comparator.comparingLong((String v)->v.isEmpty()?0:Long.parseLong(v.split("[|]")[1])).reversed());
            for(String line:rows){
                if(line.isEmpty())continue;
                String[] f=line.split("[|]");
                String date=java.text.DateFormat.getDateTimeInstance().format(new Date(Long.parseLong(f[1])));
                boolean settings=f[3].equals("settings"),blocked=f[3].equals("blocked"),legacy=f[3].equals("legacy"),temp=f[3].equals("temp");
                String title=blocked?"状态不明 · 已保护":(temp?"未使用的暂存":settings?"仅恢复前的设置":legacy?"旧版文件":"恢复前的数据")+"   "+size(Long.parseLong(f[2]));
                sheet.item(title,date,0,()->{
                    Sheet.Builder actions=new Sheet.Builder(a).setTitle(title).setMessage(target+"\n"+date+"\n"+
                        (blocked?"记录可能不完整，已禁止替换和删除。":legacy?"旧版未保存设置快照，只能找回文件。":"请先强行停止游戏，操作期间不要启动。"));
                    if(!blocked&&!temp)actions.item(settings?"找回之前的设置":"找回这份数据","当前数据也会保留，可再次切换",1,()->
                        a.confirm("切换到这份旧数据？",target+"\n"+date+(settings?"\n只还原被改过的设置，游戏文件保留。":"\n将整组替换曲库和本地成绩，不会合并。")+(legacy?"旧记录无法核对完整性，请先单独备份。":""),
                            ()->manage(target,TransferService.UNDO,line)));
                    if(!blocked)actions.item("删除这份暂存","保留当前游戏和另存的 ZIP",2,()->
                        new Sheet.Builder(a).setTitle("永久删除这份暂存？").setMessage(target+"\n"+date+"\n"+title+"\n删除后无法再从这份记录找回。")
                        .item("确认删除",null,2,()->manage(target,TransferService.REMOVE,line)).show());
                    actions.show();
                });
            }
            sheet.show();
        });
    }
    private static int call(Context a,int code,Uri uri,String target,String from,byte[] expected,GameBackup.Progress progress,String[] records)throws Exception{
        CompletableFuture<IBinder> service=new CompletableFuture<>();
        Shizuku.UserServiceArgs args=new Shizuku.UserServiceArgs(new ComponentName(a,TransferService.class))
            .daemon(false).processNameSuffix("migration").version(GameHosts.BUILD);
        ServiceConnection connection=new ServiceConnection(){
            public void onServiceConnected(ComponentName n,IBinder b){service.complete(b);}
            public void onServiceDisconnected(ComponentName n){service.completeExceptionally(new IOException("Shizuku 已断开"));}
        };
        Shizuku.bindUserService(args,connection);
        Parcel request=Parcel.obtain(),reply=Parcel.obtain();
        try(ParcelFileDescriptor fd=code>=TransferService.PREFLIGHT?null:a.getContentResolver().openFileDescriptor(uri,code==1?"wt":"r")){
            IBinder remote;
            try{remote=service.get(25,TimeUnit.SECONDS);}
            catch(TimeoutException ex){throw new IOException("连接 Shizuku 超时，请检查授权、重启 Shizuku 并强行停止游戏");}
            progress.update("检查游戏是否已关闭",0,0);
            request.writeInterfaceToken(TransferService.TOKEN);
            if(code<TransferService.PREFLIGHT){check(fd!=null,"未能打开备份文件");fd.writeToParcel(request,0);}
            request.writeString(target);request.writeString(from);
            request.writeStrongBinder(new Binder(){
                @Override protected boolean onTransact(int what,Parcel data,Parcel out,int flags)throws RemoteException{
                    if(what!=1)return super.onTransact(what,data,out,flags);
                    data.enforceInterface(TransferService.TOKEN);
                    try{progress.update(data.readString(),data.readLong(),data.readLong());out.writeInt(1);}
                    catch(MigrationJob.Cancelled e){out.writeInt(0);}
                    return true;
                }
            });
            request.writeByteArray(expected);
            check(remote.transact(code,request,reply,0),"未能连接迁移服务");reply.readException();
            String problem=reply.readString();check("".equals(problem),problem);int n=reply.readInt();if(records!=null)records[0]=reply.readString();return n;
        }finally{
            request.recycle();reply.recycle();
            try{Shizuku.unbindUserService(args,connection,true);}catch(RuntimeException ignored){}
        }
    }
}
