package io.james.runtime;

import java.nio.ByteBuffer;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Holds an authenticated ciphertext between operations. Android supplies the non-exportable key.
 * Use on a worker thread. This is not a hardware execution environment or persistent storage.
 */
final class SealedLong implements AutoCloseable {
    private static final SecureRandom RNG=new SecureRandom();
    private final byte[] id=new byte[16];
    private final SecretKey key;
    private final long minimum,maximum;
    private byte[] sealed;
    private long revision;
    private boolean closed;

    SealedLong(SecretKey key,long initial,long low,long high){
        if(low>high||initial<low||initial>high)throw new IllegalArgumentException("Starting balance outside allowed range.");
        if(key==null)throw new IllegalArgumentException("Missing counter key.");
        this.key=key;minimum=low;maximum=high;RNG.nextBytes(id);
        sealed=encrypt(initial,0);
    }
    private byte[] metadata(long seq){
        return ByteBuffer.allocate(44).putInt(0x4a4d5601).put(id).putLong(minimum).putLong(maximum).putLong(seq).array();
    }
    private byte[] encrypt(long value,long seq){
        byte[] plain=ByteBuffer.allocate(8).putLong(value).array();
        try{
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,key);
            cipher.updateAAD(metadata(seq));
            byte[] iv=cipher.getIV(),body=cipher.doFinal(plain);
            if(iv==null||iv.length!=12||body.length!=24)throw new GeneralSecurityException("Unsupported GCM parameters");
            return ByteBuffer.allocate(36).put(iv).put(body).array();
        }catch(GeneralSecurityException ex){throw new SecurityException("Unable to protect balance.",ex);}
        finally{Arrays.fill(plain,(byte)0);}
    }
    private long authenticate(){
        if(closed)throw new SecurityException("Balance is closed.");
        byte[] plain=null;
        try{
            if(sealed==null||sealed.length!=36)throw new GeneralSecurityException("Balance data missing.");
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,sealed,0,12));
            cipher.updateAAD(metadata(revision));
            plain=cipher.doFinal(sealed,12,24);
            if(plain.length!=8)throw new GeneralSecurityException("Invalid value length.");
            long value=ByteBuffer.wrap(plain).getLong();
            if(value<minimum||value>maximum)throw new GeneralSecurityException("Bounds changed.");
            return value;
        }catch(GeneralSecurityException | ProviderException ex){
            close();
            throw new SecurityException("Balance authentication failed. This value is now closed.",ex);
        }finally{if(plain!=null)Arrays.fill(plain,(byte)0);}
    }
    synchronized long read(){return authenticate();}
    synchronized long apply(JmsProgram program,String rule,long[] arguments){
        if(arguments==null||arguments.length>=JmsProgram.MAX_ARGS||program.arity(rule)!=arguments.length+1)
            throw new IllegalArgumentException("The first rule input must be the current balance.");
        long[] input=new long[arguments.length+1];
        try{
            input[0]=authenticate();
            System.arraycopy(arguments,0,input,1,arguments.length);
            long next=program.run(rule,input);
            if(next<minimum||next>maximum)throw new IllegalArgumentException("The result exceeds the allowed balance range.");
            long version=Math.incrementExact(revision);
            byte[] replacement=encrypt(next,version);
            Arrays.fill(sealed,(byte)0);
            sealed=replacement;revision=version;
            return next;
        }finally{Arrays.fill(input,0L);}
    }
    @Override public synchronized void close(){
        closed=true;
        if(sealed!=null)Arrays.fill(sealed,(byte)0);
        Arrays.fill(id,(byte)0);
    }
}
