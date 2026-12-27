package app.keyscope.rhythm;

import java.io.*;
import java.math.BigInteger;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import javax.security.auth.x500.X500Principal;

/** Encrypted PKCS#12 with one RSA signer. Never store a clear private key on disk. */
final class PortableKey {
    final PrivateKey key;
    final X509Certificate cert;
    final String id;
    private PortableKey(PrivateKey key,X509Certificate cert)throws Exception{
        if(!(cert.getPublicKey() instanceof RSAPublicKey)||((RSAPublicKey)cert.getPublicKey()).getModulus().bitLength()<2048)
            throw new IOException("请使用至少 2048 位的 RSA 签名");
        cert.checkValidity();
        this.key=key;this.cert=cert;id=GamePackage.fingerprint(cert);
        Signature proof=Signature.getInstance("SHA256withRSA");
        byte[] nonce=new byte[32];new SecureRandom().nextBytes(nonce);
        proof.initSign(key);proof.update(nonce);byte[] signed=proof.sign();
        proof.initVerify(cert);proof.update(nonce);
        if(!proof.verify(signed))throw new IOException("证书与私钥不匹配");
    }
    static PortableKey load(byte[] data,char[] password)throws Exception{
        if(password.length==0||data.length>1048576)throw new IOException("请选择有密码的单签名 P12");
        KeyStore store=KeyStore.getInstance("PKCS12");
        store.load(new ByteArrayInputStream(data),password);
        String selected=null;
        for(Enumeration<String> names=store.aliases();names.hasMoreElements();){
            String name=names.nextElement();
            if(!store.isKeyEntry(name))continue;
            if(selected!=null)throw new IOException("请选择只含一份签名的 P12");
            selected=name;
        }
        if(selected==null)throw new IOException("没有可用的签名");
        return new PortableKey((PrivateKey)store.getKey(selected,password),(X509Certificate)store.getCertificate(selected));
    }
    byte[] save(char[] password)throws Exception{
        if(password.length<12)throw new IOException("请设置至少 12 位的密码");
        KeyStore store=KeyStore.getInstance("PKCS12");store.load(null,null);
        store.setKeyEntry("local",key,password,new java.security.cert.Certificate[]{cert});
        ByteArrayOutputStream out=new ByteArrayOutputStream();store.store(out,password);
        return out.toByteArray();
    }
    // DER framing for a self-issued certificate. JCA generates and signs the key.
    private static byte[] field(int tag,byte[]... elements)throws IOException{
        int size=0;for(byte[] item:elements)size+=item.length;
        ByteArrayOutputStream out=new ByteArrayOutputStream();out.write(tag);
        if(size>255){out.write(130);out.write(size>>>8);}else if(size>127)out.write(129);
        out.write(size);for(byte[] item:elements)out.write(item);
        return out.toByteArray();
    }
    static PortableKey create()throws Exception{
        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");gen.initialize(3072);
        KeyPair pair=gen.generateKeyPair();
        byte[] name=new X500Principal("CN=KeyScope Local Game").getEncoded();
        byte[] alg={48,13,6,9,42,(byte)134,72,(byte)134,(byte)247,13,1,1,11,5,0};
        byte[] serial=new BigInteger(150,new SecureRandom()).setBit(149).toByteArray();
        byte[] validity=field(48,field(23,"240101000000Z".getBytes("US-ASCII")),field(24,"20700101000000Z".getBytes("US-ASCII")));
        byte[] body=field(48,field(2,serial),alg,name,validity,name,pair.getPublic().getEncoded());
        Signature signer=Signature.getInstance("SHA256withRSA");
        signer.initSign(pair.getPrivate());signer.update(body);
        byte[] bytes=field(48,body,alg,field(3,new byte[]{0},signer.sign()));
        X509Certificate cert=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(bytes));
        cert.verify(pair.getPublic());return new PortableKey(pair.getPrivate(),cert);
    }
}
