package app.keyscope.rhythm;

import android.content.*;
import android.graphics.*;
import android.net.Uri;
import android.view.View;
import android.widget.Toast;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** Key-mode skins are private to KeyScope. Persist one choice per key count. */
final class SkinLibrary {
    private final SkinUse use;
    private final Preview app;
    private final Runnable changed;
    private final SharedPreferences prefs;
    private final Context context;
    SkinLibrary(Preview app,SkinUse use,Runnable changed){
        this.app=app;this.use=use;this.changed=changed;
        context=app.getApplicationContext();prefs=KeySkin.prefs(context);
    }
    private boolean alive(){return !app.isFinishing()&&!app.isDestroyed();}
    private void toast(String s){Toast.makeText(app,s,Toast.LENGTH_LONG).show();}
    void pick(){
        Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true);
        app.startActivityForResult(i,use.picker);
    }
    void onResult(Intent data){
        LinkedHashSet<Uri> files=new LinkedHashSet<>();
        if(data.getData()!=null)files.add(data.getData());
        ClipData clip=data.getClipData();
        if(clip!=null)for(int i=0;i<clip.getItemCount();i++)files.add(clip.getItemAt(i).getUri());
        files.remove(null);
        if(files.isEmpty()||files.size()>16){toast("每次请选择 1 到 16 个皮肤包");return;}
        toast("正在读取 "+files.size()+" 份皮肤…");
        KeySkin.worker.execute(()->{
            StringBuilder info=new StringBuilder();int done=0;
            for(Uri uri:files){
                try{
                    if(!"content".equals(uri.getScheme()))throw new IOException();
                    String result=install(uri,null,null);done++;info.append(result).append('\n');
                }catch(Exception e){
                    String why=e.getMessage();
                    info.append(why!=null&&why.matches(".*[\\u4e00-\\u9fa5].*")&&why.length()<60?
                        why:"读取失败，请选择有效的 .msp 或 .zip 皮肤包").append('\n');
                }
            }
            String note="已导入 "+done+" / "+files.size()+" 份皮肤\n"+info.toString().trim();
            app.runOnUiThread(()->{if(alive()){changed.run();show(note);}});
        });
    }
    private boolean busy;
    void discover(){fromGame(null);}
    private void fromGame(GameSkins.Item item){
        if(busy){toast("正在读取皮肤…");return;}
        busy=true;
        toast(item==null?"正在识别游戏中的 Key 皮肤…":"正在加载预览…");
        KeySkin.worker.execute(()->{
            try{
                if(item==null){
                    List<GameSkins.Item> list=HistoryLink.skins();
                    if(use==SkinUse.REPLAY)list.removeIf(itemSkin->itemSkin.keys!=4);
                    app.runOnUiThread(()->{
                        busy=false;if(!alive())return;
                        Sheet.Builder sheet=new Sheet.Builder(app).setTitle(use.title+" · 从游戏识别")
                            .setMessage(list.isEmpty()?"未找到支持的 Key 皮肤，可改用皮肤包导入。":
                                "识别到 "+list.size()+" 份 Key 皮肤。点按预览，确认后才会导入并启用。");
                        for(GameSkins.Item s:list)sheet.item(s.title,s.keys+"K  ·  "+s.by+"  ·  点按预览",0,()->fromGame(s));
                        sheet.setNegativeButton("取消",null).show();
                    });
                }else{
                    File temp=File.createTempFile("skin-", ".tmp",context.getCacheDir());
                    boolean ready=false;
                    try{
                        MessageDigest hash=MessageDigest.getInstance("SHA-256");
                        try(OutputStream out=new java.security.DigestOutputStream(new FileOutputStream(temp),hash)){
                            HistoryLink.readSkin(item.id,out);
                        }
                        try(SkinPack pack=new SkinPack(temp)){
                            ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                            int preferred=pack.style(null);
                            KeySkin.write(bytes,pack,preferred,pack.styleTitle(preferred));
                            KeySkin skin=KeySkin.read(new ByteArrayInputStream(bytes.toByteArray()),pack.keys);
                            int styles=pack.styles.size();
                            app.runOnUiThread(()->preview(temp,hash,skin,styles));
                            ready=true;
                        }
                    }finally{if(!ready)temp.delete();}
                }
            }catch(Exception ex){
                app.runOnUiThread(()->{busy=false;if(!alive())return;
                    String cause=ex.getMessage();
                    if(cause==null||cause.contains("回放")||cause.contains("成绩")||!cause.matches(".*[一-鿿].*"))
                        cause="未能读取皮肤。请重启已联动的 Malody V，回到这里重试。";
                    new Sheet.Builder(app).setTitle("未能识别皮肤").setMessage(cause)
                        .item("重新识别",null,1,this::discover).item("从文件导入",null,0,this::pick)
                        .setNegativeButton("取消",null).show();
                });
            }
        });
    }
    private void preview(File temp,MessageDigest hash,KeySkin skin,int styles){
        busy=false;
        if(!alive()){temp.delete();return;}
        boolean[] confirmed={false};
        Sheet sheet=new Sheet.Builder(app).setTitle(skin.title)
            .setMessage(styles>1?"预览皮肤中启用的音符。导入后可在「管理皮肤」中指定其他样式。":"音符预览  ·  "+skin.keys+"K")
            .content(sample(null,skin.keys,skin))
            .item("导入并"+useLabel(skin.keys),null,1,()->{
                confirmed[0]=true;busy=true;
                KeySkin.worker.execute(()->{
                    try{
                        String result=install(null,temp,hash);
                        app.runOnUiThread(()->{busy=false;if(alive()){changed.run();show(result);}});
                    }catch(Exception e){
                        app.runOnUiThread(()->{busy=false;if(alive())toast("导入失败，请重新识别皮肤");});
                    }
                });
            }).setNegativeButton("返回",(d,w)->discover()).create();
        sheet.setOnDismissListener(d->{if(!confirmed[0])temp.delete();});
        sheet.show();
    }
    private String install(Uri uri,File source,MessageDigest hash)throws Exception{
        File temp=source!=null?source:File.createTempFile("skin-", ".tmp",context.getCacheDir());
        List<File> created=new ArrayList<>();
        boolean completed=false;
        try{
            MessageDigest digest=hash!=null?hash:MessageDigest.getInstance("SHA-256");
            if(source==null)try(OutputStream out=new java.security.DigestOutputStream(new FileOutputStream(temp),digest);
                    InputStream in=context.getContentResolver().openInputStream(uri)){
                if(in==null)throw new IOException();
                SkinPack.copy(in,out,64<<20);
            }
            try(SkinPack pack=new SkinPack(temp)){
                SkinPack.check(use!=SkinUse.REPLAY||pack.keys==4,"成绩回放仅支持 4K 皮肤");
                File dir=KeySkin.folder(context);
                if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
                StringBuilder stem=new StringBuilder();
                for(byte b:Arrays.copyOf(digest.digest(),15))stem.append(String.format(Locale.ROOT,"%02x",b&255));
                SharedPreferences.Editor edit=prefs.edit();
                String key=use.key(pack.keys);
                boolean choose=source!=null||!use.hasChoice(prefs,pack.keys);
                for(int n=0;n<pack.styles.size();n++){
                    String id=stem+"0"+n;
                    File dst=KeySkin.file(context,id);
                    String name=pack.styleTitle(n);
                    if(!dst.exists()){
                        created.add(dst);
                        KeySkin.write(new FileOutputStream(dst),pack,n,name);
                    }
                    edit.putInt("lanes"+id,pack.keys).putString("title"+id,name).putString("by"+id,pack.creator);
                    if(n==pack.style(null)&&choose)edit.putString(key,id).remove(key+"Override");
                }
                edit.apply();completed=true;
                return pack.title+"   ·   "+pack.keys+"K"+(choose?(following()?"   已设为备用":"   已启用"):"");
            }
        }finally{
            temp.delete();if(!completed)for(File f:created)f.delete();
        }
    }
    private boolean following(){return use.follows(SettingsReceiver.prefs(context));}
    private String useLabel(int keys){
        return following()?"设为 "+keys+"K 备用皮肤":"用于"+use.title+" · "+keys+"K";
    }
    void show(String notice){
        Sheet.Builder b=new Sheet.Builder(app).setTitle(use.title+" · 音符皮肤");
        if(notice!=null)b.setMessage(notice);
        if(following())b.setMessage("自动读取游戏中启用的单点和长条。指定同包样式后优先使用指定样式，其他皮肤仍跟随游戏。");
        b.setMessage("点按皮肤预览并切换，只更改"+use.title+"的选择。")
            .item("从游戏识别","读取已联动的 Malody V 中的 Key 皮肤",1,this::discover)
            .item("从文件导入","Malody V Key  ·  .msp / .zip  ·  可多选",0,this::pick);
        SortedSet<String> names=new TreeSet<>();
        for(String key:prefs.getAll().keySet())if(key.startsWith("title")&&
            (use!=SkinUse.REPLAY||prefs.getInt("lanes"+key.substring(5),0)==4))names.add(key.substring(5));
        List<String> ids=new ArrayList<>(names);
        ids.sort(Comparator.<String>comparingInt(id->prefs.getInt("lanes"+id,0)).thenComparing(id->prefs.getString("title"+id,"")));
        int prior=0;
        for(String id:ids){
            int count=prefs.getInt("lanes"+id,0);
            String active=use.selected(prefs,count);
            if(count!=prior){
                prior=count;
                if(following()&&!use.preference(prefs,count).isEmpty())
                    b.item(count+"K  ·  恢复自动识别","取消同包样式指定，保留备用皮肤",0,()->{
                        prefs.edit().remove(use.key(count)+"Override").apply();
                        changed.run();show("已恢复自动识别");
                    });
                b.item(count+"K  ·  内置白条"+(active.isEmpty()?"   ✓":""),null,active.isEmpty()?1:0,()->select(count,""));
            }
            String title=prefs.getString("title"+id,"");
            boolean on=active.equals(id);
            long bytes=new File(KeySkin.folder(context),id+".ks").length();
            boolean fixed=on&&following()&&!use.preference(prefs,count).isEmpty();
            b.item(title+(on?(following()?(fixed?"   ·  已指定":"   ·  备用"):"   ✓"):""),count+"K  ·  "+prefs.getString("by"+id,"")+"  ·  "+
                ((bytes+1023)/1024)+" KiB  ·  点按预览",on?1:0,()->detail(id,count,title));
        }
        if(ids.isEmpty())b.setMessage(use==SkinUse.REPLAY?"还没有导入 4K 皮肤。":"还没有导入皮肤。");
        b.setNegativeButton("完成",null).show();
    }
    private void select(int keys,String id){
        String key=use.key(keys);
        SharedPreferences.Editor edit=prefs.edit().putString(key,id);
        if(following()&&!id.isEmpty())edit.putString(key+"Override",id);
        else edit.remove(key+"Override");
        edit.apply();changed.run();
        toast(use.title+(following()?"样式与备用皮肤":"")+" · "+keys+"K  ·  "+(id.isEmpty()?"内置白条":prefs.getString("title"+id,"")));
    }
    private View sample(String id,int keys,KeySkin initial){
        return new View(app){
            final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
            KeySkin skin=initial;
            {if(initial==null)KeySkin.worker.execute(()->{
                try{
                    KeySkin next=KeySkin.read(new FileInputStream(KeySkin.file(context,id)),keys);
                    post(()->{skin=next;invalidate();});
                }catch(IOException|RuntimeException ignored){post(()->{if(alive())toast("贴图无法读取，请删除后重新导入");});}
            });}
            @Override protected void onMeasure(int w,int h){setMeasuredDimension(MeasureSpec.getSize(w),Math.round(155*getResources().getDisplayMetrics().density));}
            @Override protected void onDraw(Canvas c){
                float h=getHeight(),w=Math.min(getWidth()/(float)keys,h*.39f),x=(getWidth()-w*keys)/2;
                p.setColor(0xff0c0e15);c.drawRoundRect(0,0,getWidth(),h,18,18,p);
                if(skin==null)return;
                for(int k=0;k<keys;k++){
                    float l=x+w*k+1,r=l+w-2,y=h*(k%2==0?.77f:.54f),half=skin.half(k,w,h*.16f);
                    boolean hold=k%3==1||keys==1;
                    if(hold){
                        if(!skin.draw(c,k,2,l,h*.16f,r,y)){p.setColor(0xff808895);c.drawRect(l,h*.16f,r,y,p);}
                        float end=skin.tailHalf(k,r-l);
                        if(end>0)skin.draw(c,k,SkinPack.TAIL,l,h*.16f-end,r,h*.16f+end);
                    }
                    skin.draw(c,k,hold?1:0,l,y-half,r,y+half);
                }
            }
        };
    }
    private void detail(String id,int keys,String title){
        new Sheet.Builder(app).setTitle(title).content(sample(id,keys,null))
            .item(following()?"同包使用此样式并设为备用":useLabel(keys),null,1,()->select(keys,id))
            .item("删除此样式",null,2,()->new Sheet.Builder(app).setTitle("删除此样式？")
                .setMessage("会从共用皮肤库删除此样式。使用它的谱面预览和成绩回放将改用内置白条，原皮肤包保留。")
                .setPositiveButton("删除",(d,w)->{
                    try{
                        File f=KeySkin.file(context,id);
                        if(f.exists()&&!f.delete())throw new IOException();
                        SharedPreferences.Editor edit=prefs.edit().remove("title"+id).remove("lanes"+id).remove("by"+id);
                        SkinUse.remove(prefs,edit,id,keys);
                        boolean previewChanged=id.equals(KeySkin.active(app,keys));
                        edit.apply();
                        if(previewChanged&&use==SkinUse.REPLAY)HistoryLink.pushSettings();
                        changed.run();show(null);
                    }catch(IOException e){toast("删除失败");}
                }).setNegativeButton("取消",null).show())
            .setNegativeButton("返回",(d,w)->show(null)).show();
    }
}
