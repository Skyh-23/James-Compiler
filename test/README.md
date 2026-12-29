# Developer checks

Use the project's built-in test suite from the repository root with JDK 21 and the Android SDK configured.

~~~powershell
.\build.ps1 -Jdk $env:JAVA_HOME -Sdk $env:ANDROID_HOME -Offline -Test
~~~

The [verification record](../TESTS.md) describes the desktop, cryptography, packaging and emulator checks. The additional drivers below are optional. They do not connect to a phone.

## Generate local emulator fixtures

Compile the drivers against a built copy of James Compiler. The examples below use the prebuilt JAR at the root of this repository.

~~~powershell
$qa = Join-Path $env:TEMP ("james-qa-" + [guid]::NewGuid())
$jar = (Resolve-Path ".\lib\james.jar").Path
$classes = Join-Path $qa "classes"
javac --release 17 -encoding UTF-8 -cp $jar -d $classes .\test\BuildTest.java .\test\RuntimeNegative.java
java -cp "$jar;$classes" james.BuildTest "$qa\wallet" jms
java -cp "$jar;$classes" james.RuntimeNegative "$qa\negative"
~~~

- **BuildTest** takes a new output directory and a template name. It creates a source project, a signed sample APK and a public fingerprint. It uses a disposable test identity and requests cached dependencies. Use java, native, kotlin, compose, dotnet or jms. Each template needs its respective toolchain.
- **RuntimeNegative** builds only the bundled sample and creates an intentionally invalid test APK. Its Android signature should verify and its ML-DSA package index should fail validation. Use this fixture on a disposable emulator only.

The temporary signing profiles are discarded after each invocation. Never use these example identities for production releases.
