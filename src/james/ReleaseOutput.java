package james;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static james.Tools.*;

/** Reserve an actual output staging directory before processing any game files. */
final class ReleaseOutput {
    @FunctionalInterface
    interface Recovery {
        /** A desktop user can select an alternative. A null selection cancels. */
        Path select(Path attempted, Path recommended, String reason) throws Exception;
    }
    static Path local(){
        String base=System.getenv("LOCALAPPDATA");
        if(WINDOWS&&base!=null&&!base.isBlank())return absolute(base).resolve("JamesCompiler/Releases");
        return absolute(System.getProperty("user.home")).resolve(".local/share/james/releases");
    }
    static String description(Exception failure){
        if(failure instanceof FileAlreadyExistsException||failure instanceof NotDirectoryException)
            return "The folder path points to a file.";
        if(failure instanceof AccessDeniedException||failure instanceof SecurityException)
            return "Access was denied.";
        if(failure instanceof NoSuchFileException)
            return "The operating system could not create the output folder. Check the path and folder protection.";
        if(failure instanceof FileSystemException f && f.getReason()!=null)return f.getReason();
        return msg(failure);
    }
    private static void validate(Project p,Path target)throws IOException{
        for(Path source:List.of(p.main,p.assets(),p.managed(),p.rules())){
            if(target.startsWith(source.normalize())||
                    (Files.isDirectory(source)&&target.startsWith(source.toRealPath()))){
                throw error("Choose an output folder outside source, asset and rule directories.");
            }
        }
    }
    private static Path tryReserve(Project project,Path target,Runner run)throws IOException{
        validate(project,target);
        if(Files.exists(target)&&!Files.isDirectory(target))throw new NotDirectoryException(target.toString());
        Path out=dir(target).toRealPath();
        validate(project,out);
        Path staged=Files.createTempDirectory(out,"james-tmp-");
        boolean ok=false;
        try{
            // Files.isWritable alone can say yes when Windows denies the actual operation.
            Path probe=staged.resolve("write-check.tmp");
            Files.write(probe,new byte[]{1},StandardOpenOption.CREATE_NEW);
            Files.delete(probe);
            ok=true;
            return staged;
        }finally{
            if(!ok)cleanup(staged,run.log);
        }
    }
    static Path reserve(Project project,Path requested,Runner run,Recovery recovery)throws Exception{
        Path target=(requested==null?project.root.resolve("james-out"):requested).toAbsolutePath().normalize();
        while(true){
            run.active();
            run.say("Checking output folder  /  "+target);
            try{
                return tryReserve(project,target,run);
            }catch(IOException|SecurityException problem){
                String reason=description(problem);
                Path alternative=local();
                if(target.equals(alternative))alternative=project.root.resolve("james-out");
                String errorMessage="Cannot create release files in "+target+". "+reason+
                    "\nChoose a writable output folder such as "+alternative+" or use --out DIR.";
                if(recovery==null)throw new IOException(errorMessage,problem);
                run.say(errorMessage);
                Path updated=recovery.select(target,alternative,reason);
                if(updated==null){run.cancel();throw error("Build cancelled before compilation. No release was written.");}
                target=updated.toAbsolutePath().normalize();
            }
        }
    }
    private ReleaseOutput(){}
}
