package james;
import java.nio.file.*;
import java.util.*;
import static james.Tools.*;

/** Optional offline build of a bundled example with a disposable identity. */
public class BuildTest {
    public static void main(String[] args)throws Exception{
        check(args.length==2&&Blueprints.VALID.contains(args[1]),"Expected a new output folder and one template name.");
        Path root=absolute(args[0]);
        check(!Files.exists(root),"Choose a new folder for the sample build.");
        Path scratch=Files.createTempDirectory("james-tmp-").toRealPath();
        char[] pass=Identity.generatePassword();
        Runner run=new Runner(System.out::println);
        try{
            Path key=scratch.resolve("fixture.p12"), project=root.resolve("project");
            Identity id=Identity.create(key,pass,run);
            Blueprints.create(project,args[1]);
            Engine.Request opt=new Engine.Request(project,key,id.hash(),"",sdkPath(null),root.resolve("releases"),
                    "auto",false,true,null,!args[1].equals("jms"));
            Engine.Result result=new Engine(opt,run).build(pass);
            check(Files.isRegularFile(result.apk()),"Expected an APK.");
            Files.writeString(root.resolve("Access hash.txt"),result.accessHash()+"\n");
            System.out.println("Disposable test build  /  "+result.apk());
        }finally{
            Arrays.fill(pass,'\0');
            cleanup(scratch,System.out::println);
        }
    }
}
