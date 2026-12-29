package james;

import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import static james.Tools.*;

final class Engine {
    record Request(Path project,Path key,String access,String alias,Path sdk,Path out,String backend,
                   boolean allAssets,boolean offline,Path contentKey,boolean requireVault){}
    record Result(Path apk,Path report,Sealer.Verified details,String accessHash){}
    final Request options;
    final Runner run;
    private final ReleaseOutput.Recovery recovery;
    Project project;
    Sdk sdk;
    Identity identity;
    Vault vault;
    Map<String,RuleCompiler.Bundle> modules=Map.of();
    Path tmp,copy,module,main,pqJar,mapping,nativeSymbols;
    int minApi;
    Engine(Request options,Runner run){this(options,run,null);}
    Engine(Request options,Runner run,ReleaseOutput.Recovery recovery){
        this.options=options;this.run=run;this.recovery=recovery;
    }
    Result build(char[] password)throws Exception {
        Path deliver=null;
        try{
            run.active();
            project=new Project(options.project(),options.backend(),options.allAssets());
            String expected=project.access(options.access());
            run.say("Unlocking the signing profile and matching both public keys");
            identity=Identity.unlock(options.key(),password,options.alias().isBlank()?project.get("keyAlias",""):options.alias(),expected);
            run.say("Access hash matched  /  "+identity.hash().substring(0,16));
            sdk=new Sdk(options.sdk(),project.number("compileSdk",0,0,100),project.get("buildTools",""));
            sdk.configure(run);
            check(!options.key().toRealPath().startsWith(project.root),"Move the private signing key outside the source project before compiling.");
            if(options.contentKey()!=null)check(!options.contentKey().toRealPath().startsWith(project.root),"Keep the external content key outside the source project.");
            deliver=ReleaseOutput.reserve(project,options.out(),run,recovery);
            Path out=deliver.getParent();
            run.active();
            run.say("Preparing a private build copy  /  "+project.describe());
            tmp=Files.createTempDirectory("james-tmp-").toRealPath();
            copy=dir(tmp.resolve("project"));
            module=copy.resolve(project.root.relativize(project.module));
            main=module.resolve("src/main");
            pqJar=tmp.resolve("james-pqc.jar");
            try(InputStream in=getClass().getResourceAsStream("/pqc.jar")){
                check(in!=null,"Distribution is missing the Android ML-DSA verifier.");
                Files.copy(in,pqJar);
            }
            if(project.kind==Project.Kind.SDK){
                for(String folder:List.of("java","res","cpp","jniLibs")){
                    Path source=project.main.resolve(folder);
                    if(Files.exists(source))copyTree(source,main.resolve(folder),false,null);
                }
                check(files(project.main,".kt").isEmpty(),"Use the Gradle backend for Kotlin and Compose sources.");
                dir(main);
                Files.copy(project.main.resolve("AndroidManifest.xml"),main.resolve("AndroidManifest.xml"));
                if(Files.isDirectory(project.module.resolve("libs")))copyTree(project.module.resolve("libs"),module.resolve("libs"),false,null);
            }else{
                Set<Path> skip=new HashSet<>(List.of(out,deliver,project.managed(),project.rules()));
                if(project.allAssets)skip.add(project.assets());
                copyTreeExcept(project.root,copy,true,skip);
            }
            vault=new Vault(options.contentKey());
            Path assetDir=project.kind==Project.Kind.DOTNET?dir(tmp.resolve("james-dotnet-assets")):dir(main.resolve("assets"));
            check(!Files.exists(project.assets().resolve("james")),"The assets/james folder is reserved for James Compiler.");
            modules=RuleCompiler.stage(project.rules(),assetDir,run);
            if(project.get("requireJms","false").equals("true"))check(!modules.isEmpty(),"No JMS modules found. Add a .jrule or .jms file in jamesRules.");
            vault.protect(project.managed(),assetDir);
            if(project.allAssets)vault.protect(project.assets(),assetDir);
            else if(project.kind==Project.Kind.SDK)copyTree(project.assets(),assetDir,false,null);
            if(options.requireVault()||project.get("requireProtectedAssets","false").equals("true"))check(!vault.paths.isEmpty(),"No protected assets found. Add jamesAssets files or enable Java all-assets mode.");
            run.say("Asset vault  /  "+vault.paths.size()+" files  /  "+vault.total+" bytes  /  "+(vault.external?"external key":"offline mode"));
            if(vault.paths.isEmpty())run.say("No managed assets selected. Ordinary assets remain public.");
            else if(!project.allAssets && !files(project.assets(),"").isEmpty())run.say("Only jamesAssets is protected. The regular assets directory stays public.");
            Path runtime=project.kind==Project.Kind.DOTNET?tmp.resolve("runtime-java"):main.resolve("java");
            vault.runtime(runtime,identity.hash(),project.interval);
            if(project.kind!=Project.Kind.DOTNET)minApi=Manifests.inject(main.resolve("AndroidManifest.xml"),project.kind,sdk.api);
            run.active();
            Path unsigned=switch(project.kind){
                case SDK -> new AndroidSdk(this).compile();
                case GRADLE -> new Adapters(this).gradle();
                case DOTNET -> new Adapters(this).dotnet();
            };
            run.active();
            String stamp=DateTimeFormatter.ofPattern("uuuuMMdd-HHmmss").format(LocalDateTime.now());
            String unique=project.name+"-"+stamp+"-"+HEX.formatHex(random(3));
            try{
                String file=project.name+".apk";
                Path apk=deliver.resolve(file);
                Sealer.Verified v=new Sealer(sdk,run).finish(unsigned,tmp,apk,identity,password,vault,modules);
                run.active();
                check(v.assets()==vault.paths.size(),"Protected asset count mismatch.");
                check(v.modules()==modules.size(),"JMS module count mismatch.");
                if(mapping!=null&&Files.isRegularFile(mapping))Files.copy(mapping,dir(deliver.resolve("private")).resolve("mapping.txt"));
                if(nativeSymbols!=null)copyTree(nativeSymbols,deliver.resolve("private/symbols"),false,null);
                write(deliver.resolve("verification.json"),report(v,file));
                write(deliver.resolve("SHA256SUMS.txt"),v.sha256()+"  "+file+"\n");
                run.active();
                Path release=out.resolve(unique);
                Files.move(deliver,release);
                deliver=null;
                run.say("Verified  /  APK v2 + v3  /  ML-DSA-65  /  "+v.entries()+" entries");
                run.say("Release saved to "+release);
                return new Result(release.resolve(file),release.resolve("verification.json"),v,identity.hash());
            }catch(FileSystemException failure){
                throw new IOException("Could not finish the release in "+out+". "+ReleaseOutput.description(failure)+
                    "\nCheck free space and folder permissions, then choose a writable output folder.",failure);
            }
        }finally{
            if(vault!=null)vault.destroy();
            cleanup(deliver,run.log);
            cleanup(tmp,run.log);
        }
    }
    private String report(Sealer.Verified v,String file)throws Exception{
        return """
          {
            "compiler": "James Compiler %s",
            "verifiedAtUtc": "%s",
            "backend": "%s",
            "applicationId": %s,
            "apk": %s,
            "apkSha256": "%s",
            "accessHash": "%s",
            "androidCertificateSha256": "%s",
            "mlDsa65PublicKeySha256": "%s",
            "verified": ["Android v2", "Android v3", "zipalign -P 16", "release manifest", "Android-key index signature", "ML-DSA-65 index signature", "file digests"],
            "indexEntries": %d,
            "protectedAssets": %d,
            "jmsModules": %d,
            "jmsRules": %d,
            "assetMode": "%s",
            "assetKey": "%s",
            "foregroundCheckSeconds": %d,
            "privateMapping": %s,
            "scope": "Single standalone APK. Rotation checks installed files. Guarded values and device-bound saves require app integration. Does not prevent live process patching."
          }
          """.formatted(VERSION,Instant.now(),project.kind,json(v.packageName()),json(file),v.sha256(),identity.hash(),v.certificate(),v.quantum(),v.entries(),v.assets(),v.modules(),v.rules(),
                project.allAssets?"all":"managed",vault.paths.isEmpty()?"none":vault.external?"external":"bundled-offline",project.interval,mapping!=null && Files.isRegularFile(mapping));
    }
}
