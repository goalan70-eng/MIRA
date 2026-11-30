# MIRA automatic scene director

Cloud Gemini designs a scene without the private conversation; Gemini Nano on the Galaxy decides when to use it after the ordinary reply is finished. Using both real models needs a build with the cloud director enabled and a device with a ready on-device model.

In Glitch mode the director designs a moment where the interface briefly misbehaves, for example a typing indicator that stays after the reply and disappears from another bubble. It plans during ordinary conversation after checking consent and the minimum interval. The cloud receives only the mode, intensity and permitted effect state, not the character's emotion or relationship stage. Director plans are not used for private memory recall, secure document review or photo and screenshot processing, and automatic scenes are skipped in turns that loaded memories. In the photo memory quiz, a request before photo selection only suggests the question type and number of choices; the director cannot access photos or results.

## Repeats and traces between scenes

Up to three recent scenes are kept for the session. The repeat check compares the beat order and the points, targets, motion and paths of drawings; changing only the face, color or opacity counts as a repeat. When `traceFrom` is offered, the director can redraw on another target the last line shown in a normally finished scene (for example `ENDING:RECALL:REPLY:READING`). Only beat and layer numbers are kept in memory, off-screen or unmatched lines are excluded, the phone fills in coordinates and checks current permissions, and interrupted scenes are not reused.

A draft with a format or numeric error can be corrected once in the same request and must pass full validation again. During review, `SOFTEN` can reduce overlapping layers and opacity. A cancelled scene or a changed consent discards old results. Time limits and minimum intervals match ordinary scenes.

## Shapes and motion drawn by the director

- **Moving marks and routes:** `route` moves a mark across several beats and surfaces, for example `RING__LEFT__DRAFTING__DIM__TITLE__INPUT__REPLY`. A route needs one more stop than there are beats; repeating a stop pauses there. It draws only while both points are visible, never applies landing effects to the real input field, can affect intermediate stops (`REPLY_RIGHT_SLICE_EARLY`, `AVATAR_LEFT_DIM_LATE`) with at least 200 ms each for travel and reaction and at most two reactions, and requires Glitch intensity 2 with screen and Unicode effects (the portrait also needs close-up permission). Reduce motion or immediate recovery removes it.
- **TRACE and WARP:** `TRACE` draws a shape through 2 to 8 points on a 0 to 10 grid (`:WRITE` draws it in order, `:ERASE` unthreads it); `WARP` moves a copy of part of the title, reply or portrait. Offsets, rotation, zoom, opacity and peak time are configurable, one cycle lasts at least 400 ms, and the chat list (`FIELD`) can receive lines.
- **MORPH:** a later beat can carry an earlier single stroke to a new place and shape with the same number of points, inheriting its ink and condition.
- **Local defects:** relative rectangles (each side at least 5%, area at most 35%) limit `MIRROR`, `WEAVE`, ghost, slice and dim effects to part of a surface; no face or text recognition is needed.

```text
OPENING:TRACE:FIELD:FIELD:READING:0:100:1:10X15X60X45:5X0X-8X110X42X60:ASH:0X8P3X2P10X7
ENDING:WARP:REPLY:REPLY:ALWAYS:0:100:1:10X5X90X25:12X0X-8X110X45X60
```

## Director program

The director writes a scene in time order in `program`, for example `PLAY:STRAY_TYPING:ORIGINAL:500;PLAY:DOT_ARRIVAL:STARE:400;WITH:SCRATCH_KEYS`, which adds a short scratch sound (when sound is allowed) as the typing dot moves to the reply. A scene has 2 to 4 beats. Durations, intensity, permissions and combinations are validated before the on-device playback decision. Effects outside the app are appended as `HOST:NOTICE`, `HOST:FACE` or `HOST:ICON`; notices and the face still pass the existing scheduling and permission checks after the user actually leaves, and the icon needs an already pinned MIRA shortcut and separate consent. Outside effects not named by the program are omitted. Vertical drip is disabled.

## Screen sandbox

At intensity 2 with screen effects allowed, the director can compose scenes with the optional `layers` field, such as `OPENING:GHOST:TITLE:TITLE:ALWAYS:0:100:1;ENDING:CURSOR:REPLY:INPUT:DRAFTING:0:100:1`.

- Format: `beat:operation:from:to:condition:start%:end%:cycles`. Targets are title, reply, portrait and input field (input only as a cursor stop).
- Up to two instructions per beat and six per scene; at most two cycles of at least 200 ms each, within the scene and recovery limits.
- Nano decides only play, hold or skip.
- If a free-form design still fails validation after correction, one more request offers only fixed options, without drawings, backdrops, sounds or outside effects. This only narrows capabilities. The phone applies typing-state changes itself; the cloud never learns whether the user is typing, real coordinates or reply text.
- Unpermitted commands, targets, timings or consent combinations are rejected. Visuals are drawn as copies; stored chat and editor text are unchanged.

## How to use it

1. To try without Firebase, choose **Scripted demo** in the MIRA title menu.
2. In Settings → **Chat mode**, choose **Glitch**. The portrait close-up, chat effects and automatic scene director come with it.
3. Choose **Moderate** intensity. Optionally turn on **Afterimages & signal loss** and **Glitch sound effects** (both off by default).
4. For cloud scenes, allow cloud scenes under **Data controls**; Glitch mode alone does not allow them.
5. The **Varied** style lets the director choose a permitted style; a specific choice is binding.
6. Send a public test sentence such as "I talked to another AI." In real mode the cloud director designs and reviews the scene while Nano writes the ordinary reply, which is shown without waiting. The phone binds permitted commands to the current reply and prepares timings and the final recovery. Nano then reads the current exchange on the device and answers play, hold or skip (since November 30, one word; composition and timing come from the validated draft). The app plans no new scene when the player says they feel unwell or low, asks for help or wants plain conversation. Approved scenes play on one device clock and recover. Plans cancelled by a new message or permission change are not played.

At most one held plan stays in the room's memory for up to five minutes and is reconsidered once when conditions next match, even without a network; changed settings or consent discard it. If Nano is unavailable or does not decide within 8 seconds, only the ordinary reply remains.

The feature connects to the existing jealousy chat event and to the separately consented AI-app usage event. With Reduce motion on, the director skips planning and playback and the chat continues. No per-scene apply button is needed. Demo mode is labeled **Simulated scene · no AI inference** and picks permitted combinations with fixed rules.

## What the AI may propose

| Item | Permitted range |
|---|---|
| Style | Fracture, Echo or Signal loss, as allowed by the user |
| Beats | Pause, text anomaly, Unicode distortion, screen afterimage or caption, portrait freeze, current-portrait close-up and the effects described above |
| Combination | 2 to 4 distinct effects, with order, pace and one longer beat |
| Total time | **1.5 to 3 seconds**, including 300 ms of local recovery |
| Beat time | 100 to 900 ms; pause, text anomaly and freeze at most 600 ms, close-up at most 220 ms |
| Intensity | Within the user's limit; no afterimage or close-up at Mild |

The proposal format has no place for app code, permissions, arbitrary strings, URLs, file paths, loops or background work. Unknown fields, duplicate keys, commands, nested objects, out-of-range values and length mismatches are rejected.

## Privacy, consent and control

- With the director on, event type, permitted effects and styles and the previous plan's effects and completion state are added to the existing abstract state. Conversations, memories, names, photos, app names, usage times, packages and free text are never included, and the cloud planner has no chat or memory store.
- On-device replies stay on the ONLY_ON_DEVICE path; the planner's ONLY_IN_CLOUD path is separate. Sensitive dialogue never falls back to the cloud.
- The minimum cloud scene interval is 1, 5 (default), 15 or 30 minutes, measured from the last scene that actually played, across all rooms; hold and skip do not reset it.
- Recent scene composition and director settings are in session memory only. Scenes are not stored or replayed.
- After an interrupted scene the next plan is locally limited to intensity 1 until a scene completes normally. No player reaction is diagnosed.
- Stage, consent, revision, permitted effects, sequence, unique ID and cooldown are checked before playback, and validity is rechecked around the cloud proposal and on-device inference. Revoked effects are hidden immediately.
- The 15 s event cooldown, 60 s cloud request cooldown and request time limits apply. A failed or invalid proposal keeps the normal reply.
- Original chat, copy, speech and accessibility text are unchanged; exit, settings and immediate recovery remain available, and the AI cannot omit recovery.

## Implementation

| Part | Files |
|---|---|
| Contract, permitted effects, timing, recovery, scripted planning | `core/.../SceneDirector.kt` |
| Fixed instructions and abstract input | `core/.../SceneDirectorPrompt.kt` |
| Types, strict parser, local validation, integrated run | `Models.kt`, `Policy.kt`, `ChatSession.kt` |
| Firebase scene schema and calls | cloud adapter in `app/.../ai/FirebaseEngines.kt` |
| Session options, settings, playback | `HorrorEffectsPolicy.kt`, `HorrorVisualPolicy.kt`, `MiraViewModel.kt`, `ui/MiraScreen.kt`, `ui/SettingsPanel.kt` |
| Tests | `SceneDirectorTest`, `SceneWireTest`, `SceneIntegrationTest`, `DirectedSceneVisualTest`, `AutomaticSceneDirectorUiTest` |

## Initial verification record and limits

Numbers, changed files and APK hashes of the first implementation are in the [result JSON](scene-director-results.json): core JUnit 121 passed (22 new), app debug and release JUnit 123 each, 7 selected UI checks, 11 small-screen and large-font checks, debug, unsigned release and instrumentation builds, lint 0 errors, and a full API 36 instrumentation run with 83 of 85 passed and 2 skipped. A first full run had one failure in a test that expected an afterimage even when the plan did not include it; the test was corrected without changing app code ([first log](scene-director-first-full.log)).

The `CLOUD` source and `ON_DEVICE` provider used in core integration tests are **markers of fake engines**, not evidence of real cloud or Nano inference. Real-model records are in the [cloud director check](CLOUD_DIRECTOR_LIVE_CHECK.md) and the [device record](LOCAL_MODEL_DEVICE_VERIFICATION.md).
