package james;

import com.sun.source.tree.*;
import com.sun.source.util.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import javax.lang.model.element.*;
import javax.tools.*;
import static james.Tools.*;

/** Type-aware source transformation in a disposable copy. No bytecode injection into finished APKs. */
final class JavaCompilerStep {
    record Edit(int start,int end,String replacement){}
    private static List<String> flags(List<Path> classpath,Path out){
        return List.of("-encoding","UTF-8","-source","8","-target","8","-proc:none","-Xlint:-options","-g:source,lines",
            "-classpath",classpath.stream().map(Path::toString).collect(Collectors.joining(File.pathSeparator)),"-d",out.toString());
    }
    static void compile(List<Path> sources,List<Path> cp,Path out,Runner run)throws IOException{
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        check(compiler!=null,"Start James with a full JDK.");
        DiagnosticCollector<JavaFileObject> diags=new DiagnosticCollector<>();
        try(StandardJavaFileManager fm=compiler.getStandardFileManager(diags,Locale.ROOT,StandardCharsets.UTF_8)){
            Boolean ok=compiler.getTask(null,fm,diags,flags(cp,dir(out)),null,fm.getJavaFileObjectsFromPaths(sources)).call();
            if(!ok)fail(diags,run);
        }
    }
    private static void fail(DiagnosticCollector<JavaFileObject> ds,Runner run)throws IOException{
        List<String> errors=ds.getDiagnostics().stream().filter(d->d.getKind()==Diagnostic.Kind.ERROR).limit(30).map(Object::toString).toList();
        for(String e:errors)run.say(e);
        throw error("Java compilation failed. "+(errors.isEmpty()?"Check the project toolchain.":errors.get(0)));
    }
    static int rewrite(List<Path> sources,List<Path> cp,Path out,Path javaRoot,Runner run)throws IOException{
        JavaCompiler compiler=ToolProvider.getSystemJavaCompiler();
        check(compiler!=null,"Use a full JDK to transform Java assets.");
        DiagnosticCollector<JavaFileObject> diags=new DiagnosticCollector<>();
        int changes=0;
        try(StandardJavaFileManager fm=compiler.getStandardFileManager(diags,Locale.ROOT,StandardCharsets.UTF_8)){
            JavacTask task=(JavacTask)compiler.getTask(null,fm,diags,flags(cp,dir(out)),null,fm.getJavaFileObjectsFromPaths(sources));
            List<CompilationUnitTree> units=new ArrayList<>();
            task.parse().forEach(units::add);task.analyze();
            if(diags.getDiagnostics().stream().anyMatch(d->d.getKind()==Diagnostic.Kind.ERROR))fail(diags,run);
            Trees trees=Trees.instance(task);
            SourcePositions pos=trees.getSourcePositions();
            for(CompilationUnitTree unit:units){
                Path file=Path.of(unit.getSourceFile().toUri());
                if(!file.startsWith(javaRoot) || file.startsWith(javaRoot.resolve("io/james/runtime")))continue;
                String source=Files.readString(file);
                List<Edit> edits=new ArrayList<>();
                new TreePathScanner<Void,Void>(){
                    @Override public Void visitMethodInvocation(MethodInvocationTree call,Void unused){
                        if(call.getMethodSelect() instanceof MemberSelectTree selection){
                            Element method=trees.getElement(getCurrentPath());
                            if(method instanceof ExecutableElement fn && fn.getEnclosingElement().toString().equals("android.content.res.AssetManager")){
                                String name=fn.getSimpleName().toString();
                                if(name.equals("list"))throw new IllegalArgumentException("AssetManager.list needs an explicit catalog in all-assets mode: "+file.getFileName());
                                if(name.equals("open")||name.equals("openFd")){
                                    int start=(int)pos.getStartPosition(unit,call);
                                    int end=(int)pos.getStartPosition(unit,call.getArguments().get(0));
                                    int left=(int)pos.getStartPosition(unit,selection.getExpression()),right=(int)pos.getEndPosition(unit,selection.getExpression());
                                    if(left<0||start<0||end<0||right<left)throw new IllegalArgumentException("Cannot transform asset call in "+file);
                                    edits.add(new Edit(start,end,"io.james.runtime.JamesAssets."+name+"("+source.substring(left,right)+","));
                                }
                            }
                        }
                        return super.visitMethodInvocation(call,unused);
                    }
                    @Override public Void visitMemberReference(MemberReferenceTree ref,Void ignored){
                        Element el=trees.getElement(getCurrentPath());
                        if(el instanceof ExecutableElement fn && fn.getEnclosingElement().toString().equals("android.content.res.AssetManager"))
                            throw new IllegalArgumentException("Replace AssetManager method references with direct calls in "+file);
                        return super.visitMemberReference(ref,ignored);
                    }
                }.scan(unit,null);
                if(!edits.isEmpty()){
                    edits.sort(Comparator.comparingInt(Edit::start).reversed());
                    StringBuilder code=new StringBuilder(source);
                    int previous=source.length();
                    for(Edit e:edits){
                        check(e.end<=previous,"Overlapping asset reads. Use explicit JamesAssets calls instead.");
                        code.replace(e.start,e.end,e.replacement);previous=e.start;changes++;
                    }
                    Files.writeString(file,code);
                }
            }
        }
        return changes;
    }
}
