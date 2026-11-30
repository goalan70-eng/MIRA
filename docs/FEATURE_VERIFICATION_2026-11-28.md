# MIRA main feature verification · November 28, 2026

The baseline is `dae7575` on develop plus the local working tree at that time. The default APK was installed on an API 36 emulator with airplane mode on and Wi-Fi and mobile data off. Real cloud images were checked on a separate Sprint 3 emulator. No phone and no personal user data were used.

## Totals

| Check | Result |
| --- | --- |
| Forced rerun of unit tests | 217 core and 314 Android app, 531 passed in total. 0 failed or skipped |
| Build and static checks | Default debug APK, instrumentation APK and lintDebug succeeded. 41 lint warnings and 1 note |
| Tooling | 31 submission readiness tool checks and 14 Firebase configuration tool checks passed |
| First full Android instrumentation run | Of 272: 249 passed, 10 failed, 13 had unmet conditions |
| Re-check of the first 10 failures | 7 passed under the conditions below. 2 screen effects and 1 terminal expression check remained open |
| Additional builds | English kept after app recreation in the contest English mode. App Check token exchange succeeded in the image-generation-only build |

## Results by feature

| Feature | Behavior actually observed |
| --- | --- |
| Chat and first use | With on-device AI unready, the demo was chosen explicitly and the pending question got exactly one reply. Draft and history kept across Korean/English switching and setting, theme and chat mode changes. Switching to Korean after a first English greeting passed on re-check in a fresh install. Jumping to the latest message while reading older ones passed when rerun alone. |
| Rooms, memory and storage | Messages and drafts separated between rooms, search of earlier chats, memory source check and consent withdrawal, exclusion of cancelled replies, and reopening and deletion of the encrypted store passed. The scope of PC Gemma Korean recall and Galaxy checks is in [separate measurements](LOCAL_MODEL_DEVICE_VERIFICATION.md). |
| Avatar | On Sprint 3, three real images were generated from the default appearance options. The three PNGs differed, and after applying the second candidate and reopening the controller the selected PNG matched. A smile and a fearful blank face were created on the device from that face and restored. Survey and candidate screens were checked separately with mock images. Expression screen checks across stages and recovery passed in ordinary chat. |
| Cloud director and glitch | All 164 production sources of this working copy matched the copy used for the preceding director measurement. In that measurement, a Gemini-designed input field change → false dismiss button scene played after the normal reply and recovered at 1,512 ms. Reply and draft were preserved; the local playback decision was a test double. This full run also checked screen and draft recovery, interruption, consent change and reduced motion. [Cloud measurement](CLOUD_DIRECTOR_LIVE_CHECK.md) |
| Outside effects, usage and notifications | After special access was granted, the face over another app showed for 1,013 ms and touches reached the app below. The real scheduling flow after chatting and leaving also passed. Checked: no duplicate system notifications and removal on return, notification access for chosen apps and its withdrawal, usage access withdrawal and checkpoints. Pinning, changing and restoring the shortcut in the launcher and then opening the app passed. |
| Photo cleanup | Checked that duplicate groups keep at least one photo, and selection, cancellation, regeneration and original changes during confirmation. For copies owned by another app, with photo read access only the check stopped at comparing originals; with Android's original comparison permission, only the selected copy moved and a kept copy remained. Cleanup by a specific person started without permissions and passed through reference photo, candidate review, system confirmation and trashing the selection. |
| Memory quiz and screenshot search | Travel photo selection, the 10-question limit and the quiz flow with location permission granted and denied were checked. Selected screenshots were searched offline with original text positions shown, and results of an in-progress search disappeared after removal from the vault. |
| Documents, privacy and sharing | Isolated reading of synthetic PDF and text with page sources, handling of unsupported material, Korean and English OCR, preservation of originals after masking and erasing, and sharing only the processed PNG passed. Separation and restoration of shared replies and review results were checked with Android share input. Actually sending and retracting in an external chatbot app is outside this check. |
| Voice and setting help | In airplane mode, real local TTS audio fed into Korean STT matched the Korean sentence. Automatic and manual reading, mouth movement and stopping were checked. Navigating from setting guidance to the AOD search and back passed when rerun alone. Real human speech and listening and manufacturer-specific settings screens were not measured. |

## Three problems reproduced in the first run

1. **Cursor moving from reply to bubble.** The scripted director returned a SIGNAL_LOSS scene and a glyph route. In both chat modes the test never observed the cursor element it waited for.
2. **Three typing dots turning into an empty bubble.** The ECHO scene was observed starting and ending. In both chat modes the check for three dots timed out. Both cases are after plan creation. Whether the short effect is not drawn or the screen test misses it needed frame-level checking.
3. **Terminal expression distinction.** With the same 512×512 fictional portrait, stage-by-stage expression checks passed in ordinary chat. In the terminal, the companion-stage smile measured closer to the original in an RGB comparison. The test compared against the image before terminal conversion, so this alone does not show the app chose the wrong expression.

## Emulator re-check after fixing the three problems

The latest debug APK was installed on an API 36 emulator and the three scenarios below were run in terminal and ordinary chat. All six runs passed. The two effects were reproduced with the scripted director. Running the three scenarios back to back in the same terminal install without resetting also passed 3/3. 27 related emulator regression checks and 531 unit tests passed, and the debug app and test APK builds and Android lint completed (0 lint errors, 41 warnings, 1 note).

- **Cursor movement.** The old test waited for Compose to become idle and missed short scenes. It now collects visible regions at the moment of drawing. The cursor on the reply appears first and then moves to the bubble below. No frame showed both cursors, and draft, input focus and history were kept after recovery.
- **Three dots → empty bubble.** The order of three dots and the empty bubble was checked the same way. Both phases were changed to draw at the same size. The temporary bubble disappeared after recovery, with one user message and one MIRA reply.
- **Terminal smile.** The terminal path that replaced every emotion with a blank face during ordinary chat now keeps the smile. The default portrait mouth and the mouth-corner adjustment of the local photo expression generator were tuned. The same pixel conversion as the terminal was applied to the test reference. With a 512×512 fictional portrait, nine real header screens were captured per mode. Original, smile, fearful blank face and the original after recovery all matched the expected images.

Korean dialogue, recall and play/hold/skip decisions on real Gemini Nano, a Play Integrity production environment, face recognition accuracy for ordinary users and per-OEM behavior cannot be established by these results. The PC Gemma recall success and the Android speech recognition success are different execution paths.
