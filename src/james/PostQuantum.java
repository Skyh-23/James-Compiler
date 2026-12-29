package james;

import java.security.KeyStore;
import java.util.Arrays;
import javax.crypto.spec.SecretKeySpec;
import org.bouncycastle.crypto.params.*;
import org.bouncycastle.crypto.signers.MLDSASigner;
import io.james.runtime.PqVerifier;
import static james.Tools.*;

final class PostQuantum {
    private static final String SEED="james-ml-dsa-65-seed";
    private PostQuantum(){}

    static void enroll(KeyStore store,char[] password)throws Exception{
        check(!store.containsAlias(SEED),"This signing key already has an ML-DSA credential.");
        byte[] seed=random(32);
        KeyStore.PasswordProtection protection=new KeyStore.PasswordProtection(password);
        try{
            // The secret-key slot is only a PKCS#12 container for the 32-byte ML-DSA seed.
            // Never use this material for HMAC, AES, asset protection or Android signing.
            store.setEntry(SEED,new KeyStore.SecretKeyEntry(new SecretKeySpec(seed,"HmacSHA256")),protection);
        }finally{Arrays.fill(seed,(byte)0);protection.destroy();}
    }
    private static MLDSAPrivateKeyParameters privateKey(KeyStore store,char[] pass)throws Exception {
        check(store.entryInstanceOf(SEED,KeyStore.SecretKeyEntry.class),
            "This key has no James ML-DSA credential. Use import-key to create a separate James profile.");
        byte[] seed=store.getKey(SEED,pass).getEncoded();
        try{
            check(seed.length==32,"Unexpected ML-DSA credential size.");
            return new MLDSAPrivateKeyParameters(MLDSAParameters.ml_dsa_65,seed);
        }finally{Arrays.fill(seed,(byte)0);}
    }
    static byte[] publicKey(KeyStore store,char[] pass)throws Exception {
        MLDSAPrivateKeyParameters key=privateKey(store,pass);
        try{return key.getPublicKeyParameters().getEncoded();}finally{key.destroy();}
    }
    static byte[] sign(KeyStore store,char[] pass,byte[] payload)throws Exception {
        MLDSAPrivateKeyParameters key=privateKey(store,pass);
        try{
            MLDSASigner signer=new MLDSASigner();
            signer.init(true,new ParametersWithContext(new ParametersWithRandom(key,RANDOM),PqVerifier.context()));
            signer.update(payload,0,payload.length);
            return signer.generateSignature();
        }finally{key.destroy();}
    }
}
