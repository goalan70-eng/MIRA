# MIRA — Submission Description Draft

**Not ready to submit.** Physical-device Nano 4 inference, production App Check enforcement, the public repository, the third-party rights review, and the public video are pending.

## Project and audience

**MIRA-Memory-Integrated Relationship Assistant** is an Android interactive psychological horror experience for AI-character and narrative-game players who want conversational continuity without uploading their private chat history.

Players choose the character's ASSISTANT, COMPANION and OBSESSION stages, decide which statements may be remembered, and control fictional effects. The hidden expansion—Monitoring, Isolation, Retention, Attachment—is narrative framing. Consent, stage changes, recovery and exit remain controlled by the app and player.

The core value is a private conversation that can influence a cloud-directed fictional scene without sending the conversation itself. This is an entertainment experience; therapeutic benefit is not an evaluated claim.

## Why Firebase AI Logic

- Private dialogue uses Firebase AI Logic with ONLY_ON_DEVICE. Relevant source-checked memories and bounded recent context are prepared locally. Unsupported or unconfigured inference produces a notice, with no automatic cloud fallback.
- Story planning uses a separate ONLY_IN_CLOUD adapter. The allowlist contains stage, emotion, intensity and sequence, plus trigger, permitted effects/styles and session-only recent plan/interruption metadata when the optional director is explicitly enabled. The planner has no conversation/memory store access or personal free-text input. Ordered scenes pass local capability/time validation and end in mandatory recovery. An emulator run verified a real cloud plan and recovery with a test double for the local decision. The no-configuration demo uses authored mock plans.
- A structured proposal must pass local type, bounds, sequence, consent, revision and cooldown validation. Model text cannot change permissions or stages.
- A local response and bounded display-only anomalies connect the character to the scene. Canonical records remain intact and the UI recovers.
- Debug App Check and release Play Integrity providers are separated. Compiling these providers is not proof of successful attestation or server enforcement.

Feature-specific local-only and cloud-only modes are permitted in the official FAQ. The intended demo must show both actual on-device and actual cloud execution, not a scripted substitution.

## Core demonstrated scenario — recording pending

Ordinary conversation → user mentions another AI → local jealousy event → abstract cloud proposal → local validation → private local reaction → brief avatar/message/Unicode effect → normal chat recovery.

The demo will show the English interface, explicit stage/consent controls, reduced motion or immediate recovery, and continued conversation. Exact dialogue is generated dynamically; the event contract is deterministic.

## Implemented but outside the core demo

Encrypted local chat/memory, memory search/correction, appearance presets and the lightweight vector avatar are implemented. An authorized emulator run generated and applied a cloud portrait. Cloud portrait generation requires separate consent. A single generated portrait does not provide automatically rigged eyes or mouth.

Optional features include UsageStats, Android speech, photo cleanup and quizzes, isolated document review, a share relay, notification summaries, and cloud-designed games. Android speech and face detection, ML Kit OCR and image labeling, and OpenCV face models run outside Firebase AI Logic. Organizer confirmation is pending for these auxiliary inference paths in the submitted build.

## Current evidence

- An API 36 emulator run verified Firebase cloud scene generation and recovery, with a test double for the local playback decision. [Scene verification](CLOUD_DIRECTOR_LIVE_CHECK.md)
- The Firebase cloud game director generated a Korean quiz and an English branching adventure. The app validated and played both locally. Debug App Check token exchange succeeded. Production Play Integrity and server enforcement remain pending. [Game verification](CLOUD_GAME_DIRECTOR_VERIFICATION.md)
- Device-side Gemini Nano 4 inference and the complete physical-device hybrid flow remain pending. [Device verification](LOCAL_MODEL_DEVICE_VERIFICATION.md)
- The feature report records emulator and unit-test scope, initial failures and follow-up results. [Feature verification](FEATURE_VERIFICATION_2026-11-28.md)

## Submission assets — pending

- Open-source license: [Apache License 2.0](../LICENSE). Public repository: not provided.
- Public English/English-subtitled YouTube video, at most 180 seconds: not recorded/uploaded.
- English installation and testing instructions: [draft](TESTING_EN.md).
- Build-period and pre-existing work disclosure: [draft](BUILD_PERIOD_DISCLOSURE_EN.md).
- Actual URLs and measured video length belong in [submission manifest](submission-manifest.json); null means missing, not a placeholder link.

Development uses Codex. Standard Android/Firebase/Kotlin libraries and installed speech services must be disclosed under their own terms; an application license does not replace their rights or distribution conditions. See [licensing status](LICENSING_STATUS.md).

Official [requirements](https://firebasehybridaihackathon.devpost.com/), [rules](https://firebasehybridaihackathon.devpost.com/rules) and [FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs), reviewed November 28, 2026.
