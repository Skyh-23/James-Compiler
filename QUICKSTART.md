# James Compiler 1.1.1

**If the output folder is blocked**

Leave **Output folder** empty to use the project's **james-out** folder, or choose a writable destination. If Windows blocks that location, select **Use suggested folder** to continue under **%LOCALAPPDATA%\JamesCompiler\Releases** or **Browse** for a different directory. The same build continues without another password prompt. Choose **Open folder** after the release is verified.

**Try the game VM in one minute**

1. Open **James Compiler.exe → Game rules**. Select **reward**, enter **100, 1** and press **Run rule**. You should see **150**. With **100, 5** you should get **175**.
2. Use **Open file** to load **VM Example/Test.jms**. This is the same binary that ships in **VM Example/JamesVM.apk**. The wallet APK uses Android Keystore to protect the balance between actions.
3. For an editable project, select **Build APK → New sample → James VM wallet (.jms)**. Save any edits to **app/src/main/jamesRules/Test.jrule**. Follow steps 3 through 6 below to build your own APK.

The Android runtime remains in **classes.dex**. The .jms game rules are compiled separately. Read [the JMS guide](JMS.md) for a working Test.java example, other languages and security limits.

**Make a Java APK with an encrypted asset**

To check an already-built sample, choose **Verify APK** and select **Example/JamesJava.apk**. Paste the public value from **Example/Access hash.txt**. No password or installation is needed for this test.

1. Open **James Compiler.exe**. Keep the adjacent **lib** folder in place.
2. Choose **New sample**, select **Java**, and choose a new or empty project folder.
3. Choose **Create profile**. Save the **.p12** file in a private folder outside the project. Store the generated password in your password manager. Back up the .p12 and keep the access hash.
4. Choose **Compile & sign**. The compiler unlocks your profile, stages a copy of the project, builds the app and verifies the result. The password field clears when the build starts.
5. Choose **Open folder**. The APK is the file to distribute. Keep the **private** folder, signing profile, content keys and password private.
6. In **Verify APK**, check the file with the trusted access hash you saved in step 3. Verification works without the private key.

The sample shows **Release verified** after the Android app checks its signed file list, reads its encrypted test asset and authenticates a save. Use **Add 1** and **Spend 1** to try the guarded counter.

## For your own app

- Choose the directory containing your Android project or a .NET Android .csproj. Commit or back up your source and build projects you trust. Gradle, CMake and MSBuild can run project code.
- Keep the original signing certificate for updates. Use the CLI import command to make a new James profile from an existing compatible Android key. A new signing key cannot update an installed copy signed by another key.
- Place selected files in **app/src/main/jamesAssets** or **jamesAssets** beside a C# project. Read them through the James API. For standard Android Java or Kotlin asset reads, select **Protect Java / Kotlin assets** to include regular **src/main/assets** in supported projects. Check the protected and regular file counts. Enable **Require protected assets** to reject builds with an empty vault.
- The offline mode includes the asset key. It prevents ordinary ZIP extraction from revealing those files. A device owner can still recover content used by the app. For server-delivered keys, open **Build options → More** and follow the integration instructions in [README](GUIDE.md).
- Use the provided guarded counters and device-bound saves for selected state. File checks cannot prevent every change to live process memory. See [Security](SECURITY.md) for the exact coverage.

## Toolchain setup

Install JDK 21 and the Android SDK. Set JAVA_HOME and ANDROID_HOME to your local paths and run **james.cmd doctor**. Gradle, the NDK and the .NET Android workload are needed only for the matching projects. See the [build guide](GUIDE.md).

The Windows app is locally built and has no Microsoft Authenticode signature. The Android releases you build have their own Android and ML-DSA signatures. Use the [test record](TESTS.md) for the tested scope and the [full guide](GUIDE.md) for additional projects.
