# Third-party software

The desktop app ships unmodified Maven Central JARs for [Bouncy Castle Java 1.87](https://repo.maven.apache.org/maven2/org/bouncycastle/bcprov-jdk18on/1.87/) and [FlatLaf 3.8](https://repo.maven.apache.org/maven2/com/formdev/flatlaf/3.8/).

- Bouncy Castle is distributed under the MIT license. See licenses/BouncyCastle-MIT.txt. The Android verifier uses a subset of Bouncy Castle reduced and relocated by R8. Each generated APK includes the Bouncy Castle notice under META-INF/james.
- FlatLaf is distributed under the Apache License 2.0. See licenses/FlatLaf-Apache-2.0.txt. It is used only by the desktop interface.

The Gradle reader is compiled against the Android Gradle Plugin API 8.7.3 and ASM 9.6 and uses the copies provided by the project's Android Gradle plugin at build time. The source ZIP includes the two compile-time JARs under deps. Their notices are in licenses/Android-Gradle-API-NOTICE.txt and licenses/ASM-BSD-3-Clause.txt. The Android Gradle Plugin API uses the Apache License 2.0, also included in licenses. The desktop application and runtime verifier exclude these two compile-time JARs.

The developer supplies the JDK, SDK, NDK, Gradle and .NET Android tools. Their licenses and those of project dependencies apply separately. The source build script pins the four library downloads by SHA-256. The test data is derived from [NIST ACVP ML-DSA-sigVer-FIPS204](https://github.com/usnistgov/ACVP-Server/tree/master/gen-val/json-files/ML-DSA-sigVer-FIPS204) for signature interoperability testing. No NIST certification or endorsement is claimed.
