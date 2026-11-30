# On-device model verification on a Galaxy S25+

## November 30, 2026: check on a physical Galaxy S25+

`LocalModelConnectionTest` ran on a Galaxy S25+ (SM-S936N, Android 17) with a debug build that had the cloud off (`df06019` plus uncommitted document and wording changes, APK SHA-256 `7b5e1417c1573b65930df237a8ecd2bb147d5df0824aff4a768aa98d50828c8f`). Inputs were fixed fictional sentences, and no cloud call was made.

| Item | Result |
|---|---|
| Requested model family | `PREVIEW_FAST` |
| Model reported by the runtime (`local_base_model`) | `nano-v4-fast` |
| Inference source | Confirmed `ON_DEVICE` by the SDK |
| First inference time | 1,638 ms (arithmetic sample answered correctly) |
| Korean replies of the app dialogue engine, three stages | 588 / 719 / 1,149 ms, all in Korean |
| Recall of the previous turn (fictional password) | Correct |
| **Three scene decisions (PLAY, HOLD, SKIP)** | **Failed.** No valid verdict in any of the three cases (`NO_VALID_LOCAL_VERDICT`) |

The first run therefore failed because of the scene decisions. The cause was examined the same day with fictional sentences. The model answered with a playback time of `000`, such as `PLAY 1:000 2:000` (sometimes with `@REPLY`), and the app parser rejects values under 100 ms. A temporary one-word prompt (PLAY, HOLD, SKIP) parsed in all six cases and was right for the four PLAY and HOLD cases, but answered PLAY for both cases that should have been SKIP (refusing effects, asking for help); that prompt was not applied. Without a verdict the app skips the scene. This decision is used only for chat scenes with the **AI scene director** on. English dialogue, long-term memory recall and cancellation were outside this run.

### Fix of the scene decision and re-check (November 30)

The prompt now asks for one word (PLAY, HOLD, SKIP), and the parser treats a response whose timings are all zero as playing the validated draft unchanged. App code blocks expressions of illness, depression, requests for help and wishes for plain conversation before any scene is planned. The fixed build (APK SHA-256 `b8f35c53d5ce9810f65188e7592d511c94a01953ad5402f426858184cf39aaab`) was checked again on the same device.

- `LocalModelConnectionTest`: passed. Runtime model `nano-v4-fast`, first inference 214 ms, all three scene decisions matched.
- Fictional sentences judged by the app blocking rules together with the device decision: 18 of 18 matched on the set used to compare prompts; 11 of 12 newly written sentences matched, and one that should have been PLAY was judged SKIP.
- None of the 20 sentences across both sets that must not play was judged PLAY.

The samples are small, and the blocked words and the prompt were tuned on the first 18, so this does not guarantee general accuracy. Expressions outside the block list depend on the model.

### Combined Nano and cloud flow on the phone (November 30)

Checked on the Galaxy S25+ with a debug app built with `-PenableCloud=true` (uncommitted working state, APK SHA-256 `c37fd90f5b32ff203da90f015d1727c0845fb00e0d7c05df134600ddfdaf0421`, image cloud off, Firebase `mira-84558`, `gemini-3.5-flash-lite`). Temporary instrumentation connected real Nano and the real cloud to the production chat screen and chat session and sent fictional English sentences. Chat storage was an in-memory double, so existing phone data was not used, and this was not a manual test. Compose UI test tooling does not work on this phone's Android 17, so screenshots were used.

| Scenario | Result |
|---|---|
| Director off: mentions another AI | Nano reply → cloud scene (`JEALOUS_GLITCH`) → playback → recovery. 3 of 3 (the last on the final APK), about 9.7, 9.1 and 7.6 s from test start to recovery, history kept |
| Director on, three sample sentences | After the fix, 3 of 3: cloud design accepted → Nano `PLAY` → playback → recovery. About 8.1 to 10.8 s, history kept |
| Says they feel unwell (director on) | 0 cloud requests, no scene |

With the director on, all five attempts before the final fix failed: Gemini's free-form designs did not pass app validation, for example using beat names instead of `PLAY` or omitting effect names. Beat names in the right order are now accepted, and if a design is still rejected after correction, one more request lets the model choose only from offered options. Of the three successes after the fix, one accepted the first free-form design and two used the option form. One directed scene can use up to four cloud requests (design, correction, options, review). The sample is too small to state a success rate.

**App Check:** the token exchange on this phone was refused with a permission error, yet cloud calls succeeded, so AI Logic App Check enforcement is presumably off for this project (the console was not checked). This installation's debug token needs to be registered and enforcement configured.

## November 29, 2026: preparation for a re-check

No device was connected over ADB, so the physical check was not repeated. The official FAQ names Pixel 10/11, Galaxy S26+, Z Fold8 and Z Flip8 as supported examples. If Nano 4 cannot be confirmed on the S25+, repeat on a device named in the [official FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs).

Prepare the Firebase configuration, replace `DEVICE_SERIAL` with the serial of the connected device, download the target model in the on-device AI diagnostics and check its state. Select PREVIEW_FAST with `verifyLocalStable=false`.

```powershell
./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest -PenableCloud=false -PenableAvatarCloud=false
adb devices -l
adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/debug/app-debug.apk
adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s DEVICE_SERIAL shell am instrument -w -e class com.aislebyte.mira.LocalModelConnectionTest -e verifyLocalInference true -e verifyLocalStable true com.aislebyte.mira.test/androidx.test.runner.AndroidJUnitRunner
```

Check the SDK model name, the `ON_DEVICE` source, that a response exists, the latency and the overall exit state. If the model name does not identify Nano 4, the contest model requirement stays undetermined. Verify English dialogue and cancellation separately with synthetic input.

## November 28, 2026: local model measurement on a PC

Gemma 4 E2B on an RTX 3060 Ti (Ollama `gemma4:e2b`, Q4_K_M, model ID `b37049369adf`) generated Korean replies through MIRA's JVM chat session, prompt construction, memory lookup and source linking. Only inference ran on a PC loopback server, with fictional sentences and an in-memory store. No Android app or Firebase was involved.

- The base scenario ran twice with different random nicknames. Both runs counted marbles correctly in Korean and, after the nickname left the recent context, recalled it from the permitted memory with matching source IDs.
- Withdrawing recall consent in the same state and asking again produced no nickname in model input or output and no cited memory.
- In an extra check asking for a one-word "don't know" without a memory, the nickname and source checks passed but the requested answer format failed on the first try. This does not show that free replies are natural or factual.
- The first Korean request exceeded the PC-side 28 s limit. After warm-up, server time for the eight replies was 0.26 to 15.13 s.

Gemini Nano inference on a Galaxy and Android storage integration were outside this measurement.

## November 28, 2026: first conversation and Korean memory recall

On an Android emulator without on-device AI, a Korean greeting was sent. After skipping appearance selection and choosing the example reply, the greeting appeared once with a single SCRIPTED_DEMO reply in the same turn.

`KoreanMemoryJourneyTest`, using a fake engine, saved a random nickname as a memory and pushed it out of the recent context. A new session recalled the nickname and its source; withdrawing recall consent at the same point removed both from the reply. Sample text was processed only in a test store. The real-model variant, `KoreanMemoryJourneyTest#realKoreanConversationRecallsAnAuthorizedSource`, is selected with `verifyLocalInference=true` in a cloud-off build; it records `korean_source_recall_verified=true` only when a real engine on a supported device passes. It was not run on a device, so naturalness and real Nano recall are unmeasured there.

## November 25, 2026 build

The default model is PREVIEW_FAST. STABLE can be selected in Settings → on-device AI and voice diagnostics for the app process only. Both paths use ONLY_ON_DEVICE and accept only output the SDK confirms as ON_DEVICE. The physical-device test also compares PLAY, HOLD and SKIP decisions on three fictional exchanges; an unready model, empty reply, bad token or unconfirmed source does not count as a correct SKIP.

## November 15, 2026: first physical-device attempt

MIRA with a Firebase configuration was installed on a Galaxy S25+ (SM-S936N, Android 17 / API 37). Firebase initialized, but the requested PREVIEW model was UNAVAILABLE. No generation, Korean reply, staged dialogue or recall ran, so no Nano or Nano 4 success can be claimed.

| Item | Result |
|---|---|
| USB debugging | Authorized |
| Install and foreground launch | Succeeded |
| Firebase initialization | Succeeded |
| PREVIEW model state | UNAVAILABLE |
| STABLE diagnostic | DOWNLOADABLE |
| PREVIEW_FAST diagnostic | UNAVAILABLE |
| Model download | Not attempted |
| Real local inference | Not verified; skipped before the model was ready |
| Cloud model calls | None |
| Chat records written by the check | None |

The active AICore package was `0.release.qc.prod_aicore_20260917.00_RC04`; no launcher activity for AICore was found for the primary user, which does not settle preview enrollment. The final `OK (1 test)` in `local-model-device-test.log` is not an inference success: the actual result is `local_inference_test_skipped=true` and `real_local_inference_verified=false`.

The test runs only with `verifyLocalInference=true`, checks that cloud flags are off, reports unready states separately, never downloads or switches models, and, when ready, verifies `inferenceSource=ON_DEVICE` before checking real engine replies. Temporary inputs and replies stay in memory and reply text is not reported. The build passed (core 121 and app 144 unit tests reused from earlier results; lint 0 errors, 9 warnings).

Preview enrollment follows the official AICore steps: join the aicore-experimental group and the Android AICore testing program with the same Google account, check for the AICore beta update, accept its terms, download the preview model on Wi-Fi and repeat the check. None of this was done on the user's behalf.

- https://developers.google.com/ml-kit/genai/aicore-dev-preview
- https://firebase.google.com/docs/ai-logic/hybrid/android/configuration-options
