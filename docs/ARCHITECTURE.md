# MIRA architecture

## Layers and execution

Cancellation can also happen between saving a reply and the calling coroutine resuming. Cancellation cleanup rechecks the current request ID in `NonCancellable` and also persists the last accepted state to disk. If the cleanup write fails, an error is shown and new requests are closed, and newer consent or stage state already applied is not overwritten. This design does not guarantee completed cleanup through real power loss or storage failure.

`core` is a Kotlin module with no Android dependency. `ChatSession` manages the StateFlow, a single active request, request IDs, monotonically increasing turns, memory, consent, chat, stage and cancellation revisions and event order. The same Mutex guards checks before and after inference, and the lock is released while waiting for a model so that deletion, cancellation and consent withdrawal can proceed. If the current revision changed by the time a reply arrives, the reply is neither saved nor staged.

`MiraViewModel` in `app` connects coroutine lifetimes to user actions. Compose renders the UI, chat pages, display effects that do not change originals and the vector avatar. Going to the background stops requests and effects, and rememberSaveable/SavedStateHandle are not used for sensitive input.

The chat UI consists of a small MIRA/mode menu at the top, user bubbles on the right, paragraph-style MIRA replies and a multiline input. The reply-preparation indicator is tied only to the real busy state. Only when the user presses copy is the stored original copied to the Android system clipboard, with the sensitive flag set on Android 13 and later. Glitch display never changes the original or the copied content. The system clipboard is a copy the user took out and is outside the scope of app database deletion.

## Appearance settings

`AppearanceStyle` offers four naturally matching combinations of built-in fonts and backgrounds. `setStyle` saves both fields at once while keeping the reading size. No separate style ID is stored; the selected state is computed from the current font and background, so no stale selection remains after individual edits. Cards show the real text, background and bubble colors of each combination.

`appearance/AppearanceSettings.kt` defines built-in fonts, 90 to 140% size, opaque HEX backgrounds, reduced motion and a pure color contrast policy. `AppearanceStore` saves only these screen settings in the `mira-appearance-v1` SharedPreferences, separate from conversation consent. It updates fields of the latest value inside a Mutex and publishes to the StateFlow after confirming the disk write on IO. Corrupt values fall back to defaults and save failures are shown on screen. Recommended styles keep the reduced motion choice.

`MiraTheme` passes the choice through CompositionLocal, Material Typography and the color scheme. It adjusts body, secondary and accent colors and panel and bubble colors to the background and matches the system bar icon contrast. `AppearancePanel` provides preview, built-in fonts, scale, presets, HEX input and restoring screen defaults. It does not affect the Room schema, chats, memories, consent or model input.

## Inference boundaries

An integrated request goes `REPLYING → PLANNING → REACTING → IDLE`. The `NORMAL` reply is accepted first, then the local jealousy candidate, permission and cooldown are checked and an abstract proposal is requested. After the proposal is validated, the private `JEALOUS_REACTION` follow-up is generated and revalidated before execution. Normal and follow-up replies are saved with separate IDs and monotonically increasing sequence numbers, and visual effects target only the follow-up ID. If the follow-up stage is invalidated, the normal reply is kept. Real mode never substitutes a local fake proposal when the cloud is not allowed. Only the explicit demo uses `SCRIPTED_DEMO` proposals.

| Path | Data received | Policy |
|---|---|---|
| `PrivateDialogueEngine` | Short recent conversation, explicitly permitted sourced memories, stage, language | `ONLY_ON_DEVICE`, local notice on failure, no cloud fallback |
| `AbstractStoryPlanner` | `Stage`, `Emotion`, intensity, effects permitted for chat scenes and a chat scene summary | `ONLY_IN_CLOUD`, separate consent, off by default |
| Private photo processing | Selected photos and text and face features read on the device | OCR, face comparison and expression editing run on the device |
| `DemoAwareDialogueEngine` | Demo mode chosen by the user | Fixed script, labeled `SCRIPTED_DEMO`, not evidence of real model performance |
| `FirebaseAvatarGenerator` | Fixed choices of appearance questions, art style, fixed composition options | `ONLY_IN_CLOUD`, requires the independent `AVATAR_CLOUD_ENABLED`, send consent and the generate button. No dependency on chat or memory stores |

The Firebase on-device API takes a single request, so `core/DialoguePrompt` composes the latest input, recent conversation and sourced memories within a default budget of 3,072 UTF-8 bytes. It preserves JSON escapes and Unicode code point boundaries and marks truncation. The byte budget does not guarantee real token counts or SDK framing, and Korean quality and capacity need device evaluation. Per-cue instructions and original CC0 examples are separated from untrusted data, and app code is what actually prevents model instructions from changing app permissions, stages or stored state.

Cloud calls check build permission, separate consent, stage, intensity and horror permission. The abstract input contains no local memory ID or owner ID. Replies must be a small flat JSON allowing only `type`, `durationMs` and `intensity`. Unknown keys, duplicate keys, nesting, escapes, exponent notation and arbitrary commands are rejected. AI proposals are never treated as granting permission or as evidence of execution.

## Storage and memory

Room tables `messages`, `memories` and `settings` are used. Chat and memory originals are field-encrypted with AES-256-GCM keys in the Android Keystore, with a new IV every time. Record kind and ID go into the AAD so ciphertext cannot be swapped between records. Metadata (turn, role, consent, stage, reference ID) is not encrypted. We do not claim whole-database encryption or metadata hiding. Android backup is disabled and personal data is never logged.

`RoomLocalStore` receives full snapshots but, in a transaction, compares them with current encrypted rows, upserting only new and changed rows and deleting only missing IDs in batches of 400. Unchanged bodies reuse the authenticated ciphertext, and metadata changes do not require re-encrypting bodies. Unchanged settings payloads are not written. The schema, keys and AAD format are unchanged.

A store instance keeps successfully read or written rows and original references in memory. The cache is trusted only when the whole current database row matches, and rows changed by another instance are decrypted and authenticated again. The cache is protected by a Mutex and replaced after the IO transaction returns normally. It is cleared on failure or cancellation, and bodies are not retained after consent withdrawal or deletion. Corrupt rows that would be kept raise errors, while rows being discarded are not decrypted so explicit deletion remains possible. Full history reads, linear comparison and in-memory retention remain, and this is not optimistic concurrency control that resolves stale full-snapshot conflicts between independent sessions.

Original conversation and memories are distinct. Memories store only the user's own statements that the user selected, keeping `USER_STATEMENT` and the source ID. Model inferences or lines are not promoted to factual records. Before recall, owner, source role, exact original match and memory and recall consent are checked. The screen page limit is separate from the full memory search candidate limit. Corrections create a new user statement and source and replace the earlier memory.

`MemoryRetrieval` confirms history, memory and recall permission, then excludes ambiguous IDs, wrong sources, other owners and non-user evidence. Source checks compare exactly against stored originals; NFKC, case and limited Korean particle normalization are used only for keyword matching. English is compared on token boundaries and common question phrases are filtered out. Valid explicit corrections apply first, results are ordered by matched keyword count → memory revision → source turn → ID, then duplicates of the same source or statement are removed. No model, morphological analyzer or semantic search is used.

The session passes up to 8 memory candidates to the on-device prompt. `DialoguePrompt` includes up to 3 memories whose original and source ID fit whole within the budget, skipping long candidates and still considering shorter later ones. Memories are never cut and passed as evidence of personal facts. Recent conversation and current input keep explicit truncation marks, and the total default budget is 3,072 UTF-8 bytes. Memories left out for length or phrasing with no overlapping keywords remain unknown. Deleting a memory removes the memory item and is separate from deleting the original conversation that was allowed to be saved.

Saving a memory requires chat saving to preserve the original source. Recall, horror and cloud consent stay separate. Private memories are not used for these effects. Withdrawing chat saving deletes stored history and memories, and delete-all empties chats and memories in memory and storage and invalidates in-progress results. This is app-level logical deletion and does not guarantee physical erasure from SQLite WAL, flash or earlier external backups.

If decryption or database reads fail, the app does not silently fall back to plaintext or a new empty store. It shows an error and closes the processing path. Key loss, recovery and the storage lifetime on real devices need further verification.

## User-generated avatar

`AvatarController` manages image send permission, request versions, previews and the selected image independently of the chat session. Generation, cancel, restore and revocation are ordered by a Mutex and versions, and the lock is released while waiting for the model so cancellation works. Results are not applied automatically. Only a PNG the user applied is stored in the app-private, backup-excluded directory of `FileAvatarAssetStore`, and descriptions are not kept. Files are validated for size, dimensions and PNG decoding and replaced with AtomicFile.

`LocalAvatarImage` supplies the selected image to the chat header and first screen. Generated images follow breathing, emotion borders, stop/recovery and reduced motion; the default vector keeps its blinking and expressions. Image generation and private chat or cloud storytelling each keep separate input and permission boundaries. Real generation and API cost verification had not been performed when this was written.

## Horror effects

`Consent.appUsage` is a separate opt-in consent, false by default and read as false when absent from older settings JSON. `ChatState.usageAccess` is a runtime OS confirmation that is false after restart. `AndroidAiUsageReader` sums, locally and only on returning to the foreground, the UsageEvents of three fixed AI apps. Raw packages, classes and events from the usage API never leave the reader; the monitor gets only totals and the session only a random signal ID. Scene planning and reaction triggered by app usage are processed on the device.

`UsageMonitor` starts after checking consent, access and run conditions and applies a 15 minute window, 2 minute threshold and 30 minute cooldown. The checkpoint is saved before signal handoff and raw usage records are not kept. `UsageRefreshQueue` coalesces checks during readiness changes and cancels them when the foreground is lost. Usage events choose a scene by on-device rules through `APP_USAGE_REACTION` and `EventTrigger.APP_USAGE`, with the same validation, private reaction and recovery. OS access is checked before the model call and after saving the reaction. If it is not allowed after saving, the previous snapshot is restored before publishing to the StateFlow.

`HorrorEventValidator` checks stage 3, separate fiction consent, intensity, current revision, the exact next sequence number, consumed IDs, enabled effects, a 15 s cooldown and a 1.5 to 3 s duration. The effect is shown only after the sequence consumption is saved. Active effects are not stored, so they do not replay after a process restart.

`HorrorDirector` produces only the bounded display states `GLITCH → DISTORT → RECOVER → NORMAL`. Unicode decoration is added reversibly to the original and does not modify original code points, the database or memories. The avatar supports blinking, breathing, basic expressions and freezing. There is no full-screen flashing, system error impersonation or app locking. Real processing failures are shown as separate notices.

## Local voice

`VoiceController` validates, on the Main thread, foreground state, chat, memory, consent and stage revisions, language, canonical reply identity and request generation. STT starts explicitly after confirming the Android on-device-only service and installed language. Runtime permission and AppOps are checked during recognition too, and it closes within 30 seconds. The final result enters an editable draft from an ephemeral preview only by user action and is never sent automatically.

TTS confirms an installed offline voice of the matching language before each playback. It reads only original MIRA replies, with audio focus and a 60 s limit. Automatic reading is limited to new user-sent results behind a separate opt-in. Deletion and consent, language or stage changes invalidate speech and automatic reading tickets immediately, before the database commit. Background and stale callbacks are blocked, and raw audio, PCM or voice logs are not stored. Generated images get a border and the default vector gets approximate mouth movement based on playback ranges, closed on reduced motion, freeze and exit. Detailed boundaries and platform evidence follow `LOCAL_VOICE.md`.

## Public features and processing boundaries

| Feature | Processing boundary |
| --- | --- |
| Photo cleanup and memory quiz | Accesses selected photos or the permitted range. Person detection and recognition use OpenCV; image labeling uses ML Kit. Moving to trash goes through the selection and Android confirmation. |
| Document isolation and screenshot search | Reads selected material on the device and provides OCR results with page and original positions. Masked screenshot sharing exports the processed copy. |
| Notification briefing | Works within the apps the user chose after granting system notification access. |
| Photo quiz rule suggestion | On request, sends only a fixed rule request to the cloud model and receives a suggested question type and number of choices. Photos, capture information, answers and scores are not sent; question setting and grading run on the device. |

Chat composition and state wiring live in `MiraScreen`; header, message and input implementations are in `ChatComponents.kt`. `AvatarActions` manages avatar generation jobs and expression suggestion state in the ViewModel scope.

## Scope

Automatic memory extraction, episode summaries, relationship graphs, a server and complex character rigging are not included. Usage effects are limited to the opt-in consent and local aggregation above, and voice to local engines with explicit control. On-device inference and evaluation on the demo device come first.
