package io.james.runtime;

import java.nio.ByteBuffer;
import java.security.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.util.Arrays;

/** Authenticates a selected counter on every operation. Call only from your trusted game logic. */
public final class GuardedLong {
    private static final SecureRandom RNG=new SecureRandom();
    private final long minimum, maximum;
    private final Mac mac;
    private long value, revision;
    private byte[] tag;
    private boolean invalid;

    public GuardedLong(long initial,long low,long high){
        if(low>high || initial<low || initial>high)throw new IllegalArgumentException("Value outside bounds");
        minimum=low;maximum=high;
        byte[] key=new byte[32];RNG.nextBytes(key);
        try{
            mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key,"HmacSHA256"));
        }catch(GeneralSecurityException e){throw new IllegalStateException(e);}
        finally{Arrays.fill(key,(byte)0);}
        value=initial;tag=authenticate();
    }
    private byte[] authenticate(){
        return mac.doFinal(ByteBuffer.allocate(32).putLong(value).putLong(revision).putLong(minimum).putLong(maximum).array());
    }
    private void verify(){
        if(invalid || value<minimum || value>maximum || tag==null || !MessageDigest.isEqual(authenticate(),tag)){
            invalid=true;
            throw new SecurityException("Guarded value failed authentication");
        }
    }
    public synchronized long get(){verify();return value;}
    public synchronized long add(long delta){
        verify();
        long next=Math.addExact(value,delta);
        if(next<minimum || next>maximum)throw new IllegalArgumentException("Update outside bounds");
        revision=Math.incrementExact(revision);
        value=next;tag=authenticate();return value;
    }
    public synchronized boolean trySpend(long amount){
        verify();
        if(amount<0)throw new IllegalArgumentException("Negative amount");
        if(value<Long.MIN_VALUE+amount || value-amount<minimum)return false;
        add(-amount);return true;
    }
    public synchronized boolean isValid(){
        try{verify();return true;}catch(SecurityException failed){return false;}
    }
}
