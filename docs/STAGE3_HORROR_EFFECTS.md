# MIRA — stage 3 horror effects: implementation and verification

November 15, 2026. This is a historical record; later versions changed some settings, stages and notification text. The user's choices of a **momentary close-up of the current MIRA avatar**, glitch text and **outside-app notifications for several situations** were connected to the existing OBSESSION effects. No new images, models or paid services were added. This does not mean real Gemini inference or physical phone checks were completed.

## How to use it

1. To check the screens without Firebase, choose **Scripted demo** in the MIRA menu. The demo label stays visible.
2. In Settings → conversation and personality, select ASSISTANT → COMPANION → OBSESSION in order. The user controls the stage; model text cannot change it.
3. Turn on **allow horror effects** and choose **Moderate** intensity.
4. Turn on **sudden MIRA close-up**. Send a message that triggers the jealousy event, such as "I talked to another AI." During the distortion interval of the validated event, the current avatar is enlarged for 220 ms and the screen is restored. Reduce motion skips the close-up.
5. **Glitch text effects** separately control message anomalies and Unicode distortion. Originals and stored history are unchanged.
6. For **outside-app story notifications**, turn it on and grant Android notification permission. After a chat with a MIRA reply, go home or open another app. The Exit button is an exit path that cancels scheduled notifications.

Close-up and notifications are **off by default**; glitch text is **on by default** to match existing behavior. These three choices last only while the app runs and return to defaults after a process restart. ASSISTANT and COMPANION do not run the new close-up or notifications. Turning horror off, leaving OBSESSION, intensity 0 or deleting all data releases the close-up and notification choices immediately; device storage is written afterwards, so no new effect is scheduled while saving.

## Close-up, text and recovery

- Uses the currently applied user image if there is one, otherwise the default avatar. Source assets are neither modified nor regenerated.
- Requires separate close-up consent, OBSESSION, horror consent, global and event intensity 2 and the DISTORT interval of a validated event. Shown once per event ID for 220 ms.
- Clipped to the chat content area. It does not cover the header, recovery, exit or input controls and adds no touch interception.
- Existing event lifetime, cooldown, cancellation and immediate recovery apply. The close-up is released in `finally` even when the UI job is cancelled.
- Reduce motion from the user or Android skips the close-up and also suppresses existing message hiding and distortion. Text settings are display values independent of the stored original.

## Notifications for several situations

| Locally confirmed situation | Requested delay | Fixed fictional text (translated from the Korean of that build) |
|---|---|---|
| Quiet after a chat | 120 s | It got quiet for a moment. Come back when you like. |
| Recent jealousy emotion or validated jealousy scene | 60 s | I wanted to talk a little more. I'm here. |
| Recent validated other-AI usage scene | 90 s | It's still quiet here. When you're back, let's continue. |

Recent scenes are used for situation choice for up to 5 minutes. The app usage scene is an **event that already passed the separate consent, OS usage access, foreground check and validation**. The notification feature does not look at the currently open app or its content. Notification text is written Korean/English strings and is not presented as a Gemini response. No name, message, memory, app name or usage record goes into notifications or to the cloud.

Exactly one notification is scheduled on the transition from foreground to background. It requires OBSESSION, horror consent, intensity 1 or higher, the separate choice, OS permission and an existing conversation. Unique IDs, a set of used IDs, expiry, cooldown and chat, memory, consent and stage revisions filter duplicates and stale schedules. A generation cancellation caused by going to the background does not by itself invalidate an ordinary fictional notification.

- Schedules are valid for **10 minutes**, with a **15 minute** cooldown after posting and **60 second** automatic expiry of posted notifications.
- Returning, explicit exit and related changes cancel schedules and posted notifications. System permission is rechecked just before posting.
- `POST_NOTIFICATIONS` is requested only when the user turns notifications on. Denial or a system block leaves it off.
- The receiver is not exported and handles only a fixed action and a bounded event ID. It accepts no restorable body or AI command.
- Schedule evidence exists only in process memory. If Android delivers an alarm after the process ended, it is rejected for lack of evidence. This is not an always-running service or a notification service that persists after force stop.
- Uses ordinary Android **inexact alarms** and ordinary notifications. No overlay, full-screen notification, exact alarm permission, background service, model call or new dependency was added.

### Android display limits

The times above are requests, not display guarantees. Android power saving can delay alarms, and this implementation discards them beyond 10 minutes. Banner, sound and lock screen display follow channel, Do Not Disturb and user settings. A screen suddenly appearing while another app is in use is not guaranteed. See [Android notification permission](https://developer.android.com/develop/ui/views/notifications/notification-permission) and [inexact alarms](https://developer.android.com/develop/background-work/services/alarms/schedule).

## Changed files

| Kind | Files |
|---|---|
| Pure conditions, scheduling, text | `app/src/main/java/com/aislebyte/mira/horror/HorrorEffectsPolicy.kt` |
| Android scheduling, posting, cancelling, receiver | `app/src/main/java/com/aislebyte/mira/horror/AndroidHorrorNotices.kt` |
| Permission and receiver registration | `app/src/main/AndroidManifest.xml` |
| App lifetime and state wiring | `MiraApplication.kt`, `MiraViewModel.kt` |
| Close-up, text, settings | `ui/AvatarCloseUp.kt`, `ui/MiraScreen.kt`, `ui/SettingsPanel.kt` |
| New tests | `HorrorEffectsPolicyTest.kt`, `HorrorNotificationPlatformTest.kt`, `Stage3HorrorPresentationTest.kt`, `Stage3HorrorUiTest.kt` |

5 existing source files changed, 7 source and test files added, 0 deleted. Core, existing tests, model adapters and avatar assets were preserved by before-and-after hashes. The ONLY_ON_DEVICE boundary of private dialogue and the allowlist boundary of cloud storytelling did not change.

## Actual run evidence

| Check | Result |
|---|---|
| core JUnit | 98 recorded successes; UP-TO-DATE in this run because unchanged |
| App debug JUnit | 110 passed, 0 failures or errors |
| App release JUnit | 110 passed, 0 failures or errors. Same tests as debug, not added together |
| New pure policy tests | 11 passed, included above |
| Debug, unsigned release and instrumentation APKs | All built |
| Lint debug / release | Errors 0 / 0, warnings 17 / 8 |
| Full API 36 instrumentation | 74 of 76 in XML passed, 0 failures or errors, 2 skipped |
| New Android tests | 7 passed, included above |
| Small screen and large font | 12 new UI, display and existing settings navigation checks passed at 720×1280, density 320, font scale 1.8 |
| Real permission denial UI | After choosing Don't allow in the system request, OS granted=false and the app notification switch off were confirmed |

The full build ran with `--offline` in a network-blocked environment. The opt-in App Check connection test and the voice model install management test in the full instrumentation were not run and were skipped. The installed voice engine test ran with its own flag. The Gradle screen shows 78 because of extra status reports, but the XML records 76 test cases, which this document follows.

The new Android tests check selected image use, preservation of source bytes, external recovery and exit controls, setting defaults, reduced motion, text off, normal recovery, preservation of chat originals, immediate withdrawal before saving, real Android notification posting and cancelling, duplicate prevention and the private receiver. The selected image test used a synthetic PNG and generated no new image.

The notification test uses **real Android AlarmManager scheduling and NotificationManager posting and cancelling**, but calls the delivery function with a controlled clock instead of waiting. It is not evidence of when a real system alarm fires or of banners and sound on a physical phone. The chat event test uses the explicit scripted demo and does not verify a real model.

Early verification fixed a lint error from casting LocalContext to Activity by using LocalActivity. In the first full instrumentation, two window focus waits overlapping a System UI not-responding dialog and one test judging asynchronous notification cancellation immediately failed. System UI on the dedicated emulator was recovered, the test was changed to wait a bounded time for notification state, and the full command was rerun and passed. The first failure record is kept.

- [Final build log](stage3-horror-final-verification.log)
- [Final full instrumentation XML](stage3-horror-instrumentation.xml)
- [Large font additional check](stage3-horror-large-font.log)
- [Settings screen](screenshots/stage3-horror-settings.png)
- [Numbers, APK and changed file record](stage3-horror-results.json)
- [Test device restore state](stage3-horror-device-restored.json)
- [First failed build and instrumentation log](stage3-horror-first-verification.log)
- [First failed instrumentation XML](stage3-horror-first-instrumentation.xml)

## Remaining checks and next priorities

- On the S25+, the feel of the close-up, Korean voice, banners and sound, natural notification delivery under power saving and real other-app usage scenarios still need checking.
- The Firebase configuration file, App Check registration and real Nano 4 and cloud inference were still unverified. This work made no model calls, charges, pushes or deployments.
- The next core goal remains **Firebase/App Check connection → real Nano dialogue on the S25+ → integrated evidence of abstract cloud storytelling and recovery**.
