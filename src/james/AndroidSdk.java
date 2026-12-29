package james;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static james.Tools.*;

final class AndroidSdk {
    final Engine e;final Path main,stage;final Sdk sdk;final Runner run;
    AndroidSdk(Engine engine){e=engine;main=e.main;stage=e.tmp;sdk=e.sdk;run=e.run;}
    Path compile()throws Exception{
        Path linked=stage.resolve("resources.apk"), generated=dir(stage.resolve("generated"));
        Path keep=stage.resolve("aapt.pro"),res=stage.resolve("resources.zip");
        run.say("Linking the Android manifest, resources and assets");
        List<Object> link=new ArrayList<>(List.of(sdk.tool("aapt2"),"link","-o",linked,"-I",sdk.jar,"--manifest",main.resolve("AndroidManifest.xml"),
            "--java",generated,"--proguard",keep,"-A",main.resolve("assets"),"-0","ogg","-0","webp","-0","jcv","-0","mp3","-0","mp4","-0","wav"));
        if(!files(main.resolve("res"),"").isEmpty()){
            run.run(stage,sdk.tool("aapt2"),"compile","--dir",main.resolve("res"),"-o",res);
            link.add(res);
        }
        run.exec(stage,Map.of(),null,true,link);
        Path libs=e.module.resolve("libs");
        check(files(libs,".aar").isEmpty(),"Use Gradle for AARs and AndroidX dependencies.");
        List<Path> jars=new ArrayList<>(files(libs,".jar"));jars.add(e.pqJar);
        List<Path> cp=new ArrayList<>(jars);cp.add(sdk.jar);
        Path javaDir=main.resolve("java");
        List<Path> sources=new ArrayList<>(files(javaDir,".java"));sources.addAll(files(generated,".java"));
        Path classes=dir(stage.resolve("classes"));
        if(e.project.allAssets){
            int n=JavaCompilerStep.rewrite(sources,cp,classes,javaDir,run);
            run.say("Recompiled "+n+" Java AssetManager call sites for authenticated reads");
            check(n>0||files(e.project.assets(),"").isEmpty(),"No supported Java AssetManager reads found. Move protected files to jamesAssets and read them with JamesAssets.");
        }
        run.say("Compiling "+sources.size()+" Java source files");
        JavaCompilerStep.compile(sources,cp,classes,run);
        Path classJar=stage.resolve("program.jar");jar(classes,classJar);
        Path nativeDir=dir(stage.resolve("native"));
        if(Files.isDirectory(main.resolve("jniLibs")))copyTree(main.resolve("jniLibs"),nativeDir,false,null);
        Path cmake=main.resolve("cpp/CMakeLists.txt");
        if(Files.exists(cmake))compileNative(cmake.getParent(),nativeDir);
        else check(files(main.resolve("cpp"),"").isEmpty(),"Add src/main/cpp/CMakeLists.txt to compile the C/C++ sources.");
        Path dex=dir(stage.resolve("dex"));
        Path rules=write(stage.resolve("james.pro"),resource("james.pro")+(files(nativeDir,".so").isEmpty()?"":"\n"+resource("jni.pro")));
        e.mapping=stage.resolve("mapping.txt");
        List<Object> r8=new ArrayList<>(List.of(javaTool("java"),"-Xmx1536m","-cp",sdk.bt.resolve("lib/d8.jar"),"com.android.tools.r8.R8","--release",
            "--min-api",e.minApi,"--lib",sdk.jar,"--pg-conf",rules,"--pg-conf",keep,"--pg-map-output",e.mapping,"--output",dex,"--no-data-resources",
            "--map-diagnostics:UnusedProguardKeepRuleDiagnostic","info","none"));
        for(Path user:List.of(e.project.module.resolve("proguard-rules.pro"),e.project.root.resolve("james-rules.pro")))if(Files.isRegularFile(user)){
            r8.add("--pg-conf");r8.add(user);
        }
        r8.add(classJar);r8.addAll(jars);
        run.say("R8  /  shrinking, optimizing and renaming Java bytecode");
        run.exec(stage,Map.of(),null,true,r8);
        Path raw=stage.resolve("unsigned.apk");
        try(ZipFile base=new ZipFile(linked.toFile());
            ZipOutputStream zip=new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(raw)))){
            Enumeration<? extends ZipEntry> entries=base.entries();
            while(entries.hasMoreElements()){
                ZipEntry item=entries.nextElement();
                if(item.isDirectory())continue;
                // Windows AAPT2 can use native separators under -A. Android's AssetManager expects '/'.
                ZipEntry clone=new ZipEntry(item.getName().replace('\\','/'));
                if(item.getMethod()==ZipEntry.STORED){clone.setMethod(ZipEntry.STORED);clone.setSize(item.getSize());clone.setCrc(item.getCrc());}
                zip.putNextEntry(clone);
                try(InputStream in=base.getInputStream(item)){in.transferTo(zip);}
                zip.closeEntry();
            }
            for(Path f:files(dex,".dex"))append(zip,f,f.getFileName().toString());
            for(Path f:files(nativeDir,".so")){
                String name=slash(nativeDir.relativize(f));
                check(name.matches("(arm64-v8a|armeabi-v7a|x86|x86_64)/lib[^/]+\\.so"),"Invalid native library path: "+name);
                append(zip,f,"lib/"+name);
            }
        }
        return raw;
    }
    private static void append(ZipOutputStream zip,Path file,String name)throws IOException{
        zip.putNextEntry(new ZipEntry(name));Files.copy(file,zip);zip.closeEntry();
    }
    private void compileNative(Path source,Path destination)throws Exception{
        Path header=source.resolve("james_runtime.h");
        check(!Files.exists(header),"james_runtime.h is generated by the compiler. Remove the duplicate header.");
        write(header,resource("james_runtime.h"));
        String requested=e.project.get("ndk","");
        Path ndk=requested.isEmpty()?newest(sdk.root.resolve("ndk"),"\\d+(?:\\.\\d+)*"):inside(sdk.root.resolve("ndk"),requested);
        Path cmake=newest(sdk.root.resolve("cmake"),"\\d+(?:\\.\\d+)*");
        check(ndk!=null&&cmake!=null,"Install Android NDK r28 or newer and Android SDK CMake.");
        Path toolchain=need(ndk.resolve("build/cmake/android.toolchain.cmake"),"NDK toolchain unavailable.");
        Path generator=exe(cmake.resolve("bin"),"cmake"),ninja=exe(cmake.resolve("bin"),"ninja");
        Path host=ndk.resolve("toolchains/llvm/prebuilt/"+(WINDOWS?"windows-x86_64":System.getProperty("os.name").contains("Mac")?"darwin-x86_64":"linux-x86_64")+"/bin");
        e.nativeSymbols=dir(stage.resolve("symbols"));
        Set<String> abis=new LinkedHashSet<>(Arrays.asList(e.project.get("abis","arm64-v8a,x86_64").split("\\s*,\\s*")));
        for(String abi:abis){
            check(Set.of("arm64-v8a","armeabi-v7a","x86","x86_64").contains(abi),"Unknown Android ABI: "+abi);
            run.say("NDK Clang  /  "+abi+"  /  C and C++ release");
            Path build=dir(stage.resolve("cmake-"+abi)),out=dir(e.nativeSymbols.resolve(abi)),target=dir(destination.resolve(abi));
            String flags="-fstack-protector-strong -fvisibility=hidden -D_FORTIFY_SOURCE=2";
            run.run(stage,generator,"-S",source,"-B",build,"-G","Ninja","-DCMAKE_MAKE_PROGRAM="+slash(ninja),
                "-DCMAKE_TOOLCHAIN_FILE="+slash(toolchain),"-DANDROID_ABI="+abi,"-DANDROID_PLATFORM=android-"+e.minApi,
                "-DCMAKE_BUILD_TYPE=RelWithDebInfo","-DANDROID_STL=c++_static","-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                "-DCMAKE_LIBRARY_OUTPUT_DIRECTORY="+slash(out),"-DCMAKE_C_FLAGS="+flags,"-DCMAKE_CXX_FLAGS="+flags+" -fvisibility-inlines-hidden",
                "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,relro,-z,now,-z,noexecstack,-z,max-page-size=16384");
            run.run(stage,generator,"--build",build,"--parallel","4");
            List<Path> compiled=files(out,".so");
            check(!compiled.isEmpty(),"CMake produced no shared library. Use add_library(... SHARED ...).");
            for(Path f:compiled){
                Path so=target.resolve(f.getFileName());check(!Files.exists(so),"Duplicate library "+so);
                run.run(stage,exe(host,"llvm-strip"),"--strip-unneeded","-o",so,f);
            }
        }
    }
}
