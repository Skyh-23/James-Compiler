package io.james.runtime;

import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;

/** Fault injection is limited to these local, throwaway test objects. */
public final class SealedLongTest {
    private static int checks;
    private interface Action {void run()throws Exception;}
    private static void check(boolean ok,String label){
        if(!ok)throw new AssertionError(label);checks++;
    }
    private static void fails(Class<? extends Exception> type,Action operation,String label)throws Exception{
        try{operation.run();}
        catch(Exception ex){check(type.isInstance(ex),label+" gave "+ex);return;}
        throw new AssertionError("Accepted "+label);
    }
    public static void main(String[] args)throws Exception{
        KeyGenerator generator=KeyGenerator.getInstance("AES");generator.init(256);
        SecretKey key=generator.generateKey();
        JmsProgram vm=JmsProgram.read(Files.readAllBytes(Path.of(args[0])));
        Field blob=SealedLong.class.getDeclaredField("sealed");blob.setAccessible(true);
        Field revision=SealedLong.class.getDeclaredField("revision");revision.setAccessible(true);
        SealedLong wallet=new SealedLong(key,100,0,999999);
        byte[] first=((byte[])blob.get(wallet)).clone();
        check(first.length==36&&wallet.read()==100,"Authenticated 8-byte value");
        check(wallet.apply(vm,"reward",new long[]{1})==150,"Award is committed");
        check(wallet.apply(vm,"purchase",new long[]{})==120,"Spend is committed");
        check(!Arrays.equals(first,(byte[])blob.get(wallet)),"New ciphertext after update");
        blob.set(wallet,first);
        fails(SecurityException.class,wallet::read,"Older ciphertext with new revision");
        fails(SecurityException.class,wallet::read,"Access after failed authentication");
        SealedLong alice=new SealedLong(key,150,0,999999),bob=new SealedLong(key,150,0,999999);
        check(!Arrays.equals((byte[])blob.get(alice),(byte[])blob.get(bob)),"Fresh IV per value");
        blob.set(alice,((byte[])blob.get(bob)).clone());
        fails(SecurityException.class,alice::read,"Substitution from another balance");
        check(bob.read()==150,"Substitution does not affect the original");
        revision.setLong(bob,100);
        fails(SecurityException.class,bob::read,"Changed revision");
        for(int offset:new int[]{0,11,12,19,20,35}){
            SealedLong altered=new SealedLong(key,100,0,999999);
            ((byte[])blob.get(altered))[offset]^=1;
            fails(SecurityException.class,()->altered.apply(vm,"reward",new long[]{5}),"Changed IV, ciphertext or tag");
        }
        SealedLong limited=new SealedLong(key,100,0,125);
        fails(IllegalArgumentException.class,()->limited.apply(vm,"reward",new long[]{1}),"Balance outside allowed range");
        fails(IllegalArgumentException.class,()->limited.apply(vm,"initial",new long[0]),"Missing balance input");
        check(limited.read()==100,"Failed rule preserves prior value");
        limited.close();
        check(Arrays.equals((byte[])blob.get(limited),new byte[36]),"Buffer cleared on close");
        fails(SecurityException.class,limited::read,"Closed value");
        SealedLong large=new SealedLong(key,Long.MAX_VALUE,0,Long.MAX_VALUE);
        fails(ArithmeticException.class,()->large.apply(vm,"reward",new long[]{1}),"Overflow");
        check(large.read()==Long.MAX_VALUE,"Failed arithmetic leaves prior value");
        large.close();
        SealedLong safe=new SealedLong(key,100,0,999999);
        ExecutorService pool=Executors.newFixedThreadPool(4);
        try{
            List<Future<?>> futures=new ArrayList<>();
            for(int i=0;i<4;i++)futures.add(pool.submit(()->{for(int k=0;k<25;k++)safe.apply(vm,"reward",new long[]{1});}));
            for(Future<?> job:futures)job.get();
            check(safe.read()==5100,"Concurrent updates remain atomic");
        }finally{safe.close();pool.shutdownNow();}
        System.out.println("PASS  "+checks+" protected-value tests, including IV, tag, revision, replay, substitution, overflow and concurrency.");
    }
}
