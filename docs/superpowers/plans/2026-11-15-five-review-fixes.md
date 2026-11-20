# Five Review Fixes Implementation Plan

**Goal:** Fix the five user-approved review findings without adding new permissions, model calls or unrelated features.

**Architecture:** Keep the existing Kotlin/Compose and local consent/revision boundaries. Allocate complete memory records within the existing 3072 UTF-8 byte prompt policy. Acknowledge memory writes before closing their editor. Refresh device availability through a coalesced, cancellable status checker and preserve the settings navigation stack in the existing screen.

**Scope:** Existing user-approved review findings. No automatic cloud fallback, paid inference, deployment, push or new data sources. Keep private draft/editor text out of saved-state Bundles and logs. Do not create an initial commit or overwrite existing untracked work.

- [x] Add failing prompt tests for long complete records and bounded competing data; replace fixed per-record caps with remaining-budget allocation.
- [x] Show deletion consequences beside history/memory toggles without delaying consent withdrawal.
- [x] Return success/failure from memory correction; keep the editor open with its input and local error on failure, and prevent duplicate submits. Cover failed persistence and UI retry.
- [x] Add a coalesced availability checker with timeout/cancellation protection; refresh on foreground, after dialogue, and by explicit user action. Cover status recovery, overlapping requests and download races.
- [x] Preserve settings page history across internal routes and existing external sheets. Cover nested Back and external-sheet return.
- [x] Run core/app unit tests, debug/release/test APK builds, lint and applicable emulator tests including large text. Record actual results and real-model limitations in Korean.
