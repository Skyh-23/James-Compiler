package james;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.*;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.*;

final class Tools {
    static final boolean WINDOWS = File.separatorChar == '\\';
    static final Path JDK = Path.of(System.getProperty("java.home"));
    static final HexFormat HEX = HexFormat.of();
    static final SecureRandom RANDOM = new SecureRandom();
    static final String VERSION = "1.1.1";
    static final String INDEX = "assets/james/integrity.jci";
    static final String GUARD = "io.james.runtime.JamesProvider";
    static final String ANDROID = "http://schemas.android.com/apk/res/android";
    static final Set<String> SKIP_DIRS = Set.of(".git", ".gradle", ".idea", ".vs", ".vscode", ".kotlin", ".cxx", "build", "bin", "obj", ".james", "node_modules", "releases", "james-out");
    static final Pattern SECRET = Pattern.compile("(?i)(?:.*\\.(?:keystore|p12|pfx|jks|jameskey|key|pem)|\\.env(?:\\..*)?|local\\.properties|james\\.properties)");
    static final Pattern SIG = Pattern.compile("(?i)META-INF/(?:MANIFEST\\.MF|[^/]+\\.(?:SF|RSA|DSA|EC)|SIG-[^/]+)");
    static final Pattern ILLEGAL = Pattern.compile("(^/|\\\\|(?:^|/)\\.{1,2}(?:$|/)|[\\x00-\\x1f]|//|^[A-Za-z]:)");
    static final long LIMIT = 64L * 1024 * 1024;

    private Tools() {}
    static IOException error(String s) { return new IOException(s); }
    static void check(boolean test, String message) throws IOException { if (!test) throw error(message); }
    static String msg(Throwable t) { return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage(); }
    static Path exe(Path dir, String name) { return dir.resolve(name + (WINDOWS ? ".exe" : "")); }
    static Path javaTool(String name) { return exe(JDK.resolve("bin"),name); }
    static Path absolute(String path) { return Path.of(path).toAbsolutePath().normalize(); }
    static Path dir(Path path) throws IOException { return Files.createDirectories(path); }
    static String slash(Path path) { return path.toString().replace('\\','/'); }
    static Path inside(Path root, String relative) throws IOException {
        Path p = root.resolve(relative).normalize();
        check(!Path.of(relative).isAbsolute() && p.startsWith(root) && !p.equals(root), "Path must be inside the project: " + relative);
        return p;
    }
    static Path need(Path path, String help) throws IOException {
        check(Files.isRegularFile(path),help+"  Missing "+path);
        return path;
    }
    static String resource(String name) throws IOException {
        try(InputStream in = Tools.class.getResourceAsStream("/"+name)){
            if(in==null)throw error("Compiler distribution is missing "+name);
            return new String(in.readAllBytes(),StandardCharsets.UTF_8);
        }
    }
    static Path write(Path p, String data) throws IOException {
        dir(p.getParent());
        return Files.writeString(p,data, StandardCharsets.UTF_8);
    }
    static byte[] random(int count) { byte[] v = new byte[count]; RANDOM.nextBytes(v); return v; }
    static MessageDigest sha() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch(NoSuchAlgorithmException e) { throw new AssertionError(e); }
    }
    static String digest(Path p) throws IOException {
        try(InputStream in=Files.newInputStream(p)){return HEX.formatHex(hash(in));}
    }
    static byte[] hash(InputStream in) throws IOException {
        MessageDigest digest=sha();
        try (DigestInputStream input=new DigestInputStream(in,digest)) { input.transferTo(OutputStream.nullOutputStream()); }
        return digest.digest();
    }
    static String fingerprint(String s) throws IOException {
        String normalized=s.strip().replace(":","").toLowerCase(Locale.ROOT);
        check(normalized.matches("[0-9a-f]{64}"), "An access hash must contain 64 SHA-256 hexadecimal digits.");
        return normalized;
    }
    static List<Path> files(Path root,String suffix) throws IOException {
        if(!Files.isDirectory(root))return List.of();
        try(Stream<Path> paths=Files.walk(root)) {
            return paths.filter(Files::isRegularFile).filter(p->p.toString().endsWith(suffix)).sorted().toList();
        }
    }
    static boolean link(Path p) throws IOException {
        return Files.isSymbolicLink(p) || (WINDOWS && Files.readAttributes(p,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS).isOther());
    }
    static void copyTree(Path root,Path dest,boolean project,Path exclude) throws IOException {
        copyTreeExcept(root,dest,project,exclude==null?Set.of():Set.of(exclude));
    }
    static void copyTreeExcept(Path root,Path dest,boolean project,Set<Path> exclude) throws IOException {
        if(!Files.isDirectory(root))return;
        check(!link(root), "Select a regular folder, not a link: "+root);
        Path real=root.toRealPath();
        check(!dest.toAbsolutePath().normalize().startsWith(root.toAbsolutePath().normalize()),"Select a project below the temporary directory.");
        Files.walkFileTree(root,new SimpleFileVisitor<>(){
            @Override public FileVisitResult preVisitDirectory(Path d,BasicFileAttributes a)throws IOException {
                if(!d.equals(root) && ((project && SKIP_DIRS.contains(d.getFileName().toString())) || exclude.contains(d)))return FileVisitResult.SKIP_SUBTREE;
                check(!link(d) && d.toRealPath().startsWith(real),"Linked directory in project: "+d);
                dir(dest.resolve(root.relativize(d)));
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path p,BasicFileAttributes a)throws IOException{
                String n=p.getFileName().toString();
                if(project && (SECRET.matcher(n).matches() || n.endsWith(".apk") || n.endsWith(".aab")))return FileVisitResult.CONTINUE;
                check(a.isRegularFile() && !link(p),"Linked or special file in project: "+p);
                Files.copy(p,dest.resolve(root.relativize(p)));
                return FileVisitResult.CONTINUE;
            }
        });
    }
    /** Only compiler-created temporary trees are removed. Never remove a user project or follow links. */
    static void cleanup(Path p,Consumer<String> log) {
        if(p==null||p.getFileName()==null||!p.getFileName().toString().matches("james-tmp-[0-9]+"))return;
        class Sweep extends SimpleFileVisitor<Path> {
            Exception first;
            void remember(Exception e){if(first==null)first=e;}
            void remove(Path path){
                try{Files.deleteIfExists(path);}catch(IOException|SecurityException e){remember(e);}
            }
            @Override public FileVisitResult preVisitDirectory(Path d,BasicFileAttributes a){
                if(a.isSymbolicLink()||a.isOther()){
                    remember(new IOException("Skipped a linked directory at "+d));
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path f,BasicFileAttributes a){
                remove(f);return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path f,IOException e){
                if(!(e instanceof NoSuchFileException))remember(e);
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path d,IOException e){
                if(e!=null)remember(e);
                remove(d);return FileVisitResult.CONTINUE;
            }
        }
        Sweep attempt=null;
        for(int delay:new int[]{0,60,180,420,900}){
            if(Files.notExists(p,LinkOption.NOFOLLOW_LINKS))return;
            if(delay>0)try{Thread.sleep(delay);}catch(InterruptedException stop){Thread.currentThread().interrupt();break;}
            attempt=new Sweep();
            try{Files.walkFileTree(p,attempt);}catch(IOException|SecurityException e){attempt.remember(e);}
            if(Files.notExists(p,LinkOption.NOFOLLOW_LINKS))return;
        }
        String reason=attempt!=null&&attempt.first!=null?msg(attempt.first):"File still in use";
        log.accept("Cleanup warning only. Temporary files remain in "+p+" ("+reason+")");
    }
    static String javaBytes(byte[] b) {
        StringJoiner j=new StringJoiner(",","new byte[]{","}");
        for(byte value:b)j.add(Byte.toString(value));
        return j.toString();
    }
    static void jar(Path root,Path out) throws IOException {
        try(ZipOutputStream zip=new ZipOutputStream(Files.newOutputStream(out))) {
            for(Path f:files(root,".class")){
                zip.putNextEntry(new ZipEntry(slash(root.relativize(f))));
                Files.copy(f,zip);zip.closeEntry();
            }
        }
    }
    static Path newest(Path folder, String regex) throws IOException {
        if(!Files.isDirectory(folder))return null;
        try(var s=Files.list(folder)){
            return s.filter(Files::isDirectory).filter(p->p.getFileName().toString().matches(regex))
                .max((p,q)->Arrays.compare(numbers(p),numbers(q))).orElse(null);
        }
    }
    private static int[] numbers(Path p){return Arrays.stream(p.getFileName().toString().replace("android-","").split("\\.")).mapToInt(Integer::parseInt).toArray();}
    static Path sdkPath(String explicit){
        if (explicit!=null&&!explicit.isBlank())return absolute(explicit);
        for(String candidate:List.of(System.getenv().getOrDefault("ANDROID_SDK_ROOT",""),System.getenv().getOrDefault("ANDROID_HOME",""),
                "D:/Android/Sdk",System.getenv().getOrDefault("LOCALAPPDATA","")+"/Android/Sdk",System.getProperty("user.home")+"/Android/Sdk",System.getProperty("user.home")+"/Library/Android/sdk")){
            if(!candidate.isBlank() && Files.isDirectory(Path.of(candidate,"build-tools")))return absolute(candidate);
        }
        return absolute(WINDOWS?"D:/Android/Sdk":System.getProperty("user.home")+"/Android/Sdk");
    }
    static Path gradleHome() {
        String chosen=System.getenv("GRADLE_USER_HOME");
        if(chosen!=null&&!chosen.isBlank())return absolute(chosen);
        if(WINDOWS&&Files.isDirectory(TOOL_CACHE.resolve("gradle/caches/modules-2")))return TOOL_CACHE.resolve("gradle");
        return absolute(WINDOWS && Files.isDirectory(Path.of("D:/gradle-cache/wrapper"))?"D:/gradle-cache":System.getProperty("user.home")+"/.gradle");
    }
    static final Path TOOL_CACHE=absolute(System.getenv().getOrDefault("JAMES_TOOLS",WINDOWS?"D:/Android/JamesTools":System.getProperty("user.home")+"/.local/share/james"));
    static String dotnet(){
        String chosen=System.getenv("JAMES_DOTNET");
        if(chosen!=null&&!chosen.isBlank())return chosen;
        Path portable=exe(TOOL_CACHE.resolve("dotnet"),"dotnet");
        return Files.isRegularFile(portable)?portable.toString():"dotnet";
    }
    static void setupDotnet(Runner run){
        run.env.put("DOTNET_GENERATE_ASPNET_CERTIFICATE","false");
        run.env.put("DOTNET_CLI_TELEMETRY_OPTOUT","1");
        run.env.put("DOTNET_NOLOGO","1");
        if(dotnet().equals(exe(TOOL_CACHE.resolve("dotnet"),"dotnet").toString())){
            Path portable=TOOL_CACHE.resolve("dotnet");
            run.env.put("DOTNET_ROOT",portable.toString());
            run.env.put("DOTNET_CLI_HOME",TOOL_CACHE.resolve("dotnet-home").toString());
            run.env.put("NUGET_PACKAGES",TOOL_CACHE.resolve("nuget").toString());
            run.env.put("PATH",portable+File.pathSeparator+System.getenv("PATH"));
        }
    }
    static String safeName(String raw) {
        String name=raw.replaceAll("[^a-zA-Z0-9_.-]+","-").replaceAll("^[.-]+|[.-]+$","");
        if(name.isEmpty())return "App";
        return name.substring(0,Math.min(name.length(),70));
    }
    static String json(String s){
        return "\""+s.replace("\\","\\\\").replace("\"","\\\"").replace("\n","\\n").replace("\r","\\r").replace("\t","\\t")+"\"";
    }

    static final class Runner {
        final Consumer<String> log;
        final Map<String,String> env = new HashMap<>();
        volatile boolean cancelled;
        private volatile Process current;
        Runner(Consumer<String> log){this.log=log;}
        void cancel(){
            cancelled=true;
            Process p=current;
            if(p!=null && p.isAlive()){
                p.descendants().forEach(ProcessHandle::destroy);
                p.destroy();
            }
        }
        void active() throws IOException {check(!cancelled,"Build cancelled.");}
        void say(String s){log.accept(s);}
        String run(Path cwd, Object... args)throws IOException { return exec(cwd,Map.of(),null,true,Arrays.asList(args));}
        String quiet(Path cwd, Object... args)throws IOException { return exec(cwd,Map.of(),null,false,Arrays.asList(args));}
        String exec(Path cwd,Map<String,String> add,char[] stdin,boolean echo,List<?> args)throws IOException {
            active();
            List<String> command=args.stream().map(String::valueOf).toList();
            ProcessBuilder pb=new ProcessBuilder(command).directory(cwd.toFile()).redirectErrorStream(true);
            Map<String,String> e=pb.environment();
            e.remove("JAMES_PASSWORD"); e.remove("JAMES_KEY_PASSWORD");
            e.put("JAVA_HOME",JDK.toString());
            e.put("GRADLE_USER_HOME",gradleHome().toString());
            e.putAll(env); e.putAll(add);
            String tool=Path.of(command.get(0)).getFileName().toString();
            Process p;
            try{p=pb.start();}catch(IOException x){throw error("Cannot launch "+tool+". Check the toolchain and PATH. "+msg(x));}
            current=p;
            StringBuilder text=new StringBuilder();
            try{
                if(cancelled)cancel();
                try(var w=new OutputStreamWriter(p.getOutputStream(), StandardCharsets.UTF_8)){
                    if(stdin!=null){w.write(stdin);w.write('\n');}
                }
                try(BufferedReader reader=p.inputReader(StandardCharsets.UTF_8)){
                    String line;
                    while((line=reader.readLine())!=null){
                        if (text.length()>500000) text.delete(0,250000);
                        text.append(line).append('\n');
                        if(echo && !line.isBlank())say(line);
                    }
                }
                int code=p.waitFor();
                active();
                if(code!=0){
                    String last=text.substring(Math.max(0,text.length()-3000)).strip();
                    throw error(tool+" exited with code "+code+(last.isEmpty()?"":".\n"+last));
                }
                return text.toString();
            }catch(InterruptedException x){ Thread.currentThread().interrupt();throw error("Build interrupted."); }
            finally{current=null;if(p.isAlive())p.destroy();}
        }
    }

    static final class Sdk {
        final Path root,bt,platform,jar;
        final int api;
        Sdk(Path root,int requested,String buildTools) throws IOException {
            this.root=root;
            check(Files.isDirectory(root.resolve("build-tools")),"Choose an Android SDK with Build Tools installed. Checked "+root);
            Path tools=root.resolve("build-tools");
            Path chosen=buildTools.isBlank()?(Files.exists(tools.resolve("35.0.0"))?tools.resolve("35.0.0"):newest(tools,"\\d+(?:\\.\\d+)*")):inside(tools,buildTools);
            check(chosen!=null,"Install Android Build Tools 35 or later.");
            bt=chosen;
            Path platforms=root.resolve("platforms");
            platform=requested>0?platforms.resolve("android-"+requested):Files.isRegularFile(platforms.resolve("android-35/android.jar"))?platforms.resolve("android-35"):newest(platforms,"android-\\d+");
            check(platform!=null,"Install Android SDK Platform 35 or later.");
            api=Integer.parseInt(platform.getFileName().toString().substring(8));
            jar=need(platform.resolve("android.jar"),"Install Android SDK Platform "+api+".");
            need(exe(bt,"aapt2"),"Missing AAPT2.");
            need(exe(bt,"zipalign"),"Missing zipalign.");
            need(bt.resolve("lib/apksigner.jar"),"Missing apksigner.");
            need(javaTool("javac"),"Launch James with a full JDK 17 or newer.");
        }
        void configure(Runner runner) {
            runner.env.put("ANDROID_HOME",root.toString());runner.env.put("ANDROID_SDK_ROOT",root.toString());
        }
        Path tool(String name){return exe(bt,name);}
    }
}
