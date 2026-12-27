package app.keyscope.rhythm;

import android.os.*;
import java.io.*;
import java.util.*;
import static app.keyscope.rhythm.GameManifest.check;

/** Shizuku UserService. No general command, file path or arbitrary directory API. */
public final class TransferService extends Binder {
    static final int PREFLIGHT=3,LIST=4,UNDO=5,REMOVE=6;
    static final String TOKEN="app.keyscope.rhythm.transfer.v2";
    private static final class Reporter implements GameBackup.Progress {
        boolean committed;final IBinder client;long last;String phase="";
        Reporter(IBinder client){this.client=client;}
        public void update(String text,long done,long total){
            if(committed)return;
            long now=SystemClock.elapsedRealtime();
            if(phase.equals(text)&&now-last<250&&done!=total)return;
            phase=text;last=now;
            Parcel p=Parcel.obtain(),ack=Parcel.obtain();
            try{
                p.writeInterfaceToken(TOKEN);p.writeString(text);p.writeLong(done);p.writeLong(total);
                if(!client.transact(1,p,ack,0)||ack.readInt()!=1)throw new IllegalStateException("已停止迁移");
                if(GameBackup.COMMIT.equals(text))committed=true;
            }catch(RemoteException e){throw new IllegalStateException("迁移连接中断");}
            finally{p.recycle();ack.recycle();}
        }
    }
    private static String run(String... args)throws Exception{
        ProcessBuilder builder=new ProcessBuilder(args);
        java.lang.Process process=builder.redirectErrorStream(true).start();
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        try(InputStream in=process.getInputStream()){GamePackage.copy(in,buf,131072);}
        int rc=process.waitFor();String s=buf.toString("UTF-8").trim();
        check(rc==0 || (args[0].equals("/system/bin/pidof") && rc==1 && s.isEmpty()),"无法确认设备状态");
        return s;
    }
    private static long available(ParcelFileDescriptor fd){
        try{
            if(!android.system.OsConstants.S_ISREG(android.system.Os.fstat(fd.getFileDescriptor()).st_mode))return -1;
            android.system.StructStatVfs v=android.system.Os.fstatvfs(fd.getFileDescriptor());
            long unit=v.f_frsize>0?v.f_frsize:v.f_bsize;
            if(unit<=0||v.f_blocks<=0||v.f_bavail<0)return -1;
            return Math.multiplyExact(unit,v.f_bavail);
        }catch(android.system.ErrnoException|ArithmeticException e){return -1;}
    }
    private static void stopped(String id)throws Exception {
        check(run("/system/bin/pidof",id).isEmpty(),"请先在系统设置中强行停止游戏");
    }
    @Override protected synchronized boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException{
        if(code==16777115){System.exit(0);return true;}
        if(code<1 || code>REMOVE)return super.onTransact(code,data,reply,flags);
        data.enforceInterface(TOKEN);
        try(ParcelFileDescriptor fd=code>=PREFLIGHT?null:ParcelFileDescriptor.CREATOR.createFromParcel(data)){
            int uid=Binder.getCallingUid();
            check(uid>=10000 && uid<100000 && Arrays.asList(run("/system/bin/cmd","package","list","packages","-U","--user","0",GameManifest.APP).split("\n"))
                .contains("package:"+GameManifest.APP+" uid:"+uid),"无法验证 KeyScope 或非主用户");
            String id=data.readString(),from=data.readString();
            Reporter reporter=new Reporter(data.readStrongBinder());
            byte[] expected=data.createByteArray();
            check(code!=2 || (expected!=null&&expected.length==32),"请重新校验备份");
            if(!"app.keyscope.lab".equals(id))GameManifest.validate(id,"");
            String activity=run("/system/bin/cmd","package","resolve-activity","--brief","--user","0","-a","android.intent.action.MAIN","-c","android.intent.category.LAUNCHER",id);
            check(activity.endsWith(id+"/me.mugzone.emiria.MainActivity") ||
                (id.equals(GameManifest.ORIGINAL)&&activity.endsWith(id+"/.MainActivity")),"目标并非可识别的 Malody V");
            File root=new File("/storage/emulated/0/Android/data/"+id+"/files");
            check(root.isDirectory()&&root.getCanonicalFile().equals(root),"请启动目标游戏一次，然后退出并强行停止");
            GameBackup.Idle idle=()->stopped(id);
            if(code>=LIST){
                if(code!=LIST)GameBackup.recover(root,from,code==REMOVE,idle);
                String result=GameBackup.sessions(root);
                reply.writeNoException();reply.writeString("");reply.writeInt(0);reply.writeString(result);return true;
            }
            if(code==PREFLIGHT){
                GameBackup.Space plan=GameBackup.estimate(root,idle);
                reply.writeNoException();reply.writeString("");reply.writeInt(plan.count);
                reply.writeString(Long.toString(plan.bytes));return true;
            }
            long size=fd.getStatSize();
            int count=code==1?GameBackup.export(root,id,new ParcelFileDescriptor.AutoCloseOutputStream(fd),idle,reporter,available(fd))
                :GameBackup.restore(root,from,new ParcelFileDescriptor.AutoCloseInputStream(fd),idle,size,reporter,expected);
            reply.writeNoException();reply.writeString("");reply.writeInt(count);
        }catch(Exception e){
            reply.writeNoException();reply.writeString(e.getMessage()==null?"迁移失败，请检查文件和目录权限":e.getMessage());
        }
        return true;
    }
}
