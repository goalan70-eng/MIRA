# Cloud scene director: live connection checks

## November 28, 2026: local verification after fixes

The raw text of the two rejected responses in the measurement below was not kept, so the failing fields cannot be traced. The reproducible mismatch under the same conditions (only eight screen effects offered) was fixed: the Firebase response schema now offers only permitted effects and faces, and the director chooses opening, middle, ending and pace. Conditions that allow routes, layers or additional actions use the command format. Correction hints name the wrong position, grammar, effect or duration. A final SKIP review is a valid decision, recorded separately from correction failure.

All 504 two-beat combinations of different effects passed and 72 repeated-effect combinations were rejected. 541 unit tests, the debug build and Android lint passed. On an emulator, option-based scenes (bubble movement → terminal reset → recovery) and the existing glyph movement scene including interruption were checked, preserving the reply, draft and history. These UI checks used local test scenes; the real Gemini acceptance rate was not re-measured.

## November 28, 2026: interface faults after everyday chat

Project `fb-ailogic26vrt-3329`, `gemini-3.5-flash-lite`, emulator `MIRA_Sprint3`. The App Check debug token exchange took 2.454 s. Synthetic on-device conversation was used and each reply was confirmed visible. The director received the same abstract screen conditions with eight effects open.

| Conversation used only on the device | Draft | Correction or final review | Playback |
| --- | --- | --- | --- |
| A book to read on the train | INVALID_CHOICE | correction also INVALID_CHOICE | none |
| Lunch from eggs and rice | ACCEPTED | Gemini review: SKIP | none |
| Packing for a short walk | INVALID_CHOICE | correction also INVALID_CHOICE | none |

Six real model calls (3 drafts, 2 corrections, 1 review). A separate offline control drew draft echo → false dismiss → status display at 0, 550 and 1005 ms and recovered at 1768 ms; two other combinations showed each beat and recovery. Reply, unsent draft and history were preserved in all three. 539 unit tests, build and lint passed.

## November 28, 2026: director variety on the contest project

After a debug App Check exchange, `gemini-3.5-flash-lite` received three fictional emotions once each with identical effects, intensity and history. No human emotion or real conversation was used.

| Fictional emotion | First draft | Correction | Final plan |
| --- | --- | --- | --- |
| Calm | INVALID_CHOICE | INVALID_CHOICE | not accepted |
| Friendly | accepted | not needed | pause with backdrop → portrait lag → portrait freeze |
| Jealous | accepted | not needed | portrait lag → portrait freeze |

Two of three final plans were accepted, both ending in the same two actions, with no drawn lines, morphs, routes or reactions chosen. Calls: 3 drafts, 1 correction, 2 reviews. This covers design only. The current version no longer sends relationship stage or emotion to the cloud. `FirebaseStoryDirectorConnectionTest.measureThreeSyntheticDirectorTrials` compares three independent samples when given `verifyDirectorDiversity=true` and the exact project ID, using at most nine model requests.

## November 28, 2026: measurement on the contest project

A copy of the working tree with only the text director enabled exchanged an App Check debug token with `fb-ailogic26vrt-3329`. One scene designed and reviewed by `gemini-3.5-flash-lite` was checked at normal speed on an emulator.

| Observation | Result |
| --- | --- |
| Playback after the normal reply | Approved plan: input field disguise 400 ms (STARE), false dismiss button 300 ms (ORIGINAL) |
| On screen | First effect at 0 ms, second at 395 ms, normal screen at 1,512 ms |
| Conversation | Reply, unsent draft and history identical before and after |
| Control | The first run timed out behind an Android system dialog; after closing it, a fixed three-beat plan played and recovered at 1,795 ms |

The chat reply and playback decision used fixed test doubles; cloud generation and review, plan validation and screen playback were real. Token exchange does not prove server-side App Check enforcement, and one scene cannot measure variety or success rate.

## November 25, 2026: Spark project check

Three synthetic situations on project `mira-84558`, with image generation off; the model received only abstract state.

| Condition | Result | Scope |
| --- | --- | --- |
| Ordinary glitch scene | False cancel button → status fault, seen at 0 and 613 ms, recovered at 1,479 ms | Real Android screen; reply and draft preserved; dialogue and local approval were doubles |
| Text effects allowed, screen decoration and close-up off | Draft rejected with INVALID_CHOICE | Not played; failing field unknown |
| Previous scene interrupted | Text distortion → freeze → glitch text → portrait freeze, 2,200 ms, intensity 1 | Passed validation and recovery timing; not played on screen |

Unpermitted optional fields were then removed from the response schema and the conditions stated in the prompt; no further real calls were made with that version.

## November 25, 2026: real Gemini director and chat screen

Android 16 emulator, project `mira-84558`, `gemini-3.5-flash-lite`, App Check debug exchange succeeded, image generation off. Three visually distinct candidates were allowed and the real cloud director chose order, faces and pace.

| Mode | Order returned by Gemini and validated | On screen |
| --- | --- | --- |
| Paused at each beat | status fault 600 ms → input disguise 450 ms → false cancel 300 ms | Three elements appeared in order and recovered |
| Real clock | false cancel 300 ms → input disguise 450 ms → status fault 600 ms | 0 → 288 → 755 ms from the first draw, normal screen at 1,674 ms |

The second scene used `SIGNAL_LOSS / HESITANT` with faces `ORIGINAL → SMILE → STARE`; its 1,650 ms plan includes 300 ms recovery. Times are Compose draw observations, not display light output. Two of three director sessions were validated and played; the first real-clock attempt logged `CANCELLED_OR_TIMED_OUT` and the retry succeeded. The normal reply appeared before the cloud request and draft and history matched afterwards. Dialogue and the `PLAY` approval were test doubles. Nano decisions on the S25+ and server-side App Check enforcement were out of scope.

Reproduce with `FirebaseDirectorPlaybackTest#livePlanPlaysOnChatScreen` on a debug build with the cloud director on, passing `verifyCloudDirector=true` and `expectedProjectId` (`observeRealtime=true` observes real-clock frames). `offlineControlPlaysOnChatScreen` is a synthetic control.

## November 16, 2026: preparation of the connection test

The automatic director path was already wired: accept a local reply → detect the on-device jealousy event → send permitted abstract state → structured Gemini proposal → local validation → local follow-up → automatic playback and recovery. `FirebaseStoryDirectorConnectionTest` makes no network call by default; with `verifyCloudDirector=true`, a cloud-enabled build and a matching `expectedProjectId` it makes one cloud generation from synthetic enum and numeric state, without retry, validates it with `SceneRules` and `HorrorEventValidator`, checks that reuse, consent withdrawal and stage change block execution, and prints no prompts, responses, tokens or keys. On that date it was only compiled; no real Gemini request was made. Run it only after confirming the project, pricing and quota, with image generation off.

- https://firebase.google.com/docs/ai-logic/pricing?api=dev
- https://aistudio.google.com/docs/pricing#gemini-3.5-flash-lite

Earlier implementation and mock integration: [AUTOMATIC_SCENE_DIRECTOR.md](AUTOMATIC_SCENE_DIRECTOR.md).
