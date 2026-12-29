package io.james.runtime;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLDSAPublicKeyParameters;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.signers.MLDSASigner;

/** The same public verification routines are used by the desktop build and Android app. */
public final class PqVerifier {
    private PqVerifier() {}
    public static final int PUBLIC_SIZE = 1952, SIGNATURE_SIZE = 3309;
    public static byte[] context(){return "James Compiler / Android package index / v1".getBytes(StandardCharsets.US_ASCII);}
    public static boolean verify(byte[] key,byte[] message,byte[] context,byte[] signature) {
        if(key.length!=PUBLIC_SIZE || signature.length!=SIGNATURE_SIZE || context.length>255)return false;
        try {
            MLDSASigner verifier=new MLDSASigner();
            verifier.init(false,new ParametersWithContext(new MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_65,key),context));
            verifier.update(message,0,message.length);
            return verifier.verifySignature(signature);
        } catch(RuntimeException malformed){return false;}
    }
    public static String accessHash(byte[] certificate,byte[] publicKey) {
        try{
            MessageDigest sha=MessageDigest.getInstance("SHA-256");
            byte[] first=sha.digest(certificate),second=sha.digest(publicKey);
            sha.update("James Compiler / identity / v1".getBytes(StandardCharsets.US_ASCII));
            sha.update(first);sha.update(second);
            return hex(sha.digest());
        }catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    public static String hex(byte[] bytes){
        char[] chars=new char[bytes.length*2];
        for(int i=0;i<bytes.length;i++){chars[i*2]=Character.forDigit((bytes[i]>>>4)&15,16);chars[i*2+1]=Character.forDigit(bytes[i]&15,16);}
        return new String(chars);
    }
}
