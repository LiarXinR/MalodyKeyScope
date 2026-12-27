package app.keyscope.rhythm;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.security.*;
import android.content.Context;
import android.security.keystore.KeyProtection;
import java.security.cert.X509Certificate;
import java.util.Date;
import javax.security.auth.x500.X500Principal;

final class LocalSigner {
    private static final String STORE="AndroidKeyStore", ALIAS="keyscope.malody.local.1";
    final PrivateKey key;
    final X509Certificate cert;
    final String id;
    static String choice(Context c){return c.getSharedPreferences("signers",0).getString("active","");}
    static void select(Context c,String id){c.getSharedPreferences("signers",0).edit().putString("active",id).apply();}
    static void install(Context c,PortableKey signer)throws Exception{
        KeyStore store=KeyStore.getInstance(STORE);store.load(null);
        String name=ALIAS+"."+signer.id;
        if(!store.containsAlias(name)){
            KeyProtection protection=new KeyProtection.Builder(KeyProperties.PURPOSE_SIGN)
                .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build();
            store.setEntry(name,new KeyStore.PrivateKeyEntry(signer.key,new java.security.cert.Certificate[]{signer.cert}),protection);
        }
        if(!signer.id.equals(new LocalSigner(signer.id,false).id))throw new java.io.IOException("签名导入校验失败");
        c.getSharedPreferences("signers",0).edit().putLong(signer.id,System.currentTimeMillis()).apply();
    }
    LocalSigner(Context c,boolean create)throws Exception{this(choice(c),create);}
    LocalSigner(String selected,boolean create)throws Exception {
        String alias=selected.isEmpty()?ALIAS:ALIAS+"."+selected;
        KeyStore ks=KeyStore.getInstance(STORE);ks.load(null);
        if(!ks.containsAlias(alias) && !selected.isEmpty())throw new java.io.IOException("可迁移签名已不可用，请重新导入。");
        if(!ks.containsAlias(alias) && create){
            KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA",STORE);
            gen.initialize(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN|KeyProperties.PURPOSE_VERIFY)
                .setKeySize(2048).setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA512)
                .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1)
                .setCertificateSubject(new X500Principal("CN=Malody Local"))
                .setCertificateNotAfter(new Date(System.currentTimeMillis()+365L*30*86400000)).build());
            gen.generateKeyPair();ks.load(null);
        }
        cert=(X509Certificate)ks.getCertificate(alias);
        key=(PrivateKey)ks.getKey(alias,null);
        id=cert==null?"":GamePackage.fingerprint(cert);
    }
}
