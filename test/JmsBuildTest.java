package james;

import io.james.runtime.PackageIndex;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static james.Tools.*;

/** Verify the same module through both source and precompiled staging, plus a signature mismatch. */
public final class JmsBuildTest {
    public static void main(String[] args)throws Exception{
        Path root=Files.createTempDirectory("james-tmp-").toRealPath();
        char[] password=Identity.generatePassword();
        Runner runner=new Runner(s->{});
        try{
            Path app=root.resolve("Wallet"),key=root.resolve("local.p12"),out=root.resolve("signed");
            Identity id=Identity.create(key,password,runner);
            Blueprints.create(app,"jms");
            Path directory=app.resolve("app/src/main/jamesRules");
            Path source=directory.resolve("Test.jrule");
            String text=Files.readString(source);
            byte[] original=RuleCompiler.compile(text).module();
            byte[] changed=RuleCompiler.compile(text.replace("75 : 50","75 : 51")).module();
            check(!Arrays.equals(original,changed),"Test inputs must be distinct");
            Engine.Request options=new Engine.Request(app,key,id.hash(),"",sdkPath(null),out,"sdk",false,true,null,false);
            for(int mode=0;mode<2;mode++){
                if(mode==1){
                    Files.move(source,root.resolve("Test.jrule"));
                    Files.write(directory.resolve("Test.jms"),original,StandardOpenOption.CREATE_NEW);
                }
                Engine.Result result=new Engine(options,runner).build(password);
                var report=result.details();
                check(report.modules()==1&&report.rules()==4,"JMS count mismatch");
                String path="assets/james/rules/Test.jms";
                try(ZipFile zip=new ZipFile(result.apk().toFile())){
                    check(zip.getEntry("classes.dex")!=null,"No Android host code.");
                    check(zip.stream().noneMatch(x->x.getName().endsWith(".jrule")||x.getName().endsWith(".java")),"Source files in APK.");
                    byte[] data;
                    try(InputStream in=zip.getInputStream(zip.getEntry(path))){data=in.readAllBytes();}
                    check(Arrays.equals(data,original),"Different JMS payload in APK.");
                    PackageIndex index=PackageIndex.load(zip,id.hash(),id.certificateHash());
                    check(index.matches(path,original),"Valid module rejected.");
                    check(!index.matches(path,changed),"A different well-formed module passed the signed digest.");
                    check(!index.matches("assets/james/rules/Renamed.jms",original),"Unexpected module path passed.");
                }
            }
            Files.move(directory.resolve("Test.jms"),root.resolve("Test.jms"));
            try{new Engine(options,runner).build(password);throw new AssertionError("Empty required module set accepted");}
            catch(IOException missing){check(msg(missing).contains("No JMS modules found"),msg(missing));}
            System.out.println("PASS  Java host, JMS source and binary staging, signed digest binding, source exclusion and required-module checks.");
        }finally{Arrays.fill(password,'\0');cleanup(root,System.out::println);}
    }
}
