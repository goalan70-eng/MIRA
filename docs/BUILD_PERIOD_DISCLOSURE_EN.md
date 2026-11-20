# MIRA — Existing Work and Build-Period Disclosure Draft

**Owner review pending.** This is not an assertion that every file was newly authored during the contest. The official submission window starts November 11, 2026 at 1:30 PM Pacific; the deadline is November 30 at 2:00 PM Pacific.

## Project identity and history limits

The project is now named MIRA, developed by 에일스바이트 (AisleByte). On November 15, 2026, the Android application ID changed to com.aislebyte.mira and the workspace moved to D:/Project/MIRA. This continues the existing implementation. Earlier raw logs and source-hash snapshots retain the identifiers used at their execution time; they do not verify the renamed build.

At preparation time the local repository had no initial commit or remote. Dated reports and before/after source hashes document work, but filesystem timestamps and AI-generated progress statements do not independently establish authorship, ownership or the complete pre-contest baseline. The owner must identify any earlier code/assets and review the period summary before submission.

## Work recorded in the preparation period

Reports dated November 13–15 describe these implementation/verification areas. They are evidence pointers for review, not a claim that each component originated on those dates.

| Area | Recorded work | Evidence and limits |
|---|---|---|
| Core interaction | Personality, ordered turns, emotion, structured story validation, display-only effects and recovery | INTEGRATED_MIRA_EXPERIENCE.md; model providers were mocked/scripted for tests |
| Storage and recall | Encrypted local records, source/consent-aware retrieval and revision invalidation | LOCAL_STORAGE_IMPROVEMENTS.md, MEMORY_RECALL_IMPROVEMENTS.md |
| Optional character and usage | Cloud portrait adapter/preview/apply and local aggregate UsageStats trigger | CLOUD_AVATAR_IMPLEMENTATION.md, APP_USAGE_JEALOUSY.md; actual generated portrait and positive real-app usage pending |
| Speech and UI | Installed Android speech engines, synthetic PCM recognition, controls, settings, appearance and chat presentation | KOREAN_VOICE_VERIFICATION.md, VOICE_CHAT_POLISH.md, SETTINGS_REDESIGN.md, CHAT_APP_REFERENCE_REFRESH.md |
| Reviewed corrections | Full-memory budgeting, persistence acknowledgment, status refresh, deletion notices and navigation | FIVE_REVIEW_FIXES.md; actual model behavior still pending |
| Firebase preparation and identity | Config import/status helper, certificate fingerprints, opt-in token test, MIRA branding | FIREBASE_PREPARATION_RESULTS.md, mira-name-results.json |
| Submission preparation | Revised priorities, English drafts, demo/evidence plan and offline metadata checks | SUBMISSION_READINESS.md and the current local change record |

## External tools, libraries and assets

- Development used Codex and standard Android Studio/Gradle/Kotlin tooling.
- Firebase AI Logic/App Check, Jetpack Compose/Room/Lifecycle, coroutines and test libraries retain their respective terms.
- Installed Android/Google speech services are used; model weights are not bundled by this work. Additional open-source speech models were researched, not integrated.
- Legacy chatbot engineering notes informed design decisions. The legacy project is a read-only reference; the owner must review any actual source or asset reuse instead of assuming permission from a report.
- Original vector artwork, synthetic test fixtures and user-selected generated portraits must be distinguished. Private user assets and conversations are not automatically licensed for repository publication.

## Required owner completion

- Identify the pre-window baseline and list any reused code/assets with sources and applicable permissions.
- Review which dated changes actually occurred inside the submission period.
- Select a root open-source license and confirm ownership/third-party notices.
- Establish the reviewed public source history and freeze the submitted version before the deadline.
- Update this draft and mark existing_work_disclosure_reviewed only after the review. A flag in JSON does not establish provenance.

Publication, license selection, external organizer contact and paid model calls have not been authorized by this document.
