# MIRA evidence checklist

We hold records of real Firebase cloud scene generation and of an App Check debug token exchange on an emulator. On November 30, 2026, instrumentation on a Galaxy S25+ confirmed on-device inference with the runtime model `nano-v4-fast`, and scene playback decisions passed after a fix. The combined Nano and cloud flow was checked on the same phone with temporary instrumentation, but its App Check token exchange was refused. Play Integrity, server-side enforcement and a manual demonstration of the final committed build are not verified.

## Recording rules

- Keep source, compilation, scripted or mock providers, Android speech engines and real Gemini separate.
- Record project code, SDK versions, build hashes, target device and test date. Public material contains no device serials, keys, tokens or private conversation text.
- Confirm model versions from supported runtime or SDK evidence. A PREVIEW setting, an ON_DEVICE label or an AICore app version alone does not establish Nano 4.
- Raw Logcat can contain debug secrets; publish only needed states, times and verdicts.
- Update success flags only after a test, and do not erase failures, skips or cancellations.

## Checks

| ID | Check | Safe evidence | Status |
|---|---|---|---|
| F01 | Real Android configuration matches the project | Local check result without keys, app initialization | Pending |
| A01 | Per-installation App Check token exchange | Opt-in test success flag and duration, no token | Debug exchange recorded. Production Play Integrity pending |
| A02 | Server-side App Check enforcement for AI Logic | Console product/policy state and date, no secrets | Pending |
| N01 | Real Nano 4 through Firebase AI Logic | Model version method and result, build and SDK, ON_DEVICE success | [S25+ record](LOCAL_MODEL_DEVICE_VERIFICATION.md): `nano-v4-fast`, ON_DEVICE, scene decisions after the fix |
| N02 | English replies and sourced memory recall | Verdicts and latency on public synthetic statements | Pending |
| N03 | Consent or stage change and cancellation mid-turn | Old responses rejected, no duplicates, no cloud fallback for private chat | Pending |
| C01 | Approved real cloud scene | Abstract contract, structured proposal verdict and duration | [Emulator measurement](CLOUD_DIRECTOR_LIVE_CHECK.md) |
| I01 | Whole jealousy scene | Reply, local validation and reaction, face/Unicode/freeze, recovery, chat continues | Flow and recovery seen in [S25+ instrumentation](LOCAL_MODEL_DEVICE_VERIFICATION.md) |
| I02 | Accessibility and withdrawal | Immediate recovery, exit, reduced motion, memory deletion | Platform test history only |
| S01 | Published source and license | Real public URL, source, assets and run instructions, license review | Pending |
| V01 | Demo video | Public YouTube, length at most 180 s, English, rights review | [Video](https://youtu.be/MPumsHDyI80) uploaded; recorded with a local recording build as described in the [submission description](SUBMISSION_EN.md) |

A token exchange does not prove AI Logic server policy, and a real cloud proposal does not prove Nano 4 execution; each item is checked on its own.

## Confirmed locally

Recent emulator results and re-checks after failures are in the [November 28 record](FEATURE_VERIFICATION_2026-11-28.md). Korean voice results processed synthetic PCM with the installed Android speech engines.

## Metadata

`submission-manifest.json` holds the real repository and video URLs and length. The checker does not visit URLs, so public access, video length and content must be confirmed while signed out, even after a FORMAT_ONLY result. App Check entries in `verification-summary.json` record `real_token_exchange_verified`, `server_enforcement_verified` and an evidence report; setting a flag alone does not declare eligibility.

[Firebase setup (Korean)](FIREBASE_SETUP_KO.md) · [Testing guide](TESTING_EN.md) · [Submission readiness](SUBMISSION_READINESS.md)
