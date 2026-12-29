package james;

import java.io.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.regex.*;
import java.util.zip.*;
import io.james.runtime.PackageIndex;
import io.james.runtime.PqVerifier;
import io.james.runtime.JmsProgram;
import static james.Tools.*;

final class Sealer {
    record Verified(String packageName,String certificate,String quantum,int entries,int assets,int modules,int rules,String sha256) {}
    private final Sdk sdk;
    private final Runner run;
    Sealer(Sdk sdk,Runner run){this.sdk=sdk;this.run=run;sdk.configure(run);}
    private static byte[] encode(Map<String,byte[]> entries,Identity id,char[] password)throws Exception{
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        try(DataOutputStream data=new DataOutputStream(buffer)){
            data.writeInt(PackageIndex.MAGIC);
            byte[] cert=id.certificate().getEncoded();
            data.writeInt(cert.length);data.write(cert);data.write(id.pqPublic());
            data.writeInt(entries.size());
            for(var entry:entries.entrySet()){data.writeUTF(entry.getKey());data.write(entry.getValue());}
        }
        byte[] body=buffer.toByteArray();
        check(body.length<=PackageIndex.MAX && entries.size()<=PackageIndex.MAX_ITEMS,"Signed package index is too large.");
        KeyStore store=KeyStore.getInstance(id.file().toFile(),password);
        byte[] conventional=id.sign(body,password);
        byte[] quantum=PostQuantum.sign(store,password,body);
        check(PqVerifier.verify(id.pqPublic(),body,PqVerifier.context(),quantum),"ML-DSA-65 signing self-check failed.");
        buffer.reset();
        try(DataOutputStream data=new DataOutputStream(buffer)){
            data.writeInt(body.length);data.write(body);
            data.writeInt(conventional.length);data.write(conventional);data.write(quantum);
        }
        return buffer.toByteArray();
    }
    private static ZipEntry copyInfo(ZipEntry from){
        String name=from.getName();
        ZipEntry out=new ZipEntry(name);
        out.setTime(from.getTime()>0?from.getTime():946684800000L);
        if(from.getMethod()==ZipEntry.STORED || name.endsWith(".so") || name.endsWith(".jcv") || name.equals("resources.arsc")){
            out.setMethod(ZipEntry.STORED);out.setSize(from.getSize());out.setCompressedSize(from.getSize());out.setCrc(from.getCrc());
        }
        return out;
    }
    private static void add(ZipOutputStream zip,Map<String,byte[]> entries,String name,byte[] bytes)throws IOException{
        check(!entries.containsKey(name),"Duplicate reserved APK entry: "+name);
        zip.putNextEntry(new ZipEntry(name));zip.write(bytes);zip.closeEntry();
        entries.put(name,sha().digest(bytes));
    }
    private void seal(Path original,Path output,Identity id,char[] password,Vault vault,Map<String,RuleCompiler.Bundle> modules)throws Exception {
        Map<String,byte[]> entries=new TreeMap<>();
        try(ZipFile zip=new ZipFile(original.toFile());
            ZipOutputStream out=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(output)))){
            Enumeration<? extends ZipEntry> files=zip.entries();
            while(files.hasMoreElements()){
                run.active();
                ZipEntry e=files.nextElement();
                String name=e.getName();
                if(e.isDirectory() || SIG.matcher(name).matches())continue;
                check(!name.equals(INDEX) && !entries.containsKey(name) && !ILLEGAL.matcher(name).find(),"Invalid or duplicate APK entry: "+name);
                check(!SECRET.matcher(Path.of(name).getFileName().toString()).matches() || !name.startsWith("assets/"),"Possible key file in packaged assets: "+name);
                check(!name.startsWith("assets/"+Vault.PREFIX) || vault.encrypted.contains(name),"Unexpected content in the James asset namespace.");
                check(!name.toLowerCase(Locale.ROOT).endsWith(".jrule"),"Game rule source in APK. Move it to the jamesRules directory.");
                check(!name.startsWith("assets/"+RuleCompiler.PREFIX) || modules.containsKey(name),"Unregistered JMS asset: "+name);
                check(!name.startsWith("assets/")||!vault.paths.contains(name.substring(7)),"A public asset shadows a protected asset: "+name);
                out.putNextEntry(copyInfo(e));
                MessageDigest md=sha();
                try(DigestInputStream stream=new DigestInputStream(zip.getInputStream(e),md)){stream.transferTo(out);}
                out.closeEntry();
                byte[] digest=md.digest();
                if(modules.containsKey(name))check(MessageDigest.isEqual(digest,modules.get(name).digest()),"JMS module changed after compilation: "+name);
                check(!vault.plaintextHashes.contains(HEX.formatHex(digest)),"A protected asset also appears in plaintext: "+name);
                entries.put(name,digest);
            }
            check(entries.containsKey("AndroidManifest.xml")&&entries.containsKey("classes.dex"),"The build did not produce a standalone Android APK.");
            check(entries.keySet().containsAll(vault.encrypted),"The build omitted one or more protected assets.");
            check(entries.keySet().containsAll(modules.keySet()),"The build omitted a JMS module.");
            add(out,entries,"META-INF/james/BOUNCY-CASTLE-LICENSE.txt",resource("BC-LICENSE.txt").getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] index=encode(entries,id,password);
            out.putNextEntry(new ZipEntry(INDEX));out.write(index);out.closeEntry();
        }
    }
    Verified finish(Path original,Path stage,Path destination,Identity id,char[] password,Vault vault,Map<String,RuleCompiler.Bundle> modules)throws Exception {
        run.say("Signing the package index with the Android key and ML-DSA-65");
        Path sealed=stage.resolve("sealed.apk"),aligned=stage.resolve("aligned.apk");
        seal(original,sealed,id,password,vault,modules);
        run.quiet(stage,sdk.tool("zipalign"),"-f","-P","16","4",sealed,aligned);
        run.say("Signing the aligned APK with Android apksigner");
        run.exec(stage,Map.of(),password,false,List.of(javaTool("java"),"-Dfile.encoding=UTF-8","-jar",sdk.bt.resolve("lib/apksigner.jar"),
                "sign","--ks",id.file(),"--ks-key-alias",id.alias(),"--ks-pass","stdin",
                "--v1-signing-enabled","false","--v2-signing-enabled","true","--v3-signing-enabled","true","--v4-signing-enabled","false",
                "--out",destination,aligned));
        run.say("Checking the signer, both index signatures, every file digest and ZIP alignment");
        return verify(destination,id.hash());
    }
    Verified verify(Path apk,String accessHash)throws Exception {
        need(apk,"Choose a signed APK to verify.");
        String pin=fingerprint(accessHash);
        Path cwd=apk.getParent();
        String proof=run.quiet(cwd,javaTool("java"),"-Duser.language=en","-jar",sdk.bt.resolve("lib/apksigner.jar"),"verify","--verbose","--print-certs",apk);
        Matcher signer=Pattern.compile("(?im)^Signer #\\d+ certificate SHA-256 digest:\\s*([a-f0-9]{64})\\s*$").matcher(proof);
        check(signer.find(),"Unable to determine APK signing certificate.");
        String cert=signer.group(1).toLowerCase(Locale.ROOT);
        check(!signer.find(),"Only single-signer releases are supported.");
        check(proof.contains("Verified using v2 scheme (APK Signature Scheme v2): true") && proof.contains("Verified using v3 scheme (APK Signature Scheme v3): true"),"Both Android signature schemes v2 and v3 are required.");
        run.quiet(cwd,sdk.tool("zipalign"),"-c","-P","16","4",apk);
        String manifest=run.quiet(cwd,sdk.tool("aapt"),"dump","badging",apk);
        Matcher name=Pattern.compile("package: name='([^']+)'").matcher(manifest);
        check(name.find(),"No installed application ID found.");
        String packageName=name.group(1);
        check(!manifest.contains("application-debuggable"),"The release is marked debuggable.");
        Matcher min=Pattern.compile("sdkVersion:'(\\d+)'").matcher(manifest);
        check(min.find() && Integer.parseInt(min.group(1))>=26,"James requires Android minSdk 26 or higher.");
        String xml=run.quiet(cwd,sdk.tool("aapt"),"dump","xmltree",apk,"AndroidManifest.xml");
        check(xml.contains(GUARD),"The James runtime provider is absent from the merged manifest.");
        try(ZipFile zip=new ZipFile(apk.toFile())){
            PackageIndex index=PackageIndex.load(zip,pin,cert);
            index.verify(zip,0,Long.MAX_VALUE);
            int count=(int)zip.stream().filter(e->e.getName().startsWith("assets/"+Vault.PREFIX) && e.getName().endsWith(".jcv")).count();
            int modules=0,rules=0;
            for(ZipEntry item:Collections.list(zip.entries())){
                String path=item.getName();
                check(!path.toLowerCase(Locale.ROOT).endsWith(".jrule"),"Unexpected game-rule source file in APK.");
                if(item.isDirectory()||!path.startsWith("assets/"+RuleCompiler.PREFIX))continue;
                check(path.matches("assets/james/rules/[a-zA-Z_][a-zA-Z0-9_]{0,47}\\.jms") && ++modules<=RuleCompiler.MAX_MODULES,"Unexpected JMS entry.");
                check(item.getSize()>=0 && item.getSize()<=JmsProgram.MAX_BYTES,"Oversize JMS module.");
                try(InputStream in=zip.getInputStream(item)){
                    byte[] payload=in.readNBytes(JmsProgram.MAX_BYTES+1);
                    check(index.matches(path,payload),"Signed JMS module digest mismatch.");
                    JmsProgram program=JmsProgram.read(payload);rules+=program.exports().size();
                    run.say("Verified "+path+"  /  "+program.exports().size()+" game rules");
                }
            }
            if(modules>0)run.say("Android host  /  classes.dex present  /  no .jrule source files");
            return new Verified(packageName,index.certificateHash,index.quantumHash,index.size(),count,modules,rules,digest(apk));
        }
    }
}
