# User-Generated Cloud Avatar Implementation Plan

**Goal:** Let each user describe, generate, preview and explicitly apply a chatbot portrait in the Android app. Prioritize this ahead of long-term memory, app usage jealousy and voice features.

**Architecture:** Reuse Firebase AI Logic with a separate image-generating cloud model and build gate, default off. A dedicated avatar controller accepts only an appearance request, never chat/session/memory objects. Require per-session cloud permission and a user generation action. Keep the original vector until a preview is applied. Store only the selected normalized PNG in app-private no-backup storage; do not persist the description. Protect request order, cancellation, permission withdrawal and atomic image replacement. No actual paid requests or deployment in this task.

**Decisions:** Use existing Firebase instead of adding an external provider/server. Four fictional portrait styles; text-only requests initially. No photo upload. A generated portrait has breathing/freeze and emotion indicators; a single raster portrait does not acquire vector facial animation. Preserve the original vector option and existing font/background presets.

- [x] Capture source/Git status. Add failing unit tests for permission/build gates, validation, explicit application, failures, cancellation/stale results, duplicate generation and reset.
- [x] Implement the controller, bounded PNG validation and atomic local storage, Firebase cloud-only adapter and independent disabled-by-default build config.
- [x] Add a bilingual avatar panel, preview/application/reset actions and generated portrait rendering while retaining vector behavior.
- [x] Run unit tests, build debug/release/test APKs, Lint and feasible Android instrumentation for storage and UI without model calls.
- [x] Update the development roadmap and evidence. Separate implemented cloud path from unexecuted genuine generation and required external setup.

External verification remains pending: real Firebase/App Check configuration, authorization for actual model charges, and a genuine generated portrait request/result. The local implementation and offline/platform tests do not satisfy that external step.

Official API reference: https://firebase.google.com/docs/ai-logic/generate-images-gemini
