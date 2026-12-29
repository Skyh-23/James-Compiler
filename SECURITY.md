# Security model

James Compiler 1.1 protects a release build, authenticates selected files and values, and makes casual asset extraction less useful. Its security boundary is the trustworthiness of the compiler, the signing profile, and the independently stored public access hash. A person who controls a running device may be able to observe decrypted assets, change program behavior, or disable checks. James does not provide Denuvo-equivalent protection.

## What each control does

| Control | Coverage | Remaining limit |
| --- | --- | --- |
| Signing profile | The build requires a private PKCS#12 file, its password, and the matching public access hash. Both public keys contribute to the hash. | A public hash is an identity pin. It does not serve as a second secret. People with source access can use a different build tool or generate a different identity. |
| Android signatures | Android v2 and v3 signatures cover the final APK. James also checks the expected APK signer and ZIP alignment. | A user can remove an app and install another app signed with a different key. Updates must preserve the expected signing identity. |
| ML-DSA-65 | Both the Android key and the post-quantum key sign an index of release files. The desktop verifier checks the index against a supplied trusted access hash. The app checks it against its compiled pin and the installed signer. | Stock Android validates its usual signing scheme. Android itself does not enforce James' post-quantum signature. A local verifier can be patched. |
| R8 and native release settings | The SDK and Gradle paths shrink and rename eligible Java or Kotlin code. SDK CMake builds request visibility restrictions, stack protection, RELRO, immediate binding and a non-executable stack. Symbols stay in the private release folder. | DEX and native machine code remain executable and inspectable. Names used by JNI, reflection and frameworks may stay visible. .NET release settings can leave managed metadata and code. |
| Asset vault | AES-256-GCM authenticates the contents of each selected asset with a fresh random nonce. A digest of its UTF-8 relative path binds the requested identity to the ciphertext. | An offline app has a recoverable asset key. App strings can reveal filenames. File lengths and use patterns remain visible. Files outside the protected set remain ordinary assets. |
| Runtime checks | A non-exported provider initializes background checks. The runtime checks the installed signer, both index signatures, entry inventory and file digests. | These are checks of the installed base APK. They do not measure live DEX/JIT pages, native executable memory or every variable. |
| GuardedLong | Each guarded counter authenticates its value, bounds and revision on every read or update. It checks arithmetic bounds and remembers an authentication failure. | Only values explicitly using this API are covered. Complete state replay or process control may defeat this check. |
| JMS | The APK index signs each compiled game module. JamesVM.open authenticates its path and bytes before the VM validates its structure. The VM permits bounded integer expressions only. | A module can be extracted and studied. The desktop checksum alone cannot authenticate a publisher. |
| JamesVM.Balance | A selected session balance is encrypted and authenticated between actions with AES-GCM and a dedicated Android Keystore key. The authenticated metadata binds its ID, bounds and revision. | Results and intermediate operands are visible during use. The UI or app may keep extra copies. A complete rollback or a modified host can defeat this mechanism. |
| JamesState | Java and Kotlin can protect save bytes using a per-installation AES-GCM key in Android Keystore, with the save slot bound to the ciphertext. | Replay of an earlier valid save is possible. Hardware backing varies. A legitimate installation can lose access to the key. |

## Key custody

1. Generate a profile once per app or release identity. Keep its backup in an access-controlled location. Store the password separately. Losing the profile may prevent updates.
2. Keep the original **access hash** in a trusted release record. A hash bundled with a downloaded APK is convenient for a self-test. A recipient must get the expected hash independently to authenticate the publisher.
3. Use **import-key** only on your own compatible Android RSA or EC signer. The tool makes a new profile and preserves the Android certificate. Importing twice makes different ML-DSA keys and different access hashes. No automatic recovery exists for a lost private signing key.
4. Both private keys live in the same password-protected file. Losing it and the password together compromises both identities. Restrict access to build machines, compiler binaries, CI logs, Gradle caches, temporary outputs and the source tree.
5. The generated profile uses a 24-byte random password encoded for display. The APK signer receives the password on standard input. Initial key creation passes it to the local JDK keytool in a short-lived, child-specific environment variable. The password is never a build command argument or a runtime asset key. Someone with sufficient host privileges can inspect process memory or environment. If you copy credentials, consider clipboard history and synchronization.
6. Source projects can run code during Gradle, CMake and MSBuild tasks. Temporary staging prevents ordinary edits to the input project. It is not an execution sandbox. Keep unrelated credentials and sensitive files off untrusted build machines.

## Signature format

The APK contains **assets/james/integrity.jci**. The signed JCI1 data contains the signing certificate, the raw ML-DSA-65 public key and an ordered map of file names to SHA-256 digests. It covers ordinary uncompressed ZIP entry bytes, including AndroidManifest.xml, resources, classes.dex, native libraries and assets. ZIP metadata, directory entries, Android signing records and the index itself are excluded from its own file list. Both signatures must verify over that same data.

The identity pin is SHA-256 over the ASCII identity context string, the 32-byte SHA-256 digest of the DER certificate and the 32-byte SHA-256 digest of the ML-DSA public key. The source defines the exact context strings in **PqVerifier.java**. New profiles use a 3072-bit RSA Android key plus an independent ML-DSA-65 seed. James uses Bouncy Castle's standard implementation for ML-DSA. The second protected PKCS#12 secret entry is a container for the 32-byte ML-DSA seed. It is used only to create the ML-DSA key. The custom package format has not been independently audited or certified.

## When checks run

The first scan verifies the entire indexed APK on a background thread. Until it finishes, explicitly gate purchases, progression and other sensitive operations with **requireVerified** or **awaitVerified**. Ordinary startup and authenticated asset reads can begin while the initial file scan is pending. **JamesState** requires successful verification. If a scan fails, the runtime records a failure, rejects subsequent protected reads and presents an error when an activity is visible.

While the app has started activities, checks revalidate the identity, signatures and file list and rotate through approximately 8 MiB of file content per interval. A file is read to its end even if it exceeds the budget. The default interval is 60 seconds. Large packages may take multiple intervals for a full pass. Android scheduling, I/O and the foreground lifecycle affect timing. Only the process containing the provider is initialized automatically. Do not assume that an isolated or secondary process has been verified.

For online games, validate purchases and inventory on a trusted backend. Keep authoritative balances there and use short-lived, replay-resistant requests. For a Google Play release, plan a separate build pipeline that handles the final Play signing certificate, generated splits and server-side [Play Integrity](https://developer.android.com/google/play/integrity/overview) checks. The current offline APK format cannot be fed directly into that workflow.

## Engineering references

- [Android application signing and update identity](https://developer.android.com/studio/publish/app-signing)
- [Android APK signature verification](https://developer.android.com/tools/apksigner)
- [Android ZIP alignment](https://developer.android.com/tools/zipalign)
- [R8 optimization and renaming](https://developer.android.com/topic/performance/app-optimization/enable-app-optimization)
- [Android Keystore](https://developer.android.com/privacy-and-security/keystore)
- [NIST FIPS 204 for ML-DSA](https://csrc.nist.gov/pubs/fips/204/final)
- [NIST ACVP ML-DSA signature verification cases](https://github.com/usnistgov/ACVP-Server/tree/master/gen-val/json-files/ML-DSA-sigVer-FIPS204)
- [.NET for Android JNI reference ownership](https://github.com/dotnet/android/blob/main/src/Mono.Android/Android.Runtime/JNIEnv.cs)
