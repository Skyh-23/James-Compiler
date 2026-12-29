package james;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static james.Tools.*;

final class Project {
    enum Kind { SDK, GRADLE, DOTNET }
    final Path root,module,main,csproj;
    final Kind kind;
    final String name;
    final Properties props=new Properties();
    final String gradleModule;
    final boolean allAssets;
    final int interval;

    Project(Path project,String selected,boolean forceProtect)throws IOException{
        check(Files.isDirectory(project),"Select the source project folder, not an APK.");
        root=project.toRealPath();
        Path config=root.resolve("james.properties");
        if(Files.isRegularFile(config))try(Reader r=Files.newBufferedReader(config)){props.load(r);}
        name=safeName(get("name",root.getFileName().toString()));
        String mod=get("module",Files.isDirectory(root.resolve("app/src/main"))?"app":".");
        module=mod.equals(".")?root:inside(root,mod);
        gradleModule=mod.equals(".")?"":":"+slash(root.relativize(module)).replace('/',':');
        check(gradleModule.matches("(:[a-zA-Z0-9_.-]+)*"),"Use a standard Android Gradle module name.");
        main=module.resolve("src/main");
        String cs=get("csproj","");
        if(cs.isBlank()){
            try(var files=Files.list(root)){
                var projects=files.filter(p->p.getFileName().toString().endsWith(".csproj")).toList();
                if(projects.size()>1)throw error("Select the C# project with csproj=path/to/App.csproj in james.properties.");
                csproj=projects.isEmpty()?null:projects.get(0);
            }
        }else csproj=inside(root,cs);
        String backend=selected==null||selected.isBlank()||selected.equalsIgnoreCase("auto")?get("backend","auto"):selected;
        if(backend.equalsIgnoreCase("auto")){
            if(csproj!=null)kind=Kind.DOTNET;
            else if(Files.exists(root.resolve("settings.gradle"))||Files.exists(root.resolve("settings.gradle.kts"))||
                Files.exists(module.resolve("build.gradle"))||Files.exists(module.resolve("build.gradle.kts")))kind=Kind.GRADLE;
            else kind=Kind.SDK;
        }else{
            try{kind=Kind.valueOf(backend.toUpperCase(Locale.ROOT));}
            catch(IllegalArgumentException e){throw error("Backend must be auto, sdk, gradle or dotnet.");}
        }
        if(kind==Kind.DOTNET)check(csproj!=null&&Files.isRegularFile(csproj),"Select a .NET Android project or configure csproj in james.properties.");
        else need(main.resolve("AndroidManifest.xml"),"Choose an Android source root with app/src/main or src/main.");
        String mode=get("assets","managed");
        check(mode.equals("managed")||mode.equals("all"),"Set assets=managed or assets=all.");
        allAssets=forceProtect||mode.equals("all");
        if(allAssets)check(kind!=Kind.DOTNET,"For C# projects, put files in jamesAssets and use JamesRuntime.ReadAsset.");
        interval=number("checkSeconds",60,15,3600);
    }
    String get(String key,String fallback){return props.getProperty(key,fallback).trim();}
    int number(String key,int fallback,int min,int max)throws IOException {
        String val=get(key,""+fallback);
        try{int i=Integer.parseInt(val);if(i>=min&&i<=max)return i;}catch(NumberFormatException ignored){}
        throw error(key+" must be between "+min+" and "+max+".");
    }
    Path managed(){return kind==Kind.DOTNET?csproj.getParent().resolve("jamesAssets"):main.resolve("jamesAssets");}
    Path rules(){return kind==Kind.DOTNET?csproj.getParent().resolve("jamesRules"):main.resolve("jamesRules");}
    Path assets(){return kind==Kind.DOTNET?csproj.getParent().resolve("Assets"):main.resolve("assets");}
    String describe()throws IOException{
        return switch(kind){
            case SDK->"Android SDK  /  Java"+(Files.isRegularFile(main.resolve("cpp/CMakeLists.txt"))?" + C/C++":"");
            case GRADLE->"Gradle  /  "+(files(main,".kt").isEmpty()?"Android":"Kotlin")+(Files.isRegularFile(main.resolve("cpp/CMakeLists.txt"))?" + NDK":"");
            case DOTNET->".NET Android  /  C#";
        };
    }
    String access(String explicit)throws IOException {
        String stored=get("accessHash","");
        if(!stored.isBlank() && !explicit.isBlank())check(fingerprint(stored).equals(fingerprint(explicit)),
            "This project's james.properties requires the signing profile with access hash beginning "+fingerprint(stored).substring(0,16)+". Check the selected key and access hash.");
        String chosen=explicit.isBlank()?stored:explicit;
        check(!chosen.isBlank(),"Enter the access hash from key generation or set accessHash in james.properties.");
        return fingerprint(chosen);
    }
}
