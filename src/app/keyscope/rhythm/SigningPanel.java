package app.keyscope.rhythm;

import android.net.Uri;
import android.text.InputType;
import android.view.View;
import android.widget.EditText;
import android.widget.TextView;
import java.io.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.TreeSet;
import static app.keyscope.rhythm.Appearance.*;

final class SigningPanel {
    private final InstallTools a;
    private final TextView summary;
    private final TextView export;
    private static final int CREATE=91,IMPORT=92,EXPORT=93;
    SigningPanel(InstallTools activity){
        a=activity;
        a.heading("当前打包签名");
        summary=a.text("",15,theme.ink);summary.setTextIsSelectable(true);
        a.button("切换签名",this::choose);
        a.text("覆盖安装要沿用原签名。切换只影响下次打包，已安装的游戏和已有签名都会保留。",14,theme.secondary);
        a.heading("换机与备份");
        a.button("导入已有签名",()->a.pick(IMPORT));
        a.button("新建可迁移签名",()->a.confirm("保存一份加密签名","请选一个能长期保留的位置，再设置密码。签名和密码请分开保管，游戏数据备份不含签名。",()->a.dest(CREATE,"KeyScope-"+System.currentTimeMillis()+".p12","application/x-pkcs12")));
        export=a.button("再次导出加密副本",()->a.dest(EXPORT,"KeyScope-"+LocalSigner.choice(a).substring(0,12)+".p12","application/x-pkcs12"));
        a.text("本机签名由手机保管，不能导出。新建的可迁移签名可再次导出，导入的签名请保留原 P12 文件。",14,theme.secondary);
        refresh();
    }
    private File copy(String id){return new File(a.getNoBackupFilesDir(),"portable-"+id+".p12");}
    private void refresh(){
        String id=LocalSigner.choice(a);
        String title=id.isEmpty()?"本机签名":"可迁移签名";
        export.setVisibility(!id.isEmpty()&&copy(id).isFile()?View.VISIBLE:View.GONE);
        try{
            String fingerprint=new LocalSigner(id,false).id;
            summary.setText(title+(fingerprint.isEmpty()?" · 首次打包时创建":"\nSHA-256\n"+fingerprint));
        }catch(Exception e){summary.setText(title+" · 暂不可用，请重新导入或切换签名");}
    }
    private void choose(){
        Sheet.Builder list=new Sheet.Builder(a).setTitle("切换签名");
        TreeSet<String> ids=new TreeSet<>();ids.add("");
        for(String id:a.getSharedPreferences("signers",0).getAll().keySet())if(id.matches("[a-f0-9]{64}"))ids.add(id);
        for(String id:ids){
            boolean active=LocalSigner.choice(a).equals(id);
            list.item((id.isEmpty()?"本机签名":"可迁移签名")+(active?"    ✓":""),id.isEmpty()?"保留在这台设备":id,active?1:0,()->activate(id));
        }
        list.show();
    }
    private void activate(String id){
        try{
            if(!id.isEmpty()&&!id.equals(new LocalSigner(id,false).id))throw new IOException();
            LocalSigner.select(a,id);refresh();a.show("已选择下次打包使用的签名");
        }catch(Exception e){a.show("该签名已不可用，请重新导入");}
    }
    private EditText password(String hint){
        EditText t=new EditText(a);t.setHint(hint);t.setSingleLine(true);t.setTextColor(theme.ink);t.setHintTextColor(theme.secondary);
        t.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        t.setSaveEnabled(false);t.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);t.setTextSize(15);
        int pad=Math.round(12*a.getResources().getDisplayMetrics().density);
        t.setPadding(pad,pad,pad,pad);t.setBackground(shape(t,theme.inset,theme.edge,12));return t;
    }
    private byte[] read(Uri uri)throws Exception{
        try(InputStream in=a.getContentResolver().openInputStream(uri)){
            ByteArrayOutputStream bytes=new ByteArrayOutputStream();GamePackage.copy(in,bytes,1048576);return bytes.toByteArray();
        }
    }
    private void write(Uri uri,byte[] data)throws Exception{
        try(OutputStream out=a.getContentResolver().openOutputStream(uri,"wt")){
            if(out==null)throw new IOException("无法写入所选位置");
            out.write(data);
        }
        if(!Arrays.equals(data,read(uri)))throw new IOException("签名文件回读失败，请换一个保存位置");
    }
    void result(int code,Uri uri){
        if(code==EXPORT){
            File file=copy(LocalSigner.choice(a));
            a.task("正在校验副本…",()->{write(uri,Files.readAllBytes(file.toPath()));return "加密副本已保存，仍使用原密码";},null);
            return;
        }
        if(code!=CREATE&&code!=IMPORT)return;
        boolean create=code==CREATE;
        EditText first=password("签名密码"),again=password("再次输入密码");
        Sheet.Builder form=new Sheet.Builder(a).setTitle(create?"设置备份密码":"导入签名")
            .setMessage(create?"至少 12 位，使用英文、数字或符号。密码无法找回。":"请选择只含一个 RSA 签名的 P12，密钥和文件应使用同一密码。").content(first);
        if(create)form.content(again);
        form.item(create?"生成并校验":"验证并导入",null,1,()->{
            char[] pass=new char[first.length()];first.getText().getChars(0,pass.length,pass,0);
            boolean ok=pass.length>0;
            if(create){
                ok=pass.length>=12&&android.text.TextUtils.equals(first.getText(),again.getText());
                for(char c:pass)if(c<32||c>126)ok=false;
            }
            first.getText().clear();again.getText().clear();
            if(!ok){Arrays.fill(pass,'\0');a.toast("请检查密码长度、字符和两次输入");result(code,uri);return;}
            String[] saved={""};
            a.task(create?"正在生成签名…":"正在核对签名…",()->{
                try{
                    PortableKey signer;
                    if(create){
                        signer=PortableKey.create();byte[] bytes=signer.save(pass);
                        if(!signer.id.equals(PortableKey.load(bytes,pass).id))throw new IOException("签名自检失败");
                        write(uri,bytes);Files.write(copy(signer.id).toPath(),bytes);
                    }else{
                        byte[] bytes=read(uri);
                        try{signer=PortableKey.load(bytes,pass);}catch(Exception e){throw new IOException("请检查 P12 文件、证书有效期和密码");}
                    }
                    LocalSigner.install(a,signer);saved[0]=signer.id;return "已保存签名，可在「切换签名」中选择";
                }finally{Arrays.fill(pass,'\0');}
            },()->{refresh();a.confirm("下次使用这份签名？",saved[0]+"\n签名不同的安装包无法覆盖现有游戏。",()->activate(saved[0]));});
        }).show();
    }
}
