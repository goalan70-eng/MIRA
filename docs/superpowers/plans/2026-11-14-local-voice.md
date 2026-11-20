# Local Voice Conversation and Lightweight Lip Animation Plan

**Goal:** Add explicit, bounded on-device speech input and offline voice playback with lightweight avatar mouth motion, preserving private dialogue and existing experiences.

**Architecture:** Android API31+ createOnDeviceSpeechRecognizer only; no default recognizer/cloud fallback. API33+ requires an installed on-device language reported by RecognitionSupport. TTS selects installed voices with isNetworkConnectionRequired=false and rejects not-installed/network voices before speaking. No automatic downloads. A session-only master voice opt-in defaults off. Microphone runtime permission is requested only after explicit user action; granting it never silently starts recording. Final transcripts stay ephemeral until explicitly copied into the editable chat draft, and never auto-send. Optional new-reply auto-read defaults off. Only canonical MIRA text is spoken. Voice epochs, foreground state, current dialogue revisions, language, permission and content guards reject stale callbacks and cancel on background/withdrawal/stop.

**Animation:** Use TTS start/range/done events and bounded speech-state pulses for approximate mouth motion on the original vector. Freeze and reduced motion close the mouth. Generated portraits keep their assets and use a speaking indicator, without claiming facial rigging or phoneme alignment.

**Scope:** No wake word, background listening, raw audio files, transcript logs, cloud speech service, paid models, Live2D or voice cloning. Unsupported services/languages remain visible and text chat continues. Use D: tooling. No deployment/push/paid calls.

- [x] Add failing controller/lip/revision/permission/timeout regressions and independent Android STT/TTS adapter tests.
- [x] Implement local adapters, bounded voice controller, explicit voice panel and editable transcript flow.
- [x] Connect canonical reply playback, cancellation/lifecycle and vector mouth/generated portrait speaking indication.
- [x] Run unit tests, debug/release/test APKs, Lint and feasible Android instrumentation. Distinguish real platform readiness/audio from synthetic callbacks and real Gemini inference.
- [x] Record changes, actual results and remaining device/language/acoustic verification blockers.

Verified: 183 distinct unit tests, 88 additional release executions, 46 Android instrumentation tests; debug/release/test APKs and Lint passed (0 errors, 17/8 warnings). Actual English offline TTS produced 115150 audio bytes and start/done/range callbacks. English STT installed-language readiness was true, Korean STT/TTS readiness false. No microphone recognition, audible playback assessment, physical-device voice round trip, or Gemini inference was verified. See docs/LOCAL_VOICE.md and docs/voice-results.json.

Official references: https://developer.android.com/reference/android/speech/SpeechRecognizer , https://developer.android.com/reference/android/speech/RecognitionSupport , https://developer.android.com/reference/android/speech/tts/Voice , https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener
