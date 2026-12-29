package james;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static james.Tools.*;

/** Generates one test-only fixture from the built-in sample, with a deliberately invalid ML-DSA signature. */
public class RuntimeNegative {
    public static void main(String[] args)throws Exception{
        check(args.length==1,"Provide a new fixture folder.");
        Path destination=absolute(args[0]);
        check(!Files.exists(destination),"The output folder already exists.");
        dir(destination);
        Path temp=Files.createTempDirectory("james-tmp-").toRealPath();
        Runner run=new Runner(s->{});
        char[] password=Identity.generatePassword();
        try{
            Path project=temp.resolve("invalid-test");
            Blueprints.create(project,"java");
            Path main=project.resolve("app/src/main");
            for(Path file:List.of(main.resolve("AndroidManifest.xml"),main.resolve("java/dev/james/example/core/MainActivity.java"))){
                write(file,Files.readString(file).replace("dev.james.example.core","dev.james.example.negative"));
            }
            Path profile=temp.resolve("fixture.p12");
            Identity id=Identity.create(profile,password,run);
            Sdk sdk=new Sdk(sdkPath(null),0,"");
            Engine.Request request=new Engine.Request(project,profile,id.hash(),"",sdk.root,temp.resolve("out"),"sdk",false,true,null,true);
            Engine.Result release=new Engine(request,run).build(password);
            Path altered=temp.resolve("invalid.zip"),aligned=temp.resolve("aligned.apk"),fixture=destination.resolve("negative.apk");
            try(ZipFile zip=new ZipFile(release.apk().toFile());ZipOutputStream output=new ZipOutputStream(Files.newOutputStream(altered))){
                for(ZipEntry original:Collections.list(zip.entries())){
                    byte[] data;
                    try(InputStream in=zip.getInputStream(original)){data=in.readAllBytes();}
                    if(original.getName().equals(INDEX))data[data.length-1]^=1;
                    ZipEntry entry=new ZipEntry(original.getName());
                    if(original.getMethod()==ZipEntry.STORED){
                        CRC32 crc=new CRC32();crc.update(data);
                        entry.setMethod(ZipEntry.STORED);entry.setSize(data.length);entry.setCrc(crc.getValue());
                    }
                    output.putNextEntry(entry);output.write(data);output.closeEntry();
                }
            }
            run.quiet(temp,sdk.tool("zipalign"),"-P","16","4",altered,aligned);
            run.exec(temp,Map.of(),password,false,List.of(javaTool("java"),"-jar",sdk.bt.resolve("lib/apksigner.jar"),
                "sign","--ks",profile,"--ks-key-alias","james","--ks-pass","stdin","--v4-signing-enabled","false",
                "--out",fixture,aligned));
            run.quiet(temp,javaTool("java"),"-jar",sdk.bt.resolve("lib/apksigner.jar"),"verify",fixture);
            try{new Sealer(sdk,run).verify(fixture,id.hash());throw new AssertionError("Corrupt index passed.");}
            catch(IOException expected){check(msg(expected).contains("ML-DSA-65"),msg(expected));}
            System.out.println("Android signature verified. James correctly rejected the invalid ML-DSA signature.");
            Files.writeString(destination.resolve("Access hash.txt"),id.hash()+"\n");
        }finally{Arrays.fill(password,'\0');cleanup(temp,System.out::println);}
    }
}
