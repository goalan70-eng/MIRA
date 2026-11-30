# MIRA — Existing Work and Build-Period Disclosure

**Owner review pending.** This is not an assertion that every file was newly authored during the contest. The official submission window starts November 11, 2026 at 1:30 PM Pacific; the deadline is November 30 at 2:00 PM Pacific.

## Project identity and history limits

The project is now named MIRA, developed by SUNGHO CHOI. On November 15, 2026, the Android application ID changed to com.aislebyte.mira and the workspace moved to a new folder. This continues the existing implementation. Earlier raw logs and source-hash snapshots retain the identifiers used at their execution time; they do not verify the renamed build.

The Git history in this repository starts on November 20, 2026 with an import of the existing implementation (commit `fae6d71`). Work before that import is not visible in the history. Dated reports and source hashes document work, but file timestamps and AI-generated progress notes do not by themselves establish authorship, ownership or a complete pre-contest baseline. The owner must identify any earlier code or assets.

## Work recorded in the preparation period

Rows dated November 13–28 come from dated reports; rows for November 29–30 come from the Git history. The owner will confirm when each component originated.

| Area | Recorded work | Evidence and limits |
|---|---|---|
| Core interaction | Personality, ordered turns, emotion, structured story validation, display-only effects and recovery | INTEGRATED_MIRA_EXPERIENCE.md; model providers were mocked/scripted for tests |
| Storage and recall | Encrypted local records, source/consent-aware retrieval and revision invalidation | LOCAL_STORAGE_IMPROVEMENTS.md, MEMORY_RECALL_IMPROVEMENTS.md |
| Optional character and usage | Cloud portrait adapter/preview/apply and local aggregate UsageStats trigger | CLOUD_AVATAR_IMPLEMENTATION.md, APP_USAGE_JEALOUSY.md; the Sprint 3 emulator generated three cloud portraits and verified persistence of the selected one in the November 28 feature report |
| Speech and UI | Installed Android speech engines, synthetic PCM recognition, controls, settings, appearance and chat presentation | KOREAN_VOICE_VERIFICATION.md, VOICE_CHAT_POLISH.md, SETTINGS_REDESIGN.md, CHAT_APP_REFERENCE_REFRESH.md |
| Reviewed corrections | Full-memory budgeting, persistence acknowledgment, status refresh, deletion notices and navigation | FIVE_REVIEW_FIXES.md; actual model behavior still pending |
| Firebase preparation and identity | Config import/status helper, certificate fingerprints, opt-in token test, MIRA branding | FIREBASE_PREPARATION_RESULTS.md, mira-name-results.json |
| Photo cleanup and memory quiz (November 25–28) | Duplicate and reference-person review, Android trash confirmation, local photo quiz with optional location clues | [Feature verification](FEATURE_VERIFICATION_2026-11-28.md), synthetic emulator fixtures |
| Isolated documents and capture search (November 25–28) | Local PDF/text review, Korean and English OCR, source locations and redacted export | [Feature verification](FEATURE_VERIFICATION_2026-11-28.md), synthetic emulator fixtures |
| Notification briefing (November 25–28); a share relay built then was removed on November 30 | Selected-app notifications and access revocation; Android share intake remains for redaction | [Feature verification](FEATURE_VERIFICATION_2026-11-28.md). External chatbot delivery and retrieval remain pending. |
| Submission preparation | Revised priorities, English documents, demo and evidence plan, offline metadata checks | SUBMISSION_READINESS.md and the Git history |
| Workspace, backups and license (November 29) | Terminal workspace, encrypted room backups, data-integrity fixes and the Apache-2.0 license | Commits `958e643`, `5e799ab`, `a8a967b` (958e643 also added a mini-game feature that was later removed) |
| Glitch scenes, avatars and interface (November 30) | Background and batch glitch portraits, notification fixes, clearer wording, a frameless terminal portrait, one-question avatar setup and removal of the mini-game feature | Commits `f7bcf82` through `df06019` |
| Physical device (November 30) | Galaxy S25+ checks (`nano-v4-fast`): fixed the on-device scene decision and cloud draft handling, then ran the hybrid flow | LOCAL_MODEL_DEVICE_VERIFICATION.md |

## External tools, libraries and assets

- AI coding assistants: OpenAI Codex, Anthropic Claude Code and Google Antigravity (Gemini), used alongside standard Android Studio, Gradle and Kotlin tooling. Several commits carry a Claude co-author line.
- Firebase AI Logic/App Check, Jetpack Compose/Room/Lifecycle, coroutines and test libraries retain their respective terms.
- Installed Android/Google speech services supply speech recognition and synthesis. The APK includes OpenCV, the YuNet and SFace ONNX weights, and ML Kit OCR and image labeling. YuNet is MIT-licensed. SFace and OpenCV include Apache-2.0 license copies. [Model sources and notices](../app/src/main/assets/person_photo_models/SOURCES.md)
- The bundled `quiz-places.tsv` is a place-name dataset derived from Natural Earth public-domain data. [Dataset](../app/src/main/resources/com/aislebyte/mira/photos/quiz-places.tsv) · [Natural Earth terms](https://www.naturalearthdata.com/about/terms-of-use/)
- Legacy chatbot engineering notes informed design decisions. The legacy project is a read-only reference; the owner must review any actual source or asset reuse instead of assuming permission from a report.
- Original vector artwork, synthetic test fixtures and user-selected generated portraits must be distinguished. Private user assets and conversations are not automatically licensed for repository publication.

## Required owner completion

- Identify the pre-window baseline and list any reused code/assets with sources and applicable permissions.
- Review which dated changes actually occurred inside the submission period.
- Confirm third-party notices alongside the root [Apache License 2.0](../LICENSE) (Copyright 2026 SUNGHO CHOI, [NOTICE](../NOTICE)). See [licensing status](LICENSING_STATUS.md).
- Establish the reviewed public source history and freeze the submitted version before the deadline.
- Update this draft and mark existing_work_disclosure_reviewed only after the review. A flag in JSON does not establish provenance.
