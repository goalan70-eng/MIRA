# MIRA

**MIRA (Memory-Integrated Relationship Assistant)** is an Android interactive psychological horror experience that pairs private on-device conversation with abstract, cloud-directed storytelling. The conversation stays ordinary. Sometimes, after a reply, a cursor lands in the wrong place or a fragment of text lingers in another message. The interface recovers and the conversation continues. Screen effects and separately permitted outside-app notifications are fiction, and you can stop them or leave at any time. MIRA is an entry in the Firebase Hybrid AI Hackathon 2026.

It is made for fans of AI characters and interactive fiction who want continuity without uploading their private chat history. Developer: SUNGHO CHOI. Application ID: `com.aislebyte.mira`.

## Demo video

[Watch on YouTube](https://youtu.be/MPumsHDyI80)

The video was recorded on a Galaxy S25+ with a local recording build that is not part of this repository. It shows horror portraits prepared in advance instead of live image generation, uses shortened scene intervals, drives the input automatically and adds sound effects in editing. Screens that block screen recording are summarized as slides. The on-device replies and cloud scene requests shown are real.

## Status (November 30, 2026)

- **On-device AI:** on a Galaxy S25+, the runtime reported the model `nano-v4-fast`, with SDK-confirmed on-device Korean replies, recent-context recall and directed-scene decisions after a prompt fix on November 30. [Device record](docs/LOCAL_MODEL_DEVICE_VERIFICATION.md)
- **Hybrid flow:** on the same phone, on-device replies, real cloud scenes, validation, playback and recovery worked with the AI scene director both off and on, in a temporary instrumented run with an in-memory chat. Earlier emulator runs also verified cloud scenes and a debug App Check token exchange.
- **Not yet verified:** App Check on this phone (its token exchange was refused), App Check enforcement and the third-party rights review.

Scripted dialogue is always labeled and never counts as model inference.

## First launch

1. Choose a language, then a **Terminal** or **Classic chat** layout. The English-only competition build skips this step and opens in the terminal layout.
2. Set up MIRA's avatar, or skip it. Seven one-question screens cover look, mood, hair length, hair color, eyes, outfit and art style. A cloud-enabled build can then create three portraits after your consent. You can also import your own photo or keep the default avatar.

The app and the scripted demo work without a Firebase configuration file. By default, replies use the **real on-device path, with chat saving off, horror effects off and cloud off**. A real inference request without the setup ends with a setup notice; the app never invents a sentence that looks like an AI reply.

To try the interface, choose **Scripted demo** in the `MIRA` title menu. Demo mode is labeled at the top, and each demo reply is labeled next to its text. Send "I talked to another AI" to get one reply, a screen effect and then the original conversation. **Recover now**, cancelling the request, exiting or going to the background stops an effect.

## How it works

- **Private dialogue** uses Firebase AI Logic with `ONLY_ON_DEVICE`, requesting the Nano 4 Fast preview. A stable on-device model can be selected in diagnostics. There is no cloud fallback for private chat. Memories are saved only when you choose them, and each keeps its source.
- **Story planning** is a separate `ONLY_IN_CLOUD` adapter. It receives abstract state: stage, emotion, intensity, sequence and trigger. When the AI scene director is on, it also receives the allowed effects and styles and recent plan or interruption metadata. It receives no dialogue, memories, free text or database access.
- **The app stays in control.** Local code validates every proposal for consent, bounds, cooldown, revision and event uniqueness before anything is shown.
- **Effects are display-only.** They never change stored messages, copied text or speech. You can recover immediately, reduce motion or leave.

See the [architecture and data boundaries](docs/ARCHITECTURE.md).

## Using the app

- **Settings → Chat mode:** choose Normal or Glitch, then Mild or Moderate intensity. Both modes use the same conversational tone. With motion enabled, brief offline glitches appear three to seven turns apart in Glitch mode.
- **Glitch effects:** Glitch mode applies the portrait close-up and afterimage, chat effects, the AI scene director and eerie portraits without separate switches. Effect style (Varied, Fracture, Echo, Signal loss), Afterimages & signal loss, Glitch sound effects, a jump scare over other apps and outside-app story notifications remain your choice. Overlay and notification effects need Android permission; Android decides when a notification appears. These options apply to the current session.
- **Settings → Data controls:** chat saving, chosen memories, recall in chat and, in cloud builds, consent for cloud scenes. With saving allowed, the current and later chats are encrypted on the device. With memory saving also allowed, press **Remember** on your own message. Withdrawing consent deletes the linked records.
- **Settings → Appearance:** layout, Gothic, Mincho-style or monospace fonts, 90 to 140% text size, four recommended styles (Classic dark, Warm paper, Soft sage, Quiet night), background presets or a custom `#RRGGBB` color, and Reduce motion. Android's animation-off setting is also respected. These choices are stored on the device.
- Optional tools: voice chat, photo cleanup and memory quizzes, isolated document review, notification summaries and effects based on time spent in other AI apps.

Effect details: [close-up and notices](docs/STAGE3_HORROR_EFFECTS.md), [styles and samples](docs/HORROR_VARIETY.md), [AI scene director](docs/AUTOMATIC_SCENE_DIRECTOR.md).

## Other AI app usage

In Settings → **Other AI app usage**, turn on **Allow usage-based effects** and grant Android usage access. It works only in Glitch mode and is off by default. If you use the official ChatGPT, Claude or Gemini apps for two minutes or more in total and return to MIRA, a validated scene can play, within a 15 minute window and a 30 minute cooldown. App names, package names, usage times and detailed records are never sent to a model or kept as history. The scene is chosen by on-device rules. Turning the consent off stops collection and any running effect.

## Voice chat

Enable voice from the microphone in the chat or in Settings → **Voice chat**. It uses only on-device speech recognition and installed offline speech synthesis and is off by default. Recognized text goes into the input box for you to review and send; it is never sent automatically. Leaving the app, cancelling, deleting data or changing permissions stops voice. Voice quality on physical devices and precise lip sync are not claimed from automated results.

## Cloud features

All cloud features are off by default. Each needs a build flag, your own Firebase project and the relevant in-app consent, and calls may incur charges.

| Build flag | Feature |
|---|---|
| `-PenableCloud=true` | Cloud story scenes and the scene director |
| `-PenableAvatarCloud=true` | Cloud avatar portraits |
| `-PenableGameCloud=true` | Optional photo-quiz rule suggestion. Gemini receives a fixed request and no photos, metadata, questions, answers or scores |

Cloud story requests have a 60 second cooldown, a per-request timeout and a minimum scene interval you choose in Settings (1, 5, 15 or 30 minutes; default 5). Avatar generation sends only the fixed appearance choices, and you pick which preview to apply.

**Eerie portrait candidates** need both the story and avatar flags.

- Eerie portraits are made automatically in Glitch mode. Allowing Glitch mode is the consent to send the AI portrait generated in this version, which Settings states, and it may incur charges.
- Imported photos are never sent, and the scripted demo makes no requests.
- Leaving Glitch mode or cancelling in avatar settings stops it.
- It makes at most five candidates per portrait, two at a time. Glitch scenes show them in turn, and you can pick which appears next in avatar settings. Candidates are stored encrypted in app-private storage.
- Quota, authentication, connection and setup errors stop further requests without automatic retry. Cancelling keeps finished images.
- It continues with a notification after you leave, within Android's short-service limit of about three minutes.
- This feature has been tested with test doubles only, not with real cloud calls.

## Firebase setup for real inference

1. In the Firebase console, register the Android app `com.aislebyte.mira` and configure the Gemini Developer API in AI Logic.
2. Put the downloaded configuration at `app/google-services.json`. The Google Services plugin is applied only when it exists. The file is not committed to Git.
3. Register and enforce App Check. Debug builds use the Debug provider and release builds use Play Integrity. Register debug tokens in the console and never put them in documents, Git or shared logs.
4. On a supported device, check that AICore, the OS and the model are ready. If the model is downloadable, use the download button in the app.
5. Measure real inference results, language quality, conversation length and latency separately. Emulator or scripted tests are not Nano verification.

Private dialogue is `ONLY_ON_DEVICE` and never switches to the cloud, even when the model is unready, unsupported or times out. The app requests `OnDeviceModelOption.PREVIEW_FAST`, but AICore chooses the actual model for the device; Nano 4 is not guaranteed on unsupported devices. A step-by-step guide is available [in Korean](docs/FIREBASE_SETUP_KO.md).

## Build

Use Java 21, Android SDK 36 with the minor SDK and build tools listed in `app/build.gradle.kts`, and the included Gradle wrapper. Set your SDK path in `local.properties`. The first build downloads dependencies and generates no AI content.

```text
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

For the English-only competition APK:

```text
./gradlew :app:assembleDebug -PcompetitionEnglish=true
```

The APK is written to `app/build/outputs/apk/debug/app-debug.apk` and needs Android API 31 or later. Installing it does not imply Gemini Nano 4 support. Without a Firebase configuration, on-device mode shows a setup notice instead of inventing a reply, and the scripted demo remains available for interface checks. See the [installation and testing guide](docs/TESTING_EN.md). The `dev.ps1` helper script reflects the developer's Windows tool paths.

| Component | Pinned version |
|---|---|
| Gradle / AGP | 8.14.4 / 8.13.1 |
| Kotlin / Compose compiler | 2.4.0 |
| D8/R8 override | 9.1.57 |
| Compile / target / min SDK | 36.1 / 36 / 31 |
| Build Tools | 36.1.0 |
| Compose BOM | 2025.10.01 |
| Activity / Lifecycle | 1.11.0 / 2.9.4 |
| Room | 2.8.3 |
| kotlin-metadata-jvm for the Room processor | 2.4.0 |
| Firebase AI / ondevice | 18.2.0 / 16.0.0-beta08 |
| Firebase App Check | 20.1.0 |
| Coroutines / JUnit | 1.10.2 / 4.13.2 |

## Submission documents

- [Submission description](docs/SUBMISSION_EN.md)
- [Installation and testing](docs/TESTING_EN.md)
- [Demo script](docs/DEMO_SCRIPT_EN.md)
- [Existing work, build period and tools](docs/BUILD_PERIOD_DISCLOSURE_EN.md)
- [Feature verification record](docs/FEATURE_VERIFICATION_2026-11-28.md) and [verification summary](docs/verification-summary.json)
- [Evidence checklist](docs/CONTEST_EVIDENCE.md)

Other dated development and verification records in `docs` are mostly written in Korean.

## License and third-party components

Copyright 2026 SUNGHO CHOI. MIRA's own source is licensed under the [Apache License 2.0](LICENSE); see [NOTICE](NOTICE). Third-party SDKs, models, data and images keep their own licenses and terms; see [licensing status](docs/LICENSING_STATUS.md).

Android speech recognition and synthesis, Android face detection, ML Kit OCR and image labeling, and the bundled OpenCV face models run outside Firebase AI Logic. Organizer confirmation of their eligibility is pending.

Photo memory quizzes use an offline extract of [Natural Earth Populated Places 1:10m, v5.1.2](https://www.naturalearthdata.com/downloads/10m-cultural-vectors/10m-populated-places/). The bundled table contains city and town points, country codes, and English and Korean names. A match means proximity within 25 km, not an administrative boundary or street address. The data are [public domain](https://www.naturalearthdata.com/about/terms-of-use/).
