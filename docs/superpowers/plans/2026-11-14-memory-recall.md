# Source-Grounded Local Memory Recall Plan

**Goal:** Improve Korean/English lexical recall and preserve complete evidence in the bounded on-device prompt. The cloud-avatar implementation is retained; its genuine-generation check still requires external Firebase/App Check setup and charge authorization.

**Architecture:** Keep the existing Memory/Room schema, explicit memory actions and ONLY_ON_DEVICE dialogue boundary. Replace whitespace substring search with Unicode-normalized lexical matching, a conservative Korean particle list, query noise removal, deterministic ranking and source/text deduplication. Filter consent, ownership, evidence, ambiguous sources and explicit supersession before ranking. Include only complete memory records that fit the existing prompt budget; skip oversized candidates and consider later short records. Do not add embeddings, automatic fact extraction, cloud calls or arbitrary linguistic inference.

- [x] Capture source/Git state and add failing regressions for lexical matching, noise, order, consent/source checks, supersession, full prompt evidence and multi-turn sessions.
- [x] Implement retrieval and prompt selection while preserving existing cancellation/revision/privacy behavior.
- [x] Run the full core/app unit suites, Android builds/Lint and emulator regressions, including real encrypted DB reopening for recall.
- [x] Document implementation scope, actual results, remaining semantic/model limitations and the unchanged cloud-avatar blockers.
