# MIRA — contest submission readiness

**Submission readiness as of November 29, 2026**, with later notes marked by date. Based on the official [overview](https://firebasehybridaihackathon.devpost.com/), [rules](https://firebasehybridaihackathon.devpost.com/rules) and [FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs). Newer status is in the [evidence checklist](CONTEST_EVIDENCE.md).

At that time the top priority before the deadline was securing a device to record real Nano 4 and cloud-linked scenes. [Physical device procedure](LOCAL_MODEL_DEVICE_VERIFICATION.md)

## Required items and status

| Required item | Prepared | Remaining evidence |
|---|---|---|
| Run Nano 4 through Firebase AI Logic on Android | ONLY_ON_DEVICE adapter; order, consent and source controls | `nano-v4-fast` and the combined cloud flow checked on the S25+ (November 30, temporary instrumentation). Video recording, English quality, cancellation, App Check |
| Use of on-device and cloud | Private dialogue local, abstract storytelling ONLY_IN_CLOUD | Real cloud scene measurements recorded. Combined flow with real Nano was unverified on November 29 and checked on November 30 as above |
| App Check | Separate debug/release providers and opt-in token test | Debug token exchange recorded. Production Play Integrity and AI Logic server enforcement unverified |
| Public GitHub/GitLab and open-source license | Local source, reproduction guide, Apache 2.0 LICENSE | Review of third-party terms, publication approval, actual access |
| English app and submission material | Language switching and MIRA English drafts | Final review of real replies, descriptions and testing guide |
| Public YouTube, 3 minutes or less, English or subtitles | 2 min 50 s script and shot list | Real scene recording, rights review, upload, URL (video uploaded December 1) |
| Disclosure of existing work and changes in the period | English draft and record list | User review of sources, existing code and work in the period |

One platform is enough to participate. Using Codex is allowed. Multiplatform, Google IDEs, Firebase Agent Skills and other Firebase products are recommended items, and implementing all of them does not take priority over core features. A hosting URL is recommended, but the source reproduction guide and working test access conditions must be prepared.

Because the FAQ allows per-feature ONLY_ON_DEVICE and ONLY_IN_CLOUD configurations, no automatic cloud fallback is added for private dialogue. There is, however, a condition that all app AI inference goes through Firebase AI Logic. Android STT/TTS and face detection, ML Kit OCR and image labeling and the OpenCV face detection and recognition models do not go through Firebase AI Logic. The official FAQ answer allowing external SDKs, checked on November 28, does not state an exception for these model paths. PDF rendering, hashing, trash and share intents run without model calls. Excluding them from the core demo alone does not guarantee eligibility; confirm the organizer's interpretation and adjust the submission configuration if needed.

The official rules allow an App Check debug token in the submission. Check authenticated access in the judging environment and server enforcement. Play Integrity is tracked separately as a production deployment check. [Official rules](https://firebasehybridaihackathon.devpost.com/rules)

### Auxiliary inference and the scope of the submitted APK

| Path | Current calls | Behavior that can remain if the path is removed |
| --- | --- | --- |
| Voice chat and voice diagnostics | Android SpeechRecognizer and TextToSpeech | Text chat and model status |
| Photos and generated portraits | Android FaceDetector, OpenCV YuNet and SFace | Manual photo cropping, showing existing portraits, duplicate groups by file hash |
| Memory quiz photo classification | ML Kit image labeling | Photos the user picks directly and location and date metadata |
| Documents, screenshots and settings screenshots | ML Kit OCR | PDF rendering, reading text in supported formats, manual masking and sharing |

Ask the organizer about the allowed scope of these four paths at once. If any path is not allowed, remove its entry points and call adapters from the submission configuration together, and confirm that the excluded model files and native dependencies are not in the APK. The current English and ABI build options do not exclude these paths. In an excluded build, verify text Nano chat and Firebase AI Logic cloud planning and recovery separately.

When an organizer answer covering the whole submission scope arrives, record `organizer_confirmation_received` and `covers_submitted_build` as booleans in the `auxiliary_inference_rules` object of `verification-summary.json`, and write a publishable identifier of the answer in `evidence_reference`. When the record is complete, the local check shows `REVIEW`, meaning manual comparison.

## Documents and data entry

- [Development priorities](DEVELOPMENT_ROADMAP.md) (Korean)
- [Submission description](SUBMISSION_EN.md) · [Installation and testing](TESTING_EN.md)
- [2 min 50 s demo script](DEMO_SCRIPT_EN.md)
- [Evidence checklist](CONTEST_EVIDENCE.md)
- [Disclosure of existing work and changes in the period](BUILD_PERIOD_DISCLOSURE_EN.md)
- [Submission information JSON](submission-manifest.json)
- [Firebase and S25+ connection](FIREBASE_SETUP_KO.md) (Korean) · [Licensing status](LICENSING_STATUS.md)

`submission-manifest.json` holds the real public repository and video URLs, the video length (whole length rounded up to integer seconds) and an optional test build URL. Values not yet available are null. Finish the judged video within 180 seconds. Filling in a URL or reviewed=true does not prove public access, video content, real inference or eligibility.

## Local checks

```powershell
./dev.ps1 readiness
./check-submission.ps1 -AsJson
./check-submission.ps1 -Strict # exit 2 if incomplete; a successful check run is separate from a complete submission
./test-submission-readiness.ps1
./dev.ps1 verify
```

The check reads only files and existing records and calls no network, model or publication. It prints no raw configuration, keys, tokens or entered URLs. FORMAT_ONLY means format only, DRAFT a draft, and REVIEW that manual evidence review is needed. Test build URLs and auxiliary voice records with required=false are counted separately as recommended items. `speech_rules` shows the unsettled state of auxiliary inference paths including Android voice and face detection, ML Kit and OpenCV.

Real inference flags are read from the [verification summary](verification-summary.json). App Check uses app_check_runtime first, and the older implementation_review.appcheck is only for compatibility. Real token exchange and server enforcement are recorded as separate booleans, and undetermined values stay false. Success claims are marked for manual review and are not promoted to confirmed eligibility.

## Schedule and operations

- Deadline **December 1, 2026, 07:00 KST**. Changes pushed after the deadline are in principle not evaluated, so freeze the submitted version.
- Quota requests: **November 19, 03:00 KST**, final **November 26, 03:00 KST**. [Form](https://forms.gle/uPcDhaYW3iVo2AYw5). Check the four days after issue, approval discretion and responsibility for costs beyond quota, and request, pay or use paid services only after approval.
- Keep required access to the core project until the end of judging, **December 17, 07:00 KST**, separately from temporary quota account expiry.
- Do not put real conversations, App Check secrets, service account keys or live cloud secrets in the public repository, video, form or testing guide. Do not publish Logcat containing tokens.
- The rules restrict threatening, hateful and rights-infringing content. MIRA's horror theme is not automatically guaranteed to be eligible; make fictional expression, temporary effects, recovery and user control clear.
- Writing this document does not approve license choices, real API calls, publication or sending outside inquiries.

## Next real tasks

1. Settle the Firebase project and Android app registration used for judging and keep the configuration file in a private path. The current file was checked for format and app ID.
2. Check the SDK model name and real `ON_DEVICE` replies on the S25+. If Nano 4 cannot be confirmed, re-check on a device named in the official FAQ.
3. Check the combined real Nano and cloud scene flow in the final build. Match the production app signing and Play distribution settings with Play Integrity registration and check AI Logic server enforcement separately. If request verification is needed, after approval record acceptance of attested app requests and rejection of unattested ones.
4. Complete the English material, public license and changes in the period from real evidence.
5. Publish only material the user approved and check English, video length and public access directly.

Suggested organizer question (draft, not sent): “Does the Firebase AI Logic requirement cover auxiliary Android on-device speech recognition and TTS, Android face detection, ML Kit OCR and image labeling, and bundled OpenCV face detection/recognition models? If so, is removing these inference paths from the submitted build sufficient?”
