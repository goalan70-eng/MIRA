# 로컬 음성 대화와 립 애니메이션

이번 단계는 기존 채팅에 음성 입력 → 사용자 검토 → 입력창 → 직접 전송, 원문 답변 읽기, 가벼운 입 움직임을 연결합니다. 실제 Nano/Firebase 추론 검증과 Android 음성 엔진 검증은 별개입니다.

**최신 한국어 검증:** 전용 에뮬레이터에 한국어 STT/TTS 모델을 설치했고, 네트워크 차단 중 실제 한국어 합성·합성 PCM의 실제 온디바이스 인식·앱 자동/수동 읽기와 복구 7개를 통과했습니다. [한국어 설치·검증 보고서](KOREAN_VOICE_VERIFICATION.md)를 따릅니다. 아래의 한국어 준비 false 기록은 설치 전 결과이며, 현재는 준비 true입니다. 실제 마이크 발화·청취 품질·Nano 추론은 여전히 미검증입니다.

## 사용 방법

1. 채팅 입력창의 마이크 또는 설정 → `로컬 음성 대화`를 엽니다.
2. `이번 실행에서 음성 사용`을 켭니다. 이 동작은 엔진 준비 여부만 확인하며 녹음·재생하지 않습니다. 프로세스를 다시 시작하면 꺼집니다.
3. 온디바이스 인식 서비스가 있으면 `음성 입력 시작`에서 마이크 권한을 요청합니다. 권한 허용 후 시작 버튼을 다시 눌러야 녹음합니다.
4. 인식된 문장을 확인한 뒤 `입력창으로 가져오기`를 누르고 필요하면 수정해서 직접 전송합니다. 음성 결과가 자동 전송되거나 기억으로 저장되지 않습니다.
5. 답변 옆 스피커를 누르면 원문을 읽습니다. 재생 중 같은 버튼을 누르면 중단합니다. `이후 새 답변 자동 읽기`는 별도 선택이며 기본 꺼짐입니다.

STT 서비스 또는 선택 언어의 로컬 모델이 없으면 안내를 표시하고 음성 시작을 막습니다. TTS도 설치된 오프라인 목소리가 있어야 합니다. 시스템 음성 설정에서 사용자가 준비한 뒤 `기기 내부 엔진 다시 확인`으로 재검사합니다. 앱이 모델을 자동 내려받거나 클라우드 음성으로 전환하지 않습니다. 한국어와 영어 UI 언어를 음성 언어에도 적용합니다.

## 제어와 개인정보 경계

- STT는 API31 이상 `createOnDeviceSpeechRecognizer` 전용 경로만 사용합니다. 기본 recognizer에 offline 선호 플래그만 붙이는 방식은 쓰지 않습니다. API33 이상은 `installedOnDeviceLanguages`에서 정확한 언어 태그를 확인합니다. API31/32에는 설치 언어 조회 API가 없어 서비스 준비 여부까지만 확인하며, 언어 미지원 오류는 로컬 실패로 끝납니다.
- 마이크는 명시적 시작·runtime permission·AppOps·앱 전면 상태가 모두 유효해야 합니다. 인식 중에도 권한과 현재 대화 상태를 확인합니다. 최대 30초, 최대 결과 1000자이며 긴 발언을 조용히 잘라 전송하지 않습니다.
- TTS는 선택 언어와 일치하고 네트워크 필요/미설치 표시가 없는 voice만 사용합니다. 매 재생 전 선택 identity를 재검사하며 기본 목소리로 대체하지 않습니다. 최대 3000자/플랫폼 한도·60초와 일시 audio focus를 적용합니다.
- 합성할 대상은 현재 대화에 실제로 남아 있는 MIRA 답변의 정확한 원문입니다. Unicode 연출 표시를 읽지 않습니다. 자동 읽기는 해당 사용자 전송에서 생긴 답변만 대상으로 하며 복원된 기록·독립 사용량 이벤트·활성 공포 연출은 제외합니다.
- 앱 이탈·음성 끄기·언어/단계/동의 변경·삭제·취소 시 즉시 중단합니다. 저장 작업 완료를 기다리지 않으며 자동 읽기 요청도 무효화합니다. revision/content guard와 요청 token은 늦은 결과·중복 콜백을 차단합니다.
- 음성 draft는 메모리만 사용합니다. 원시 오디오 파일·PCM·발언 로그·클라우드 음성 payload를 만들지 않습니다. 사용자가 직접 전송한 텍스트에는 기존 대화 저장·기억 동의와 `ONLY_ON_DEVICE` 추론 정책이 그대로 적용됩니다.
- 모델이 음성 권한을 켜거나, 음성 제어로 대화를 자동 전송하거나, 음성 결과를 개인 기억으로 승격하는 경로는 없습니다. Android/OEM이 제공하는 로컬 음성 엔진의 실제 품질·동작은 해당 기기에서 추가 검증해야 합니다.

## 아바타

TTS 시작·문자 범위·종료 콜백과 제한된 주기 함수로 기본 벡터의 입을 움직입니다. PCM 분석이나 음소별 정밀 립싱크가 아닙니다. 재생 준비 중에는 입을 열지 않으며 중단·실패·타임아웃·모션 감소·일시 정지에서 닫습니다. 생성 이미지는 보존하고 테두리만 재생 상태에 맞춰 표시합니다. 입력 듣기/인식 중에는 기존 LISTENING/THINKING 표정을 사용합니다.

## 구현 파일

`voice/VoiceController.kt`가 Main 스레드 상태와 세대별 취소를 소유하며, `VoicePorts.kt`가 테스트 가능한 입출력 경계입니다. `AndroidLocalSpeechInput.kt`와 `AndroidMicrophoneAccess.kt`가 로컬 인식·권한을, `AndroidLocalSpeechOutput.kt`와 `OfflineVoicePolicy.kt`가 오프라인 합성과 audio focus를 담당합니다. `MiraViewModel.kt`, `VoicePanel.kt`, `MiraScreen.kt`, `MiraAvatar.kt`, `GeneratedPortrait.kt`에서 기존 경험에 연결합니다. Manifest에는 RECORD_AUDIO와 두 음성 서비스의 한정된 package visibility query만 추가했습니다. 저장 스키마와 기존 아바타 파일은 바꾸지 않았습니다.

## 검증 근거

최종 결과는 `voice-results.json`, `voice-final-verification.log`, `voice-platform-evidence.log`에 기록했습니다. 최종 전체 명령은 core JUnit, app debug/release JUnit, debug/release APK, 계측 APK, debug/release Lint, connectedDebugAndroidTest이며 `--offline --console=plain`으로 실행했습니다. 이 옵션은 Gradle 의존성 다운로드를 막는 것으로, 기기 전체 네트워크를 끈 시험이라는 뜻은 아닙니다.

| 검증 | 실제 결과 |
|---|---|
| core JUnit | 95/95 통과 |
| app JUnit | debug 88/88, 같은 release 88/88 통과 |
| 서로 다른 단위 테스트 / 중복 포함 실행 | 183개 / 271회 |
| Android API36 x86_64 계측 | 46/46 통과, 실패·오류·건너뜀 0 |
| Android 빌드 | debug·unsigned release·계측 APK 통과 |
| Lint | debug 오류 0/경고 17, release 오류 0/경고 8 |
| 영어 STT | 실제 전용 서비스와 설치 언어 준비 상태 true. 마이크 인식 미실행 |
| 한국어 STT | 설치 언어 준비 상태 false |
| 영어 TTS | 실제 offline 후보 9개, 요청 수락·시작·종료 true, 오디오 115,150 bytes, range 7개 |
| 한국어 TTS | 설치된 offline 후보 0개, 준비/요청 수락 false, 오디오 0 bytes |
| 실제 청취·한국어 음성 왕복·Nano/Firebase | 미검증/미실행 |

추가한 단위 테스트는 controller 23개·lip 3개·voice 선택 9개, 총 35개입니다. 중복 결과·이전 콜백·권한 철회·모든 revision 변경·백그라운드·시간/길이 제한·원문 identity·언어 변경·늦은 준비 완료·명시적 시작을 가짜 포트로 검증합니다. 구현 전 controller/lip 23개 중 19개, voice 선택 9개 중 5개가 실패한 뒤 구현 후 통과했습니다.

추가 계측 8개는 실제 STT 준비/권한 거부 2개, 실제 TTS 엔진 2개, 실제 앱 설정/기본 꺼짐 2개, 합성 인식 preview의 명시적 draft 선택 및 vector 입 픽셀의 열림/닫힘 2개입니다. 합성 UI/모의 입출력 결과는 실제 마이크 인식이나 모델 응답의 증거가 아닙니다. [실제 화면](screenshots/mira-local-voice.png)도 확인했습니다.

경고는 의존성 갱신 제안·KAPT/KSP 이전·기존 UseKtx 항목입니다. 테스트용 coroutine 의존성 추가로 갱신 경고가 1개 늘었으며 이번 범위에서 관련 없는 라이브러리 업그레이드는 하지 않았습니다. 삭제·동의 변경 시 DB 저장 완료 전에 음성을 즉시 끊고 자동 읽기 ticket을 무효화하는 경계도 수정했습니다.

실제 영어 오디오 합성은 확인했지만 headless/no-audio 에뮬레이터에서 사람이 들은 소리와 지연·발음 품질을 검증한 것은 아닙니다. 실제 마이크 발화·한국어 음성 왕복·실휴대폰에서 새 답변 자동 읽기까지 이어지는 경험은 아직 확인해야 합니다. OEM별 엔진 적합성·음소 단위 정밀 립싱크도 검증하지 않았습니다.

## 추가 에뮬레이터 오프라인 검증

같은 API36 전용 AVD에서 비행기 모드를 켜고 Wi-Fi와 모바일 데이터를 껐습니다. `dumpsys connectivity`의 `Active default network: none`을 확인한 상태에서 아래 6개 테스트를 실행해 모두 통과했습니다. 실패·오류·건너뜀은 0이며 계측 APK 컴파일과 debug Lint도 통과했습니다. 제품 코드는 바꾸지 않았으며 새 통합 테스트 2개만 추가했습니다.

- `VoiceOfflineFlowTest` 2개: 실제 앱에서 명시적 영어 스크립트 데모 답변 → 실제 offline TTS 자동 읽기 → 변하는 입 상태 → 종료·입 닫힘·원문 보존. 별도로 수동 읽기 → 실제 Activity background 전환 → 중단 → resume 후 자동 재생 없음 → 다시 읽기 → 삭제 즉시 중단과 정상 입력/나가기 확인.
- `LocalTtsPlatformTest` 2개 재검증: 네트워크 차단 중 영어 오디오 115,150 bytes, 시작/종료 true, range 7개. 한국어는 offline 후보 0개로 준비/수락 false.
- `LocalSttPlatformTest` 2개 재검증: 네트워크 차단 중에도 전용 서비스와 영어 설치 언어 true, 한국어 false. 권한 거부 시 시작 불가. 실제 마이크 발화 인식은 수행하지 않았습니다.

대화는 **SCRIPTED_DEMO**, 음성은 **실제 Android offline TTS**입니다. 이 통합 통과를 Gemini 추론이나 실제 STT 인식 성공으로 해석하지 않습니다. 이전 전체 46개 계측 결과는 `voice-full-instrumentation.xml`에 보존했고, 추가 선택 실행 6개는 `voice-offline-results.json`, `voice-offline-verification.log`, `voice-offline-platform-evidence.log`를 따릅니다. 시험 후 비행기 모드·Wi-Fi·모바일 데이터를 원래 값으로 돌렸습니다.

추가 suite는 네트워크 설정을 테스트 코드에서 바꾸지 않습니다. 일반 계측 실행에서는 명시적 환경 준비가 필요한 2개만 건너뛰며, 전용 AVD를 위 상태로 준비하고 다음 인자를 지정하면 실행합니다:

```powershell
.\gradlew.bat :app:lintDebug :app:connectedDebugAndroidTest `
  '-Pandroid.testInstrumentationRunnerArguments.class=com.aislebyte.mira.VoiceOfflineFlowTest,com.aislebyte.mira.LocalTtsPlatformTest,com.aislebyte.mira.LocalSttPlatformTest' `
  '-Pandroid.testInstrumentationRunnerArguments.verifyOfflineVoice=true' --offline --console=plain
```

Firebase 설정과 지원 Nano 단말은 여전히 없어 실제 Gemini 추론/클라우드 이미지 생성은 미실행입니다. 유료 호출·push·배포는 하지 않았습니다. 에뮬레이터의 한국어 모델 설치와 합성 음성 인식은 위의 최신 보고서에서 확인했습니다. 다음 우선순위는 실제 마이크→편집→실제 온디바이스 응답→읽기·취소·모션 감소를 검증한 뒤 영어 시연을 준비하는 것입니다.

공식 API 근거: [SpeechRecognizer](https://developer.android.com/reference/android/speech/SpeechRecognizer), [RecognitionSupport](https://developer.android.com/reference/android/speech/RecognitionSupport), [Voice](https://developer.android.com/reference/android/speech/tts/Voice), [UtteranceProgressListener](https://developer.android.com/reference/android/speech/tts/UtteranceProgressListener).
