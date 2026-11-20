# Optional AI App Usage Jealousy Plan

**Goal:** Trigger one validated, reversible fictional jealousy sequence after opted-in use of explicitly disclosed AI apps. Implement and verify what the current environment supports, without actual model calls or deployment.

**Architecture:** Android UsageStats access and a separate app consent both default off. Check only while foreground/resuming, never via a background service. Locally reduce foreground events for the fixed ChatGPT/Claude/Gemini allowlist; do not retain raw events or send packages, names or durations to either model. Arm only after consent/access/eligible stage. Require >=2 minutes in a bounded 15-minute window and a persisted 30-minute cooldown/checkpoint written before handoff. Feed only a unique abstract signal to ChatSession. Reuse cloud story proposal validation and private ONLY_ON_DEVICE reaction generation; explicit demo remains scripted. Recheck access at critical execution boundaries and invalidate on withdrawal, stage/consent change, cancellation or stale response.

**Scope:** No app content, notifications, accessibility service, QUERY_ALL_PACKAGES, automatic permission grant, background monitoring, app blocking or exact surveillance claims. Keep existing avatar, memory, schema and recovery behavior. Store only app consent plus minimal arming/cooldown metadata, not usage history. OS events are a heuristic; incomplete intervals, clock rollback and unavailable/locked access fail conservatively.

- [x] Write and run failing unit regressions for local event reduction, consent/checkpoint/threshold/cooldown, abstract payload and session permission/stage/stale boundaries.
- [x] Implement Android reader, pure reducer, local checkpoint monitor, dedicated consent/OS settings UI and foreground-only lifecycle wiring.
- [x] Connect an abstract usage trigger to the validated existing story/reaction pipeline without synthetic user messages or private cloud fields.
- [x] Build debug/release/test APKs, run all applicable unit/instrumentation tests and Lint. Distinguish actual Android permission/usage access from synthetic events and real model inference.
- [x] Record evidence, limitations and changed files. Do not push, deploy or incur model charges.

External evidence remains pending: actual foreground use of an installed official AI app, OEM/physical-device validation, Firebase/App Check setup and authorized real model calls. Synthetic event and model tests do not establish those outcomes.

Official references: https://developer.android.com/reference/android/app/usage/UsageStatsManager and https://developer.android.com/reference/android/app/usage/UsageEvents.Event
