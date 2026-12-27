package app.keyscope.rhythm;

import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.*;
import java.security.*;
import java.util.*;
import static app.keyscope.rhythm.Appearance.*;
import static app.keyscope.rhythm.GameManifest.check;

/** Private activity. Selected documents enter and leave through the system picker. */
public final class InstallTools extends Activity {
    private static final int PICK=61,SAVE=62,ALLOW_INSTALL=63,EXPORT_BASE=64;
    private final ExecutorService pool=Executors.newSingleThreadExecutor();
    private LinearLayout page;
    private TextView status,info;
    private RadioButton custom;
    private EditText id,label;
    private File work;
    private Migration migration;
    private BackupLibrary library;
    private SigningPanel signing;
    private boolean busy;
    private ProgressBar bar;
    private Button stop,pause;
    private MigrationJob.State shown;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Runnable monitor=new Runnable(){
        public void run(){
            MigrationJob.State s=MigrationJob.state;
            if(!busy&&s!=shown&&!s.message.isEmpty()){
                shown=s;show(s.message);
                int controls=s.running&&MigrationJob.canStop()?View.VISIBLE:View.GONE;
                stop.setVisibility(controls);pause.setVisibility(controls);
                pause.setText(MigrationJob.paused()?"继续":"暂停");
                bar.setVisibility(s.running?View.VISIBLE:View.GONE);
                bar.setIndeterminate(s.percent<0);
                if(s.percent>=0)bar.setProgress(s.percent);
                MigrationJob.Review r=s.review;
                if(r!=null&&!isFinishing()){
                    MigrationJob.state=shown=new MigrationJob.State("已校验，尚未恢复 · "+r.source,100,false,null);
                    confirm("确认整组替换？","备份来源\n"+r.source+"\n\n恢复目标\n"+r.target+"\n\n"+r.summary+
                        "\n\n仅恢复自己的备份。原曲库和成绩将移入游戏 files 下的 .keyscope-…/old。请先另存目标备份并保持游戏关闭。",
                        ()->MigrationJob.begin(InstallTools.this,MigrationJob.APPLY,r.uri,r.target,r));
                }
            }
            ui.postDelayed(this,s.running?200:400);
        }
    };
    @Override protected void onResume(){super.onResume();if(migration!=null&&info==null)ui.post(monitor);}
    @Override protected void onPause(){ui.removeCallbacks(monitor);super.onPause();}
    private String identity,title,fileName;
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    <V extends View> V add(V view){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(10);page.addView(view,p);return view;
    }
    TextView text(String s,int size,int color){
        TextView t=add(new TextView(this));t.setText(s);t.setTextColor(color);t.setTextSize(size);
        t.setLineSpacing(dp(2),1f);return t;
    }
    void heading(String s){TextView t=text(s,19,theme.ink);t.setPadding(0,dp(12),0,0);t.setTypeface(null,1);}
    TextView button(String s,Runnable r){
        TextView b=text(s,15,theme.ink);Appearance.button(b,false);b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(48));b.setOnClickListener(v->{if(!busy&&!MigrationJob.state.running)r.run();else toast("请等待当前操作完成");});return b;
    }
    private EditText field(String hint){
        EditText t=add(new EditText(this));t.setHint(hint);t.setTextColor(theme.ink);t.setHintTextColor(theme.secondary);
        t.setSingleLine();t.setTextSize(16);t.setPadding(dp(14),dp(12),dp(14),dp(12));t.setBackground(shape(t,theme.inset,theme.edge,12));return t;
    }
    void toast(String msg){Toast.makeText(this,msg,Toast.LENGTH_LONG).show();}
    void show(String msg){runOnUiThread(()->{if(!isDestroyed()){status.setText(msg);status.setVisibility(View.VISIBLE);}});}
    void confirm(String title,String msg,Runnable yes){
        new Sheet.Builder(this).setTitle(title).setMessage(msg).setNegativeButton("取消",null)
            .setPositiveButton("确认",(d,w)->yes.run()).show();
    }
    interface Job {String run()throws Exception;}
    void task(String state,Job task,Runnable after){
        if(busy||isDestroyed())return;
        busy=true;show(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pool.execute(()->{
            String msg;boolean done=false;
            try{msg=task.run();done=true;}catch(Exception|LinkageError e){
                Diagnostics.error(this,Issue.Area.TOOLS,e);
                String why=e.getMessage();
                msg="未完成 · "+(why==null?e.getClass().getSimpleName():why);
            }
            final boolean ok=done;final String result=msg;
            runOnUiThread(()->{
                if(isDestroyed())return;
                busy=false;getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);show(result);
                if(ok && after!=null)after.run();
            });
        });
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        Appearance.loadTheme(this);
        work=new File(getCacheDir(),"local-builder");
        getWindow().setStatusBarColor(theme.canvas);getWindow().setNavigationBarColor(theme.canvas);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(theme.canvas);
        root.setOnApplyWindowInsetsListener((v,w)->{v.setPadding(w.getSystemWindowInsetLeft(),w.getSystemWindowInsetTop(),w.getSystemWindowInsetRight(),w.getSystemWindowInsetBottom());return w;});
        boolean space=getIntent().getBooleanExtra("space",false);
        boolean backups=getIntent().getBooleanExtra("backups",false);
        TextView back=new TextView(this);back.setText(backups?"‹   管理手机备份":space?"‹   数据与空间管理":"‹   免 Root 安装与迁移");back.setTextSize(20);back.setTextColor(theme.ink);
        back.setPadding(dp(20),dp(16),dp(20),dp(12));back.setOnClickListener(v->onBackPressed());root.addView(back);
        ScrollView scroll=new ScrollView(this);page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        int side=Math.max(dp(18),(getResources().getDisplayMetrics().widthPixels-dp(620))/2);
        page.setPadding(side,0,side,dp(36));scroll.addView(page);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);bar.setVisibility(View.GONE);bar.setPadding(dp(18),0,dp(18),0);
        root.addView(bar,new LinearLayout.LayoutParams(-1,dp(12)));
        pause=new Button(this);pause.setText("暂停");pause.setMinWidth(dp(68));pause.setVisibility(View.GONE);
        pause.setOnClickListener(v->{MigrationJob.togglePause();pause.setText(MigrationJob.paused()?"继续":"暂停");});
        stop=new Button(this);stop.setText("停止");stop.setMinWidth(dp(76));stop.setVisibility(View.GONE);
        stop.setOnClickListener(v->{MigrationJob.stopTransfer();stop.setVisibility(View.GONE);});
        Appearance.button(pause,false);Appearance.button(stop,false);stop.setTextColor(theme.warning);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(theme.accent));
        status=new TextView(this);status.setPadding(dp(18),dp(10),dp(18),dp(10));status.setTextColor(theme.accent);status.setMaxLines(5);status.setBackgroundColor(theme.surface);
        status.setVisibility(View.GONE);LinearLayout footer=new LinearLayout(this);
        footer.setGravity(Gravity.CENTER_VERTICAL);footer.addView(status,new LinearLayout.LayoutParams(0,-2,1));
        if(getResources().getConfiguration().screenWidthDp<500){
            footer.removeView(status);root.addView(status,new LinearLayout.LayoutParams(-1,-2));
            footer.setGravity(Gravity.END);
        }
        footer.addView(pause,new LinearLayout.LayoutParams(-2,-2));
        footer.addView(stop,new LinearLayout.LayoutParams(-2,-2));root.addView(footer);setContentView(root);
        String upgrade=getIntent().getStringExtra("upgrade");
        if(upgrade!=null){updatePage(back,upgrade);return;}
        if(getIntent().getBooleanExtra("signatures",false)){
            back.setText("‹   签名管理");
            signing=new SigningPanel(this);return;
        }
        if(backups){library=new BackupLibrary(this);return;}
        if(space){migration=new Migration(this);space();return;}
        heading("应用标识");
        RadioGroup modes=add(new RadioGroup(this));RadioButton original=choice(modes,"保留原包名   ·   me.mugzone.emiria");
        custom=choice(modes,"自定义包名，与原版共存");original.setChecked(true);
        id=field("例如 app.keyscope.malody");
        id.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        id.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int count,int after){}
            public void onTextChanged(CharSequence s,int st,int before,int count){}
            public void afterTextChanged(android.text.Editable s){
                if(!custom.isChecked()||s.length()==0)return;
                try{
                    GameManifest.validate(s.toString(),"");
                    check(!s.toString().equals(GameManifest.ORIGINAL),"需要共存时请使用不同包名");
                    id.setError(null);
                }catch(IOException e){id.setError(e.getMessage());}
            }
        });
        id.setVisibility(View.GONE);
        TextView help=text("",14,theme.gold);
        help.setText("本地签名无法覆盖官方版。请先备份并校验数据，或选择共存。");
        modes.setOnCheckedChangeListener((g,n)->{
            id.setVisibility(custom.isChecked()?View.VISIBLE:View.GONE);
            help.setText(custom.isChecked()?"每段以英文字母开头，用点分隔。换包名会创建独立数据目录。":"本地签名无法覆盖官方版。请先备份并校验数据，或选择共存。");
        });
        label=field("应用名 · 留空沿用原名");
        heading("制作游戏副本");
        text("选择官方 ARM64 单 APK。只将加载器写入副本，其他版本能否正常运行需实测。",14,theme.secondary);
        text("默认沿用本机签名。需要换机或与电脑共用时，请在首次制作前创建可迁移签名。",14,theme.secondary);
        button("签名管理",()->startActivity(new Intent(this,InstallTools.class).putExtra("signatures",true)));
        button("从已安装的 Malody V 提取",this::installedOriginal);
        button("选择原版 APK 文件",()->choose(()->pick(PICK)));
        button("另存上次生成的副本",()->{
            if(!part("signed.apk").isFile()){show("本机暂无可导出的副本");return;}
            fileName=getSharedPreferences("exports",0).getString("last","MalodyV-local.apk");
            task("核验本地签名…",()->{GamePackage.verify(part("signed.apk"),new LocalSigner(this,false).id);return "签名校验通过";},this::save);
        });
        migration=new Migration(this);migration.draw();
        if(b!=null){
            custom.setChecked(b.getBoolean("custom"));id.setText(b.getString("id"));label.setText(b.getString("label"));
            migration.selected=b.getString("migration");
            identity=b.getString("identity");title=b.getString("title");fileName=b.getString("file");
        }
    }
    @Override protected void onSaveInstanceState(Bundle b){
        super.onSaveInstanceState(b);
        if(custom!=null){b.putBoolean("custom",custom.isChecked());b.putString("id",id.getText().toString());b.putString("label",label.getText().toString());
            b.putString("migration",migration.selected);b.putString("identity",identity);b.putString("title",title);b.putString("file",fileName);}
    }
    RadioButton choice(RadioGroup g,String s){
        RadioButton b=new RadioButton(this);b.setId(View.generateViewId());b.setText(s);b.setButtonDrawable((android.graphics.drawable.Drawable)null);
        b.setPadding(dp(14),dp(9),dp(14),dp(9));b.setTextSize(15);b.setMinHeight(dp(48));b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);
        Runnable paint=()->{b.setText(s+(b.isChecked()?"    ✓":""));b.setTextColor(b.isChecked()?theme.accent:theme.ink);
            Appearance.interactive(b,b.isChecked()?theme.active:theme.control,b.isChecked()?theme.accent:theme.edge,12);};
        b.setOnCheckedChangeListener((v,on)->paint.run());paint.run();
        RadioGroup.LayoutParams lp=new RadioGroup.LayoutParams(-1,-2);lp.topMargin=dp(6);g.addView(b,lp);return b;
    }
    private void choose(Runnable input){
        identity=custom.isChecked()?id.getText().toString():GameManifest.ORIGINAL;
        title=label.getText().toString().trim();id.setError(null);
        try{
            GameManifest.validate(identity,"");
            if(custom.isChecked())check(!identity.equals(GameManifest.ORIGINAL),"与原版共存需填写不同的包名");
        }catch(IOException e){show(e.getMessage());if(custom.isChecked())id.setError(e.getMessage());return;}
        try {GameManifest.validate(identity,title);}catch(IOException e){label.setError(e.getMessage());return;}
        try {
            PackageInfo installed=getPackageManager().getPackageInfo(identity,PackageManager.GET_SIGNING_CERTIFICATES);
            String current=new LocalSigner(this,false).id;
            if(current.isEmpty() || !current.equals(hex(MessageDigest.getInstance("SHA-256").digest(installed.signingInfo.getApkContentsSigners()[0].toByteArray())))){
                if(GameManifest.HOST.equals(installed.applicationInfo.className)){
                    show("现有副本签名不同，请先在签名管理中切换到原签名。");return;
                }
                if(custom.isChecked()){id.setError("包名已被不同签名的应用占用，请更换");return;}
                confirm("原包名已被占用","生成副本不会修改原游戏，也无法直接覆盖当前安装。建议改用自定义包名。继续制作？",input);return;
            }
        }catch(PackageManager.NameNotFoundException ignored){}catch(Exception e){show("无法确认已安装应用的签名");return;}
        input.run();
    }
    void pick(int code){startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE),code);}
    void dest(int code,String name,String type){startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType(type)
        .addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE,name),code);}
    private void save(){dest(SAVE,fileName,"application/vnd.android.package-archive");}
    private File part(String name){return new File(work,name);}
    private PackageInfo installedInfo(String name)throws Exception{
        PackageInfo pi;
        try{pi=getPackageManager().getPackageInfo(name,PackageManager.GET_SIGNING_CERTIFICATES);}
        catch(PackageManager.NameNotFoundException e){throw new IOException("未安装对应的 Malody V，请选择官方完整 APK。");}
        check(pi.applicationInfo!=null&&(pi.applicationInfo.splitSourceDirs==null||pi.applicationInfo.splitSourceDirs.length==0),
            "该版本为分包安装，请改用官方完整的 ARM64 单 APK。");
        check(pi.signingInfo!=null&&pi.signingInfo.getApkContentsSigners().length==1,"无法确认安装签名");
        check(new File(pi.applicationInfo.sourceDir).canRead(),"无法读取已安装的游戏，请选择 APK 文件。");
        return pi;
    }
    private static String certificate(PackageInfo pi)throws Exception{
        return hex(MessageDigest.getInstance("SHA-256").digest(pi.signingInfo.getApkContentsSigners()[0].toByteArray()));
    }
    private PackageInfo original()throws Exception{
        PackageInfo pi=installedInfo(GameManifest.ORIGINAL);
        check(!GameManifest.HOST.equals(pi.applicationInfo.className),"当前安装的是免 Root 副本。请在联动检查中更新，或另选官方原版 APK。");
        check(GamePackage.PUBLISHER.equals(certificate(pi)),"安装签名与原版不符，请选择官方完整 APK。");
        return pi;
    }
    private void installedOriginal(){
        try{
            PackageInfo pi=original();
            new Sheet.Builder(this).setTitle("Malody V  "+pi.versionName)
                .setMessage("已找到本机官方单 APK。可以直接用于制作，也可以另存一份原版用于回退。")
                .setNegativeButton("取消",null)
                .setNeutralButton("另存原版",(d,w)->dest(EXPORT_BASE,"MalodyV-original-"+pi.getLongVersionCode()+".apk","application/vnd.android.package-archive"))
                .setPositiveButton("直接制作",(d,w)->choose(()->task("读取已安装的原版…",
                    ()->build(null,null),this::save))).show();
        }catch(Exception e){show(e.getMessage());}
    }
    private void updatePage(TextView back,String host){
        back.setText("‹   管理联动加载器");
        identity=host;title="";
        try{
            PackageInfo pi=localHost(host);
            fileName="MalodyV-"+pi.versionName+"-"+host+".apk";
            heading("Malody V  "+pi.versionName);
            text(host,14,theme.secondary);
            text("新功能会随 KeyScope 更新，完全退出再打开游戏即可。此处只重新制作当前版本的游戏，保留包名、应用名与签名。",15,theme.ink);
            boolean same;
            try(java.util.zip.ZipFile z=new java.util.zip.ZipFile(pi.applicationInfo.sourceDir)){
                same=GamePackage.currentHost(z,loader());
            }
            text(same?"联动加载器 "+GamePackage.LOADER_VERSION+" · 已是最新，无需重装游戏。":"将核对旧加载器，更新至 "+GamePackage.LOADER_VERSION+"。",14,same?theme.accent:theme.gold);
            button(same?"仍要重新打包并安装":"更新加载器并安装",()->confirm("重新制作并覆盖安装？",
                "请先退出游戏并备份重要数据。完成后系统会要求确认安装，不会自动卸载游戏。",
                ()->task("正在检查已安装副本…",()->build(null,host),this::installUpdate)));
            button("仅生成并另存 APK",()->task("正在制作副本…",()->build(null,host),this::save));
        }catch(Exception e){text(e.getMessage()==null?"无法确认本机签名":e.getMessage(),15,theme.gold);}
    }
    private PackageInfo localHost(String host)throws Exception{
        check(host.equals(GameHosts.last(this))&&GameHosts.portable(this,host),"请先打开要更新的免 Root 游戏完成联动。");
        PackageInfo pi=installedInfo(host);
        check(new LocalSigner(this,false).id.equals(certificate(pi)),
            "签名不匹配，请在「签名管理」切回原签名，或用原制作设备更新。请勿卸载游戏。");
        return pi;
    }
    private void installUpdate(){
        if(!getPackageManager().canRequestPackageInstalls()){
            new Sheet.Builder(this).setTitle("允许安装应用")
                .setMessage("系统需要允许 KeyScope 请求安装。也可以另存 APK，使用文件管理器安装。")
                .setNegativeButton("取消",null).setNeutralButton("另存 APK",(d,w)->save())
                .setPositiveButton("前往设置",(d,w)->{
                    try{startActivityForResult(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:"+getPackageName())),ALLOW_INSTALL);}
                    catch(RuntimeException e){save();}
                }).show();
            return;
        }
        task("正在复核安装包…",()->{
            PackageInfo installed=localHost(identity);
            String cert=certificate(installed);
            GamePackage.verify(part("signed.apk"),cert);
            PackageInfo pi=getPackageManager().getPackageArchiveInfo(part("signed.apk").getPath(),0);
            check(pi!=null&&identity.equals(pi.packageName)&&pi.getLongVersionCode()==installed.getLongVersionCode()
                &&GameManifest.HOST.equals(pi.applicationInfo.className),"目标游戏或安装包发生变化，请重新制作。");
            return "请在系统安装界面核对应用并确认。";
        },()->{
            try{startActivity(UpdateProvider.installer(this));}
            catch(RuntimeException e){show("无法调用系统安装器，请另存后手动安装。");save();}
        });
    }
    private byte[] loader()throws IOException{
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        try(InputStream in=getAssets().open("host.bin")){GamePackage.copy(in,out,65536);}
        return out.toByteArray();
    }
    private String build(Uri uri,String update)throws Exception{
        if(!work.isDirectory()&&!work.mkdirs())throw new IOException("无法创建临时目录");
        File source=part("source.apk"),unsigned=part("unsigned.apk"),tmp=part("new.apk");
        try{
            PackageInfo base=uri!=null?null:update==null?original():localHost(update);
            try(InputStream in=base==null?getContentResolver().openInputStream(uri):new FileInputStream(base.applicationInfo.sourceDir);
                    OutputStream out=new BufferedOutputStream(new FileOutputStream(source))){
                GamePackage.copy(in,out,1024L*1024*1024);
            }
            check(work.getUsableSpace()>source.length()*3,"剩余空间不足，请先清理临时文件");
            byte[] host=loader();
            String version;long code;
            LocalSigner signer;
            if(update==null){
                show("正在校验原包并加入加载器…");
                GameManifest mf=GamePackage.prepare(source,unsigned,host,identity,title);
                version=mf.version;code=mf.code;
                signer=new LocalSigner(this,true);
            }else{
                show("核验本机签名并更新加载器…");
                signer=new LocalSigner(this,false);
                GamePackage.refresh(source,unsigned,host,identity,signer.id);
                version=base.versionName;code=base.getLongVersionCode();
            }
            show("正在签名并校验副本…");
            GamePackage.sign(unsigned,tmp,signer.key,signer.cert);
            PackageInfo pi=getPackageManager().getPackageArchiveInfo(tmp.getPath(),PackageManager.GET_SIGNING_CERTIFICATES);
            check(pi!=null && pi.packageName.equals(identity) && pi.getLongVersionCode()==code && pi.versionName.equals(version)
                && GameManifest.HOST.equals(pi.applicationInfo.className),"系统未能确认副本信息");
            getSharedPreferences("exports",0).edit().remove(UpdateProvider.TOKEN).apply();
            check(tmp.renameTo(part("signed.apk")),"无法保存生成的副本");
            fileName="MalodyV-"+version+"-"+identity+".apk";
            getSharedPreferences("exports",0).edit().putString(identity,signer.id).putString("last",fileName).commit();
            return version+" · "+identity+"\n本机签名 "+signer.id.substring(0,16)+" · 校验通过";
        } finally{source.delete();unsigned.delete();tmp.delete();}
    }
    static String hex(byte[] data){StringBuilder s=new StringBuilder();for(byte x:data)s.append(String.format(Locale.ROOT,"%02x",x&255));return s.toString();}
    @Override protected void onActivityResult(int c,int r,Intent data){
        super.onActivityResult(c,r,data);
        if(c==ALLOW_INSTALL){
            if(getPackageManager().canRequestPackageInstalls())installUpdate();else show("未授权安装，可选择另存 APK。");
            return;
        }
        if(r!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(signing!=null){signing.result(c,uri);return;}
        if(c==BackupLibrary.ADD&&library!=null){library.addOld(uri,data.getFlags());return;}
        if(c==Migration.BACKUP&&migration!=null&&migration.selected!=null)BackupLibrary.remember(this,uri,data.getFlags());
        if(c==PICK && identity!=null)task("正在读取原包…",()->build(uri,null),this::save);
        else if(c==SAVE||c==EXPORT_BASE) task("导出后将回读校验…",()->{
            MessageDigest a=MessageDigest.getInstance("SHA-256"),b=MessageDigest.getInstance("SHA-256");
            File output=c==EXPORT_BASE?new File(original().applicationInfo.sourceDir):part("signed.apk");
            if(c==EXPORT_BASE)GamePackage.verify(output,GamePackage.PUBLISHER);
            try(InputStream in=new DigestInputStream(new FileInputStream(output),a);
                OutputStream out=getContentResolver().openOutputStream(uri,"wt")){GamePackage.copy(in,out,2147483648L);}
            try(InputStream in=getContentResolver().openInputStream(uri)){
                byte[] buf=new byte[65536];for(int n;(n=in.read(buf))!=-1;)b.update(buf,0,n);
            }
            check(MessageDigest.isEqual(a.digest(),b.digest()),"导出文件不完整，请勿安装");
            return c==EXPORT_BASE?"原版已另存并通过校验":"副本已保存并通过校验 · "+fileName;
        },null);
        else if(migration!=null)migration.selected(c,uri);
    }
    void backupButton(){
        button("管理手机备份",()->startActivity(new Intent(this,InstallTools.class).putExtra("backups",true)));
    }
    private void space(){
        backupButton();migration.recoveryButton();
        info=text("统计本机文件…",15,theme.ink);info.setLineSpacing(dp(5),1f);
        button("刷新占用",()->scan(false));
        button("清理缓存和安装临时文件",()->confirm("清理本机缓存？","将删除临时 APK（含上次生成的副本）、本机分析缓存和临时音频。已导出的文件、游戏数据、设置和签名会保留。",()->scan(true)));
        text("这里仅统计 KeyScope 本机文件。游戏内缓存、已导出的安装包及备份不计入。",14,theme.secondary);
        heading("游戏内分析缓存");
        text("仅处理当前联动游戏中的 KeyScope 难度缓存。请在游戏主菜单操作。",14,theme.secondary);
        button("读取游戏内分析缓存",()->gameCache(false));
        button("清理游戏内分析缓存",()->gameCache(true));
        scan(false);
    }
    private void gameCache(boolean clear){
        String host=GameHosts.last(this);
        if(host.isEmpty()||SettingsReceiver.prefs(this).getInt("moduleBuild",0)<42){
            show("请先重启游戏，确认已连接构建 42 或更高版本");return;
        }
        Runnable run=()->task("正在连接 "+host,()->host+" · "+(clear?"已清理 ":"分析缓存 ")+fmt(HistoryLink.ratingBytes(clear,host)),null);
        if(clear)confirm("清理游戏内难度缓存？",host+" 的难度结果将在下次需要时重算。保留曲库、成绩、回放和设置。",run);
        else run.run();
    }
    private long bytes(File f,boolean clear)throws IOException{
        if(!f.exists()||java.nio.file.Files.isSymbolicLink(f.toPath()))return 0;
        long n=0;
        if(f.isDirectory()){
            File[] children=f.listFiles();if(children==null)throw new IOException("无法统计目录");
            for(File child:children)n+=bytes(child,clear);
        }else n=f.length();
        if(clear&&!f.delete())throw new IOException("部分缓存正在使用，请稍后重试");
        return n;
    }
    private String fmt(long n){return android.text.format.Formatter.formatFileSize(this,n);}
    private void scan(boolean clear){
        task("正在统计…",()->{
            File cache=getCacheDir();long apk=bytes(work,clear),ratings=bytes(new File(cache,"keyscope-ratings"),clear),audio=0;
            File[] tracks=cache.listFiles((d,n)->n.startsWith("preview-")&&n.endsWith(".audio"));
            if(tracks!=null)for(File f:tracks)audio+=bytes(f,clear);
            String rows="应用安装包     "+fmt(new File(getApplicationInfo().sourceDir).length())+"\n设置及本机数据     "+fmt(bytes(getFilesDir(),false)+bytes(new File(getDataDir(),"shared_prefs"),false))
                +"\n\n安装临时文件     "+fmt(clear?0:apk)+"\n难度分析缓存     "+fmt(clear?0:ratings)+"\n回放临时音频     "+fmt(clear?0:audio)
                +"\n\n剩余空间     "+fmt(cache.getUsableSpace());
            runOnUiThread(()->info.setText(rows));return clear?"已清理 "+fmt(apk+ratings+audio):"共可清理 "+fmt(apk+ratings+audio);
        },null);
    }
    @Override public void onBackPressed(){if(busy)toast("请等待当前操作完成");else super.onBackPressed();}
    @Override public void onDestroy(){if(migration!=null)migration.close();pool.shutdown();super.onDestroy();}
}
