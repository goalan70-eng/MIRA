# MIRA — Existing Work and Build-Period Disclosure Draft

**Owner review pending.** This is not an assertion that every file was newly authored during the contest. The official submission window starts November 11, 2026 at 1:30 PM Pacific; the deadline is November 30 at 2:00 PM Pacific.

## Project identity and history limits

The project is now named MIRA, developed by SUNGHO CHOI. On November 15, 2026, the Android application ID changed to com.aislebyte.mira and the workspace moved to D:/Project/MIRA. This continues the existing implementation. Earlier raw logs and source-hash snapshots retain the identifiers used at their execution time; they do not verify the renamed build.

At preparation time the local repository had no initial commit or remote. Dated reports and before/after source hashes document work, but filesystem timestamps and AI-generated progress statements do not independently establish authorship, ownership or the complete pre-contest baseline. The owner must identify any earlier code/assets and review the period summary before submission.

## Work recorded in the preparation period

Reports dated November 13–28 document the work and verification below. The dates refer to the reports. The owner will verify when each component originated.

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
| Share relay and notification briefing (November 25–28) | Android share intake and separate review state, selected-app notifications and access revocation | [Feature verification](FEATURE_VERIFICATION_2026-11-28.md). External chatbot delivery and retrieval remain pending. |
| Cloud game direction (November 28) | Firebase AI Logic produced a Korean quiz and an English branching adventure. The app checked the designs and ran both locally. | [Cloud game verification](CLOUD_GAME_DIRECTOR_VERIFICATION.md). Physical-device Nano remains pending. |
| Submission preparation | Revised priorities, English drafts, demo/evidence plan and offline metadata checks | SUBMISSION_READINESS.md and the current local change record |

## External tools, libraries and assets

- Development used Codex and standard Android Studio/Gradle/Kotlin tooling.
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

Publication, external organizer contact and paid model calls have not been authorized by this document.
