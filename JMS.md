# James VM and the .jms format

A **.jms** file is an executable game-rule module for the James virtual machine. It can calculate rewards, prices, limits and game-state changes using signed 64-bit integers. The same interpreter runs in the Windows editor, the CLI and an Android app. Opening a .jms file on a phone by itself will not install or start an Android application.

## What an APK viewer shows

The supplied **VM Example/JamesVM.apk** contains the following files among its entries.

| Entry | What can be observed |
| --- | --- |
| AndroidManifest.xml | Android application metadata, launcher and startup provider |
| classes.dex | Android interface, interpreter, verification code and calls to game rules |
| assets/james/rules/Test.jms | A 209-byte program with four named rules |
| assets/james/integrity.jci | The file index signed by the Android key and ML-DSA-65 |
| resources.arsc | Android resources |

The package does not include the .java or .jrule source files. The reward calculation lives in Test.jms. Java and Kotlin callers remain in DEX. A decompiler may recover their calls and strings. The JMS file is documented and inspectable. Its constants, rule names and operations can be recovered by someone who studies the format. The module checksum detects accidental damage. The independently pinned release signatures establish authenticity.

Android cannot install an APK containing just a raw .jms file. A [native-only Android application](https://developer.android.com/ndk/samples/sample_na) can omit DEX, but it still ships an Android manifest and executable native code. All James 1.1 templates use the Android runtime in DEX. There is no automatic conversion of arbitrary Java, Kotlin, C# or C++ into JMS. A rule that must remain secret belongs on a service you control.

## Try the example

1. Open **James Compiler.exe → Game rules**. Choose **reward** and enter **100, 1**. Choose **Run rule** to get **150**. Change the level to 5 to get **175**.
2. Choose **Open file** and select **VM Example/Test.jms** to run the compiled module. This view is read-only. Open **VM Example/Wallet Project/app/src/main/jamesRules/Test.jrule** to edit the source.
3. Choose **Build APK → New sample → James VM wallet (.jms)** for an editable project. The example's source is automatically opened in **Game rules**. Use **Save source** to save edits before building.
4. Use **Create profile**, keep the key file outside the project and save the password separately. Choose **Compile & sign**. Each successful APK build includes the compiled module and its signed digest.
5. To test the prebuilt demo, load **VM Example/JamesVM.apk** in **Verify APK** and use **VM Example/Access hash.txt**. This public hash is a local demonstration value. Use a separately trusted hash when authenticating someone else's release.

The demonstration begins with 100 coins. Two rewards at levels 1 and 5 raise the balance to 225. Buying an item spends 30. At 15 coins another purchase leaves the balance unchanged. The balance is session-only and resets when the screen restarts.

## From source to executable

~~~text
Test.jrule ── James rule compiler ── Test.jms ──┐
                                                ├── Signed APK
Test.java  ── javac and R8 ───────── classes.dex ┘
~~~

~~~text
rule initial() = 100;

rule reward(coins, level) =
    clamp(coins + (level >= 5 ? 75 : 50), 0, 999999);

rule purchase(coins) =
    coins >= 30 ? coins - 30 : coins;

rule points(wins, losses) =
    max(0, wins * 3 - losses);
~~~

Source files use UTF-8 and the **.jrule** extension. Put them directly in **app/src/main/jamesRules** for SDK or Gradle projects, or **jamesRules** next to the .csproj for .NET. With a custom module, use that module's src/main/jamesRules directory. You can put precompiled **.jms** files there instead. Include exactly one file per module name. Export scratch copies to a different directory. The build rejects duplicate names, unsupported bytecode and module substitutions. Set **requireJms=true** in james.properties to reject builds with no modules.

### CLI

Run from the extracted Windows folder. The following example uses a separate temporary output so it cannot collide with Test.jrule.

~~~powershell
$src = '.\VM Example\Wallet Project\app\src\main\jamesRules\Test.jrule'
$output = Join-Path $env:TEMP ("Wallet-" + [guid]::NewGuid() + ".jms")
.\james.cmd jms compile $src $output
.\james.cmd jms info $output
.\james.cmd jms run $output reward 100 1
.\james.cmd jms run $output reward 100 5
.\james.cmd jms run $output purchase 15
.\james.cmd jms contents '.\VM Example\JamesVM.apk'
$pin = (Get-Content '.\VM Example\Access hash.txt' -Raw).Trim()
.\james.cmd verify '.\VM Example\JamesVM.apk' --access $pin
~~~

**compile** creates a new file and refuses to overwrite an existing output. **info** validates structure and reports the exports. **contents** lists relevant package entries without verifying identity. Local previews do not require an APK signing password. The Android build requires a matching signing profile, password and public access hash.

## Android use

Load the installed program only after the app passes its first background verification. Allow for I/O and Android Keystore latency. Use worker threads for loading and balance operations. Prefer the simple GuardedLong API for high-frequency integrity checks where retaining a plain value is acceptable.

### Java

The full Test.java is in the supplied wallet project. The sample below runs on a background thread after verification.

~~~java
import io.james.runtime.JamesIntegrity;
import io.james.runtime.JamesVM;

if (!JamesIntegrity.awaitVerified(60000)) {
    throw new SecurityException("Release verification failed");
}
JamesVM vm = JamesVM.open("Test");
try (JamesVM.Balance coins = vm.protect(vm.run("initial"), 0, 999999)) {
    long credited = coins.apply("reward", 1);
    long remaining = coins.apply("purchase");
}
~~~

### Kotlin and Compose

~~~kotlin
val vm = io.james.runtime.JamesVM.open("Test")
val coins = vm.protect(vm.run("initial"), 0L, 999999L)
try {
    val result = coins.apply("reward", 1L)
} finally {
    coins.close()
}
~~~

In Compose, perform the operations on a worker dispatcher. Any result copied into Compose state or displayed in a view remains visible in that representation.

### C#

~~~csharp
using var vm = new James.Android.JamesVM("Test");
using var coins = vm.Protect(vm.Run("initial"), 0, 999999);
long result = coins.Apply("reward", 1);
long current = coins.Read();
~~~

The generated .NET bridge owns JNI object references. Dispose of the balance when you finish using it and keep calls serialized. Run the example after **JamesRuntime.IsVerified** becomes true.

### C and C++

The compiler stages **james_runtime.h** for the native build. On an attached worker thread with a valid JNI environment, the C API exposes **james_vm_open**, **james_vm_run**, **james_vm_protect**, **james_balance_apply** and **james_balance_close**. Check return values and JNI exceptions before making another call. Retain handles across native invocations using the normal JNI global-reference lifetime rules.

~~~c
#include "james_runtime.h"

jlong reward_once(JNIEnv *env) {
    jobject vm = james_vm_open(env, "Test");
    jlong initial = 0, result = 0, level = 1;
    if (!vm || !james_vm_run(env, vm, "initial", NULL, 0, &initial))
        return 0;
    jobject coins = james_vm_protect(env, vm, initial, 0, 999999);
    if (!coins || !james_balance_apply(env, coins, "reward", &level, 1, &result))
        return 0;
    james_balance_close(env, coins);
    return result;
}
~~~

The JNI success flag distinguishes a call failure from a legitimate zero. In a real game, propagate errors separately and stop the affected transaction.

## Protected values

**JamesVM.Balance** keeps an authenticated ciphertext between operations. It uses AES-256-GCM with a dedicated [Android Keystore](https://developer.android.com/privacy-and-security/keystore) key. Each update uses a fresh provider-generated 12-byte IV. The per-value identifier, bounds and revision are authenticated along with the encrypted eight-byte value. A failed authentication closes the affected balance. Invalid arithmetic and out-of-bounds results leave the earlier authenticated record unchanged.

The first input to **apply** is supplied internally from the protected balance. Its return value becomes the next balance if it is within the permitted bounds. Do not pass the current balance as a second copy. Rule evaluation and replacement are synchronized. Close the value when it is no longer needed.

The live result exists briefly in plaintext while it is calculated. A displayed number, other references, Android views, saved state or logs can expose the result for longer. The implementation clears temporary buffers where possible. Managed runtimes cannot guarantee complete erasure. Rolling back the whole process or modifying the verifier can defeat local checks. Keep authoritative high-value balances on a trusted server. For persistence use a separately authenticated save design such as JamesState.

## Format specification

JMS version 1 is a bounded **integer expression** format. It supports no user loops, recursion, host callbacks, dynamic Java loading, system calls, file access or networking. Expressions support decimal signed integers, arguments, parentheses, unary minus, logical negation, arithmetic, comparisons, short-circuit boolean operators, the conditional operator and the built-in min, max and clamp functions. Comparisons yield 0 or 1. Division rounds toward zero. Signed overflow, division by zero and reversed clamp bounds fail. Line comments start with two slashes. Each rule declaration ends with a semicolon.

All multibyte fields use big-endian encoding. The module starts with **4A 4D 53 01**, a zero flags byte and an unsigned one-byte rule count. Each rule consists of a one-byte name length, the ASCII name, one-byte argument count, two-byte unsigned code length and that many instruction bytes. A 32-byte SHA-256 checksum of all preceding bytes ends the module. Argument names, comments and source text are omitted.

| Hex opcode | Meaning |
| --- | --- |
| 01 | Push a signed eight-byte constant |
| 02 | Push the argument at the following one-byte index |
| 03, 04, 05 | Negate, logical negation, convert to boolean |
| 10 through 14 | Add, subtract, multiply, divide, remainder |
| 15, 16, 17 | Minimum, maximum, clamp |
| 20 through 25 | Equal, unequal, less, less or equal, greater, greater or equal |
| 30, 31 | Jump if zero, or jump unconditionally. The next two bytes are a forward byte offset from the start of the rule. |
| 3F | Return the single remaining value |

A project accepts up to 64 modules. A module accepts 64 rules and at most 256 KiB. A source file can be up to 128 KiB. Each rule has at most 16 inputs, 8 KiB of instructions and a 64-value stack. The verifier checks instruction boundaries, argument ranges, legal forward destinations, stack depth at each merge, reachable instructions and the final return. The production Android loader accepts the named packaged module after verifying that its digest matches the signed index. Standalone desktop files have a corruption checksum only.
