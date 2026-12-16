package io.github.krotname.splittimezone;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.*;
import java.math.BigInteger;
import java.security.*;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Arrays;
import java.util.Date;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.security.auth.x500.X500Principal;
import org.bouncycastle.x509.X509V3CertificateGenerator;

/** The TLS provider needs a software RSA key. Only an authenticated ciphertext is saved. */
final class Identity {
    private static final String WRAP = "SplitTimeZone.PairingKey";
    private static final int NONCE = 12;
    private static final int MAX = 8192;

    static synchronized KeyStore.PrivateKeyEntry get(Context context,boolean create) throws Exception {
        AtomicFile file=new AtomicFile(new File(context.getNoBackupFilesDir(),"identity"));
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if(!store.containsAlias(WRAP)){
            if(!create)throw new IOException("pair first");
            KeyGenerator generator=KeyGenerator.getInstance("AES","AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(WRAP,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
            generator.generateKey();
        }
        SecretKey key=(SecretKey)store.getKey(WRAP,null);
        if(file.getBaseFile().isFile()){
            try{return load(file,key);}
            catch(GeneralSecurityException | IOException e){ if(!create)throw e; }
        }
        if(!create)throw new IOException("pair first");
        KeyPairGenerator gen=KeyPairGenerator.getInstance("RSA");
        gen.initialize(2048);
        KeyPair pair=gen.generateKeyPair();
        X509V3CertificateGenerator x=new X509V3CertificateGenerator();
        X500Principal name=new X500Principal("CN=SplitTimeZone");
        x.setSubjectDN(name);
        x.setIssuerDN(name);
        x.setSerialNumber(new BigInteger(128,new SecureRandom()).add(BigInteger.ONE));
        long now=System.currentTimeMillis();
        x.setNotBefore(new Date(now-86400000L));
        x.setNotAfter(new Date(now+315576000000L));
        x.setPublicKey(pair.getPublic());
        x.setSignatureAlgorithm("SHA256withRSA");
        Certificate cert=x.generate(pair.getPrivate());
        cert.verify(pair.getPublic());
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key);
        byte[] iv=cipher.getIV(),pub=cert.getEncoded(),secret=pair.getPrivate().getEncoded();
        byte[] sealed;
        try{
            if(iv.length!=NONCE || pub.length>MAX)throw new IOException("invalid identity");
            cipher.updateAAD(pub);
            sealed=cipher.doFinal(secret);
        }finally{Arrays.fill(secret,(byte)0);}
        FileOutputStream out=file.startWrite();
        try {
            DataOutputStream data=new DataOutputStream(out);
            data.write(iv);
            data.writeShort(pub.length);
            data.write(pub);
            data.write(sealed);
            data.flush();
            file.finishWrite(out);
        }catch(IOException e){file.failWrite(out);throw e;}
        return load(file,key);
    }

    private static KeyStore.PrivateKeyEntry load(AtomicFile file,SecretKey key) throws Exception {
        try(DataInputStream in=new DataInputStream(file.openRead())){
            byte[] iv=new byte[NONCE];
            in.readFully(iv);
            int size=in.readUnsignedShort();
            if(size<1 || size>MAX)throw new IOException("certificate");
            byte[] pub=new byte[size];
            in.readFully(pub);
            byte[] sealed=in.readNBytes(MAX+1);
            if(sealed.length>MAX || sealed.length<16)throw new IOException("key");
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
            cipher.updateAAD(pub);
            byte[] encoded=cipher.doFinal(sealed);
            try{
                Certificate cert=CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(pub));
                PrivateKey value=KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(encoded));
                return new KeyStore.PrivateKeyEntry(value,new Certificate[]{cert});
            }finally{Arrays.fill(encoded,(byte)0);}
        }
    }
}
