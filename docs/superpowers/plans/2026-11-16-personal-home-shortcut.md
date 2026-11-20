# Personalized MIRA Home Shortcut Implementation Plan

**Goal:** Let the player pin the selected avatar as a MIRA home-screen shortcut, update it after avatar changes, and opt into reversible local icon effects accompanying validated horror scenes.

**Architecture:** Keep the existing launcher Activity and application icon unchanged. Use a stable pinned-shortcut ID and a platform port behind a serialized, coroutine-based controller. Read only the committed avatar store; never publish candidates, prompts, private paths or chat data. Reuse the validated scene style as the icon effect selector; no new cloud payload fields or model calls are needed.

**Tech stack:** Kotlin, Jetpack Compose, Android ShortcutManager, Bitmap/Canvas, AlarmManager, existing coroutines and JUnit dependencies.

## Scope and constraints

- The user explicitly approved the personalized-home-shortcut approach described in the conversation.
- Pin requests need launcher support and native user confirmation. Request acceptance is not proof that the shortcut was pinned.
- Use one stable ID; refresh an existing pinned shortcut instead of asking to add another.
- Update the shortcut after a successful avatar apply/reset; preserve original avatar bytes and all existing assets.
- Icon horror is separately opt-in, session-only, and requires OBSESSION, horror consent, positive intensity and normal-motion settings.
- Use at most one change per minute. An accepted scene chooses FRACTURE, ECHO or SIGNAL_LOSS; local filters never execute AI code or alter source images.
- Keep the modified icon briefly after the app is backgrounded so it is visible on the home screen. Request restoration after 30 seconds; restore on app entry, opt-out, stage/consent revision, deletion, avatar replacement and explicit recovery.
- Use a process timer plus an inexact OS recovery alarm with a persisted opaque lease ID. Reject stale recovery tickets. Android launcher caching and alarm scheduling mean that exact visual restoration timing cannot be guaranteed.
- Failure/rate limiting must not be reported as successful restoration; retain a recovery-pending state and retry on next foreground/recovery callback.
- No extra permissions, exported content providers, exact alarms, paid APIs, deployment or push.

## Tasks

- [x] Add failing controller tests for pin confirmation, duplicate requests, gate checks, source preservation, expiration, revocation, stale recovery and platform failure.
- [x] Implement the platform-free controller and Android shortcut/image/recovery adapters.
- [x] Connect committed-avatar changes, foreground/background lifecycle and validated scene events in MiraViewModel.
- [x] Add localized controls in the existing avatar settings panel, with normal-image recovery always available.
- [x] Add renderer and platform instrumentation checks using synthetic images only; separate launcher confirmation tests from mocks and model inference.
- [x] Run core/app unit tests, debug/test APK builds, lint and targeted emulator tests. Preserve existing scroll fixes and report physical-device/cache limits accurately.
