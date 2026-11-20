# MIRA First-Launch Avatar Selection Implementation Plan

**Goal:** Ask appearance preferences on first launch, request three cloud portraits after explicit consent, and persist only the selected portrait.

**Architecture:** Extend the existing avatar controller, Firebase generator and atomic image store. Keep first-run completion in a separate local preference; keep questions, extra appearance text and candidate images in memory only. Existing selected images bypass first-run setup. Reuse the flow from settings without replacing the current avatar until explicit application.

**User-approved scope:** Selectable gender expression, mood, hair length/color, eye expression, clothing, illustration/anime/watercolor/3D/realistic styles, optional short details, three candidates and an explicit selection. All generated characters are fictional adults. No chat, memories, photos or usage statistics are sent. Appearance answers never change personality stage or privacy permissions.

**Constraints:** No actual paid calls or build-flag activation. Cloud setup and session-only image consent are mandatory. At most three sequential requests per press, one attempt per candidate, bounded per-image waits. Partial successes may be selected. Consent withdrawal, changed answers, navigation, cancellation and skipping invalidate late results. Keep user assets and the existing single-image settings editor. No push, publishing or deployment.

- [x] Add preference and candidate policy/controller regression tests, observe failure before implementation.
- [x] Implement bounded candidate generation, selection, cancellation and first-run completion persistence.
- [x] Add the first-launch questionnaire, skip path, gallery, setup/error states and settings entry.
- [x] Add Compose/Android persistence tests. Existing chat tests use a test-only rule to bypass unrelated first-run questions while restoring the prior completion flag.
- [x] Run core/app unit tests, debug/release builds, instrumentation compilation, lint and applicable emulator tests. Clearly separate mocked candidate images from genuine model calls.

**Review focus:** stale generations; partial failures and storage errors; no automatic regeneration/billing; first launch versus existing customized users; rotation, small screens and enlarged fonts.
