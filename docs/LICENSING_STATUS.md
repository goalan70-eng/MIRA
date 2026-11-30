# License and third-party components

On November 29, 2026 the owner decided to add the [Apache License 2.0](../LICENSE) text at the repository root, taken unmodified from [apache.org](https://www.apache.org/licenses/LICENSE-2.0.txt) (SHA-256 `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30`, LF line endings). This document does not replace permission to distribute or a legal rights review.

The copyright holder is `Copyright 2026 SUNGHO CHOI`, stated in the root [NOTICE](../NOTICE).

- Per the November 28 review, the contest prefers Apache but allows other open-source licenses. An automatic re-check on November 29 was refused by the contest site (HTTP 403), so confirm in a browser before submitting.
- On November 29, 229 coordinates of `releaseRuntimeClasspath` were checked against local POM files. Non-open-source terms are declared by 13 ML Kit Terms of Service items, 5 Android SDK License items, 1 Play Core terms item and 1 Play Integrity terms item. The 41 items without a local POM include `play-services-basement`. These SDKs follow their own terms.
- Actual dependencies must be reviewed from the Gradle configuration and pinned versions, Firebase and Android SDK terms and each distribution's license and notices. The project license does not override rights in external SDKs, models or images.
- Voice uses the installed Android/Google services; their model weights are not copied into this repository.
- The official FAQ allows lawful external SDKs and open source while stating that app AI inference must go through Firebase AI Logic. A permissive license alone does not establish eligibility of directly executed external models. Eligibility of Android speech and face detection, ML Kit OCR and image labeling and the OpenCV models still needs confirmation. [Rules review](SUBMISSION_READINESS.md)
- Whisper, MeloTTS, Qwen3-TTS and Supertonic were only researched; they are not dependencies or distributed weights.
- The YuNet face detector is MIT licensed; the SFace recognizer and OpenCV include Apache-2.0 license copies. Review preservation of sources and notices for the chosen distribution. [Bundled licenses](../app/src/main/assets/person_photo_models/)
- The original vector avatar, icons and project scripts are distinct from images generated and applied by users and from synthetic test images. A user's images or conversations are not automatically public submission assets.
- Before publishing, review code, dependency notices, per-asset rights, generated and pre-existing code and the exclusion of secrets.

Apache License 2.0 applies to MIRA's own source. Samples marked CC0-1.0 in source keep that mark. YuNet, SFace, OpenCV, Natural Earth and the instrumentation test photo (CC BY 2.0, NASA) follow their own sources and terms.

Pre-existing work, changes during the contest period and sources are described in the [disclosure](BUILD_PERIOD_DISCLOSURE_EN.md). This work does not grant publication rights to the user's generated images, conversations or legacy project assets.

Official sources: [contest requirements and public license](https://firebasehybridaihackathon.devpost.com/), [rules section 6 on external integration and open source](https://firebasehybridaihackathon.devpost.com/rules), [external AI and SDK FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs).
