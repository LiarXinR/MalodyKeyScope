package app.keyscope.rhythm;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.text.format.Formatter;
import android.view.Gravity;
import android.widget.*;
import java.io.*;
import java.text.DateFormat;
import java.util.*;
import static app.keyscope.rhythm.Appearance.*;
import static app.keyscope.rhythm.GameManifest.check;

/** A bookmark per document, never a directory grant. Only user-selected files go here. */
final class BackupLibrary {
    static final int ADD=85;
    private static final int ACCESS=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private static SharedPreferences records(Context c){return c.getSharedPreferences("backupDocuments",0);}
    static void remember(Context c,Uri uri,int flags){
        try{c.getContentResolver().takePersistableUriPermission(uri,flags&ACCESS);}
        catch(RuntimeException ignored){} // Some providers only grant access for one visit.
        if(!records(c).contains(uri.toString()))records(c).edit().putString(uri.toString(),"").apply();
    }
    static void verified(Context c,Uri uri){
        if(!records(c).contains(uri.toString()))return;
        Entry entry=query(c,uri);
        if(entry.available())records(c).edit().putString(uri.toString(),entry.stamp()).apply();
    }
    private static void forget(Context c,Uri uri){
        records(c).edit().remove(uri.toString()).apply();
        try{c.getContentResolver().releasePersistableUriPermission(uri,ACCESS);}
        catch(RuntimeException ignored){}
    }
    private static final class Entry {
        final Uri uri;final String name,location;final long size,time;final boolean writable;
        Entry(Uri u,String n,String l,long s,long t,boolean w){uri=u;name=n;location=l;size=s;time=t;writable=w;}
        boolean available(){return name!=null;}
        String stamp(){return size+"@"+time+"@"+name;}
    }
    private static String location(Context c,Uri uri){
        if("com.android.externalstorage.documents".equals(uri.getAuthority())){
            String id=DocumentsContract.getDocumentId(uri);
            int split=id.indexOf(':'),end=id.lastIndexOf('/');
            if(split>0)return ("primary".equals(id.substring(0,split))?"内部存储":"外部存储")+
                (end>split?" / "+id.substring(split+1,end):"");
        }
        android.content.pm.ProviderInfo provider=c.getPackageManager().resolveContentProvider(uri.getAuthority(),0);
        return provider==null?uri.getAuthority():provider.loadLabel(c.getPackageManager()).toString();
    }
    private static Entry query(Context c,Uri uri){
        String[] cols={Document.COLUMN_DISPLAY_NAME,Document.COLUMN_SIZE,Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,Document.COLUMN_MIME_TYPE};
        try(Cursor cur=c.getContentResolver().query(uri,cols,null,null,null)){
            if(cur!=null&&cur.moveToFirst()&&!cur.isNull(0)&&!Document.MIME_TYPE_DIR.equals(cur.getString(4))){
                boolean writable=(cur.getInt(3)&Document.FLAG_SUPPORTS_DELETE)!=0 &&
                    c.checkCallingOrSelfUriPermission(uri,Intent.FLAG_GRANT_WRITE_URI_PERMISSION)==android.content.pm.PackageManager.PERMISSION_GRANTED;
                return new Entry(uri,cur.getString(0),location(c,uri),cur.isNull(1)?-1:cur.getLong(1),cur.getLong(2),writable);
            }
        }catch(RuntimeException ignored){}
        return new Entry(uri,null,null,-1,0,false);
    }
    private final InstallTools app;
    private final TextView summary;
    private final LinearLayout list;
    BackupLibrary(InstallTools a){
        app=a;
        summary=a.text("正在统计备份…",17,theme.ink);
        a.text("按文件大小排列。点文件查看位置或删除。清理缓存会保留这些备份。",14,theme.secondary);
        a.button("添加已有备份",()->a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").addFlags(ACCESS|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION),ADD));
        a.button("刷新列表",()->refresh(""));
        list=a.add(new LinearLayout(a));list.setOrientation(LinearLayout.VERTICAL);
        refresh("");
    }
    void addOld(Uri uri,int flags){
        app.task("识别备份格式…",()->{
            try(InputStream in=app.getContentResolver().openInputStream(uri)){GameBackup.source(in);}
            remember(app,uri,flags);
            return "已添加，仅检查了备份格式。";
        },()->refresh("已添加，恢复前请校验。"));
    }
    private String size(long bytes){return bytes<0?"大小未知":Formatter.formatFileSize(app,bytes);}
    private void refresh(String note){
        ArrayList<Entry> entries=new ArrayList<>();
        app.task("读取备份列表…",()->{
            for(String key:records(app).getAll().keySet())entries.add(query(app,Uri.parse(key)));
            entries.sort(Comparator.comparingLong((Entry e)->e.size).thenComparingLong(e->e.time).reversed());
            return note.isEmpty()?"仅显示本版创建或手动添加的备份。":note;
        },()->draw(entries));
    }
    private void draw(List<Entry> entries){
        list.removeAllViews();long bytes=0;int missing=0;
        for(Entry e:entries){
            if(e.size>=0)bytes+=e.size;else missing++;
            boolean verified=e.available()&&e.time>0&&e.size>0&&e.stamp().equals(records(app).getString(e.uri.toString(),""));
            TextView row=new TextView(app);
            row.setTextSize(15);row.setTextColor(theme.ink);row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
            Appearance.button(row,false);
            String date=e.time>0?DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(e.time)):"";
            String fallback=e.uri.getLastPathSegment();
            row.setText(e.available()?size(e.size)+"  ·  "+(verified?"曾校验通过":"未确认完整")+"    "+date+"\n"+e.name+"\n"+e.location:
                "文件已移动或无法访问\n"+(fallback==null?"请重新添加":fallback.substring(fallback.lastIndexOf('/')+1)));
            row.setOnClickListener(v->options(e));
            int pad=Math.round(12*app.getResources().getDisplayMetrics().density);
            row.setPadding(pad,pad,pad,pad);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.bottomMargin=pad;
            list.addView(row,lp);
        }
        summary.setText(entries.isEmpty()?"还没有备份记录":entries.size()+" 条记录   ·   "+size(bytes)+(missing==0?"":"   ·   "+missing+" 项大小未知"));
    }
    private void options(Entry e){
        if(MigrationJob.state.running){app.toast("请等待迁移结束");return;}
        String details=e.available()?e.name+"\n"+e.location+"\n"+size(e.size):"文件无法访问，可重新添加。";
        Sheet.Builder dialog=new Sheet.Builder(app).setTitle("备份文件")
            .setMessage(details+(e.writable?"":"\n如需删除，请重新授权或使用文件管理器。"))
            .item("移除记录","仅从列表移除，保留原文件",0,()->{forget(app,e.uri);refresh("已移除记录，文件保留。");});
        if(e.writable)dialog.item("删除备份文件","删除存储中的 ZIP，不影响游戏数据",2,()->
            new Sheet.Builder(app).setTitle("删除这份备份？")
            .setMessage(details+"\n\n删除后可能无法找回，请确认另有可用备份。")
            .item("确认删除",null,2,()->app.task("正在删除备份…",()->{
                Entry current=query(app,e.uri);
                check(current.writable&&current.stamp().equals(e.stamp()),"文件或权限已变化，请刷新后重试");
                check(!MigrationJob.state.running,"请等待迁移结束");
                check(DocumentsContract.deleteDocument(app.getContentResolver(),e.uri),"未能删除，请在原保存位置处理");
                forget(app,e.uri);return "备份文件已删除";
            },()->refresh("备份文件已删除"))).show());
        dialog.show();
    }
}
