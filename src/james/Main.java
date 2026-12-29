package james;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import io.james.runtime.JmsProgram;
import static james.Tools.*;

public final class Main {
    private static final String HELP="""
        James Compiler 1.1   |   Android release compiler and game-rule VM

          james                                 Open the desktop application
          james gui PROJECT [--out DIR]         Open a project and preselect its output folder
          james doctor [--sdk SDK]              Check the compiler toolchain
          james new DIR --template TYPE         Create a starter project
          james keygen KEY.p12                  Generate a password, signing key and access hash
          james import-key OLD NEW --alias ALIAS  Copy an existing Android signer into a new profile
          james info KEY.p12                    Show public fingerprints after unlocking
          james content-key FILE                Create a 32-byte external asset key
          james inspect PROJECT                 Inspect source layout and asset counts
          james build PROJECT --key KEY.p12 --access HASH [options]
          james verify RELEASE.apk --access HASH [--sdk SDK]
          james jms compile SOURCE.jrule [OUTPUT.jms]
          james jms info MODULE.jms
          james jms run MODULE.jms RULE [INTEGER ...]
          james jms contents RELEASE.apk          List Android and game-rule code entries

        Templates     jms, java, native, kotlin, compose, dotnet
        Build options --backend auto|sdk|gradle|dotnet  --sdk SDK  --out DIR  --offline
                      --all-assets  --require-assets  --content-key FILE  --alias ALIAS
        By default the build reads james.properties and writes a new james-out subfolder.
        Keep the signing key and content keys outside the source tree. Never pass passwords
        as command arguments. For automation --password-stdin reads a single line from stdin.
        In keygen mode this option supplies your own password of at least 16 characters.
        """;
    private static final Set<String> FLAGS=Set.of("offline","all-assets","require-assets","password-stdin");
    private static final Set<String> VALUES=Set.of("template","key","access","alias","content-key","out","sdk","backend");
    private final Map<String,String> options=new HashMap<>();
    private final List<String> args=new ArrayList<>();
    private final Runner run=new Runner(System.out::println);
    private String value(String key){return options.getOrDefault(key,"");}
    private String required(String key)throws IOException{check(!value(key).isBlank(),"Missing --"+key);return value(key);}
    private Path path(String key){return value(key).isBlank()?null:absolute(value(key));}
    private boolean flag(String key){return options.containsKey(key);}
    private Path argument(int i)throws IOException{check(args.size()>i,"Missing file or folder argument. Run james help.");return absolute(args.get(i));}
    private void validate(int expected,String...allowed)throws IOException{
        check(args.size()==expected,"Incorrect arguments for "+args.get(0)+". Run james help.");
        Set<String> valid=Set.of(allowed);
        for(String arg:options.keySet())check(valid.contains(arg),"--"+arg+" cannot be used for "+args.get(0));
    }
    private void parse(String[] input)throws IOException{
        for(int i=0;i<input.length;i++){
            String s=input[i];
            if(!s.startsWith("--")){args.add(s);continue;}
            String k=s.substring(2);
            check(!options.containsKey(k),"Repeated option --"+k);
            if(FLAGS.contains(k))options.put(k,"true");
            else if(VALUES.contains(k)&&i+1<input.length)options.put(k,input[++i]);
            else throw error("Unknown or incomplete option. Run james help for supported arguments.");
        }
        check(!args.isEmpty(),"Specify a command. Run james help.");
    }
    private char[] password(String prompt)throws IOException{
        if(flag("password-stdin")){
            char[] data=new char[1024];int n=0;
            Reader reader=new InputStreamReader(System.in,StandardCharsets.UTF_8);
            try{
                for(int c;(c=reader.read())!=-1 && c!='\n';){
                    if(c=='\r')continue;
                    check(n<data.length,"Password too long.");data[n++]=(char)c;
                }
                check(n>0,"No password was supplied on stdin.");
                return Arrays.copyOf(data,n);
            }finally{Arrays.fill(data,'\0');}
        }
        Console console=System.console();
        check(console!=null,"Open a terminal for a hidden prompt or use --password-stdin with a secure secret source.");
        char[] result=console.readPassword("%s",prompt);
        check(result!=null && result.length>0,"Password required.");
        return result;
    }
    static void printIdentity(Identity id)throws Exception{
        System.out.println("Profile         "+id.file());
        System.out.println("Access hash     "+id.hash());
        System.out.println("Android SHA256  "+id.certificateHash());
        System.out.println("ML-DSA SHA256   "+HEX.formatHex(sha().digest(id.pqPublic())));
    }
    private void keygen(boolean importing)throws Exception{
        if(importing)validate(3,"alias");else validate(2,"password-stdin");
        boolean generated=!flag("password-stdin");
        if(generated)check(System.console()!=null,"Use a terminal for one-time password display. For keygen automation supply --password-stdin.");
        char[] pass=generated?Identity.generatePassword():password("New password: ");
        char[] old=null;
        try{
            Identity id;
            if(importing){
                old=password("Existing keystore password: ");
                id=Identity.importKey(argument(1),required("alias"),old,argument(2),pass,run);
            }else id=Identity.create(argument(1),pass,run);
            printIdentity(id);
            if(generated){
                Console c=System.console();
                c.writer().print("One-time password  ");c.writer().println(pass);c.flush();
            }
            System.out.println("Back up the profile and store its password separately. Keep the access hash with your project.");
        }finally{Arrays.fill(pass,'\0');if(old!=null)Arrays.fill(old,'\0');}
    }
    private void jms()throws Exception{
        check(args.size()>=3 && options.isEmpty(),"Use james jms compile, info, run or contents. See james help.");
        Path input=argument(2);
        switch(args.get(1)){
            case "compile" -> {
                check((args.size()==3||args.size()==4)&&input.getFileName().toString().endsWith(".jrule"),"Use james jms compile SOURCE.jrule [OUTPUT.jms].");
                Path output=args.size()==4?argument(3):input.resolveSibling(input.getFileName().toString().replaceFirst("\\.jrule$",".jms"));
                check(output.toString().endsWith(".jms"),"Use the .jms extension for a game module.");
                RuleCompiler.Result result=RuleCompiler.compile(RuleCompiler.readSource(input));
                check(!Files.exists(output),"Choose a new output path. A file already exists at "+output);
                dir(output.getParent());Files.write(output,result.module(),StandardOpenOption.CREATE_NEW);
                System.out.println("Compiled "+output+"  /  "+result.module().length+" bytes");
                System.out.print(RuleCompiler.summary(result.program()));
            }
            case "info" -> {
                validate(3);JmsProgram program=JmsProgram.read(RuleCompiler.readModule(input));
                System.out.print(RuleCompiler.summary(program));
                System.out.println("SHA-256  "+digest(input));
            }
            case "run" -> {
                check(args.size()>=4 && args.size()<=4+JmsProgram.MAX_ARGS,"Use james jms run MODULE.jms RULE [INTEGER ...].");
                JmsProgram program=JmsProgram.read(RuleCompiler.readModule(input));
                long[] values=new long[args.size()-4];
                for(int i=0;i<values.length;i++)values[i]=Long.parseLong(args.get(i+4));
                System.out.println(program.run(args.get(3),values));
            }
            case "contents" -> {
                validate(3);
                System.out.println("APK contents only. Use verify with a trusted access hash for authentication.");
                try(var archive=new java.util.zip.ZipFile(input.toFile())){
                    for(var file:Collections.list(archive.entries())){
                        String name=file.getName();
                        if(name.equals("AndroidManifest.xml")||name.endsWith(".dex")||name.endsWith(".so")||name.endsWith(".jms")||name.endsWith(".jrule")||name.equals(INDEX)){
                            System.out.println(name.replaceAll("[\\p{Cntrl}]","?")+"  /  "+file.getSize()+" bytes");
                        }
                    }
                }
            }
            default -> throw error("Unknown JMS command. See james help.");
        }
    }
    private void execute(String[] line)throws Exception {
        parse(line);
        switch(args.get(0)){
            case "help","-h" -> System.out.print(HELP);
            case "version" -> System.out.println("James Compiler "+VERSION);
            case "gui" -> {
                validate(2,"out");
                Studio.launch(argument(1),path("out"));
            }
            case "jms" -> jms();
            case "new" -> {
                validate(2,"template");
                Blueprints.create(argument(1),flag("template")?value("template"):"java");
                System.out.println("Created "+argument(1));
            }
            case "doctor" -> {
                validate(1,"sdk");
                System.out.println(doctor(sdkPath(value("sdk"))));
            }
            case "keygen" -> keygen(false);
            case "import-key" -> keygen(true);
            case "info" -> {
                validate(2,"alias","password-stdin");
                char[] pass=password("Profile password: ");
                try{printIdentity(Identity.unlock(argument(1),pass,value("alias"),""));}
                finally{Arrays.fill(pass,'\0');}
            }
            case "content-key" -> {
                validate(2);
                Path dest=argument(1);dir(dest.getParent());
                byte[] b=random(32);
                try{Files.write(dest,b,StandardOpenOption.CREATE_NEW);}finally{Arrays.fill(b,(byte)0);}
                System.out.println("Created a raw content key. Keep it off the device and out of your APK.");
            }
            case "inspect" -> {
                validate(2,"backend","all-assets");
                Project p=new Project(argument(1),value("backend"),flag("all-assets"));
                System.out.println(p.name+"  /  "+p.describe());
                System.out.println("Game rule sources and precompiled modules  /  "+(files(p.rules(),".jrule").size()+files(p.rules(),".jms").size()));
                System.out.printf(Locale.ROOT,"Protected assets: %d   Ordinary assets: %d   All-assets mode: %s%n",
                    files(p.managed(),"").size(),files(p.assets(),"").size(),p.allAssets);
            }
            case "build" -> {
                validate(2,"key","access","alias","sdk","out","backend","offline","all-assets","require-assets","content-key","password-stdin");
                Engine.Request request=new Engine.Request(argument(1),absolute(required("key")),value("access"),value("alias"),sdkPath(value("sdk")),path("out"),
                    value("backend"),flag("all-assets"),flag("offline"),path("content-key"),flag("require-assets"));
                char[] pass=password("Build password: ");
                try{
                    Engine.Result result=new Engine(request,run).build(pass);
                    System.out.println("APK  "+result.apk());
                    System.out.println("SHA-256  "+result.details().sha256());
                }finally{Arrays.fill(pass,'\0');}
            }
            case "verify" -> {
                validate(2,"access","sdk");
                var check=new Sealer(new Sdk(sdkPath(value("sdk")),0,""),run).verify(argument(1),required("access"));
                System.out.println("Verified  "+check.packageName()+"  /  Android v2 + v3  /  ML-DSA-65  /  "+check.entries()+" files  /  "+check.assets()+" vault assets  /  "+check.modules()+" JMS modules  /  "+check.rules()+" rules");
                System.out.println("SHA-256  "+check.sha256());
            }
            default -> throw error("Unknown command. Run james help.");
        }
    }
    static String doctor(Path sdk)throws IOException {
        Sdk s=new Sdk(sdk,0,"");
        StringBuilder out=new StringBuilder("James Compiler "+VERSION+"\n");
        out.append("Java ").append(Runtime.version()).append("  /  ").append(JDK).append('\n');
        out.append("SDK ").append(s.api).append("  /  ").append(s.root).append('\n');
        out.append("Build Tools  /  ").append(s.bt.getFileName()).append('\n');
        out.append("NDK  /  ").append(Objects.toString(newest(s.root.resolve("ndk"),"\\d+(?:\\.\\d+)*"),"optional, missing")).append('\n');
        out.append("CMake  /  ").append(Objects.toString(newest(s.root.resolve("cmake"),"\\d+(?:\\.\\d+)*"),"optional, missing")).append('\n');
        out.append("Gradle cache  /  ").append(gradleHome()).append('\n');
        try{
            Runner tools=new Runner(x->{});setupDotnet(tools);
            String sdks=tools.quiet(JDK,dotnet(),"--list-sdks").strip();
            out.append(".NET SDK  /  ").append(sdks.isEmpty()?"install the SDK and Android workload for C#":sdks);
            if(!sdks.isEmpty()){
                String workloads=tools.quiet(JDK,dotnet(),"workload","list");
                out.append("\n.NET Android  /  ").append(workloads.matches("(?s).*\\bandroid\\s+\\d.*")?"installed":"check workload availability");
            }
        }catch(IOException missing){out.append(".NET SDK  /  install the SDK and Android workload for C#");}
        return out.toString();
    }
    public static void main(String[] args){
        try{
            if(args.length==0||args.length==1&&args[0].equals("gui")){Studio.launch();return;}
            if(args.length==1 && args[0].equals("--help")){System.out.print(HELP);return;}
            new Main().execute(args);
        }catch(Exception ex){
            System.err.println("James Compiler  /  "+msg(ex));System.exit(1);
        }
    }
}
