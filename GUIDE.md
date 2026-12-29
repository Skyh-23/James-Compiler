# James Compiler 1.1.1

James Compiler builds signed, standalone Android APKs from trusted source projects. It provides a Windows interface, a command-line driver, a Java source pass, an Android Gradle plugin asset reader, authenticated asset packaging and an Android verification runtime. It calls the official Android, NDK, Gradle and .NET toolchains for their target languages.

Start with [Quick start](QUICKSTART.md). Read [Security and deployment limits](SECURITY.md) before distributing an app.

## Release folders in 1.1.1

James now creates and tests a temporary folder inside the destination after unlocking the profile, before processing the project. Windows may block writes to Documents or Desktop even when a folder appears writable. Choose **Use suggested folder** to continue the same build under **%LOCALAPPDATA%\JamesCompiler\Releases** on Windows, or **Browse** for another location. **Cancel** stops before compilation. No exception in security software is needed.

If the CLI cannot use the output folder, it stops with the affected path and a suggested alternative. Pass **--out** with a writable location. The CLI never redirects a release silently. To open the desktop app with a selected project and output location, use the following command.

~~~powershell
.\james.cmd gui D:\Projects\FirstApp --out D:\JamesReleases
~~~

The Java analysis and compilation step runs in a temporary JDK process that exits before packaging. This releases classpath JAR handles on Windows. If a different process briefly holds a file, cleanup retries and continues removing other temporary files. A persistent cleanup warning is labeled separately from a failed build. Only use an APK that completed verification.

## New in 1.1

**Game rules** compiles a small, bounded integer expression language to **.jms** modules. The Android VM verifies the signed module before use. **JamesVM.Balance** encrypts a selected number between actions and authenticates each update using Android Keystore. Open [the JMS guide](JMS.md) for syntax, the binary format, sample code and integration in Java, Kotlin, Compose, C, C++ and C#.

The new **VM Example** directory contains the standalone Test.jms module and JamesVM.apk. The editable Wallet Project shows how the Test.java wrapper calls rules from Test.jrule. The Android app still contains a DEX host. Neither the file format nor in-process encryption makes an offline game immune to analysis.

## Choose a build system

| Build system | Source input | Release processing | Protected asset entry point |
| --- | --- | --- | --- |
| Android SDK | Java 8-compatible sources with an Android manifest, optional NDK C and C++ | AAPT2, javac, R8, CMake and Clang, stripped native libraries | JamesAssets, or automatic Java reads |
| Gradle | Android application module with Java, Kotlin, Jetpack Compose or an existing externalNativeBuild | A staged release build with minification enabled and the project's compiler plugins | JamesAssets, or automatic Java and Kotlin reads in the app module |
| .NET Android | SDK-style .csproj that targets Android | .NET Release publish, project trimming and AOT settings, Java verification runtime and C# bridge | JamesRuntime.ReadAsset |

The NDK example compiles both a C translation unit and a C++ JNI bridge. A Java activity loads their shared library. Set up a CMake project for native code. The compiler does not turn a loose C file or Windows executable into an Android app. For Unity, export an Android Gradle project through Unity first. Unity-specific asset bundles, custom native loaders and exported games need separate integration and testing. Direct Unity or Unreal compilation is outside this release.

**Supported delivery format** — one standalone, single-signer APK, Android 8.0 / API 26 or newer. The project must build a release variant and provide a valid launcher. Split APKs, AABs, store re-signing, Play Feature Delivery and Play Asset Delivery require different packaging and trust handling. Do not submit these sealed APKs for post-build transformation.

## Windows app

Open **James Compiler.exe** from the extracted folder. **New sample** creates one of six source projects. **Build APK** accepts an existing folder. **Game rules** previews and exports JMS modules. **Toolchains** shows the SDK and optional compilers. **Signing keys** generates profiles or reads the public hash after unlocking a profile. **Build log** shows progress. A completed build opens a new release directory through **Open folder**.

Use **Build options → More** only if your app can obtain a 32-byte external content key before using assets. The examples use offline mode by default. **Require protected assets** makes an empty asset vault a build error. **Use cached dependencies only** selects Gradle offline mode or local NuGet restore for the adapter. Project scripts can still use the network. Build trusted sources only.

## Command line

Open PowerShell in the folder containing **james.cmd**. Use a new project folder and a separate private key folder.

~~~powershell
.\james.cmd doctor
.\james.cmd new D:\Projects\FirstApp --template java
.\james.cmd keygen D:\Signing\FirstApp.p12
~~~

Save the one-time password in a password manager. Copy the public 64-digit access hash. The next command reads that public hash from the keyboard. The actual password prompt is hidden.

~~~powershell
$access = Read-Host 'Public access hash'
.\james.cmd build D:\Projects\FirstApp --key D:\Signing\FirstApp.p12 --access $access --require-assets
~~~

Use the exact APK path shown in the build log.

~~~powershell
$apk = Read-Host 'Full path to the signed APK'
.\james.cmd verify $apk --access $access
~~~

For an immediate test, the included **Example** folder contains a Java APK, a verification report and the public hash of the example identity. The example has no private key. It is intended for a clean test device. A fresh sample signed with your own key needs a separate application ID or device if this example is already installed.

~~~powershell
$example = (Get-Content -LiteralPath '.\Example\Access hash.txt' -Raw).Trim()
.\james.cmd verify '.\Example\JamesJava.apk' --access $example
~~~

| Command or option | Purpose |
| --- | --- |
| `new DIR --template java` | Create a project. Other templates are `jms`, `native`, `kotlin`, `compose` and `dotnet`. |
| `jms compile`, `jms run`, `jms info`, `jms contents` | Compile and run game modules, inspect the module interface or list relevant package entries. |
| `inspect PROJECT` | Show the build system and file counts without signing or compiling. |
| `keygen KEY.p12` | Generate an Android RSA-3072 certificate, independent ML-DSA-65 signing seed and random password. |
| `info KEY.p12` | Read the public access hash and individual fingerprints with the password. |
| `import-key OLD NEW --alias NAME` | Copy a compatible Android RSA or EC signer into a new James profile. The existing store and key passwords must match. |
| `content-key FILE` | Write 32 random bytes for external content delivery. Keep this file off-device and outside the source tree. |
| `build PROJECT --key KEY.p12 --access HASH` | Compile and publish only after verification. |
| `verify APK --access HASH` | Check an original James APK against a trusted pin, without a secret. |
| `--backend auto\|sdk\|gradle\|dotnet` | Override the detected build system. |
| `--out DIR`, `--sdk SDK` | Choose the release root and Android SDK. |
| `--all-assets` | Protect regular src/main/assets in supported SDK or Gradle app code. |
| `--require-assets` | Reject an empty vault. Use this in release jobs. |
| `--content-key FILE` | Do not embed the content key. Your app must call unlock before reading. |
| `--offline` | Use the existing dependency cache with Gradle or the .NET adapter. |
| `--password-stdin` | Read one UTF-8 line from a secret manager for keygen, info or build. During keygen, this supplies a new password of at least 16 printable ASCII characters without spaces. |

Run `james.cmd help` for all arguments. Never use a password as a command argument, place a secret in james.properties or save it to shell history. Each profile is a standard password-protected PKCS#12 container. Make a secure backup of that file before shipping. Keep the original signed access hash in a trusted release record.

## Project layout and configuration

Use the project root that contains the application module. Both **app/src/main/** and a single-module **src/main/** layout work. For .NET use the folder that contains the Android .csproj or set its relative path in **james.properties**. Files and build settings are staged in a temporary directory. The source is left in place. By default each successful release gets a new folder under **james-out**.

Optional **james.properties** is UTF-8 text in the project root. Use forward slashes in relative paths. Configure only the entries you need.

~~~properties
name=Example
backend=gradle
module=app
compileSdk=35
buildTools=35.0.0
assets=managed
requireProtectedAssets=true
checkSeconds=60
variant=Release
gradleVersion=8.9
# accessHash=copy-the-real-64-hex-digit-public-value-here
~~~

- **Backend** defaults to auto-detection. A .csproj selects .NET. Android Gradle settings select Gradle. A plain Android manifest selects the SDK backend. Choose SDK explicitly for a simple Java project that also has Gradle files.
- **module** is a relative folder such as app or mobile/client. The Gradle module path follows the directory layout. Use a single release flavor, such as DemoRelease. A wrapper's Gradle version takes precedence over gradleVersion.
- **assets** can be managed or all. The latter selects the automatic reader. **checkSeconds** accepts 15 through 3600 seconds. The normal value is 60.
- **accessHash** pins the expected profile. A conflicting command-line or GUI pin stops the build. The hash is public. Restrict edits to the project and release records.
- **abis** lists NDK targets separated by commas. The SDK template defaults to arm64-v8a,x86_64. Set **ndk** to a side-by-side version to override the installed default. Android SDK CMake and NDK r28 or newer are recommended. Provide **src/main/cpp/CMakeLists.txt** with a shared library target. Prebuilt libraries go under **src/main/jniLibs/ABI/**. Keep JNI exports visible. The compiler supplies **james_runtime.h** for native calls.
- **csproj**, **framework** and **androidManifest** select the .NET project, Android target such as net10.0-android and a manifest relative to the project file. The packaged example uses .NET 10, API 36 and arm64 plus x86_64. C# bytecode and metadata can remain inspectable after trimming and AOT.
- Put R8 keep rules for reflection or serialization in the module's proguard-rules.pro or the SDK backend's root james-rules.pro. The SDK path supports ordinary JARs for classes. Use Gradle for AAR resources, third-party plugins, Maven dependencies, desugaring libraries and complex projects. Check reflection, custom views and JNI after every minified build.
- Project staging excludes local.properties, signing-key extensions, build folders, bin, obj, node_modules, IDE state, Gradle caches and version-control data. Linked files and directories are rejected. The SDK backend stages its Android sources independently. Some projects with build logic outside the project root will need configuration changes.

## Asset integration

### Managed files

Move files intended for protection into **app/src/main/jamesAssets** or, for .NET, **jamesAssets** next to the .csproj. Use case-sensitive forward-slash paths relative to that folder. The same asset path must not exist in both public and protected folders. The runtime is supplied at James build time. A normal IDE build without the generated runtime needs its own compile-time integration.

~~~java
try (java.io.InputStream stream =
        io.james.runtime.JamesAssets.open(context, "art/title.webp")) {
    android.graphics.Bitmap image =
        android.graphics.BitmapFactory.decodeStream(stream);
}
~~~

~~~kotlin
val bytes = io.james.runtime.JamesAssets.read(context, "art/title.webp")
val image = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
~~~

~~~csharp
byte[] artwork = James.Android.JamesRuntime.ReadAsset(this, "art/title.webp");
~~~

For sound and media, **JamesAssets.openFd(context, path)** returns a seekable Android AssetFileDescriptor. Close it when the decoder has taken ownership. It uses an app-private temporary descriptor unlinked before plaintext is written. Each file is authenticated before any plaintext is returned. The format supports up to 64 MiB per file and keeps complete buffers in memory. Split large assets, process them on worker threads and test low-memory devices.

### Automatic Java and Kotlin reads

Select **Protect Java / Kotlin assets** or **--all-assets** for standard app-module reads of **src/main/assets**. The SDK backend uses a typed Java syntax-tree pass on the staged copy. The Gradle backend uses Android Components instrumentation on application classes before R8. Both support AssetManager.open(String), open(String,int) and openFd(String). Access-mode hints are accepted and decrypted content is buffered.

Only use automatic mode when those calls refer to protected main assets. Test flavor overlays, dependency-owned files and custom asset sources. AssetManager.list needs an explicit catalog. Reflection, native AAssetManager calls, third-party dependencies, direct filesystem access, WebView URLs, custom loaders, resource IDs and .NET asset reads need explicit integration. Do not put executable code into the asset vault. Android resource files, manifest, launcher art, compiled code and native libraries stay in Android-readable formats.

### External keys

By default, a new random asset key is bundled in each offline build. For a stronger delivery boundary, generate a separate raw content key with **content-key**. Build using **--content-key FILE** and have your backend authenticate the request before delivering that key through an authenticated channel. Call **JamesAssets.unlock(byte[])** or **JamesRuntime.Unlock(byte[])** before any protected read. Remove obsolete references and clear your input array when you can. A server and delivery protocol are not bundled. The app still needs the usable content and key while running. The signing password is never the asset key.

## Runtime controls

The compiler adds a non-exported startup provider. It checks the installed signing certificate, dual signatures and package contents in the background. Check **JamesIntegrity.isVerified()**, call **awaitVerified(timeoutMillis)** on a worker thread or use **requireVerified()** before high-value actions. Verification is asynchronous. Normal app initialization can start before the first scan finishes. The sample shows how to gate actions. **JamesIntegrity.hasFailed()** distinguishes failure from a pending scan.

~~~java
import io.james.runtime.GuardedLong;
import io.james.runtime.JamesIntegrity;
import io.james.runtime.JamesState;

GuardedLong coins = new GuardedLong(100, 0, 1000000);
JamesIntegrity.requireVerified();
if (coins.trySpend(5)) {
    long remaining = coins.get();
}
byte[] authenticatedSave = JamesState.seal("slot-1", saveBytes);
byte[] restoredSave = JamesState.open("slot-1", authenticatedSave);
~~~

GuardedLong authenticates every read and change with a process-local key. It rejects inconsistent edits, overflow and out-of-range values. Handle failures by stopping the affected transaction. Do not silently reset player data. C# provides **James.Android.GuardedLong**, **Value**, **Add**, **JamesRuntime.IsVerified**, **HasFailed** and **RequireVerified()**.

In C or C++, include **james_runtime.h** from the staged cpp folder. Use **james_verified**, **james_read_asset**, **james_counter_new**, **james_counter_get** and **james_counter_add** with a valid JNIEnv. Returned JNI references are local. Follow normal thread, exception and reference-lifetime rules. See the native template for a C and C++ example.

Device-bound save encryption uses Android Keystore. Keep backups and migration rules appropriate to your game. Uninstalling the app, clearing its data or losing the device key can permanently prevent opening old saves. This API does not stop someone restoring an earlier valid save.

## Release files

| File | Handling |
| --- | --- |
| AppName.apk | Distribute this exact verified APK for direct installation. |
| verification.json | Signed-file count, asset count, public fingerprints, options and APK SHA-256. Treat the report as build metadata. |
| SHA256SUMS.txt | Convenient local checksum. Use an independently trusted access hash for identity. |
| private/mapping.txt | R8 name mapping for crash reports when produced. Keep private. |
| private/symbols | Unstripped NDK outputs for debugging the SDK build. Keep private. |

## Toolchains and rebuilding James

JDK 21 and Build Tools 35.0.0 were used for this release. Set JAVA_HOME and ANDROID_HOME on another workstation or use the SDK chooser. Install an SDK platform matching the project. A Gradle project can provide a wrapper or a matching installation in **JAMES_GRADLE_HOME**. **GRADLE_USER_HOME** overrides the cache location. **JAMES_TOOLS** can point to the folder containing local dotnet, gradle and nuget folders. **JAMES_DOTNET** explicitly selects a dotnet executable. A standard .NET 10 SDK with the Android workload also works. A .NET runtime by itself cannot compile C#.

The Windows source archive contains the compiler, Android runtime, templates, launcher, build script and tests. From the extracted source root, run this example using your installed paths.

~~~powershell
.\build.ps1 -Jdk 'C:\Program Files\Java\jdk-21.0.12' -Sdk 'D:\Android\Sdk' -Offline -Test
~~~

The source ZIP includes all four pinned JARs in **deps**. The build script checks their hashes. Omit **-Offline** to fetch missing libraries from Maven Central and Google Maven. The Windows launcher is built with the .NET Framework C# compiler that comes with Windows. The finished app is under **build/James Compiler**. The source rebuild creates the compiler itself. The disposable demonstration APK is supplied only with the prebuilt release. See [third-party notices](THIRD-PARTY.md) and [tested configurations](TESTS.md).
