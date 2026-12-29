package james;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static james.Tools.*;

/** Regression coverage for protected destinations and the Windows temporary JAR problem. */
public final class OutputRecoveryTest {
    private static int checks;
    private static void expect(boolean value,String label){
        if(!value)throw new AssertionError(label);checks++;
    }
    private static boolean noStage(Path dir)throws IOException{
        try(var paths=Files.list(dir)){return paths.noneMatch(p->p.getFileName().toString().startsWith("james-tmp-"));}
    }
    public static void main(String[] args)throws Exception{
        Path home=Files.createTempDirectory("james-tmp-").toRealPath();
        char[] password=Identity.generatePassword();
        List<String> log=new ArrayList<>();
        try{
            Runner run=new Runner(log::add);
            Identity profile=Identity.create(home.resolve("test.p12"),password,run);
            Path project=home.resolve("Sample Android"),blocked=home.resolve("unavailable folder"),available=home.resolve("Recovered release");
            Blueprints.create(project,"java");
            Files.writeString(blocked,"unchanged");
            Files.writeString(project.resolve("james.properties"),"\naccessHash="+profile.hash()+"\n",StandardOpenOption.APPEND);
            Engine.Request request=new Engine.Request(project,profile.file(),"","",sdkPath(null),blocked,"sdk",false,true,null,true);
            Engine first=new Engine(request,run);
            try{first.build(password);throw new AssertionError("Blocked folder accepted.");}
            catch(IOException e){
                expect(e.getMessage().contains("Cannot create release files in")&&e.getMessage().contains("--out DIR"),"Useful destination error");
            }
            expect(first.tmp==null&&log.stream().noneMatch(m->m.contains("private build copy")),"Preflight before staging");
            expect(Files.readString(blocked).equals("unchanged"),"Existing file preserved");
            Runner interrupted=new Runner(log::add);
            Engine cancelled=new Engine(request,interrupted,(path,alternative,reason)->null);
            try{cancelled.build(password);throw new AssertionError("Cancelled build continued.");}
            catch(IOException e){expect(interrupted.cancelled&&cancelled.tmp==null,"Cancel before staging");}
            AtomicInteger decisions=new AtomicInteger();
            Engine recovered=new Engine(request,run,(folder,suggestion,reason)->{
                expect(folder.equals(blocked)&&!suggestion.equals(blocked)&&!reason.isBlank(),"Specific retry details");
                decisions.incrementAndGet();return available;
            });
            Engine.Result result=recovered.build(password);
            expect(decisions.get()==1&&result.apk().startsWith(available)&&Files.isRegularFile(result.apk()),"Retry on new destination");
            expect(result.accessHash().equals(profile.hash()),"Signing identity preserved");
            expect(!Files.exists(recovered.tmp)&&noStage(available),"JAR and staging folders released after success");
            expect(log.stream().noneMatch(s->s.startsWith("Cleanup warning")),"No cleanup warning");
            Path java=files(project.resolve("app/src/main/java"),".java").get(0);
            Files.writeString(java,"\ninvalid-source\n",StandardOpenOption.APPEND);
            Engine broken=new Engine(request,run,(path,suggestion,reason)->available);
            try{broken.build(password);throw new AssertionError("Broken Java source accepted.");}
            catch(IOException e){expect(e.getMessage().contains("Java compilation failed"),"Compilation errors preserved");}
            expect(broken.tmp!=null&&!Files.exists(broken.tmp)&&noStage(available),"Failed compile also cleans up.");
            try(var releases=Files.list(available)){expect(releases.count()==1,"Only a verified release was published.");}
            expect(Files.readString(blocked).equals("unchanged"),"Rejected destination untouched");
            System.out.println("PASS  "+checks+" release-folder, retry, cancellation and JAR-cleanup tests.");
        }finally{Arrays.fill(password,'\0');cleanup(home,System.out::println);}
    }
}
