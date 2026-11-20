# 한국어 STT·TTS 설치 및 오프라인 검증 — 2026-11-14

`D:/Android/AVD/MIRA_API36.avd`의 Android API36 x86_64 에뮬레이터에 한국어 TTS와 STT 모델을 설치하고, 네트워크를 차단한 최종 계측 **7/7 통과**를 확인했습니다. 실패·오류·건너뜀은 0입니다. 제품 코드는 변경하지 않았습니다.

## 설치

- Google TTS 공식 `Install voice data` 화면에서 `Korean (South Korea)`의 약 12MB 팩을 설치했습니다. 설치 후 화면에 Voice I~IV와 삭제 아이콘이 표시됐습니다. [설치 화면](screenshots/korean-tts-installed.png).
- 앱과 같은 `createOnDeviceSpeechRecognizer`의 `triggerModelDownload`로 한국어 모델을 요청했습니다. 시스템의 37.57MB 다운로드 확인을 승인했고, progress → `success` → 설치 언어 `en-US,ko-KR`을 확인했습니다. 서비스는 `com.google.android.as/...AiAiSpeechRecognitionService`입니다.
- 모델 설치 요청은 명시적 계측 도구에만 추가했습니다. 제품 앱은 모델을 자동 내려받지 않으며 기존 로컬 전용 정책을 유지합니다. 한국어 모델을 지우거나 AVD를 초기화하지 않았습니다.

## 실제 결과

비행기 모드 켜짐, Wi-Fi와 모바일 데이터 꺼짐, `Active default network: none` 상태를 기록했습니다. Gradle의 `--offline`만을 근거로 네트워크 차단을 주장하지 않습니다.

| 항목 | 결과 |
|---|---|
| 한국어 STT 설치 준비 상태 | `stt_ko_ready=true` |
| 한국어 TTS | offline 후보 5개, 요청 수락·재생 시작·종료 true |
| 한국어 TTS 고정 시험 문장 | 실제 오디오 134,060 bytes, range 6개 |
| 영어 TTS 회귀 | 실제 오디오 115,150 bytes, range 7개 |
| 한국어 실제 STT 인식 | 한국어 offline TTS의 알려진 PCM을 전용 온디바이스 인식기에 입력, 한글 내용 정확 일치 |
| STT 입력 데이터 | 고정 문장 `안녕하세요 오늘 날씨가 좋습니다`, 118,438 bytes, PCM16 mono 24,000Hz, final segment 1개 |
| 한국어 앱 통합 | 명시적 데모 답변 → 실제 TTS 자동/수동 읽기 → 변하는 입 상태 → 종료·원문 보존 |
| 취소·복구 | 실제 Activity background에서 중단, resume 후 자동 재생 없음, 삭제 즉시 중단, 정상 입력·나가기 유지 |
| 최종 선택 계측 | 7/7 통과, 실패·오류·건너뜀 0 |
| 빌드·정적 검사 | debug APK·계측 APK 및 debug Lint 통과, Lint 오류 0/경고 17 |

최종 명령은 core/testDebugUnitTest도 요청했습니다. 제품/단위 소스가 바뀌지 않아 해당 결과는 Gradle `UP-TO-DATE`였으며, 이번에 단위 183개를 새로 실행했다고 주장하지 않습니다. 실제로 추가 실행한 근거는 선택 계측 7개와 모델 설치 프로브 1개입니다. 이 실행은 전체 앱 계측 suite의 재실행이 아닙니다.

## 인식 테스트 보완

첫 외부 PCM 시험은 빈 `onResults` 묶음을 받아 7개 중 1개가 실패했고, 진단 재현에서도 같은 현상을 확인했습니다. 서비스 로그는 한국어 모델 로드·외부 PFD 입력·음성 탐지·최종 가설 생성을 보고했습니다. 외부 오디오의 분할 세션 결과 계약에 맞춰 `EXTRA_SEGMENTED_SESSION=EXTRA_AUDIO_SOURCE`와 `onSegmentResults`/`onEndOfSegmentedSession`을 연결하자 고정 문장의 한글 내용이 일치했습니다. 단독 재검증과 최종 전체 선택 7개가 통과했습니다. 앱의 일반 마이크 입력 코드에는 이 외부 PCM 주입 경로를 추가하지 않았습니다.

기대 문장과 인식 문장을 한글 음절 기준으로 비교해 공백·문장부호 차이를 제외했습니다. 예상 문장을 응답으로 대체하거나 모의 인식 결과를 넣지 않았습니다. 합성 PCM은 메모리와 파이프로만 처리하고 오디오 파일을 만들지 않았습니다. 테스트가 임시로 부여한 마이크 권한은 테스트 앱 uninstall과 함께 제거됐습니다. 호스트 마이크 입력은 `-no-audio` AVD에서 사용하지 않았습니다.

## 변경·재실행

- 추가: `KoreanSpeechModelSetupTest.kt`, `KoreanOfflineRecognitionTest.kt`.
- 수정: `VoiceOfflineFlowTest.kt`에 `voiceLanguage=ko` 선택을 추가했습니다. 기본값은 기존 영어입니다.
- 준비되지 않은 일반 테스트 환경에서 모델 다운로드나 음성 주입을 시작하지 않도록 명시적 opt-in 인자가 필요합니다. setup과 synthetic recognition은 일반 suite에서 건너뜁니다.

설치된 모델과 `-no-audio` 전용 AVD를 준비하고 무선을 위처럼 차단한 뒤 실행합니다. 시험 전 무선 값을 기록하고 끝나면 원복해야 합니다.

```powershell
.\gradlew.bat :app:lintDebug :app:connectedDebugAndroidTest `
  '-Pandroid.testInstrumentationRunnerArguments.class=com.aislebyte.mira.VoiceOfflineFlowTest,com.aislebyte.mira.LocalTtsPlatformTest,com.aislebyte.mira.LocalSttPlatformTest,com.aislebyte.mira.KoreanOfflineRecognitionTest' `
  '-Pandroid.testInstrumentationRunnerArguments.verifyOfflineVoice=true' `
  '-Pandroid.testInstrumentationRunnerArguments.voiceLanguage=ko' `
  '-Pandroid.testInstrumentationRunnerArguments.verifyKoreanSpeech=true' --offline --console=plain
```

설치 도구는 별도 `KoreanSpeechModelSetupTest`와 `installKoreanSpeech=true`를 사용하며 인터넷·시스템 다운로드 승인이 필요합니다. 최종 검증 후 비행기 모드 off, Wi-Fi/mobile data on으로 원복했습니다.

## 증거와 남은 범위

`korean-stt-model-setup-evidence.log`, `korean-stt-model-setup.xml`은 설치 근거입니다. `korean-voice-results.json`, `korean-voice-final-verification.log`, `korean-voice-final-instrumentation.xml`, `korean-voice-platform-evidence.log`, `korean-voice-final-network.log`는 최종 검증 근거입니다. 초기 실패와 진단 로그도 보존했습니다.

실제 STT와 TTS 엔진은 실행했지만 입력 음성은 **알려진 합성 fixture**입니다. 사람의 발화·실제 마이크·잡음·실휴대폰·주관적 청취 품질은 미검증입니다. 대화 내용은 **SCRIPTED_DEMO**이며 실제 Nano/Gemini 추론은 호출하지 않았습니다. 유료 모델 호출·push·배포는 하지 않았습니다.

공식 근거: [Google 음성 데이터 설치](https://support.google.com/accessibility/android/answer/6006983?hl=en), [모델 다운로드 API](https://developer.android.com/reference/android/speech/SpeechRecognizer), [외부 오디오·분할 세션](https://developer.android.com/reference/android/speech/RecognizerIntent), [분할 결과 콜백](https://developer.android.com/reference/android/speech/RecognitionListener).
