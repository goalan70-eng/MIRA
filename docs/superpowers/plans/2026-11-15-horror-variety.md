# MIRA Horror Variety Implementation Plan

**Goal:** Add bounded Unicode styles and optional screen atmosphere to the existing validated stage-three experience.

**Design:** Keep the existing cloud contract, consent/stage rules, event IDs, cooldown and 1.5–3 second lifetime. A pure app presentation policy selects Fracture, Echo or Signal loss by event sequence, or a user's explicit selection. Unicode decorations only use fixed authored strings; original Korean, emoji and combining sequences remain intact. Never introduce bidi or invisible control characters. Copy, speech, history and model context use canonical text. Normal/recovery phases, revoked authority and reduced motion show the original text. Screen atmosphere defaults off and is session-only: clipped low-opacity scanlines/bands/afterimage borders plus a short clearly fictional, authored caption. No rapid flashing, full-screen blocking, new permissions, cloud calls, services or dependencies.

**Files:** Add `horror/HorrorVisualPolicy.kt`, `ui/HorrorAtmosphere.kt`, and corresponding JVM/Compose tests. Extend existing HorrorOptions/ViewModel/settings and connect the frame to MiraScreen's existing phase loop. Preserve core, adapters and avatar assets.

- [x] Write and run failing Unicode/selection/gating/recovery/bounds tests.
- [x] Implement pure presentation policy and session settings.
- [x] Integrate clipped atmosphere and accessible original message semantics; retain original clipboard/TTS paths.
- [x] Run app/core tests, debug/release/test builds, lint and applicable emulator checks; record scripted versus genuine inference evidence.

The user selected a mixture of restrained character anomalies and error-screen atmosphere. Existing user instructions authorize autonomous implementation; no new paid or external action is involved.

Integration uncovered the scripted demo's intensity hardcoded to Mild. Add a failing core regression for Off/Mild/Moderate and use the existing typed story context intensity for scripted proposals only. Preserve genuine cloud proposal limits.

Evidence: core 99, app debug/release 120 each pass. Full device XML 81 cases: 79 pass, 2 opt-in skips. Focused 8 pass. After test-only scroll/clipboard/IME robustness fixes, latest normal UI 3 and small-display/large-font 12 pass. Production sources/APKs are unchanged after the full device run. Debug/release/test APKs build; Lint errors 0 (warnings 17/8). Genuine Firebase model inference and physical-device quality remain unverified. See ../../HORROR_VARIETY.md.
