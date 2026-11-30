# MIRA — Submission Description

## Project and audience

**MIRA (Memory-Integrated Relationship Assistant)** is an Android interactive psychological horror experience for fans of AI characters and interactive fiction who want conversational continuity without uploading their private chat history.

Players chat with a fictional companion, choose Normal or Glitch mode and the effect intensity, allow each effect separately and decide which statements may be remembered. Model text cannot change those choices. Recovery and exit stay under the player's control.

The core value is a private conversation that can influence a cloud-directed fictional scene without sending the conversation itself.

## Why Firebase AI Logic

- Private dialogue uses Firebase AI Logic with ONLY_ON_DEVICE. Relevant source-checked memories and bounded recent context are prepared on the phone. Unsupported or unconfigured inference produces a notice, with no automatic cloud fallback.
- Story planning uses a separate ONLY_IN_CLOUD adapter. It receives abstract state only: stage, emotion, intensity, sequence and trigger, plus permitted effects, styles and recent plan or interruption metadata for the scene director that Glitch mode turns on. It has no access to conversations, memories or personal free text.
- Every cloud proposal must pass local type, bounds, sequence, consent, revision and cooldown validation. Scenes are short and always end in recovery.
- A local reply and bounded, display-only anomalies connect the character to the scene. Stored messages remain unchanged.
- Debug App Check and release Play Integrity providers are separated.

The official FAQ permits feature-specific local-only and cloud-only modes.

## Core scenario

Ordinary conversation → the player mentions another AI → a local jealousy event → an abstract cloud proposal → local validation → a private on-device reaction → a brief avatar, message or Unicode effect → return to normal chat.

Dialogue is generated dynamically; the event contract is deterministic. The demo video shows the English interface, mode and permission controls, recovery and continued conversation.

## Also included

- Encrypted local chat and memories, with memory search and correction
- A terminal or classic chat layout with appearance settings
- Avatar setup with cloud portraits (separate consent), photo import or the default vector avatar
- Opt-in, session-only eerie portrait candidates in Glitch mode: up to five images from the current AI-generated portrait. Imported photos are never sent. Tested with test doubles only, not with real cloud calls.
- UsageStats-based effects, voice chat, photo cleanup and memory quizzes, isolated document review and notification summaries

Android speech and face detection, ML Kit OCR and image labeling, and OpenCV face models run outside Firebase AI Logic. Organizer confirmation is pending for these auxiliary inference paths.

## Evidence and limits

- The demo video was recorded on a Galaxy S25+ with a local recording build that is not part of this repository. It shows horror portraits prepared in advance instead of live image generation, uses shortened scene intervals, drives the input automatically and adds sound effects in editing. Screens that block screen recording are summarized as slides. The on-device replies and cloud scene requests shown are real.

- On November 30, 2026 an instrumented check on a Galaxy S25+ reported the runtime model `nano-v4-fast`, SDK-confirmed on-device inference, Korean replies and correct recent-context recall. Its directed-scene decisions first failed and passed after a prompt and parser fix; on 30 small synthetic Korean and English lines, no line that should not play was chosen to play. English dialogue quality was not checked. [Device record](LOCAL_MODEL_DEVICE_VERIFICATION.md)
- An API 36 emulator run verified real cloud scene generation and recovery, with a test double for the on-device decision, and a debug App Check token exchange. [Cloud scene record](CLOUD_DIRECTOR_LIVE_CHECK.md)
- Emulator and unit-test scope, initial failures and follow-ups are recorded in the [feature report](FEATURE_VERIFICATION_2026-11-28.md).
- On November 30, 2026 a temporary instrumented run on the same Galaxy S25+ drove the real chat screen with real on-device and cloud models and an in-memory chat. With the scene director off, 3 of 3 scenes played and recovered; with it on, 3 of 3 did on the final build after fixes to draft handling (5 earlier attempts failed); a message about feeling unwell made no cloud request. The sample is small.
- Not yet verified: App Check on this phone (its token exchange was refused while calls still succeeded), production Play Integrity and server enforcement, and the third-party rights review.

## Materials

- Open-source license: [Apache License 2.0](../LICENSE)
- [Installation and testing instructions](TESTING_EN.md)
- [Existing work, build period and tools](BUILD_PERIOD_DISCLOSURE_EN.md)
- Repository and video links: [submission manifest](submission-manifest.json)

Development used OpenAI Codex, Anthropic Claude Code and Google Antigravity (Gemini) as AI coding assistants. Android, Firebase and Kotlin libraries and installed speech services remain under their own terms; see [licensing status](LICENSING_STATUS.md).

Official [requirements](https://firebasehybridaihackathon.devpost.com/), [rules](https://firebasehybridaihackathon.devpost.com/rules) and [FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs), reviewed November 28, 2026.
