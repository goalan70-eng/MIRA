# MIRA

MIRA is a private AI companion with an optional interface-horror mode. The conversation stays ordinary. After a reply, a cursor can land in the wrong place or a fragment of text can linger in another message. The interface recovers and the conversation continues.

For an English-only competition APK, build with `./gradlew :app:assembleDebug -PcompetitionEnglish=true`. This pins the app interface, new replies, and voice language to English even on a Korean phone or in an existing room. The regular build retains language selection. Android-owned screens follow the device language.


On first launch you can answer a few appearance questions and pick one of three cloud portraits, in any style including realistic, or keep the default avatar. [Verification record](docs/FEATURE_VERIFICATION_2026-11-28.md)

Developer: SUNGHO CHOI. Current package: `com.aislebyte.mira`; workspace: `D:/Project/MIRA`. See [identity migration and fresh verification](docs/IDENTITY_MIGRATION.md). Historical raw evidence retains its original identifiers.

**MIRA-Memory-Integrated Relationship Assistant** is an Android interactive psychological horror experience combining private on-device conversation with abstract cloud-directed storytelling.

**Development status:** emulator runs verified Firebase cloud scene generation and debug App Check token exchange. Physical-device Nano 4 inference, production App Check enforcement, the public repository and public video are pending. Scripted dialogue is explicitly labeled. Android speech-engine tests do not prove Gemini Nano execution.

## Core architecture

- Firebase AI Logic ONLY_ON_DEVICE for private dialogue and consent-aware, source-grounded memories. No automatic cloud fallback for private chat.
- A separate ONLY_IN_CLOUD story planner receives stage, emotion, intensity and sequence. With the session-only AI director explicitly enabled, the allowlist also includes trigger, permitted effects/styles and recent plan/interruption metadata. It receives no dialogue, memory, personal free text or store access.
- Photo memory quizzes run on device. In a build with `-PenableGameCloud=true`, players can optionally ask Gemini to choose a question focus and two to four choices before selecting photos. This sends a fixed rule request. The director receives no photos, metadata, permissions, questions, answers or scores.
- Optional eerie portrait candidates require a build with `-PenableCloud=true -PenableAvatarCloud=true`. The setting **Auto-create eerie portraits (cloud)** is off by default and resets when the app restarts. Turning it on consents to sending the AI portrait generated in this version and may incur charges. It runs only in Glitch mode with avatar effects or the jump scare enabled, makes at most five candidates per portrait (two at a time, each with a text direction request and an image edit), applies the first one and lets you choose another in avatar settings. Candidates are stored encrypted in app-private storage. Quota, authentication, connection and setup errors stop further requests, with no automatic retry. Cancelling or turning a condition off stops the batch and keeps finished images. It continues with a notification after you leave, within Android's short-service limit of about three minutes. Imported photos are never sent, and the scripted demo makes no requests. Tested with test doubles only, not with real cloud calls.
- Local code validates proposals and controls stage, consent, bounds, cooldown, revisions, event uniqueness and recovery.
- Temporary character/message/Unicode effects never alter canonical chat records. The player can recover, reduce motion and exit.
- Choose Normal or Glitch directly under Settings → Chat mode. Both use the same conversational tone. The empty chat also links to the mode selector. With motion enabled, ambient glitches appear three to seven turns apart and never repeat the previous effect immediately. These brief effects work offline.
- Optional Glitch mode effects include a brief current-avatar close-up and session-only outside-app fictional notices. Close-ups and notices default off; notices require Android permission and use authored local copy without reading another app or calling a model. Android controls delivery timing and presentation. See the [implementation and verification record](docs/STAGE3_HORROR_EFFECTS.md).
- Unicode styles include Fracture, Echo and Signal loss, with deterministic variation across events. Separately enabled screen artifacts add static bands, offset borders or scanlines and a short fictional caption at Moderate intensity. Reduced motion suppresses them. Copy, speech, accessibility and history keep canonical text; the captions are authored text, not new audio or model output. See [effects, samples and verification](docs/HORROR_VARIETY.md).
- The optional AI scene director proposes 2–4 allowlisted steps and timings, followed by mandatory local recovery within a 1.5–3 second scene. Local validation enforces current permissions, manual style, bounds, cooldown and request freshness. Reduced motion skips planning; interruption caps the next plan at Mild. Explicit scripted demo uses authored mock plans, never a cloud fallback. See [setup, evidence and limits](docs/AUTOMATIC_SCENE_DIRECTOR.md).
- App identity: com.aislebyte.mira. Developer: SUNGHO CHOI. Workspace: D:/Project/MIRA; Gradle project: MIRA.

The intended audience is AI-character and interactive-story players who want continuity without uploading their private conversation history. See the [English description](docs/SUBMISSION_EN.md) and [original demo plan](docs/DEMO_SCRIPT_EN.md).

## Build

Use Java 21, Android SDK 36 with the minor SDK/build tools specified in app/build.gradle.kts, and the checked-in Gradle wrapper. Provide your local SDK path without committing local.properties. First-time dependency downloads may require network access; a build does not generate AI content.

```text
./gradlew :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug
```

On Windows, use gradlew.bat or the configured D: development helpers:

```powershell
./dev.ps1 verify
./dev.ps1 readiness
./dev.ps1 firebase
```

APK: app/build/outputs/apk/debug/app-debug.apk. Install on an explicitly selected Android API31+ device. API compatibility does not imply Nano 4 support. Follow the [English testing guide](docs/TESTING_EN.md) for targeted installation and Firebase/App Check setup.

Without real Firebase configuration, On-device AI reports setup/availability rather than inventing a reply. Explicit Scripted demo is available for UI-only checks. Cloud features default off; actual model calls require separate authorization and the relevant in-app consent.

## Reproduction and submission

- [English installation/testing](docs/TESTING_EN.md)
- [Build-period and third-party disclosure draft](docs/BUILD_PERIOD_DISCLOSURE_EN.md)
- [Submission asset metadata](docs/submission-manifest.json): missing URLs/duration are null; no fictional links
- [Evidence checklist](docs/CONTEST_EVIDENCE.md) and [dated verification records](docs/verification-summary.json)
- [Korean roadmap](docs/DEVELOPMENT_ROADMAP.md) and [submission readiness](docs/SUBMISSION_READINESS.md)

Android speech recognition and synthesis, Android face detection, ML Kit OCR and image labeling, and the bundled OpenCV face models run outside Firebase AI Logic. Their eligibility in the submitted build is pending organizer confirmation. Android app-usage statistics are a separate platform integration. [Submission readiness](docs/SUBMISSION_READINESS.md)

Copyright 2026 SUNGHO CHOI. MIRA's own source is under the [Apache License 2.0](LICENSE); see [NOTICE](NOTICE). Third-party SDKs, models, data and images keep their own licenses and terms, and the rights review is not finalized. Do not describe this draft workspace as already published or cleared for the contest. Never publish App Check secrets, service-account keys, private user data or raw token-bearing Logcat. See [licensing status](docs/LICENSING_STATUS.md).


Photo memory quizzes use an offline extract of [Natural Earth Populated Places 1:10m, v5.1.2](https://www.naturalearthdata.com/downloads/10m-cultural-vectors/10m-populated-places/). The bundled table contains city and town points, country codes, and English and Korean names (English fallback). A match means proximity within 25 km, not an administrative boundary or street address. The data are [public domain](https://www.naturalearthdata.com/about/terms-of-use/).
