# MIRA

**MIRA (Memory-Integrated Relationship Assistant)** is an Android interactive psychological horror experience that pairs private on-device conversation with abstract, cloud-directed storytelling. The conversation stays ordinary. Sometimes, after a reply, a cursor lands in the wrong place or a fragment of text lingers in another message. The interface recovers and the conversation continues.

It is made for fans of AI characters and interactive fiction who want continuity without uploading their private chat history. Developer: SUNGHO CHOI. Application ID: `com.aislebyte.mira`.

## Status (November 30, 2026)

- **On-device AI:** on a Galaxy S25+, the runtime reported the model `nano-v4-fast`, with SDK-confirmed on-device Korean replies, recent-context recall and directed-scene decisions after a prompt fix on November 30. [Device record](docs/LOCAL_MODEL_DEVICE_VERIFICATION.md)
- **Hybrid flow:** on the same phone, on-device replies, real cloud scenes, validation, playback and recovery worked with the AI scene director both off and on, in a temporary instrumented run with an in-memory chat. Earlier emulator runs also verified cloud scenes and a debug App Check token exchange.
- **Not yet verified:** App Check on this phone (its token exchange was refused), App Check enforcement and the third-party rights review.

Scripted dialogue is always labeled and never counts as model inference.

## First launch

1. Choose a language, then a **Terminal** or **Classic chat** layout. The English-only competition build skips this step and opens in the terminal layout.
2. Set up MIRA's avatar, or skip it. Seven one-question screens cover look, mood, hair length, hair color, eyes, outfit and art style. A cloud-enabled build can then create three portraits after your consent. You can also import your own photo or keep the default avatar.

## How it works

- **Private dialogue** uses Firebase AI Logic with `ONLY_ON_DEVICE`, requesting the Nano 4 Fast preview. A stable on-device model can be selected in diagnostics. There is no cloud fallback for private chat. Memories are saved only when you choose them, and each keeps its source.
- **Story planning** is a separate `ONLY_IN_CLOUD` adapter. It receives abstract state: stage, emotion, intensity, sequence and trigger. When the AI scene director is on, it also receives the allowed effects and styles and recent plan or interruption metadata. It receives no dialogue, memories, free text or database access.
- **The app stays in control.** Local code validates every proposal for consent, bounds, cooldown, revision and event uniqueness before anything is shown.
- **Effects are display-only.** They never change stored messages, copied text or speech. You can recover immediately, reduce motion or leave.

## Using the app

- **Settings → Chat mode:** choose Normal or Glitch, then Mild or Moderate intensity. Both modes use the same conversational tone. With motion enabled, brief offline glitches appear three to seven turns apart in Glitch mode.
- **Glitch effects:** Glitch mode applies the portrait close-up and afterimage, chat effects, the AI scene director and eerie portraits without separate switches. Effect style (Varied, Fracture, Echo, Signal loss), Afterimages & signal loss, Glitch sound effects, a jump scare over other apps and outside-app story notifications remain your choice. Overlay and notification effects need Android permission. These options apply to the current session.
- **Settings → Data controls:** chat saving, chosen memories, recall in chat and, in cloud builds, consent for cloud scenes.
- **Settings → Appearance:** layout, fonts, background and Reduce motion.
- Optional tools: voice chat, photo cleanup and memory quizzes, isolated document review, notification summaries and effects based on time spent in other AI apps.

Effect details: [close-up and notices](docs/STAGE3_HORROR_EFFECTS.md), [styles and samples](docs/HORROR_VARIETY.md), [AI scene director](docs/AUTOMATIC_SCENE_DIRECTOR.md).

## Cloud features

All cloud features are off by default. Each needs a build flag, your own Firebase project and the relevant in-app consent, and calls may incur charges.

| Build flag | Feature |
|---|---|
| `-PenableCloud=true` | Cloud story scenes and the scene director |
| `-PenableAvatarCloud=true` | Cloud avatar portraits |
| `-PenableGameCloud=true` | Optional photo-quiz rule suggestion. Gemini receives a fixed request and no photos, metadata, questions, answers or scores |

**Eerie portrait candidates** need both the story and avatar flags.

- Eerie portraits are made automatically in Glitch mode. Allowing Glitch mode is the consent to send the AI portrait generated in this version, which Settings states, and it may incur charges.
- Imported photos are never sent, and the scripted demo makes no requests.
- Leaving Glitch mode or cancelling in avatar settings stops it.
- It makes at most five candidates per portrait, two at a time. Glitch scenes show them in turn, and you can pick which appears next in avatar settings. Candidates are stored encrypted in app-private storage.
- Quota, authentication, connection and setup errors stop further requests without automatic retry. Cancelling keeps finished images.
- It continues with a notification after you leave, within Android's short-service limit of about three minutes.
- This feature has been tested with test doubles only, not with real cloud calls.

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

## Submission documents

- [Submission description](docs/SUBMISSION_EN.md)
- [Installation and testing](docs/TESTING_EN.md)
- [Demo script](docs/DEMO_SCRIPT_EN.md)
- [Existing work, build period and tools](docs/BUILD_PERIOD_DISCLOSURE_EN.md)
- [Feature verification record](docs/FEATURE_VERIFICATION_2026-11-28.md) and [verification summary](docs/verification-summary.json)

## License and third-party components

Copyright 2026 SUNGHO CHOI. MIRA's own source is licensed under the [Apache License 2.0](LICENSE); see [NOTICE](NOTICE). Third-party SDKs, models, data and images keep their own licenses and terms; see [licensing status](docs/LICENSING_STATUS.md).

Android speech recognition and synthesis, Android face detection, ML Kit OCR and image labeling, and the bundled OpenCV face models run outside Firebase AI Logic. Organizer confirmation of their eligibility is pending.

Photo memory quizzes use an offline extract of [Natural Earth Populated Places 1:10m, v5.1.2](https://www.naturalearthdata.com/downloads/10m-cultural-vectors/10m-populated-places/). The bundled table contains city and town points, country codes, and English and Korean names. A match means proximity within 25 km, not an administrative boundary or street address. The data are [public domain](https://www.naturalearthdata.com/about/terms-of-use/).
