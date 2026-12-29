# James Compiler

Windows desktop app and CLI for building signed Android APKs from trusted source projects. James uses the Android SDK, NDK, Gradle and .NET Android toolchains. James VM and sealed balances are included.

[**Download Windows v1.1.1**](https://github.com/Skyh-23/James-Compiler/releases/download/v1.1.1/James-Compiler-1.1.1-Windows.zip) · [Offline source](https://github.com/Skyh-23/James-Compiler/releases/download/v1.1.1/James-Compiler-1.1.1-Source.zip) · [All releases](https://github.com/Skyh-23/James-Compiler/releases) · [Release notes](CHANGELOG.md)

## Get started

1. Extract the full Windows ZIP. Keep **James Compiler.exe**, **james.cmd** and **lib** together.
2. Install JDK 21, Android SDK Platform 35 and Build Tools 35.0.0 for the Java starter. Open **Toolchains** and choose your SDK folder.
3. Choose **New sample → Java** and select an empty folder. Create a signing profile outside the project and save its password separately.
4. Select **Compile & sign**, then **Open folder**. Only distribute the verified APK. Keep signing keys, credentials and private outputs off GitHub.

To check the included Java demo without generating a key, open PowerShell inside the extracted folder.

```powershell
.\james.cmd doctor
$pin = (Get-Content -Raw '.\Example\Access hash.txt').Trim()
.\james.cmd verify '.\Example\JamesJava.apk' --access $pin
```

The bundled fingerprint is for this demonstration. For an actual release, obtain the expected access hash from an independently trusted record.

## Try a game rule

Open **Game rules**, select **reward** and run the inputs **100, 1**. The VM returns **150**. With **100, 5**, it returns **175**.

```text
rule reward(coins, level) =
    clamp(coins + (level >= 5 ? 75 : 50), 0, 999999);
```

![The James Compiler rule editor with the reward rule and its calculated result](VM%20Example/Game%20rules.png)

```powershell
.\james.cmd jms run '.\VM Example\Test.jms' reward 100 5
.\james.cmd jms contents '.\VM Example\JamesVM.apk'
```

The [JMS guide](JMS.md) covers the format, the editor and the Android runtime. The [wallet project](VM%20Example/Wallet%20Project) includes editable sources.

## Supported inputs

| Project | Build system |
| --- | --- |
| Java Android application | Android SDK or Gradle |
| C and C++ with an Android host | NDK Clang and CMake |
| Kotlin and Jetpack Compose | Android Gradle plugin and Kotlin |
| C# Android application | .NET SDK with the Android workload |

## Protection and limits

- Android APK signatures v2 and v3, plus a package index signed by the Android key and ML-DSA-65.
- R8 for supported Java and Kotlin builds, and release options for native libraries.
- AES-256-GCM for selected assets, authenticated counters and device-bound save support.

James produces standalone APKs for Android 8.0 and later. Android host code remains inspectable. Local checks cannot guarantee protection against process modification, and bundled asset keys are recoverable. Read the [security model](SECURITY.md) before shipping. This build was tested on emulators. The Windows launcher is unsigned.

## Build from source

The repository and the labeled source ZIP contain the compiler sources, templates, tests, four pinned dependencies and notices. On Windows, use your local JDK and Android SDK paths.

```powershell
.\build.ps1 -Jdk $env:JAVA_HOME -Sdk $env:ANDROID_HOME -Offline -Test
```

The build produces **build/James Compiler**. The repository also includes the matching prebuilt Windows files at the root. The original versioned packages and checksums are on the [releases page](https://github.com/Skyh-23/James-Compiler/releases/tag/v1.1.1).

## Browse the code

| Component | Source |
| --- | --- |
| Windows launcher, editor and CLI | [Launcher.cs](windows/Launcher.cs) · [Studio.java](src/james/Studio.java) · [Main.java](src/james/Main.java) |
| Android build and signing | [Engine.java](src/james/Engine.java) · [Build adapters](src/james/Adapters.java) · [Sealer.java](src/james/Sealer.java) |
| Game rules | [Compiler](src/james/RuleCompiler.java) · [Interpreter](resources/runtime/JmsProgram.java) · [Android API](resources/runtime/JamesVM.java) |
| Android protections | [Runtime](resources/runtime/) · [Asset handling](resources/runtime/JamesAssets.java) · [Protected balances](resources/runtime/SealedLong.java) |
| Language integration | [C and C++](resources/james_runtime.h) · [C#](resources/JamesRuntime.cs) · [Gradle plugin](gradle-plugin/) |
| Examples and tests | [Templates](resources/templates/) · [Wallet code](VM%20Example/Wallet%20Project/app/src/main/java/dev/james/example/jms/) · [Developer checks](test/README.md) |

## Documentation

[Quick start](QUICKSTART.md) · [Full guide](GUIDE.md) · [Tests](TESTS.md) · [Security](SECURITY.md) · [Third-party software](THIRD-PARTY.md)
