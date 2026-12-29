package james;

import io.james.runtime.GuardedLong;
import io.james.runtime.PackageIndex;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.zip.*;
import javax.crypto.Cipher;
import javax.crypto.spec.*;
import static james.Tools.*;

/** Runs against a new example and temporary credentials. Accepts no APK inputs. */
public class IntegrityTest {
    private static int tests;
    interface Attempt {void run()throws Exception;}
    static void ok(boolean value,String message){
        if(!value)throw new AssertionError(message);
        System.out.println("PASS "+(++tests)+"  "+message);
    }
    static void rejects(Attempt attempt,String message,String substring)throws Exception{
        try{attempt.run();}catch(Exception expected){
            ok(substring.isEmpty()||msg(expected).contains(substring),message+" ("+expected.getClass().getSimpleName()+")");return;
        }
        throw new AssertionError("Accepted invalid input: "+message);
    }
    static void counters()throws Exception{
        GuardedLong value=new GuardedLong(42,0,100000);
        ok(value.add(1)==43&&value.trySpend(3)&&value.get()==40,"Counter supports signed updates");
        ok(!value.trySpend(55)&&value.get()==40,"Insufficient balance preserves value");
        rejects(()->value.add(-100),"Counter lower bound enforced","bounds");
        GuardedLong huge=new GuardedLong(Long.MAX_VALUE,0,Long.MAX_VALUE);
        rejects(()->huge.add(1),"Counter overflow is rejected","overflow");
        var pool=Executors.newFixedThreadPool(4);
        try{
            List<Future<?>> jobs=new ArrayList<>();
            for(int n=0;n<4;n++)jobs.add(pool.submit(()->{for(int k=0;k<250;k++)value.add(1);}));
            for(var job:jobs)job.get();
        }finally{pool.shutdownNow();}
        ok(value.get()==1040,"Concurrent counter updates remain consistent");
        var field=GuardedLong.class.getDeclaredField("value");field.setAccessible(true);
        field.setLong(value,1041);
        rejects(value::get,"Untrusted test mutation rejected on read","authentication");
        field.setLong(value,1040);
        ok(!value.isValid(),"Failure remains latched for that counter");
    }
    static void corruptFixture(Path original,Path target,int test)throws Exception{
        try(ZipFile zip=new ZipFile(original.toFile());ZipOutputStream out=new ZipOutputStream(Files.newOutputStream(target))){
            var items=zip.entries();
            while(items.hasMoreElements()){
                ZipEntry e=items.nextElement();String name=e.getName();
                if(test==2 && name.endsWith(".jcv"))continue;
                byte[] b;
                try(InputStream in=zip.getInputStream(e)){b=in.readAllBytes();}
                if((test==0&&INDEX.equals(name))||(test==1&&name.endsWith(".jcv"))||(test==3&&name.equals("classes.dex")))b[b.length-1]^=1;
                if(test==4&&INDEX.equals(name))b[b.length-3310]^=2;
                out.putNextEntry(new ZipEntry(name));out.write(b);out.closeEntry();
            }
            if(test==5){out.putNextEntry(new ZipEntry("assets/extra.txt"));out.write(0);out.closeEntry();}
        }
    }
    static void checkIndex(Path apk,Identity id)throws Exception{
        try(ZipFile zip=new ZipFile(apk.toFile())){
            PackageIndex index=PackageIndex.load(zip,id.hash(),id.certificateHash());
            index.verify(zip,0,Long.MAX_VALUE);
            int cursor=0;
            for(int i=0;i<index.size();i++)cursor=index.verify(zip,cursor,1);
            if(cursor!=0)throw new AssertionError("Rotation did not cover file list");
        }
    }
    static void vaultTest(Path root)throws Exception{
        Path key=root.resolve("content.key");byte[] secret=random(32);Files.write(key,secret);
        Path assets=dir(root.resolve("vault-test")),target=dir(root.resolve("private"));
        byte[] plain=random(4000);Files.write(assets.resolve("test.bin"),plain);
        Vault vault=new Vault(key);vault.protect(assets,target);vault.runtime(root.resolve("runtime"),"0".repeat(64),60);
        String id=Vault.assetId("test.bin");
        byte[] bytes=Files.readAllBytes(target.resolve(Vault.PREFIX+id+".jcv"));
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(secret,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(bytes,8,20)));
        cipher.updateAAD(HEX.parseHex(id));
        ok(Arrays.equals(plain,cipher.doFinal(bytes,20,bytes.length-20)),"External asset key decrypts the expected bytes");
        String seal=Files.readString(root.resolve("runtime/io/james/runtime/BuildSeal.java"));
        ok(seal.contains("contentKey(){return null;}"),"External content key is absent from generated Android sources");
        bytes[bytes.length-1]^=1;
        cipher.updateAAD(HEX.parseHex(id));
        rejects(()->cipher.doFinal(bytes,20,bytes.length-20),"GCM rejects changed ciphertext","");
        vault.destroy();
    }
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("james-tmp-").toRealPath();
        try{
            counters();vaultTest(root);
            Runner run=new Runner(s->{if(s.startsWith("Recompiled"))System.out.println(s);});
            Path file=root.resolve("qa.p12");char[] password=Identity.generatePassword();
            Identity id=Identity.create(file,password,run);
            ok(Identity.unlock(file,password,"",id.hash()).hash().equals(id.hash()),"Password and access hash unlock the correct key");
            rejects(()->Identity.unlock(file,"invalid".toCharArray(),"",""),"Wrong password rejected","Cannot unlock");
            rejects(()->Identity.unlock(file,password,"","0".repeat(64)),"Wrong access hash rejected","mismatch");
            rejects(()->Identity.create(file,password,run),"Signing key cannot be overwritten","already exists");
            Path example=root.resolve("Android Java example");Blueprints.create(example,"java");
            Path main=example.resolve("app/src/main");
            Path asset=main.resolve("jamesAssets/status.txt");
            String proof="private-demo-"+HEX.formatHex(random(18));
            Files.writeString(asset,proof);
            Path second=main.resolve("assets/sounds/clip.dat");write(second,"verified-descriptor");
            Path source=main.resolve("java/dev/james/example/core/MainActivity.java");
            String java=Files.readString(source).replace("dev.james.example.core","dev.james.example.auto");
            Path manifest=main.resolve("AndroidManifest.xml");
            write(manifest,Files.readString(manifest).replace("dev.james.example.core","dev.james.example.auto"));
            String sample="String asset=new String(JamesAssets.read(this,\"status.txt\"),StandardCharsets.UTF_8).trim();";
            check(java.contains(sample),"The sample has changed.");
            write(source,java.replace(sample,"""
                String asset=new String(JamesAssets.read(this,"status.txt"),StandardCharsets.UTF_8).trim();
                android.content.res.AssetManager local=getAssets();
                try(java.io.InputStream a=local.open("sounds/clip.dat");
                    java.io.InputStream b=getAssets().open("sounds/clip.dat",android.content.res.AssetManager.ACCESS_STREAMING);
                    android.content.res.AssetFileDescriptor c=getAssets().openFd("sounds/clip.dat")){
                    if(a.read()!='v'||b.read()!='v'||c.getLength()!=19)throw new java.io.IOException("Asset adapter");
                }
                """));
            String before=digest(source);Path out=dir(root.resolve("output with spaces"));
            Engine.Request opts=new Engine.Request(example,file,id.hash(),"",sdkPath(null),out,"sdk",true,true,null,true);
            Engine.Result release=new Engine(opts,run).build(password);
            ok(release.details().assets()==2,"Explicit and automatic Java assets encrypted together");
            ok(before.equals(digest(source))&&Files.readString(asset).equals(proof),"Source and original assets unchanged after build");
            Path apk=release.apk();
            checkIndex(apk,id);
            ok(true,"Both signatures verified and rolling checks covered every package entry");
            try(ZipFile zip=new ZipFile(apk.toFile())){
                boolean clean=true;var entries=zip.entries();
                while(entries.hasMoreElements()){
                    ZipEntry item=entries.nextElement();String name=item.getName();
                    if(name.endsWith("status.txt")||name.endsWith("clip.dat")||name.endsWith(".p12")||name.endsWith("mapping.txt"))clean=false;
                    try(InputStream in=zip.getInputStream(item)){
                        String data=new String(in.readAllBytes(),StandardCharsets.ISO_8859_1);
                        if(data.contains(proof)||data.contains("verified-descriptor")||data.contains(new String(password)))clean=false;
                    }
                }
                ok(clean,"No fixture plaintext, password, mapping file or keystore in APK entries");
            }
            String[] reasons={"ML-DSA-65","digest mismatch","Missing APK file","digest mismatch","Android-key signature","Unlisted APK"};
            for(int i=0;i<reasons.length;i++){
                Path bad=root.resolve("corrupt-"+i+".zip");corruptFixture(apk,bad,i);
                rejects(()->checkIndex(bad,id),"Package index rejects "+reasons[i],reasons[i]);
            }
            Path copy=root.resolve("tampered.apk");Files.copy(apk,copy);
            try(RandomAccessFile fh=new RandomAccessFile(copy.toFile(),"rw")){
                fh.seek(12);int old=fh.read();fh.seek(12);fh.write(old^1);
            }
            rejects(()->new Sealer(new Sdk(sdkPath(null),0,""),run).verify(copy,id.hash()),"Android verification rejects a modified APK","");
            if(args.length==1)Files.copy(apk,absolute(args[0]));
            Arrays.fill(password,'\0');
            System.out.println("Passed "+tests+" integrity tests.");
        }finally{cleanup(root,System.out::println);}
    }
}
