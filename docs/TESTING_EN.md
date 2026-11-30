# MIRA — Installation and Testing

The app supports Android API 31 and later, but installing it does not imply Gemini Nano 4 support. On November 30, 2026 an instrumented check on a Galaxy S25+ reported the runtime model `nano-v4-fast` with on-device Korean replies and, after a fix, matching directed-scene decisions (see the [device record](LOCAL_MODEL_DEVICE_VERIFICATION.md)). The official FAQ's examples of Nano 4 devices include Pixel 10/11 and Galaxy S26+.

## Build and target a device

Use Android Studio, Java 21 and the SDK and build tools specified in the Gradle files. Set your SDK path in local.properties and do not commit it. The `dev.ps1` helper reflects the developer's Windows tool paths; on other machines use the Gradle wrapper directly.

```powershell
./dev.ps1 readiness # Local files only, no network or model generation
./dev.ps1 verify    # Tool regressions, core/app tests, debug/test APKs, lint
./dev.ps1 firebase  # Configuration shape/status only
./dev.ps1 signatures
$adb = "$env:ANDROID_HOME/platform-tools/adb.exe"
& $adb devices
# Replace DEVICE_SERIAL with the intended device; do not install indiscriminately.
& $adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/debug/app-debug.apk
```

Open the app named MIRA. On first launch, choose a language and the Terminal or Classic chat layout (the English-only competition build skips this). Then answer the seven avatar questions, or choose Maybe later to enter chat without any cloud image request. Creating portraits needs a cloud-enabled build and your consent. Selected images persist; questionnaire answers are not saved. Never copy private edits, Firebase secrets or debug tokens into a public report.

## Smaller debug APKs by CPU architecture

The default debug build supports all packaged architectures. To build one standalone debug APK each for ARM64 devices and x86_64 emulators, run:

```powershell
./gradlew.bat :app:assembleDebug -PsplitTestApksByAbi=true
adb -s DEVICE_SERIAL shell getprop ro.product.cpu.abilist
```

Use `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` or `app/build/outputs/apk/debug/app-x86_64-debug.apk` for the matching architecture. Rebuild without the property for the usual universal `app-debug.apk` and instrumentation workflow.

## No-configuration checks

Choose On-device AI and send a public test sentence. The expected result without Firebase configuration is a setup notice, not a fabricated AI reply. This is a negative-path check, not inference evidence.

For an interface-only walkthrough, open the MIRA title menu and choose Scripted demo. Confirm the scripted/no-inference label. In Settings → Chat mode, choose Glitch and Mild intensity, then send “I talked to another AI.” Check the normal reply, the validated scripted reaction, the reversible visual effects and recovery. Verify that exit, Recover now and the consent controls work and that stored text stays unchanged. Appearance and memory management can be checked without claiming real Gemini recall or cloud image generation.

Optional effect checks: in Settings → Chat mode, choose Glitch and Moderate intensity, then enable Avatar effects. A validated jealousy event briefly zooms the current portrait; Reduce motion suppresses it. Chat effects can be turned off separately. Outside-app story notifications are off by default, need Android notification permission and last only for the current session. After a conversation, leave the app without using Exit: one inexact notification is requested after one to two minutes, expires after 10 minutes and has a 15-minute cooldown. Android may delay or suppress it. Returning, Exit, revoking permission or restarting the app cancels it. These authored notifications make no model calls and do not inspect the open app. Native notification tests use a controlled clock, separate from real delivery timing on a phone.

For other visuals, choose an Effect style: Varied, Fracture, Echo or Signal loss. Enable Afterimages & signal loss to add brief static screen artifacts at Moderate intensity; Mild never escalates to strong effects. Check normal recovery, unchanged clipboard and accessibility text, and suppression with Reduce motion. The [sample screenshots](HORROR_VARIETY.md) use public synthetic fixtures and do not prove model inference.

For automatic scene planning, choose Glitch mode, allow the effects you want and enable AI scene director. Varied lets the director pick a permitted style; a manual choice is binding. In the scripted demo, send “I talked to another AI” and check the mock/no-inference label, ordered effects, recovery and unchanged history. Changing a permission cancels the current plan, and Reduce motion skips planning. Recent plan and interruption metadata last for the session only. Real mode also needs a cloud-enabled build, Firebase and App Check, consent for cloud scenes and working on-device dialogue. See the [director record](AUTOMATIC_SCENE_DIRECTOR.md).

## Configure your own Firebase project

1. Register Android application ID com.aislebyte.mira. Use the existing certificate fingerprint or generate your own through the signing report.
2. Enable Firebase AI Logic with the Gemini Developer API using the guided console flow. Keep baseline App Check enforcement enabled; the current client uses session tokens, not replay-protected limited-use tokens.
3. Save the real Android configuration locally and import it with the helper. Do not commit the configuration, production keys or App Check secrets.

```powershell
./firebase-setup.ps1 -Task ImportConfig -ConfigPath 'LOCAL_DOWNLOAD_PATH' -ExpectedProjectId 'ACTUAL_PROJECT_ID'
```

4. Build the debug app and test APK. Run it on the selected device. In private Android Studio Logcat, find the installation's DebugAppCheckProvider secret and register it through App Check → Apps → Manage debug tokens. Do not export that Logcat as public evidence.
5. The opt-in token test does not call Gemini:

```powershell
& $adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
& $adb -s DEVICE_SERIAL shell am instrument -w -e class com.aislebyte.mira.FirebaseAppCheckConnectionTest -e verifyAppCheck true com.aislebyte.mira.test/androidx.test.runner.AndroidJUnitRunner
```

No verifyAppCheck flag means this network test is skipped. A successful token exchange is separate from AI Logic server enforcement and model inference. The contest rules accept debug App Check tokens for submissions. A debug APK installed by a different tester has its own registration requirements. The setup does not distribute a shared debug secret. Release Play Integrity requires a properly signed build and matching console/distribution configuration; the existing unsigned release APK is not that setup.

## On-device Nano verification

Update Android and AICore as needed and keep the app in the foreground. The Nano 4 Fast preview also needs the AICore preview program on a supported device. Choose On-device AI, leave cloud features off and check readiness in On-device AI & voice diagnostics. If the model is downloadable, download it over Wi-Fi and check again.

To record the model name reported by the runtime, run the opt-in check and keep its status output:

```powershell
& $adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
& $adb -s DEVICE_SERIAL shell am instrument -w -r -e class com.aislebyte.mira.LocalModelConnectionTest -e verifyLocalInference true com.aislebyte.mira.test/androidx.test.runner.AndroidJUnitRunner
```

Check `local_base_model`, the on-device source, latency and the final status. A PREVIEW setting or an AICore package version alone does not prove Gemini Nano 4. Test English conversation and source-grounded recall with synthetic statements, then withdraw memory or recall consent while a reply is pending and confirm that the stale reply is rejected.

Never infer a successful model call from scripted text, a compile result or a generic availability label.

## Cloud story verification

Emulator runs verified real cloud scene generation and local recovery with a test double for the on-device decision. On November 30 a temporary instrumented run on a Galaxy S25+ completed the hybrid flow; App Check token exchange was refused on that phone, so register its debug token first (see the [device record](LOCAL_MODEL_DEVICE_VERIFICATION.md)). Cloud story and image flags are off by default. Real requests need the project owner's authorization and in-app consent. Check model access and quota in your own project; this guide does not authorize billing.

For a story test, build with '-PenableCloud=true', install on the selected device and use On-device AI. Choose Glitch mode, then turn on Allow cloud scenes in Settings → Data controls. After a reply, Get one cloud scene requests a single scene; then run the full jealousy scenario with real on-device and cloud calls. Check the abstract payload, local validation, single execution, bounded duration, consent withdrawal and recovery.

Image generation is a separate, optional test with its own build flag ('-PenableAvatarCloud=true'), consent and possible charges.

## Auxiliary features

Android speech recognition and synthesis and UsageStats were tested during development, within the limits described in the source reports. Organizer confirmation is pending for Android speech and face detection, ML Kit OCR and image labeling, and OpenCV face models. The [demo script](DEMO_SCRIPT_EN.md) does not use voice.

See the [evidence checklist](CONTEST_EVIDENCE.md), [build-period disclosure](BUILD_PERIOD_DISCLOSURE_EN.md), [submission metadata](submission-manifest.json) and [official FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs).
