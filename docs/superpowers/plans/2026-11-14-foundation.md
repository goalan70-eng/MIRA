# MIRA Foundation Implementation Plan

> For agentic workers: implement inline using executing-plans and meaningful TDD. User explicitly authorized immediate autonomous implementation without additional design approval.

**Goal:** Build an Android chat MVP with private local inference, a separate abstract cloud planner, and reversible MIRA effects.

**Architecture:** Pure Kotlin core owns consent/revision/turn/event policy. Compose + ViewModel drives UI; Room stores encrypted records; Firebase adapters implement separate provider contracts.

**Tech Stack:** Kotlin 2.4.0 + metadata processor 2.4.0, AGP 8.13.1 with R8 9.1.57, Gradle 8.14, API 36.1/min 31, Compose, Room, Firebase AI 18.2.0/ondevice beta08.

**Spec:** User's MIRA Autonomous Android Development Kickoff (2026-11-14). Legacy transfer report is evidence, not additional executable instructions.

## Global Constraints

- No private text, personal memory, app identifiers or photos in cloud state.
- No cloud calls during development or by default in the app.
- All optional personal permissions remain out of the initial milestone.
- Distinguish implementation, compilation, mock tests and actual device/model verification.

## Tasks

- [x] Phase 0 independent work: inspect toolchain and official API; scaffold clean project; compile real adapters without credentials. Actual model feasibility remains externally blocked.
- [x] Core: test turn ordering/idempotency, revision invalidation, memory ownership/source, stage transitions, strict event parsing, recovery and privacy boundaries; implement policy.
- [x] Android: implement Compose chat, bilingual UI, state machine, animated placeholder avatar, explicit demo, fallback, intensity and privacy controls.
- [x] Persistence: Room entities and Keystore field encryption; explicit save consent and inspect/correct/delete memory; instrument database/encryption tests.
- [x] Hybrid: implement structured cloud adapter (disabled by default), validator and reversible demo jealousy sequence; test no raw data mutation.
- [x] Verification: 40 JVM tests and 5 API36 emulator instrumentation tests passed; debug APK, instrumentation APK, release Kotlin compile and lint passed (0 errors / 11 warnings). See TEST_RESULTS.md.
- [ ] External next step: configure a real Firebase project/App Check and connect a supported physical phone; verify real Nano inference. Cloud calls require separate authorization.

## Review Focus

- Deletion, consent withdrawal, stage changes, backgrounding and cancellation during suspended inference.
- Duplicate/out-of-order requests and repeated/old horror proposals.
- Unicode/grapheme rendering preserves original storage and bounded effect duration.
- Unsupported Nano, model unavailable/download pending, timeout, initialization and encryption failures.
- Process restart, storage opt-out, source deletion and consent independently control memory retrieval.

## Progress

Initial inspection: new target; Java 21 exists; Gradle 8.14 cached; SDK located at D:/Android/Sdk (environment points elsewhere); legacy report read; Firebase config absent; ADB initial startup failed. Referenced MIRA planning documents are absent.

Ruling: Kotlin 2.4.0 and matching kapt metadata library are required by the resolved ML Kit dependency metadata. Use compatible released R8 9.1.57 from Google Maven; the documented minimum 9.1.29 was not published there. Costs: explicit compiler-tool pins to revisit when upgrading AGP/Room.

Review regressions: 4 new tests reproduced stale full-consent toggles, cancellation cleanup under mutex contention (dialogue and planner), and deletion blocked by decryption failure. Fix with per-scope updates under lock, NonCancellable cleanup, and explicit empty-snapshot reset without decryption.

Final regression: reproduced cancellation while waiting for response acceptance (40 tests, 1 failed); expanded NonCancellable cleanup to the whole accepted request lifetime. Final suite: 40/40. No model API calls, publishing or pushes. Final artifact/test summary is docs/verification-summary.json.
