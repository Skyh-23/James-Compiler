# Verification record

James Compiler 1.1.1 was built and tested on Windows. The test suite uses disposable signing profiles. No test APK was installed on a personal phone.

## Output and temporary files in 1.1.1

Thirteen additional checks cover a file used as an invalid directory, early failure, cancellation, a different output destination, preservation of a pinned signing identity, publication only after verification and cleanup after successful and failed Java compilation. A desktop test selected the suggested output location and verified a 35-asset build after one unlock.

The prior Android device checks below cover the 1.1 runtime. The 1.1.1 patch changes desktop build behavior and retains that runtime.

## James VM 1.1

The Java wallet, C and C++ JNI host, Kotlin, Compose and C# integrations ran the same Test.jms game rules on isolated Android 8 and Android 16 x86-64 emulators. The wallet moved from 100 to 150 and then 225 coins, spent 30 and refused purchases with insufficient funds. The cross-language fixtures verified an initial value of 100, a reward bringing the balance to 150 and a purchase bringing it to 120.

The packaged wallet has its own application ID so a new local project can coexist with it. The included 209-byte Test.jms was matched byte for byte against the signed APK entry. The APK retains classes.dex. The Java and rule source files stay in the separate Wallet Project folder.

The automated suite passed **54 compiler, interpreter and editor checks**, including 5,000 integer calculations. It also passed **24 protected-value checks**, covering changed IVs, ciphertext, authentication tags and revisions, partial replay, cross-value substitution, bounds, overflow, close and concurrent updates. These local object tests use a JVM AES key. The Android samples exercise the Keystore path on-device.

The JMS packaging test builds from both source and precompiled modules. It checks that a different valid module fails the signed digest comparison, the original source stays out of the package and a missing required module fails the build.

## Desktop and build tools

| Item | Version or result |
| --- | --- |
| JDK | 21.0.12 |
| Android SDK | Platforms 35 and 36, Build Tools 35.0.0 |
| Native tools | NDK 28.2.13676358, Android SDK CMake 3.22.1 |
| Gradle | 8.9 with Android Gradle Plugin 8.7.3 |
| Kotlin | 2.0.21 with matching Compose compiler plugin |
| .NET | SDK 10.0.405, Android workload 36.1.2 |
| Cryptography | Bouncy Castle Java 1.87, plus its R8-reduced Android verifier |
| Windows launcher | A real launch produced a responsive James Compiler window, which was closed after the test. |
| Desktop workflow | The test drove the Swing controls, compiled a Java sample, confirmed password clearing and checked independent APK verification. |
| Command line | Created a project and one-time profile, built a signed APK and verified it using its public access hash. |
| Existing Android key | Imported a disposable EC key. The resulting APK retained the original signing certificate and the source keystore remained byte-for-byte unchanged. |

## Existing release pipeline tests from 1.0

Both test devices were isolated x86-64 emulators. The tests checked the sample's foreground package, live process and verification result. The counter was tapped to confirm it could change from 42 to 43. Native ARM64 libraries were built and packaged. Execution on a physical ARM64 device was not tested.

| Sample | Android 8.0, API 26 | Android 16, API 36 |
| --- | --- | --- |
| Java with encrypted assets | Passed | Passed |
| C and C++ with Java/JNI host | Passed | Passed |
| Kotlin | Passed | Passed |
| Jetpack Compose with automatic asset reads | Passed | Passed |
| C# with .NET Android, including background and resume | Passed | Passed |
| Valid Android APK signature with an invalid ML-DSA signature | Verification failure shown | Verification failure shown |

The Java test also exercised ordinary AssetManager streams, the access-mode overload and a seekable descriptor. The Java and native samples authenticated device-bound saves and rejected a changed save. The Compose test verified content originally loaded through a standard Kotlin assets.open call. The C# sample remained responsive on Android 16 after a foreground scan interval. The C# bridge was fixed during testing to release global class references correctly, then retested on both Android versions.

## Automated checks

**25 integrity and build tests passed.** The cases include authenticated counter updates, overflow, bounds, concurrency, an inconsistent in-memory value and latched failure. They also exercise external content keys, modified ciphertext, incorrect profile credentials, overwrite prevention, source preservation, automatic Java reads and package verification. Tests reject modified index signatures, altered DEX or protected assets, missing files, extra files and damaged APK bytes.

**15 public NIST ACVP signature-verification cases passed on each verifier.** These are the ML-DSA-65 external, pure-signature cases from the included data set, with three valid and twelve invalid signatures. Both the desktop Bouncy Castle implementation and the compact Android verifier library were checked on the JVM. The test suite also signs a random message, verifies it, changes the message and checks rejection. This is interoperability and negative testing, without a claim of cryptographic certification.

The distributed example APK was independently checked for a matching SHA-256 digest and the absence of the example password and original asset contents in the decompressed package entries. The example uses a disposable key. Its public hash is included for local demonstration only.

## Reproduce

From the extracted source archive, use **build.ps1 -Offline -Test** with JDK 21 and Android Build Tools 35.0.0. The included NIST cases are read by the test runner. The emulator matrix is a separate integration test. The build script does not connect to any phone.

These checks cover the examples and configurations above. They cannot guarantee compatibility with every game engine, SDK, Android device, flavor, or loader. Run a release test for each real project, including state migration, media, JNI, reflection and target hardware.
