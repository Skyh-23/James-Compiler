package james;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static james.Tools.*;

final class Blueprints {
    static final List<String> VALID=List.of("java","native","kotlin","compose","dotnet","jms");
    static void create(Path root,String template)throws Exception{
        check(VALID.contains(template),"Choose a template from "+VALID);
        if(Files.exists(root)){
            try(var contents=Files.list(root)){check(contents.findAny().isEmpty(),"Choose an empty directory for a new project.");}
        }
        dir(root);
        boolean cs=template.equals("dotnet"),gr=template.equals("kotlin")||template.equals("compose"),nativeApp=template.equals("native"),compose=template.equals("compose");
        String backend=cs?"dotnet":gr?"gradle":"sdk";
        String packageName="dev.james.example."+switch(template){case "java"->"core";case "native"->"ndk";default->template;};
        String display="James "+switch(template){case "java"->"Java";case "native"->"Native";case "dotnet"->"CSharp";case "kotlin"->"Kotlin";case "jms"->"VM";default->"Compose";};
        write(root.resolve("james.properties"),"name="+display.replace(" ","")+"\nbackend="+backend+"\ncompileSdk="+(cs?"36":"35")+
            "\ncheckSeconds=60\nrequireProtectedAssets=true\n"+(nativeApp?"abis=arm64-v8a,x86_64\n":"")+(cs?"framework=net10.0-android\n":"")+
            "# To pin your release profile, add accessHash=<64 hex digits> here.\n");
        write(root.resolve(".gitignore"),"/james-out/\n/.gradle/\n/build/\n/app/build/\n/bin/\n/obj/\n*.p12\n*.jks\n*.key\nlocal.properties\n");
        Path main=cs?root:root.resolve("app/src/main");
        if(template.equals("jms")){
            write(root.resolve("james.properties"),"name=JamesVM\nbackend=sdk\ncompileSdk=35\ncheckSeconds=30\nrequireJms=true\n");
            emit(main,"jamesRules/Test.jrule","Test.jrule",packageName,display);
        }else write(main.resolve("jamesAssets/status.txt"),"Protected asset verified");
        if(cs){
            emit(root,"JamesSample.csproj","dotnet.csproj",packageName,display);
            emit(root,"MainActivity.cs","MainActivity.cs",packageName,display);
            emit(root,"Properties/AndroidManifest.xml","DotnetManifest.xml",packageName,display);
            return;
        }
        String manifest=resource("templates/AndroidManifest.xml").replace("@APP@",display)
            .replace("@PACKAGE@",gr?"":"package=\""+packageName+"\"")
            .replace("@USES@",gr?"":"<uses-sdk android:minSdkVersion=\"26\" android:targetSdkVersion=\"35\"/>");
        write(main.resolve("AndroidManifest.xml"),manifest);
        Path target=main.resolve("java").resolve(packageName.replace('.','/'));
        if(template.equals("jms")){
            emit(target,"Test.java","Test.java",packageName,display);
            emit(target,"MainActivity.java","VMActivity.java",packageName,display);
        }else if(gr){
            emit(root,"settings.gradle","settings.gradle",packageName,display);
            String config=resource("templates/app.gradle").replace("@ID@",packageName)
                .replace("@PLUGIN@",compose?"id 'org.jetbrains.kotlin.plugin.compose' version '2.0.21'":"")
                .replace("@FEATURE@",compose?"buildFeatures { compose true }":"")
                .replace("@DEPS@",compose?resource("templates/compose.deps"):"");
            write(root.resolve("app/build.gradle"),config);
            write(root.resolve("gradle.properties"),"android.useAndroidX=true\norg.gradle.jvmargs=-Xmx2048m\n");
            emit(target,"MainActivity.kt",compose?"Compose.kt":"MainActivity.kt",packageName,display);
        }else{
            String src=resource("templates/MainActivity.java").replace("@ID@",packageName).replace("@APP@",display)
                .replace("@NATIVE@",nativeApp?"static { System.loadLibrary(\"james_demo\"); }\n    private static native long initialValue();":"private static long initialValue(){return 42L;}");
            write(target.resolve("MainActivity.java"),src);
            if(nativeApp){
                emit(main,"cpp/CMakeLists.txt","CMakeLists.txt",packageName,display);
                emit(main,"cpp/counter.c","counter.c",packageName,display);
                emit(main,"cpp/bridge.cpp","bridge.cpp",packageName,display);
            }
        }
    }
    private static void emit(Path dir,String output,String input,String id,String display)throws IOException{
        write(dir.resolve(output),resource("templates/"+input).replace("@ID@",id).replace("@APP@",display));
    }
}
