package james;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.*;
import static james.Tools.*;

final class Adapters {
    final Engine e;
    final Project p;
    final Runner run;
    Adapters(Engine engine){e=engine;p=e.project;run=e.run;}

    private Path gradleDistribution(String version)throws IOException{
        String explicit=System.getenv().getOrDefault("JAMES_GRADLE_HOME",System.getenv().getOrDefault("GRADLE_HOME",""));
        if(!explicit.isBlank()){
            Path path=Path.of(explicit);
            if(Files.exists(path.resolve("lib/gradle-launcher-"+version+".jar")))return path;
        }
        for(Path home:List.of(gradleHome(),Path.of("D:/gradle-cache"),Path.of(System.getProperty("user.home"),".gradle"))){
            for(String flavor:List.of("bin","all")){
                Path folder=home.resolve("wrapper/dists/gradle-"+version+"-"+flavor);
                if(!Files.isDirectory(folder))continue;
                try(var stream=Files.list(folder)){
                    for(Path hash:stream.toList()){
                        Path dist=hash.resolve("gradle-"+version);
                        if(Files.isRegularFile(dist.resolve("lib/gradle-launcher-"+version+".jar")))return dist;
                    }
                }
            }
        }
        return null;
    }
    private void redirectAssets(Path script,boolean kts)throws Exception{
        Path transform=e.module.resolve("james-asset-reads.jar");
        try(InputStream in=getClass().getResourceAsStream("/asset-reads.jar")){
            check(in!=null,"Distribution is missing the Gradle asset reader.");
            Files.copy(in,transform);
        }
        String text=Files.readString(script);
        String setup="buildscript { dependencies { classpath(files(\"james-asset-reads.jar\")) } }\n";
        Matcher block=Pattern.compile("(?m)^[ \\t]*(?:plugins|buildscript)[ \\t]*\\{").matcher(text);
        check(block.find(),"Automatic Gradle asset reads require a plugins or buildscript block in the app module.");
        int start=block.start();
        String register=kts?"""
            androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
                variant.instrumentation.transformClassesWith(
                    io.james.build.AssetReads::class.java, com.android.build.api.instrumentation.InstrumentationScope.PROJECT
                ) { }
            }
            """:"""
            androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
                variant.instrumentation.transformClassesWith(io.james.build.AssetReads.class,
                    com.android.build.api.instrumentation.InstrumentationScope.PROJECT) { }
            }
            """;
        write(script,text.substring(0,start)+setup+text.substring(start)+"\n"+register);
        run.say("Gradle  /  protecting app-module Java and Kotlin AssetManager reads");
    }
    Path gradle()throws Exception{
        String build=Files.exists(e.module.resolve("build.gradle.kts"))?"build.gradle.kts":"build.gradle";
        Path script=need(e.module.resolve(build),"Missing application module Gradle build script.");
        if(p.allAssets&&!files(p.assets(),"").isEmpty())redirectAssets(script,build.endsWith(".kts"));
        Path support=e.module.resolve("james-release.gradle");
        check(!Files.exists(support) && !Files.exists(e.module.resolve("james-verify.jar")) && !Files.exists(e.module.resolve("james-runtime.pro")),"Reserved James Gradle filenames in module.");
        Files.copy(e.pqJar,e.module.resolve("james-verify.jar"));
        boolean nativeProject=Files.isDirectory(e.main.resolve("cpp")) || Files.isDirectory(e.main.resolve("jniLibs"));
        write(e.module.resolve("james-runtime.pro"),resource("james.pro")+(nativeProject?"\n"+resource("jni.pro"):""));
        if(nativeProject&&!Files.exists(e.main.resolve("cpp/james_runtime.h")))write(e.main.resolve("cpp/james_runtime.h"),resource("james_runtime.h"));
        write(support,"""
            android {
                buildTypes {
                    release {
                        debuggable false
                        minifyEnabled true
                        signingConfig null
                        proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'james-runtime.pro'
                    }
                }
            }
            dependencies { implementation files('james-verify.jar') }
            """);
        Files.writeString(script,build.endsWith(".kts")?"\napply(from = \"james-release.gradle\")\n":"\napply from: 'james-release.gradle'\n",StandardOpenOption.APPEND);
        Path props=e.copy.resolve("gradle/wrapper/gradle-wrapper.properties"),wrapper=e.copy.resolve("gradle/wrapper/gradle-wrapper.jar");
        String version=p.get("gradleVersion","8.9");
        if(Files.isRegularFile(props)){
            Matcher m=Pattern.compile("gradle-([0-9.]+)-(bin|all)\\.zip").matcher(Files.readString(props));
            if(m.find())version=m.group(1);
        }
        check(version.matches("[0-9]+(\\.[0-9]+)+"),"Invalid Gradle version.");
        Path dist=gradleDistribution(version);
        String variant=p.get("variant","Release");
        check(variant.matches("[A-Za-z0-9]*Release"),"Choose a release variant such as DemoRelease.");
        List<Object> args=new ArrayList<>(List.of(javaTool("java"),"-Dfile.encoding=UTF-8","-Xmx256m","-cp"));
        if(dist!=null)args.addAll(List.of(dist.resolve("lib/gradle-launcher-"+version+".jar"),"org.gradle.launcher.GradleMain"));
        else{
            check(Files.isRegularFile(wrapper),"Gradle "+version+" was not found. Set JAMES_GRADLE_HOME or include the Gradle wrapper.");
            check(!e.options.offline(),"Offline mode needs a local Gradle "+version+" distribution. Set JAMES_GRADLE_HOME.");
            args.addAll(List.of(wrapper,"org.gradle.wrapper.GradleWrapperMain"));
        }
        args.addAll(List.of("--no-daemon","--console=plain","--max-workers=3","--no-configuration-cache","-Dorg.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8","-Pkotlin.compiler.execution.strategy=in-process"));
        if(e.options.offline())args.add("--offline");
        args.add(p.gradleModule+":assemble"+variant);
        run.say("Gradle "+version+"  /  "+variant+"  /  R8 optimization");
        run.exec(e.copy,Map.of(),null,true,args);
        List<Path> builds=files(e.module.resolve("build/outputs/apk"),".apk").stream().filter(a->!a.toString().contains("androidTest")).toList();
        check(builds.size()==1,"Choose one standalone Gradle release APK. Turn off ABI splits or select a release flavor. Found "+builds.size()+".");
        List<Path> maps=files(e.module.resolve("build/outputs/mapping"),"mapping.txt");
        check(maps.size()==1,"Gradle did not produce a unique R8 mapping. Check release minification.");
        e.mapping=maps.get(0);
        return builds.get(0);
    }

    Path dotnet()throws Exception{
        Path cs=e.copy.resolve(p.root.relativize(p.csproj)),base=cs.getParent();
        String projectXml=Files.readString(cs);
        String fw=p.get("framework","");
        if(fw.isBlank()){
            Matcher matcher=Pattern.compile("net\\d+\\.\\d+-android(?:\\d+\\.\\d+)?").matcher(projectXml);
            check(matcher.find(),"Set framework=net10.0-android in james.properties.");
            fw=matcher.group();
        }
        check(fw.matches("net\\d+\\.\\d+-android(?:\\d+\\.\\d+)?"),"A .NET Android target framework is required.");
        String configured=p.get("androidManifest","");
        Path mf;
        if(!configured.isBlank())mf=inside(base,configured);
        else if(Files.exists(base.resolve("Platforms/Android/AndroidManifest.xml")))mf=base.resolve("Platforms/Android/AndroidManifest.xml");
        else mf=base.resolve("Properties/AndroidManifest.xml");
        if(!Files.exists(mf))write(mf,"<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\"><application/></manifest>");
        Manifests.inject(mf,p.kind,e.sdk.api);
        Path classes=dir(e.tmp.resolve("runtime-classes"));
        JavaCompilerStep.isolated(files(e.tmp.resolve("runtime-java"),".java"),List.of(e.sdk.jar,e.pqJar),classes,run,null,false);
        Path extra=dir(base.resolve("JamesGenerated"));
        jar(classes,extra.resolve("runtime.jar"));
        Files.copy(e.pqJar,extra.resolve("pqc.jar"));
        write(extra.resolve("JamesRuntime.cs"),resource("JamesRuntime.cs"));
        StringBuilder additions=new StringBuilder("""
            <PropertyGroup>
              <AndroidManifest>%s</AndroidManifest>
              <AndroidPackageFormats>apk</AndroidPackageFormats>
              <AndroidKeyStore>false</AndroidKeyStore>
              <AndroidCreatePackagePerAbi>false</AndroidCreatePackagePerAbi>
              <AndroidUseSharedRuntime>false</AndroidUseSharedRuntime>
              <DebugSymbols>false</DebugSymbols>
              <DebugType>none</DebugType>
            </PropertyGroup>
            <ItemGroup>
              <AndroidLibrary Remove="JamesGenerated/*.jar" />
              <AndroidLibrary Include="JamesGenerated/runtime.jar" Bind="false" />
              <AndroidLibrary Include="JamesGenerated/pqc.jar" Bind="false" />
              <Compile Remove="JamesGenerated/JamesRuntime.cs" />
              <Compile Include="JamesGenerated/JamesRuntime.cs" />
            """.formatted(xml(slash(base.relativize(mf)))));
        Path assets=e.tmp.resolve("james-dotnet-assets");
        for(Path a:files(assets,"")){
            check(a.toString().endsWith(".jcv")||a.toString().endsWith(".jms"),"Unexpected James generated file.");
            String name=slash(assets.relativize(a));
            Path copy=extra.resolve(name);
            dir(copy.getParent());Files.copy(a,copy);
            additions.append("<AndroidAsset Include=\"JamesGenerated/").append(name).append("\" LogicalName=\"").append(name).append("\" />\n");
        }
        additions.append("</ItemGroup>\n");
        int end=projectXml.lastIndexOf("</Project>");
        check(end>=0,"Expected an SDK-style .csproj with a closing Project tag.");
        write(cs,projectXml.substring(0,end)+additions+projectXml.substring(end));
        String dotnet=Tools.dotnet();
        setupDotnet(run);
        check(!run.quiet(base,dotnet,"--list-sdks").isBlank(),"Install a .NET SDK and the Android workload, or select an SDK with JAMES_DOTNET.");
        run.say(".NET Android  /  "+fw+"  /  Release");
        List<Object> args=new ArrayList<>(List.of(dotnet,"publish",cs,"-c","Release","-f",fw,"--nologo","-v:minimal","-p:AndroidSdkDirectory="+e.sdk.root,
            "-p:JavaSdkDirectory="+JDK,"-p:AndroidPackageFormats=apk","-p:AndroidKeyStore=false",
            "-p:UseDefaultPublishRuntimeIdentifier=false","-p:UseSharedCompilation=false"));
        if(e.options.offline()){
            Path empty=dir(e.tmp.resolve("offline-nuget"));
            args.add("-p:RestoreSources="+empty);
        }
        run.exec(base,Map.of(),null,true,args);
        List<Path> apks=files(base.resolve("bin/Release"),".apk");
        for(Path f:apks)run.say(".NET output  /  "+base.relativize(f));
        List<Path> unsigned=apks.stream().filter(a->!a.getFileName().toString().toLowerCase(Locale.ROOT).endsWith("-signed.apk")).toList();
        if(unsigned.size()==1)return unsigned.get(0);
        String targetFramework=fw;
        List<Path> primary=unsigned.stream().filter(a->a.getParent().getFileName().toString().equals(targetFramework)).toList();
        if(primary.size()==1)return primary.get(0);
        List<Path> published=apks.stream().filter(a->a.getParent().getFileName().toString().equals("publish")).toList();
        check(published.size()==1,".NET Android did not produce one standalone release APK.");
        return published.get(0);
    }
    static String xml(String s){return s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;");}
}
