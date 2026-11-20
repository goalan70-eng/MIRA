# Integrated MIRA Experience Implementation Plan

> For agentic workers: execute the approved user request autonomously using meaningful TDD. Parallel work is limited to separate prompt and UI files; the root owns orchestration, integration, and final verification. Do not commit, push, publish, call real models, or enable cloud by default.

**Goal:** Connect one ordinary conversation turn to privacy-safe story planning, validated private follow-up dialogue, bounded avatar/text effects, and reliable recovery.

**Architecture:** ChatSession owns one request across normal dialogue, abstract planning, and private reaction. Demo uses an explicitly labelled local proposal, never the cloud adapter. Real planning requires the existing build gate plus separate cloud/horror consent. Two visible assistant messages are distinct ordered records, with the reaction using a new monotonic turn and event target. No Room schema change is needed.

**Tech Stack:** Existing Kotlin/Compose, Room/Keystore, Firebase AI Logic and App Check pins; D: toolchain and AVD.

**Spec:** User's complete Integrated MIRA Experience request received 2026-11-14; current AGENTS and privacy requirements remain authoritative.

## Global Constraints

- Private dialogue remains ONLY_ON_DEVICE. Cloud receives Stage, Emotion, intensity, sequence only.
- No actual model calls, credentials invention, paid usage, cloud-default activation, optional photo/usage/voice features, deployment, or pushes.
- Preserve vector avatar, four recommended styles, user preferences, and existing cancellation/disk-consistency regression.
- Model text cannot change stage, consent, or execute controls. Original message records never contain display corruption.
- Actual model quality and exact tokenizer/context capacity remain physical-device verification items; prompts must be bounded with documented budget limits.

## Interfaces

- Add `DialogueCue { NORMAL, JEALOUS_REACTION }`; `DialogueContext.cue` defaults to NORMAL.
- Add `InteractionPhase { IDLE, REPLYING, PLANNING, REACTING }`; `ChatState.interactionPhase` defaults to IDLE.
- Add `StorySource { SCRIPTED_DEMO, CLOUD }`; `EventEnvelope.source` defaults to SCRIPTED_DEMO for backwards-compatible local fixtures.
- Extend `EffectPhase` with EXPRESSION and FREEZE. `HorrorDirector.phase(elapsed, duration)` is the single phase schedule; render remains reversible.
- `AppearanceSettings.reduceMotion` defaults to false; persist it independently of chat consent. Respect system animations disabled as well.

## Tasks

- [x] Root: capture current Git/file hashes; write integration tests for two private calls around one abstract proposal, rejection, consent/cancel/stage races, ordering, cooldown, and demo isolation. Observe failure before pipeline changes.
- [x] Root: implement the integrated session flow, bounded proposal and dialogue timeouts, validation before/after private follow-up, explicit event source, and monotonic reaction message turn. Preserve normal replies if a later step fails or is invalidated.
- [x] Prompt worker: improve concise stage/persona, continuity, original few-shot examples, grounded memory and anti-repetition instructions in a pure bounded core DialoguePrompt; retain explicit-script-only demo with non-repeating ordinary variants and a separate reaction cue. Test prompt bounds/privacy and demo behavior without real calls.
- [x] UI worker: connect phase-aware thinking/happy/jealous/freeze/recovery, randomized blinking, user/system reduced motion, clear demo event labels and existing style preservation. Add meaningful motion-policy/UI tests.
- [x] Root: integrate and inspect all changes; test sequence phases and reduced-motion behavior on API36 AVD, including continued chat after recovery and canonical record preservation.
- [x] Root: run core and debug/release unit suites, debug/release/AndroidTest APK builds, lint and real emulator instrumentation. Update evidence reports with model blockers clearly separated.
- [ ] External: configure Firebase/App Check and connect a supported physical device, obtain separate cloud-call authorization, and verify genuine model inference and quality.

## Review Focus

- Consent withdrawal, deletion, cancellation or stage change during each model/planner wait must discard late results and retain only previously accepted records.
- Cloud-disabled or consent-off requests must not call a real planner; demo must never call real providers even with cloud flags enabled.
- Rejected/duplicate/late/out-of-range proposals must cause no follow-up generation or effects; check cooldown before expensive calls and again at execution.
- Follow-up cancellation after a completed disk write must not resurrect the rejected reaction on restart.
- Reduced motion and system animation-off must keep text readable and avoid freeze/glitch animations; recovery/exit/deletion remain usable.
- No avatar onboarding/import system or generated character assets exist in the current repository: preserve the original vector as the replaceable placeholder instead of inventing prior customization.
