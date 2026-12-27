package app.keyscope.rhythm;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.util.ArrayList;

/** Preserve the game's compiled resources and original string indexes. */
final class GameManifest {
    static final String HOST="app.keyscope.host.KeyScopeHost", APP="app.keyscope.rhythm";
    private static final String NS="http://schemas.android.com/apk/res/android";
    private final ByteBuffer in;
    private final ArrayList<String> strings=new ArrayList<>();
    private final int poolEnd, poolData, name, ns;
    String version;
    int code;

    static void check(boolean ok,String msg) throws IOException {
        if(!ok) throw new IOException(msg);
    }
    private static ByteBuffer buffer(int size){
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }
    private int u16(int p){ return in.getShort(p)&65535; }
    private int i(int p){ return in.getInt(p); }
    private String str(int index){ return index<0?"":strings.get(index); }
    GameManifest(byte[] data) throws IOException {
        in=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        check(i(0)==0x80003 && i(4)==data.length && i(8)==0x1c0001,"不支持的 Android 清单");
        poolEnd=8+i(12);
        poolData=8+i(28);
        int count=i(16);
        check(count>0 && count<65536 && poolData==36+count*4 && i(20)==0 && i(32)==0
                && (i(24)&~1)==0 && poolEnd<=data.length,"不支持的清单字符串格式");
        for(int j=0;j<count;j++){
            int p=poolData+i(36+4*j), length=u16(p);
            check(p>=poolData && length<32768 && p+4+length*2<=poolEnd,"字符串表损坏");
            strings.add(new String(data,p+2,length*2,StandardCharsets.UTF_16LE));
        }
        check(i(poolEnd)==0x80180,"清单缺少属性映射");
        int found=-1;
        for(int j=8;j<i(poolEnd+4);j+=4) if(i(poolEnd+j)==0x01010003) found=(j-8)/4;
        name=found; ns=strings.indexOf(NS);
        check(name>=0 && "name".equals(str(name)) && ns>=0,"缺少 android:name");
    }
    private void start(ByteBuffer out,int tag,int attrs){
        out.putInt(0x100102).putInt(36+20*attrs).putInt(0).putInt(-1)
           .putInt(-1).putInt(tag).putInt(0x140014).putInt(attrs).putInt(0);
    }
    private void end(ByteBuffer out,int tag){
        out.putInt(0x100103).putInt(24).putInt(0).putInt(-1).putInt(-1).putInt(tag);
    }
    private void attr(ByteBuffer out,int value){
        out.putInt(ns).putInt(name).putInt(value).putInt(0x03000008).putInt(value);
    }
    private void query(ByteBuffer out,int tag,int value){
        start(out,tag,1); attr(out,value); end(out,tag);
    }
    static final String ORIGINAL="me.mugzone.emiria";
    static void validate(String id,String label)throws IOException {
        check(id.length()<=127 && id.matches("[a-zA-Z][a-zA-Z0-9_]*(?:[.][a-zA-Z][a-zA-Z0-9_]*)+")
            && !id.equals(APP) && !id.equals("app.keyscope.lab") && !id.startsWith("android.")
            && !id.startsWith("com.android."),"包名最多 127 字符，至少两段。每段以英文字母开头，只能含英文字母、数字和下划线。不能使用系统或 KeyScope 包名");
        check(label.length()<=48 && !label.matches("(?s).*\\p{Cntrl}.*"),"应用名最多 48 个字符，不支持控制字符");
    }
    static byte[] renameTable(byte[] data,String id)throws IOException {
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        for(int p=b.getShort(2)&65535;p+8<=data.length;){
            int size=b.getInt(p+4);
            check(size>=8 && size<=data.length-p,"资源表损坏");
            if(b.getShort(p)==0x200){
                check(size>=268 && new String(data,p+12,256,StandardCharsets.UTF_16LE).replace("\0","").equals(ORIGINAL),"资源包名不匹配");
                java.util.Arrays.fill(data,p+12,p+268,(byte)0);
                b.position(p+12); b.put(id.getBytes(StandardCharsets.UTF_16LE));return data;
            }
            p+=size;
        }
        throw new IOException("找不到游戏资源包");
    }
    private void stringValue(int a,int idx){
        in.putInt(a+8,idx);in.putInt(a+12,0x03000008);in.putInt(a+16,idx);
    }
    byte[] host(String identity,String label) throws IOException {
        validate(identity,label);
        boolean rename=!ORIGINAL.equals(identity);
        int old=strings.size(),host=old,app=old+1,pkg=old+2,queries=old+3;
        ByteBuffer out=buffer(in.capacity()+2048);
        out.put(in.array(),0,poolData);
        out.putInt(16,old+7).putInt(24,0).putInt(28,poolData+28-8);
        out.position(poolData+28);
        out.put(in.array(),poolData,poolEnd-poolData);
        int offset=poolData;
        for(String s:new String[]{HOST,APP,"package","queries",identity,identity+".provider",label}){
            out.putInt(offset,out.position()-poolData-28);
            offset+=4;
            out.putShort((short)s.length()).put(s.getBytes(StandardCharsets.UTF_16LE)).putShort((short)0);
        }
        while(out.position()%4!=0) out.put((byte)0);
        out.putInt(12,out.position()-8);
        boolean game=false,added=false,visible=false;
        int depth=0;
        for(int p=poolEnd;p<in.limit();){
            int size=i(p+4),kind=u16(p);
            check(size>=8 && size<=in.limit()-p,"清单区块损坏");
            if(kind==0x103) depth--;
            if(kind==0x102){
                String tag=str(i(p+20));
                int n=u16(p+28);
                check(i(p+24)==0x140014 && size==36+n*20,"不支持的属性格式");
                boolean application=depth==1 && tag.equals("application");
                int insert=p+size;
                for(int a=p+36;a<p+size;a+=20){
                    int id=i(a+4);
                    String key=str(id);
                    if(depth==0 && tag.equals("manifest")){
                        if(key.equals("package")){
                            game=ORIGINAL.equals(str(i(a+16)));
                            if(rename)stringValue(a,old+4);
                        }
                        if(key.equals("split")) throw new IOException("请选择完整的单 APK");
                        if(key.equals("versionName")) version=str(i(a+16));
                        if(key.equals("versionCode")) code=i(a+16);
                    }
                    if(rename && tag.equals("provider") && key.equals("authorities")){
                        check((ORIGINAL+".provider").equals(str(i(a+16))),"此版本含未知的共享文件组件，暂不支持共存");
                        stringValue(a,old+5);
                    }
                    if(application && key.equals("label") && !label.isEmpty()) stringValue(a,old+6);
                    if(application){
                        check(!key.equals("name"),"已有应用入口，无法安全加入加载器");
                        if(id>name && insert==p+size) insert=a;
                    }
                }
                if(depth==1 && tag.equals("queries") && !visible){
                    out.put(in.array(),p,size); query(out,pkg,app);
                    visible=true; p+=size; depth++; continue;
                }
                depth++;
                if(application){
                    check(!added && i(p+30)==0 && u16(p+34)==0,"不支持的应用入口");
                    if(!visible){start(out,queries,0);query(out,pkg,app);end(out,queries);visible=true;}
                    int start=out.position();
                    out.put(in.array(),p,insert-p);attr(out,host);out.put(in.array(),insert,p+size-insert);
                    out.putInt(start+4,size+20).putShort(start+28,(short)(n+1));
                    added=true;p+=size;continue;
                }
            }
            out.put(in.array(),p,size);p+=size;
        }
        check(added && depth==0 && game && code>0 && version!=null && version.matches("[0-9]+(\\.[0-9]+){1,4}"),
            "请选择 Malody V 官方单 APK");
        out.putInt(4,out.position());
        return java.util.Arrays.copyOf(out.array(),out.position());
    }
}
