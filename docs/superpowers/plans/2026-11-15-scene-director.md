# Automatic MIRA Scene Director Implementation Plan

**Goal:** Let Firebase cloud Gemini propose a typed, ordered scene and automatically execute it through the existing local validation and private reaction pipeline. Verify with fake planners and an explicit scripted demo before genuine Firebase setup.

**Design:** Add DIRECTED_SCENE beside legacy JEALOUS_GLITCH. A scene contains a fixed style and 2–4 unique allowlisted steps (pause, text anomaly, text distortion, atmosphere, avatar freeze, close-up), bounded per-step time and total 1500–3000ms including a mandatory local 300ms recovery. Use a small flat JSON contract with four enum/time slots; NONE/0 denotes unused trailing slots. No arbitrary strings, scripts, paths, callbacks or new JSON dependency. Keep the legacy parser and schema compatible.

Add default-off session DirectorPreferences, allowlisted capabilities, and session-only recent-style/effect/interruption metadata. Only opted-in director context crosses the existing cloud-story boundary. Interrupted scenes cap the next plan at Mild. Keep user/manual style choice and per-effect opt-ins authoritative. Reduced motion skips director planning. Stage/consent/revision/sequence/cooldown and current capabilities are checked before generation and execution. Changed preferences cancel stale plans. History, clipboard, speech and accessibility remain canonical. Existing outside notices do not become AI-scheduled steps.

Extend the genuine ONLY_IN_CLOUD adapter with a separate scene schema/prompt. Keep private dialogue strictly ONLY_ON_DEVICE. Demo plans are explicitly authored, use permitted combinations, and never call a cloud model. Use the same validator/timeline as genuine proposals. Preserve the existing jealousy and authorized app-usage triggers; do not add background inference or random calls on ordinary chat.

**Files:** core SceneDirector models/rules/timeline, Models/Policy/ChatSession; FirebaseEngines cloud adapter only; app HorrorOptions/ViewModel/MiraScreen/HorrorVisualPolicy/settings; focused core/JVM/Android tests and Korean verification documentation.

- [x] Add failing tests for context privacy, parser bounds, scene permissions, timelines and recovery.
- [x] Implement typed contract, strict parser, local validation, session capability snapshots and feedback.
- [x] Connect genuine cloud schema/prompt and explicit scripted demo; test automatic integration, revocation, duplicate/stale plans and failures.
- [x] Add default-off settings and scene-driven Compose playback with current user gates and automatic recovery.
- [x] Run applicable unit/build/lint/emulator checks, preserve assets, record fake-versus-real evidence and remaining Firebase/device blockers. Do not commit, push, deploy or incur model charges.

Evidence: core 121 pass; app debug/release 123 each pass; APKs debug/release/test build; Lint 0 errors, warnings 17/8. Final full API36 XML 85 cases: 83 pass, 2 opt-in skips. Large-font 11 pass. An initial UI assertion incorrectly required an optional atmosphere step in every plan; fixed the test, added coverage for legal omission and reran the full suite successfully. No genuine Firebase calls, supported-device inference, App Check token exchange or deployment occurred. See ../../AUTOMATIC_SCENE_DIRECTOR.md.
