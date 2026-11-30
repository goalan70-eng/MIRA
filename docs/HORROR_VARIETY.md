# MIRA — more text and screen horror effects

November 15, 2026. This is a historical record; later versions changed some settings and stages. Following the user's choice to **mix ominous text and afterimages with error screens**, display variations were added to the existing OBSESSION event. The existing avatar, cloud contract and private dialogue boundaries are kept.

## Added effects

| Style | Text display | Separately permitted screen effect |
|---|---|---|
| Fracture | `M̷I̷R̷A̷`, broken brackets and break lines | Thin horizontal crack bands and a short fictional caption |
| Echo | Echo of the MIRA name, scattered dots | Afterimage of two offset borders and a short fictional caption |
| Signal loss | `░▒▓`, `∅`, bars and symbols | Faint scanlines and a short fictional caption |

**Varied** rotates the three styles by the order of executed events. A specific style can also be fixed. This is a deterministic local display choice, not a path for the model to change stages, permissions or commands. Screen effects are static shapes limited to the event interval rather than rapid flashing animation.

Choose the following in Settings → conversation and personality → horror effects.

1. Prepare OBSESSION, horror consent and **Moderate** intensity.
2. Turn on **glitch text effects** and choose the **effect style**.
3. Turn on **afterimages and whispers** separately to show screen effects and the "fictional echo" caption. This option is off by default. The whisper is a short **text caption**; no new voice or sound was added.
4. Optionally also use the existing **sudden MIRA close-up**.
5. To check without Firebase, choose **Scripted demo** in the MIRA menu and send a public test sentence such as "I talked to another AI." This is not real model inference.

Horror options last only while the app runs. Effects do not repeat on every ordinary exchange and play only within the validation, cooldown, unique ID and 1.5 to 3 second lifetime of the existing jealousy event. No new event type or cloud transmission field was added.

## Preserving original text and controls

- Original Korean text, emoji, ZWJ and combining characters are never split or overwritten. The distortion interval includes the whole original once and adds only fixed short decorations. The temporary anomaly interval shows limited fixed symbols and then restores the original.
- New decorations are at most 96 characters and add no unbounded combining characters, direction controls or invisible characters. Combining decorations are attached only to the fixed MIRA name.
- The copy button, TTS, stored history and model context use the original. Screen readers also get the original, and decorative visuals and captions are excluded from accessibility reading.
- Screen effects are clipped to the chat area and do not intercept input. Exit, immediate recovery and settings keep their existing paths.
- Stage, consent, revision, target message, event sequence, duration and intensity are rechecked. New display is skipped on cancellation, recovery or reduced motion.
- Screen effects require global and proposed event intensity 2. Text and screen settings are independent.
- Turning horror off, intensity 0, moving to a lower stage or deleting all data releases the screen effect choice immediately, before waiting for storage.
- Existing outside notifications, usage collection, assets and Firebase configuration are unchanged. No new permission, dependency, service or paid call.

## Existing defect fixed along the way

The scripted demo always proposed event intensity 1, so even with Moderate selected it never reached the avatar close-up and new screen effects that need proposal intensity 2. The demo now **follows the abstract event intensity the user selected**: no event when off, 1 for Mild, 2 for Moderate. Real cloud proposal intensity is not forced up. The regression check failed before the fix.

## Screen samples

The following are **public synthetic sentences and fixed display fixtures** drawn on an emulator. They are not evidence of real Gemini dialogue or image generation.

- [Fracture](screenshots/horror-fracture.png)
- [Echo](screenshots/horror-echo.png)
- [Signal loss](screenshots/horror-signal-loss.png)

## Verification record

Final run numbers, changed files and APK hashes are in the [result record](horror-variety-results.json).

| Completed check | Result |
|---|---|
| core JUnit | 99 passed, 0 failures or errors |
| App debug / release JUnit | 120 passed each. The same tests per build variant, not added together |
| Added regression checks | 10 app policy, 1 core demo intensity. Included above |
| Selected new screen, integration and existing immediate-block checks | 8 passed. Explicit scripts and synthetic fixtures instead of real models |
| Debug, unsigned release and instrumentation APKs | All built |
| Lint debug / release | Errors 0 / 0, warnings 17 / 8 |
| Full API 36 instrumentation | 79 of 81 in XML passed, 0 failures or errors, 2 skipped |
| Latest test body re-check | 3 basic screen integration checks passed |
| Small screen and large font | 12 new UI, display and settings navigation checks passed at 720×1280, density 320, font scale 1.8 |

| Changed area | Files |
|---|---|
| Local style, permission, intensity and display policy | `horror/HorrorVisualPolicy.kt`, `horror/HorrorEffectsPolicy.kt` |
| Screen shapes and fictional captions | `ui/HorrorAtmosphere.kt` |
| Wiring to chat, settings and immediate release | `ui/MiraScreen.kt`, `ui/SettingsPanel.kt`, `MiraViewModel.kt` |
| Demo intensity defect | `core/.../ChatSession.kt` |
| New tests and extended block tests | `HorrorVisualPolicyTest.kt`, `HorrorVarietyPresentationTest.kt`, `HorrorVarietyUiTest.kt`, `IntegratedExperienceTest.kt`, `Stage3HorrorUiTest.kt` |

7 existing source and test files changed, 5 added, 0 deleted. Avatar assets, manifest, model adapters and the cloud payload contract were preserved by before-and-after hashes.

- [Failure log before the text and screen policy existed](horror-variety-red.log)
- [Failure before the demo intensity fix](horror-variety-demo-red.log)
- [Final unit tests, build and lint](horror-variety-final-build.log)
- [Selected new effect and block path checks](horror-variety-focused-final.log)
- [Full instrumentation log](horror-variety-full-instrumentation.log) · [test case XML](horror-variety-instrumentation.xml)
- [Latest basic screen integration check](horror-variety-ui-final.log) · [large font check](horror-variety-large-font.log)
- [Final static checks](horror-variety-final-lint.log) · [test device restore](horror-variety-device-restored.json)

The full instrumentation ran with the emulator network blocked. The explicit App Check token exchange and voice model install management tests were not opted in and were skipped; the offline check of already installed voice engines ran with its own flag. The 83 shown by Gradle progress includes extra status reports; the XML holds 81 test cases. This work's 5 new Android tests are included in that total.

After that full run, at large font the copy confirmation and event observation tests each failed once because of coordinate clicks racing with the keyboard. The tests were changed to scroll to the button before clicking, to wait a bounded time for the expected clipboard value, and to send with the keyboard send action. App code, core and debug/release APKs did not change. With the latest tests, 3 basic integration and 12 large font checks were rerun and passed; the full 81-test run predates the test change. The [first large font failure](horror-variety-large-font-first.log) and [second failure](horror-variety-large-font-second.log) are kept.

Early UI tests exposed, in turn, an ordering problem (options turned on before the stage change were safely released) and the demo intensity defect. Test setup now enables options after setting the stage, and the demo intensity was fixed with the regression check above. Synthetic screen fixtures were re-captured after setting the background color explicitly as the real app does.

Real Firebase/Nano and cloud models, App Check and the feel on an S25+ are outside this work. The next core goal remains Firebase/App Check connection and evidence of inference on a physical device.
