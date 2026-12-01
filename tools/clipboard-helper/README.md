# Clipboard helper

`ClipboardHelper.java` is compiled to the small DEX payload embedded at
`src/main/composeResources/files/android/clipboard-helper.dex.b64`.

To rebuild it, compile the Java source against `android.jar`, run Android SDK
Build Tools `d8 --min-api 23`, then Base64-encode the resulting `classes.dex`.
The helper is executed with `app_process` under the ADB shell UID and contains
no third-party code.

The foreground reader uses Android’s public ClipboardManager API after the user
confirms on the phone. It is bundled as `clipboard-reader.apk.b64`. Rebuild it
with `reader/build.ps1` using JDK, Android SDK Platform 34, and Build Tools 36.0.0.
Use the same Android debug keystore to sign updates to the reader.
