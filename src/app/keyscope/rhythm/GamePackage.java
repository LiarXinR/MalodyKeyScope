package app.keyscope.rhythm;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.zip.*;
import static app.keyscope.rhythm.GameManifest.check;

/** Local, single-APK ARM64 Malody V only. No device, account or login access. */
final class GamePackage {
    static final String PUBLISHER="cc8800574cacee02e0b2a203cfcf6d114798d0ebd1140a65d7e1b6b156ff00e7";
    private static final String MANIFEST="AndroidManifest.xml";
    static String fingerprint(X509Certificate cert)throws Exception{
        StringBuilder hex=new StringBuilder();
        for(byte b:MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()))
            hex.append(String.format(Locale.ROOT,"%02x",b&255));
        return hex.toString();
    }
    static void verify(File file,String expected)throws Exception {
        ApkVerifier.Result result=new ApkVerifier.Builder(file).setMinCheckedPlatformVersion(28).build().verify();
        check(result.isVerified() && result.isVerifiedUsingV2Scheme() && result.getSignerCertificates().size()==1
            && fingerprint(result.getSignerCertificates().get(0)).equals(expected),"签名不匹配或文件损坏，请使用官方完整 APK");
    }
    private static class Counter extends FilterOutputStream {
        long count;
        Counter(OutputStream out){super(out);}
        @Override public void write(int b)throws IOException {out.write(b);count++;}
        @Override public void write(byte[] b,int off,int n)throws IOException {out.write(b,off,n);count+=n;}
    }
    static void copy(InputStream in, OutputStream out,long max)throws IOException {
        byte[] buf=new byte[65536];long total=0;
        for(int n;(n=in.read(buf))!=-1;){
            if(Thread.currentThread().isInterrupted()) throw new InterruptedIOException("已取消");
            total+=n;check(total<=max,"文件过大");out.write(buf,0,n);
        }
    }
    private static boolean signature(String name){
        return name.matches("(?i)META-INF/([^/]+[.](RSA|SF|DSA|EC)|MANIFEST[.]MF)");
    }
    static GameManifest prepare(File source,File unsigned,byte[] dex,String identity,String label)throws Exception {
        return rewrite(source,unsigned,dex,identity,label,null);
    }
    // Only refresh the final loader DEX produced by this tool, with the same local signer.
    static final String LOADER_VERSION="1.0";
    private static final String LOADER_V1="c6578265072cc1290e6eb55191a6355516a8b0747f06a8caf00a1c500e662ae9";
    static String loaderVersion(File installed,byte[] current)throws Exception{
        try(ZipFile game=new ZipFile(installed)){
            if(currentHost(game,current))return LOADER_VERSION;
            int last=1;
            while(last<100&&game.getEntry("classes"+(last+1)+".dex")!=null)last++;
            if(last<2)return null;
            ByteArrayOutputStream b=new ByteArrayOutputStream();
            try(InputStream in=game.getInputStream(game.getEntry("classes"+last+".dex"))){copy(in,b,65536);}
            return LOADER_V1.equals(new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(b.toByteArray())).toString(16))?"1.0":null;
        }
    }
    static boolean currentHost(ZipFile game,byte[] dex)throws IOException{
        int last=1;
        while(last<100&&game.getEntry("classes"+(last+1)+".dex")!=null)last++;
        if(last<2)return false;
        ZipEntry entry=game.getEntry("classes"+last+".dex");
        if(entry.getSize()!=dex.length)return false;
        ByteArrayOutputStream buf=new ByteArrayOutputStream();
        try(InputStream in=game.getInputStream(entry)){copy(in,buf,65536);}
        return Arrays.equals(buf.toByteArray(),dex);
    }
    static void refresh(File source,File unsigned,byte[] dex,String identity,String signer)throws Exception{
        check(signer!=null && !signer.isEmpty() && !PUBLISHER.equals(signer),"需要本机原签名");
        rewrite(source,unsigned,dex,identity,"",signer);
    }
    private static GameManifest rewrite(File source,File unsigned,byte[] dex,String identity,String label,String signer)throws Exception{
        boolean update=signer!=null;
        GameManifest.validate(identity,label);
        check(source.length()<1024L*1024*1024 && dex.length>0,"文件大小异常");
        verify(source,update?signer:PUBLISHER);
        try(ZipFile game=new ZipFile(source)){
            Set<String> names=new HashSet<>();long size=0;int last=0;
            for(Enumeration<? extends ZipEntry> it=game.entries();it.hasMoreElements();){
                ZipEntry e=it.nextElement();String name=e.getName();
                check(names.add(name) && !name.startsWith("/") && !name.contains("../") && e.getSize()>=0,"安装包目录异常");
                size+=e.getSize();check(size<2147483648L,"解压后的游戏过大");
                if(name.matches("classes[0-9]*[.]dex"))
                    last=Math.max(last,name.equals("classes.dex")?1:Integer.parseInt(name.substring(7,name.length()-4)));
            }
            check(names.contains("classes.dex") && names.contains(MANIFEST) && names.contains("resources.arsc")
                && names.contains("lib/arm64-v8a/libunity.so") && names.contains("lib/arm64-v8a/libil2cpp.so")
                && last>0 && last<100,"需要含 ARM64 的完整 Malody V 单 APK");
            for(int j=2;j<=last;j++)check(names.contains("classes"+j+".dex"),"DEX 序号不连续");
            ByteArrayOutputStream xml=new ByteArrayOutputStream();
            try(InputStream in=game.getInputStream(game.getEntry(MANIFEST))){copy(in,xml,2097152);}
            GameManifest mf=new GameManifest(xml.toByteArray());
            String loader="classes"+last+".dex";
            if(update){
                check(last>=2,"未找到已安装的加载器");
                ByteArrayOutputStream prior=new ByteArrayOutputStream();
                try(InputStream in=game.getInputStream(game.getEntry(loader))){copy(in,prior,65536);}
                byte[] old=prior.toByteArray();
                String hash=new java.math.BigInteger(1,MessageDigest.getInstance("SHA-256").digest(old)).toString(16);
                check(Arrays.equals(old,dex)||hash.equals(LOADER_V1),
                    "无法确认旧加载器，已停止。请改用官方完整安装包制作。");
            }
            byte[] patched=update?xml.toByteArray():mf.host(identity,label);
            Counter counter=new Counter(new BufferedOutputStream(new FileOutputStream(unsigned)));
            try(ZipOutputStream zip=new ZipOutputStream(counter)){
                zip.setLevel(2);
                for(Enumeration<? extends ZipEntry> it=game.entries();it.hasMoreElements();){
                    ZipEntry e=it.nextElement();String name=e.getName();
                    if(signature(name)||(update&&name.equals(loader)))continue;
                    ZipEntry item=new ZipEntry(name);
                    byte[] table=null;
                    if(!update && name.equals("resources.arsc") && !GameManifest.ORIGINAL.equals(identity)){
                        ByteArrayOutputStream buf=new ByteArrayOutputStream();
                        try(InputStream in=game.getInputStream(e)){copy(in,buf,16777216);}
                        table=GameManifest.renameTable(buf.toByteArray(),identity);
                    }
                    if(e.getMethod()==ZipEntry.STORED && !name.equals(MANIFEST)){
                        item.setMethod(ZipEntry.STORED);item.setSize(e.getSize());item.setCrc(e.getCrc());
                        if(table!=null){ CRC32 crc=new CRC32();crc.update(table);item.setCrc(crc.getValue()); }
                        int align=name.endsWith(".so")?16384:4;
                        int pad=(int)(-(counter.count+30+name.getBytes("UTF-8").length)&(align-1));
                        if(pad>0){
                            while(pad<6)pad+=align;
                            byte[] extra=new byte[pad];extra[0]=0x35;extra[1]=(byte)0xd9;
                            extra[2]=(byte)(pad-4);extra[3]=(byte)((pad-4)>>8);
                            extra[4]=(byte)align;extra[5]=(byte)(align>>8);item.setExtra(extra);
                        }
                    }
                    zip.putNextEntry(item);
                    if(name.equals(MANIFEST))zip.write(patched);
                    else if(table!=null)zip.write(table);
                    else try(InputStream in=game.getInputStream(e)){copy(in,zip,e.getSize());}
                    zip.closeEntry();
                }
                zip.putNextEntry(new ZipEntry(update?loader:"classes"+(last+1)+".dex"));zip.write(dex);zip.closeEntry();
            }
            return mf;
        }
    }
    static void sign(File unsigned,File output, PrivateKey key, X509Certificate cert)throws Exception {
        ApkSigner.SignerConfig signer=new ApkSigner.SignerConfig.Builder("LOCAL",key,Collections.singletonList(cert)).build();
        new ApkSigner.Builder(Collections.singletonList(signer)).setInputApk(unsigned).setOutputApk(output)
            .setMinSdkVersion(23).setV1SigningEnabled(true).setV2SigningEnabled(true)
            .setV3SigningEnabled(false).setV4SigningEnabled(false).build().sign();
        verify(output,fingerprint(cert));
    }
}

