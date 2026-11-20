# MIRA — Submission Description Draft

**Not ready to submit.** Genuine Firebase Gemini inference, App Check runtime evidence, the project license/public repository, and the public video are pending. Replace pending fields only after actual verification.

## Project and audience

**MIRA-Memory-Integrated Relationship Assistant** is an Android interactive psychological horror experience for AI-character and narrative-game players who want conversational continuity without uploading their private chat history.

Players choose the character's ASSISTANT, COMPANION and OBSESSION stages, decide which statements may be remembered, and control fictional effects. The hidden expansion—Monitoring, Isolation, Retention, Attachment—is narrative framing. Consent, stage changes, recovery and exit remain controlled by the app and player.

The core value is a private conversation that can influence a cloud-directed fictional scene without sending the conversation itself. This is an entertainment experience; therapeutic benefit is not an evaluated claim.

## Why Firebase AI Logic

- Private dialogue uses Firebase AI Logic with ONLY_ON_DEVICE. Relevant source-checked memories and bounded recent context are prepared locally. Unsupported or unconfigured inference produces a notice, with no automatic cloud fallback.
- Story planning uses a separate ONLY_IN_CLOUD adapter. The allowlist contains stage, emotion, intensity and sequence, plus trigger, permitted effects/styles and session-only recent plan/interruption metadata when the optional director is explicitly enabled. The planner has no conversation/memory store access or personal free-text input. Ordered scenes pass local capability/time validation and end in mandatory recovery. Genuine cloud execution remains unverified; the no-configuration demo uses explicitly authored mock plans.
- A structured proposal must pass local type, bounds, sequence, consent, revision and cooldown validation. Model text cannot change permissions or stages.
- A local response and bounded display-only anomalies connect the character to the scene. Canonical records remain intact and the UI recovers.
- Debug App Check and release Play Integrity providers are separated. Compiling these providers is not proof of successful attestation or server enforcement.

Feature-specific local-only and cloud-only modes are permitted in the official FAQ. The intended demo must show both actual on-device and actual cloud execution, not a scripted substitution.

## Core demonstrated scenario — recording pending

Ordinary conversation → user mentions another AI → local jealousy event → abstract cloud proposal → local validation → private local reaction → brief avatar/message/Unicode effect → normal chat recovery.

The demo will show the English interface, explicit stage/consent controls, reduced motion or immediate recovery, and continued conversation. Exact dialogue is generated dynamically; the event contract is deterministic.

## Implemented but outside the core demo

Encrypted local chat/memory, memory search/correction, appearance presets and the lightweight vector avatar are implemented. Cloud avatar generation/preview/apply is implemented but genuine generation remains unverified and requires separate authorization. A single generated portrait does not provide automatically rigged eyes or mouth.

Optional UsageStats jealousy and Android on-device STT/TTS are retained from development. Positive usage events were tested synthetically. Speech synthesis/recognition used actual Android speech engines, including a synthetic Korean PCM fixture; these are not Firebase Gemini inference. The organizer's interpretation of auxiliary speech under the all-inference-through-Firebase condition is pending. Omitting speech footage does not itself establish eligibility.

## Current evidence

- Latest recorded unit results: core 98, app debug/release 99 each. Dates, fresh execution and cached reuse are distinguished in the linked reports.
- The latest full API36 emulator run contained 68 tests: 67 passed and one model-installation administration test was skipped. Later branding changes and the new opt-in App Check test were compiled; the full suite was not rerun for those changes.
- Newer local metadata/build checks do not establish Nano 4, cloud model, App Check or physical-device success.
- Scripted mode is explicitly selected and labeled; it does not infer facts or prove real memory quality.

See [verification records](verification-summary.json), [review-fix evidence](FIVE_REVIEW_FIXES.md), [Firebase preparation](FIREBASE_PREPARATION_RESULTS.md) and [evidence checklist](CONTEST_EVIDENCE.md).

## Submission assets — pending

- Public repository and open-source license: not provided.
- Public English/English-subtitled YouTube video, at most 180 seconds: not recorded/uploaded.
- English installation and testing instructions: [draft](TESTING_EN.md).
- Build-period and pre-existing work disclosure: [draft](BUILD_PERIOD_DISCLOSURE_EN.md).
- Actual URLs and measured video length belong in [submission manifest](submission-manifest.json); null means missing, not a placeholder link.

Development uses Codex. Standard Android/Firebase/Kotlin libraries and installed speech services must be disclosed under their own terms; an application license does not replace their rights or distribution conditions. See [licensing status](LICENSING_STATUS.md).

Official [requirements](https://firebasehybridaihackathon.devpost.com/), [rules](https://firebasehybridaihackathon.devpost.com/rules) and [FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs), reviewed November 15, 2026.
