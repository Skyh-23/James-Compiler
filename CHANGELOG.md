# Release notes

## [James Compiler 1.0.0 — Android release builds](https://github.com/Skyh-23/James-Compiler/releases/tag/v1.0.0)

[Windows ZIP](https://github.com/Skyh-23/James-Compiler/releases/download/v1.0.0/James-Compiler-1.0.0-Windows.zip) · [Offline source ZIP](https://github.com/Skyh-23/James-Compiler/releases/download/v1.0.0/James-Compiler-1.0.0-Source.zip) · [SHA-256 checksums](https://github.com/Skyh-23/James-Compiler/releases/download/v1.0.0/SHA256SUMS.txt)

The first release builds a verified, standalone APK from a trusted Android project. It includes a Windows desktop app and a command-line interface.

### Build systems and protection

- Build Java projects with the Android SDK, compile C and C++ libraries with CMake and the NDK, or use Gradle for Java, Kotlin and Jetpack Compose.
- Publish SDK-style .NET Android projects with a C# bridge to the Android runtime.
- Create a password-protected signing profile, or import a compatible Android key to preserve its certificate. The public access hash identifies the Android certificate and the ML-DSA public key.
- Apply R8 to supported Java and Kotlin releases, protect selected assets with AES-256-GCM, and keep private mappings and native symbols outside the APK.
- Sign with Android v2 and v3 and verify a file index signed with both the Android key and ML-DSA-65.
- Use GuardedLong for selected in-memory counters and Android Keystore for authenticated saves.

### Validation

Five sample projects ran on Android 8 and 16 x86-64 emulators. An APK with a valid Android signature and a deliberately invalid ML-DSA signature triggered an in-app verification failure. The integrity suite passed 25 checks. Both ML-DSA verifiers passed the same 15 public NIST ACVP signature-verification cases.

### Installation and downloads

1. Extract the entire **Windows ZIP**. Keep the executable, command file and lib folder together. The desktop launcher has no Authenticode signature.
2. Use JDK 21 and Android SDK Platform 35 with Build Tools 35.0.0 for the Java example. Select your SDK under **Toolchains** and run `james.cmd doctor`.
3. For a source build, use the labeled **Offline source ZIP** with `build.ps1 -Offline -Test`. It includes the four pinned library JARs. Install the appropriate SDK, NDK, Gradle or .NET Android workload for your project separately.

**JamesJava.apk** demonstrates signed file checks, authenticated assets and a guarded counter. Demo APKs use disposable signing identities. The Windows ZIP includes example public hashes and verification reports. Compare the downloaded files with **SHA256SUMS.txt**.

### Compatibility and limits

The compiler targets standalone, single-signer APKs with Android 8.0 or later. The tests used x86-64 emulators. Physical ARM64 execution was not tested. Offline content keys can be recovered from a running application. Code and values can be inspected on a device controlled by its owner. Keep high-value online decisions on a trusted backend.

[Quick start](https://github.com/Skyh-23/James-Compiler/blob/v1.0.0/QUICKSTART.md) · [Build guide](https://github.com/Skyh-23/James-Compiler/blob/v1.0.0/GUIDE.md) · [Security](https://github.com/Skyh-23/James-Compiler/blob/v1.0.0/SECURITY.md) · [Tests](https://github.com/Skyh-23/James-Compiler/blob/v1.0.0/TESTS.md) · [Third-party notices](https://github.com/Skyh-23/James-Compiler/blob/v1.0.0/THIRD-PARTY.md)
