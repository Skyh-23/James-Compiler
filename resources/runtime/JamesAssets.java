package io.james.runtime;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;
import android.os.ParcelFileDescriptor;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.Arrays;
import javax.crypto.*;
import javax.crypto.spec.*;

/** Authenticated, opt-in assets. No decrypted files are persistently cached. */
public final class JamesAssets {
    private JamesAssets(){}
    private static volatile SecretKey contentKey=initialKey();
    private static SecretKey initialKey(){
        byte[] b=BuildSeal.contentKey();
        if(b==null)return null;
        try{return new SecretKeySpec(b,"AES");}finally{Arrays.fill(b,(byte)0);}
    }
    public static void unlock(byte[] key){
        if(key==null||key.length!=32)throw new IllegalArgumentException("Expected a 32-byte content key");
        contentKey=new SecretKeySpec(key,"AES");
    }
    public static void lock(){contentKey=null;}
    public static byte[] read(Context context,String path)throws IOException{return read(context.getAssets(),path);}
    public static InputStream open(Context context,String path)throws IOException{return open(context.getAssets(),path);}
    public static InputStream open(AssetManager assets,String path)throws IOException{return new ByteArrayInputStream(read(assets,path));}
    public static InputStream open(AssetManager assets,String path,int mode)throws IOException{return open(assets,path);}
    public static byte[] read(AssetManager assets,String path)throws IOException{
        JamesIntegrity.checkUsable();
        SecretKey key=contentKey;
        if(key==null)throw new IOException("A content key is required for protected assets");
        try{
            byte[] id=MessageDigest.getInstance("SHA-256").digest(path.getBytes(StandardCharsets.UTF_8));
            String entry="james/v1/"+PqVerifier.hex(id)+".jcv";
            try(DataInputStream in=new DataInputStream(new BufferedInputStream(assets.open(entry,AssetManager.ACCESS_STREAMING)))){
                if(in.readInt()!=0x4a435631)throw new IOException("Unsupported protected asset");
                int n=in.readInt();
                if(n<0 || n>64*1024*1024)throw new IOException("Asset size exceeds the format limit");
                byte[] nonce=new byte[12],ciphertext=new byte[n+16];
                in.readFully(nonce);in.readFully(ciphertext);
                if(in.read()!=-1)throw new IOException("Unexpected trailing data");
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,nonce));
                cipher.updateAAD(id);
                return cipher.doFinal(ciphertext);
            }
        }catch(GeneralSecurityException e){throw new IOException("Asset authentication failed",e);}
    }
    public static AssetFileDescriptor openFd(Context context,String path)throws IOException{
        return openFd(context,context.getAssets(),path);
    }
    public static AssetFileDescriptor openFd(AssetManager assets,String path)throws IOException{
        return openFd(JamesIntegrity.context(),assets,path);
    }
    /** A seekable descriptor for platform media decoders. Unlink before writing any plaintext. */
    public static AssetFileDescriptor openFd(Context context,AssetManager assets,String path)throws IOException{
        byte[] bytes=read(assets,path);
        File file=File.createTempFile("jcv-",".tmp",context.getCacheDir());
        ParcelFileDescriptor fd=null;
        try{
            try(FileOutputStream out=new FileOutputStream(file)){
                fd=ParcelFileDescriptor.open(file,ParcelFileDescriptor.MODE_READ_ONLY);
                if(!file.delete())throw new IOException("Cannot unlink temporary media handle");
                out.write(bytes);
            }
            AssetFileDescriptor descriptor=new AssetFileDescriptor(fd,0,bytes.length);
            fd=null;
            return descriptor;
        }finally{
            Arrays.fill(bytes,(byte)0);
            if(fd!=null)fd.close();
            if(file.exists())file.delete();
        }
    }
}
