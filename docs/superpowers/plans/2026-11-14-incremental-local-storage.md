# Incremental Local Storage Plan

> Execute the user's approved continuation autonomously. Keep the integrated experience and privacy policy intact. No real model calls, cloud activation, optional features, commits, push, or deployment.

**Goal:** Stop rewriting/re-encrypting every conversation and memory row when only settings or a small part of the canonical snapshot changes.

**Architecture:** Keep the existing Room schema and authoritative full LocalStore snapshot contract. Read encrypted rows within each transaction; reuse unchanged authenticated ciphertext via a per-store cache only when the current DB entity still matches it. Authenticate uncached rows, encrypt changed/new text only, upsert changed entities, and delete missing IDs in bounded batches. Publish caches only after transaction completion and invalidate on failure/cancellation.

## Tasks

- [x] Capture current Git/source status and inspect the owning Room/Keystore/session code.
- [x] Add Android regressions for no record writes on settings/no-op saves, one-row appends, memory-only correction, consent erasure, cache mismatch/tamper, rollback/retry, duplicate IDs, and large deletions. Run the relevant failures before implementation.
- [x] Add selective DAO operations without changing entities/schema version, implement encrypted-row reuse with transactional cache validation, and preserve explicit erasure without decryption.
- [x] Run storage regressions, existing cancel/reopen/privacy tests, full unit suites, debug/release APKs and Lint, then the complete emulator instrumentation suite.
- [x] Record measured SQL/row effects without claiming unmeasured real-device speedups. Update current results and report remaining genuine-inference blockers separately.

## Review Focus

- Cancellation after a disk commit must still allow ChatSession to restore the last accepted snapshot.
- A cache must never resurrect withdrawn history/memory or reuse a DB row changed by another store.
- Corrupt non-empty records must fail closed; explicit empty erasure must not need a working key/decryption.
- Duplicate IDs and SQL/crypto failure must roll back the entire snapshot, including settings/cache state.
- Bound delete lists below SQLite bind-variable limits. Preserve canonical IDs, order, sources, and AAD.
- This removes repeated encryption/writes; full in-memory history and linear snapshot comparison remain until a separately justified pagination change.
