# Stage 3 Horror Effects Implementation Plan

**Goal:** Add the user-selected current-avatar close-up, optional Unicode presentation and contextual outside-app fictional notifications to OBSESSION without model calls or reading other apps.

**Design decisions:** Three effects remain gated by existing horror consent/stage/intensity. New close-up and outside notifications are separate default-off, session-only options. Unicode retains its current default. A close-up is a single short pulse within the chat area and respects reduced motion. Outside notifications use authored situation templates, Android runtime consent and a single inexact alarm; no private text or model calls run in the background. Returning, explicit exit, revocation, expiry and process restart cancel/drop pending notices. Delay and heads-up presentation remain subject to Android.

**Contexts:** Leaving after a conversation, a recent validated jealousy scene, or a recent app-usage-triggered scene. The notification does not claim knowledge of the currently open app. Existing UsageStats permission and collection boundaries do not expand.

- [x] Implement/test pure eligibility, situation, ticket, cooldown, expiry, revision and duplicate policies.
- [x] Add default-off session settings, POST_NOTIFICATIONS consent, an unexported alarm receiver and standard notification delivery/cancellation.
- [x] Add the current-avatar close-up and Unicode switch with reduced-motion and canonical-history preservation.
- [x] Connect lifecycle and existing validated scene context without background AICore inference or polling.
- [x] Run relevant unit/build/lint and emulator tests, document genuine platform evidence separately from scripted/model evidence.

Evidence: app debug/release JUnit 110 each, unchanged core 98 reused; full device XML 76 cases (74 pass, 2 opt-in skips); small-display/large-font UI 12 pass; debug/release/test APKs built; Lint errors 0 with warnings 17/8. Native notification posting/cancellation uses real Android services with a controlled clock. Natural alarm timing, physical-device presentation and genuine Firebase model inference remain unverified. See ../../STAGE3_HORROR_EFFECTS.md.
