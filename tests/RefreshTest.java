package app.keyscope.rhythm;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.security.*;
import java.security.cert.X509Certificate;
import java.nio.file.*;
public class RefreshTest {
    public static void main(String[] args)throws Exception{
        File source=new File(args[0]),dir=new File(args[1]);
        byte[] dex=Files.readAllBytes(Path.of(args[2]));
        KeyStore ks=KeyStore.getInstance("PKCS12");
        char[] pw=System.getenv("TEST_ONLY_PASSWORD").toCharArray();
        try(InputStream in=new FileInputStream(new File(dir,"test.p12"))){ks.load(in,pw);}
        X509Certificate cert=(X509Certificate)ks.getCertificate("test");
        PrivateKey key=(PrivateKey)ks.getKey("test",pw);
        File u=new File(dir,"unsigned.apk"),a=new File(dir,"first.apk"),b=new File(dir,"refreshed.apk");
        for(String id:new String[]{GameManifest.ORIGINAL,"app.keyscope.localtest"}){
            GamePackage.prepare(source,u,dex,id,"");
            GamePackage.sign(u,a,key,cert);
            try{
                GamePackage.refresh(a,u,dex,id,"incorrect");
                throw new AssertionError("accepted other signer");
            }catch(IOException expected){}
            GamePackage.refresh(a,u,dex,id,GamePackage.fingerprint(cert));
            GamePackage.sign(u,b,key,cert);
            try(ZipFile before=new ZipFile(a);ZipFile after=new ZipFile(b)){
                assert before.size()==after.size();
                assert GamePackage.currentHost(after,dex);
                for(Enumeration<? extends ZipEntry> items=before.entries();items.hasMoreElements();){
                    ZipEntry item=items.nextElement();String name=item.getName();
                    ZipEntry out=after.getEntry(name);
                    assert out!=null:name;
                    if(name.startsWith("META-INF/"))continue;
                    try(InputStream x=before.getInputStream(item);InputStream y=after.getInputStream(out)){
                        assert Arrays.equals(x.readAllBytes(),y.readAllBytes()):name;
                    }
                }
                System.out.println("PASS "+id+" entries="+before.size()+" same content, same signer, one loader, rejected mismatched signer");
            }
        }
    }
}
