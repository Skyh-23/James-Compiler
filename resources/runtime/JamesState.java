package io.james.runtime;

import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/** Device-bound authenticated saves. A prior valid save can still be replayed. */
public final class JamesState {
    private static final String ALIAS="io.james.runtime.save.v1";
    private JamesState(){}
    static SecretKey counterKey()throws GeneralSecurityException,IOException{
        return fetch("io.james.runtime.balance.v1",true);
    }
    private static SecretKey key(boolean create)throws GeneralSecurityException,IOException{
        return fetch(ALIAS,create);
    }
    private static synchronized SecretKey fetch(String alias,boolean create)throws GeneralSecurityException,IOException{
        KeyStore store=KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if(store.containsAlias(alias))return (SecretKey)store.getKey(alias,null);
        if(!create)throw new KeyStoreException("No save key for this installation");
        KeyGenerator generator=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
        return generator.generateKey();
    }
    private static byte[] name(String slot){return ("James save v1/"+slot).getBytes(StandardCharsets.UTF_8);}
    public static byte[] seal(String slot,byte[] plain)throws GeneralSecurityException,IOException{
        JamesIntegrity.requireVerified();
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");c.init(Cipher.ENCRYPT_MODE,key(true));
        c.updateAAD(name(slot));
        byte[] iv=c.getIV(),enc=c.doFinal(plain);
        if(iv.length!=12)throw new GeneralSecurityException("Unexpected nonce length");
        return ByteBuffer.allocate(13+enc.length).put((byte)1).put(iv).put(enc).array();
    }
    public static byte[] open(String slot,byte[] sealed)throws GeneralSecurityException,IOException{
        JamesIntegrity.requireVerified();
        if(sealed.length<29||sealed[0]!=1)throw new GeneralSecurityException("Invalid save header");
        Cipher c=Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Arrays.copyOfRange(sealed,1,13)));
        c.updateAAD(name(slot));return c.doFinal(sealed,13,sealed.length-13);
    }
}
