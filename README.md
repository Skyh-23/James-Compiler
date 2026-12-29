# James Compiler

Windows desktop app and CLI for building signed Android APKs from trusted source projects. James uses the Android SDK, NDK, Gradle and .NET Android toolchains. Five sample templates cover the supported toolchains.

[**Download Windows v1.0.0**](https://github.com/Skyh-23/James-Compiler/releases/download/v1.0.0/James-Compiler-1.0.0-Windows.zip) · [Offline source](https://github.com/Skyh-23/James-Compiler/releases/download/v1.0.0/James-Compiler-1.0.0-Source.zip) · [All releases](https://github.com/Skyh-23/James-Compiler/releases) · [Release notes](CHANGELOG.md)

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

The build produces **build/James Compiler**. The repository also includes the matching prebuilt Windows files at the root. The original versioned packages and checksums are on the [releases page](https://github.com/Skyh-23/James-Compiler/releases/tag/v1.0.0).

## Documentation

[Quick start](QUICKSTART.md) · [Full guide](GUIDE.md) · [Tests](TESTS.md) · [Security](SECURITY.md) · [Third-party software](THIRD-PARTY.md)
