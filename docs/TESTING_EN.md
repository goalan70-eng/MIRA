# MIRA — Installation and Testing Draft

**Local instructions are prepared; real-model and public judging access remain pending.** The app supports Android API31+, but installation support does not imply Gemini Nano 4 support. The Galaxy S25+ has a historical availability check. The official FAQ lists examples of Nano 4 devices, including Pixel 10/11 and Galaxy S26+. No successful physical-device Nano 4 inference is recorded.

## Build and target a device

Use Android Studio, Java 21 and the SDK/build tools specified in the Gradle files. In this Windows workspace, tools/caches are on D:. Configure local.properties for another environment without committing local paths.

```powershell
./dev.ps1 readiness # Local files only, no network or model generation
./dev.ps1 verify    # Tool regressions, core/app tests, debug/test APKs, lint
./dev.ps1 firebase  # Configuration shape/status only
./dev.ps1 signatures
$adb = 'D:/Android/Sdk/platform-tools/adb.exe'
& $adb devices
# Replace DEVICE_SERIAL with the intended device; do not install indiscriminately.
& $adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/debug/app-debug.apk
```

Open the app named MIRA. On first launch, use EN on the appearance questionnaire if needed. You can choose Maybe later to enter chat without any cloud image request, or complete the questionnaire after the separately authorized image setup. Selected images persist; questionnaire answers are not persisted locally. Select EN in chat if needed. Never copy private edits, Firebase secrets or debug tokens into a public report.

## Smaller debug APKs by CPU architecture

The default debug build supports all packaged architectures. To build one standalone debug APK each for ARM64 devices and x86_64 emulators, run:

```powershell
./gradlew.bat :app:assembleDebug -PsplitTestApksByAbi=true
adb -s DEVICE_SERIAL shell getprop ro.product.cpu.abilist
```

Use `app/build/outputs/apk/debug/app-arm64-v8a-debug.apk` or `app/build/outputs/apk/debug/app-x86_64-debug.apk` for the matching architecture. Rebuild without the property for the usual universal `app-debug.apk` and instrumentation workflow.

## No-configuration checks

Choose On-device AI and send a public test sentence. The expected result without Firebase configuration is a setup notice, not a fabricated AI reply. This is a negative-path check, not inference evidence.

For a UI-only walkthrough, explicitly choose Scripted demo from the MIRA menu. Confirm the scripted/no-inference disclosure. Move between the three user-controlled stages; allow fictional horror, set Mild and send “I talked to another AI.” Check the normal reply, validated scripted reaction, reversible visual effects and recovery. Verify that exit, Recover now and consent controls work, and that stored text remains unchanged. Use appearance and memory-management screens without claiming real Gemini recall or cloud image generation.

Optional stage-3 checks: in Conversation & personality, choose Moderate intensity and explicitly enable Sudden MIRA close-up. A validated jealousy event briefly displays the currently selected portrait inside chat content; reduced motion suppresses it. Unicode anomalies can be disabled independently. Outside-app story notices default off, require Android notification permission and last only for the current session. After a conversation, background the app without using Exit. A single inexact notice is requested after 1–2 minutes according to recent local context; expiry is 10 minutes and delivery cooldown is 15 minutes. Android may delay or suppress it. Returning, Exit, revocation and process restart cancel or drop it. These authored notices make no model calls and do not inspect the currently open app. Native notification tests use a controlled clock and are separate from natural alarm-delivery timing on a physical device.

For varied visuals, select Anomaly style → Varied, Fracture, Echo or Signal loss. Explicitly enable Screen artifacts & whispers to add clipped static screen shapes and a fictional text caption. This is session-only and defaults off. Use Moderate intensity; mild proposals never escalate to strong screen effects. Scripted demo now uses the selected user intensity. Verify normal recovery, original clipboard text, canonical accessibility text and reduced-motion suppression. The [sample screenshots](HORROR_VARIETY.md) use public synthetic fixtures and do not prove model inference.

For automatic scene planning, explicitly enable AI scene director after choosing OBSESSION, horror consent and allowed effects. Varied lets the director choose a permitted style; manual choices remain binding. In Scripted demo, send “I talked to another AI” and check the mock/no-inference label, ordered effects, recovery and canonical history. Changing a permission cancels the current plan. Reduced motion skips planning. Recent plan/interruption metadata is session-only and cleared on opt-out/deletion. Genuine mode additionally requires the approved cloud-enabled build, Firebase/App Check, cloud-story consent and working on-device dialogue. See the [director verification record](AUTOMATIC_SCENE_DIRECTOR.md).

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

## Supported-device Nano verification — pending

Update the OS/AICore as appropriate and use the app in the foreground. Select On-device AI, leave cloud features off and check status. If downloadable, explicitly download the local model over Wi-Fi, then recheck.

Use public test text, confirm genuine ON_DEVICE output, capture latency/cancellation/recovery, and independently verify the actual model version using the relevant supported SDK/runtime method. Neither PREVIEW nor an AICore application package version alone proves Gemini Nano 4. Test English conversation and source-grounded recall using synthetic statements. Withdraw memory/recall consent while a response is pending and ensure a stale response is rejected.

Never infer a successful private model call from scripted text, a compile result or a generic availability label.

## Authorized cloud story verification — pending

Previous emulator runs verified real cloud scene generation and local recovery with a test double for the phone-side decision. The complete Nano-to-cloud flow on a phone remains pending. Cloud story and image flags default off. Actual requests require the owner's authorization and their separate in-app consent. Verify the selected model's project access/quota; this guide does not authorize billing.

For an approved story test, build using '-PenableCloud=true', install on the selected device, select real AI mode and meet the user-controlled story/horror/stage conditions. A manual abstract story request tests the cloud path; then record the complete jealousy scenario with genuine Nano and cloud calls. Confirm the abstract payload contract and the local validator, unique execution, bounded duration, consent revocation and recovery.

Image generation remains a separate optional test. Do not enable '-PenableAvatarCloud=true' or silently substitute another provider under this guide.

## Auxiliary features and submission access

Local Android STT/TTS and UsageStats were tested during development, with the limits described in the source reports. Organizer confirmation is pending for Android speech and face detection, ML Kit OCR and image labeling, and OpenCV face models. The core demo [script](DEMO_SCRIPT_EN.md) excludes voice. The eligibility question applies to the submitted build.

Before publication, finish the license/rights review, public repository access, signed/authorized testing route and actual reproduction instructions. Judges may evaluate from the video; make the core hybrid behavior visible. Do not claim this draft already supplies public judging access.

See the [evidence checklist](CONTEST_EVIDENCE.md), [build-period disclosure](BUILD_PERIOD_DISCLOSURE_EN.md), [submission metadata](submission-manifest.json) and [official FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs).
