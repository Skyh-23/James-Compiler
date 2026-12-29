package james;

import javax.crypto.*;
import javax.crypto.spec.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static james.Tools.*;

final class Vault {
    static final int MAGIC = 0x4a435631;
    static final String PREFIX="james/v1/";
    final byte[] key;
    final boolean external;
    final Set<String> plaintextHashes=new HashSet<>(), paths=new HashSet<>(), encrypted=new HashSet<>();
    long total;
    Vault(Path suppliedKey) throws IOException {
        external=suppliedKey!=null;
        if(external){
            check(Files.size(suppliedKey)==32,"An external content key must be exactly 32 random binary bytes.");
            key=Files.readAllBytes(suppliedKey);
        }else key=random(32);
    }
    static String assetId(String name){return HEX.formatHex(sha().digest(name.getBytes(StandardCharsets.UTF_8)));}
    void protect(Path source,Path output) throws Exception {
        if(!Files.exists(source))return;
        check(Files.isDirectory(source)&&!link(source),"Protected assets must use a normal directory.");
        for(Path f:files(source,"")){
            check(!link(f)&&f.toRealPath().startsWith(source.toRealPath()),"Linked asset: "+f);
            String name=slash(source.relativize(f));
            check(!ILLEGAL.matcher(name).find() && !SECRET.matcher(f.getFileName().toString()).matches(),"Invalid asset name: "+name);
            check(paths.add(name),"Duplicate protected asset path: "+name);
            check(Files.size(f)<=LIMIT,"Protected assets can be up to 64 MiB per file. Split "+name+" into chunks.");
            byte[] plain=Files.readAllBytes(f);
            String id=assetId(name);
            String rel=PREFIX+id+".jcv";
            check(encrypted.add("assets/"+rel),"Duplicate asset identifier.");
            if(plain.length>0)plaintextHashes.add(HEX.formatHex(sha().digest(plain)));
            total+=plain.length;
            byte[] nonce=random(12);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce));
            cipher.updateAAD(HEX.parseHex(id));
            Path out=output.resolve(rel);
            dir(out.getParent());
            try(DataOutputStream stream=new DataOutputStream(Files.newOutputStream(out,StandardOpenOption.CREATE_NEW))){
                stream.writeInt(MAGIC);
                stream.writeInt(plain.length);
                stream.write(nonce);stream.write(cipher.doFinal(plain));
            }finally{Arrays.fill(plain,(byte)0);}
        }
    }
    void runtime(Path src,String pin,int seconds)throws IOException{
        Path pkg=src.resolve("io/james/runtime");
        for(String name:List.of("JamesAssets","JamesIntegrity","JamesProvider","GuardedLong","JamesState","PackageIndex","JamesVM","JmsProgram","SealedLong")){
            Path file=pkg.resolve(name+".java");
            check(!Files.exists(file),"Source already defines "+name+". The io.james.runtime package is reserved.");
            write(file,resource("runtime/"+name+".java"));
        }
        String source="""
            package io.james.runtime;
            final class BuildSeal {
                static final String SIGNER = "%s";
                static final int INTERVAL = %d;
                static byte[] contentKey(){return %s;}
            }
            """.formatted(pin,seconds,external||paths.isEmpty()?"null":javaBytes(key));
        check(!Files.exists(pkg.resolve("BuildSeal.java")),"Reserved runtime file BuildSeal.java");
        write(pkg.resolve("BuildSeal.java"),source);
    }
    void destroy(){Arrays.fill(key,(byte)0);}
}
