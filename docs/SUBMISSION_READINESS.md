# MIRA — 대회 제출 준비

**2026-11-29 기준 제출 준비 상태.** 공식 [안내](https://firebasehybridaihackathon.devpost.com/), [규정](https://firebasehybridaihackathon.devpost.com/rules), [FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs)를 기준으로 합니다.

마감 전 최우선 작업은 실기기 Nano 4와 클라우드 연동 장면을 촬영할 기기를 확보하는 것입니다. [실기기 검증 절차](LOCAL_MODEL_DEVICE_VERIFICATION.md)

## 필수 요건과 현재 상태

| 필수 항목 | 준비된 내용 | 남은 근거 |
|---|---|---|
| Android에서 Firebase AI Logic으로 Nano 4 실행 | ONLY_ON_DEVICE 어댑터·순서/동의/출처 제어 | S25+에서 `nano-v4-fast`와 클라우드 결합 흐름 확인(11/30, 임시 계측). 영상 촬영·영어 품질·취소·App Check |
| 온디바이스·클라우드 활용 | 개인 대화 로컬, 추상 서사 ONLY_IN_CLOUD | 클라우드 장면 실측 기록 확보. 실제 Nano와 결합한 흐름은 미검증 |
| App Check | debug/release 제공자 분리·opt-in 토큰 검사 | 디버그 토큰 교환 기록 확보. 운영 Play Integrity·AI Logic 서버 적용 미검증 |
| 공개 GitHub/GitLab·오픈소스 라이선스 | 로컬 소스·재현 안내·Apache 2.0 LICENSE | 외부 구성요소 조건 검토·공개 승인·실제 접근 |
| 영어 앱·제출 자료 | 언어 전환·MIRA 영문 초안 | 실제 답변·설명·시험 안내 최종 검토 |
| 공개 YouTube·3분 이하·영어/자막 | 2분 50초 대본·샷 목록 | 실제 장면 촬영·권리 검토·업로드·URL |
| 기존 작업·기간 중 변경 고지 | 영문 고지 초안·기록 목록 | 출처·기존 코드·기간 내 작업을 사용자 검토 |

한 플랫폼으로 참가할 수 있습니다. Codex 사용은 허용됩니다. 멀티플랫폼·Google IDE·Firebase Agent Skills·다른 Firebase 제품은 권장 항목이며, 이들을 모두 구현하는 작업을 핵심 기능보다 앞세우지 않습니다. 호스팅 URL은 권장되지만 소스의 재현 안내와 작동 가능한 시험 접근 조건은 준비해야 합니다.

FAQ가 기능별 ONLY_ON_DEVICE·ONLY_IN_CLOUD 구성을 허용하므로 개인 대화의 자동 cloud fallback은 추가하지 않습니다. 다만 앱 AI 추론 전체가 Firebase AI Logic을 거쳐야 한다는 조건이 있습니다. Android STT/TTS·얼굴 탐지, ML Kit OCR·이미지 라벨링, OpenCV 얼굴 검출·인식 모델은 Firebase AI Logic을 거치지 않습니다. 11월 28일 확인한 공식 FAQ의 외부 SDK 허용 답변에는 이 모델 경로에 대한 예외가 명시돼 있지 않습니다. PDF 렌더링·해시·휴지통·공유 인텐트는 모델 호출 없이 수행합니다. 핵심 시연에서 제외하는 것만으로 참가 적격을 보장하지 않으며, 주최측 해석을 확인하고 필요하면 제출 구성을 조정해야 합니다.

공식 규정은 제출에 App Check 디버그 토큰을 허용합니다. 심사 환경의 인증 접근과 서버 강제 적용을 확인합니다. Play Integrity는 운영 배포 검증 항목으로 별도 추적합니다. [공식 규정](https://firebasehybridaihackathon.devpost.com/rules)

### 보조 추론과 제출 APK 범위

| 경로 | 현재 호출 | 해당 경로를 제외할 때 남길 수 있는 동작 |
| --- | --- | --- |
| 음성 대화와 음성 진단 | Android SpeechRecognizer·TextToSpeech | 텍스트 대화와 모델 상태 조회 |
| 사진·생성 초상화 | Android FaceDetector, OpenCV YuNet·SFace | 수동 사진 자르기, 기존 초상화 표시, 파일 해시 기반 중복 그룹 |
| 추억 퀴즈 사진 분류 | ML Kit 이미지 라벨링 | 사용자가 직접 선택한 사진과 위치·날짜 메타데이터 |
| 문서·캡처·설정 스크린샷 | ML Kit OCR | PDF 렌더링, 지원 형식의 텍스트 읽기, 수동 가림 및 공유 |

주최측에 이 네 경로의 허용 범위를 한 번에 확인합니다. 허용하지 않는 경로가 있으면 제출 구성에서 해당 진입점과 호출 어댑터를 함께 제거하고, 제외 대상으로 정해진 모델 파일과 네이티브 의존성이 APK에 들어가지 않는지 확인합니다. 현재 영어·ABI 빌드 옵션은 이 경로를 제외하지 않습니다. 제외한 빌드에서도 텍스트 Nano 대화와 Firebase AI Logic 클라우드 계획·복구를 별도로 검증합니다.

전체 제출 범위를 포괄하는 주최측 답변을 받으면 `verification-summary.json`에 `auxiliary_inference_rules` 객체의 `organizer_confirmation_received`와 `covers_submitted_build`를 boolean으로 기록하고, 공개 가능한 답변 식별자를 `evidence_reference`에 적습니다. 로컬 점검은 기록이 갖춰지면 수동 대조를 의미하는 `REVIEW`를 표시합니다.

## 문서와 데이터 입력

- [개발 우선순위](DEVELOPMENT_ROADMAP.md)
- [영문 제출 설명](SUBMISSION_EN.md) · [영문 설치/시험](TESTING_EN.md)
- [영문 2분 50초 시연 대본](DEMO_SCRIPT_EN.md)
- [실제 증거 체크리스트](CONTEST_EVIDENCE.md)
- [기존 작업·기간 중 변경 고지](BUILD_PERIOD_DISCLOSURE_EN.md)
- [미정 제출 정보 JSON](submission-manifest.json)
- [Firebase/S25+ 연결](FIREBASE_SETUP_KO.md) · [라이선스 상태](LICENSING_STATUS.md)

submission-manifest.json에는 실제 공개 저장소·영상 URL, 영상 길이(전체 길이를 초 단위 정수로 올림), 선택 시험 빌드 URL을 넣습니다. 아직 없는 값은 null입니다. 심사 영상은 180초 이내로 완성합니다. URL이나 reviewed=true를 채웠다는 이유만으로 공개 접근·영상 내용·실제 추론·적격이 입증되지는 않습니다.

## 로컬 점검

```powershell
./dev.ps1 readiness
./check-submission.ps1 -AsJson
./check-submission.ps1 -Strict # 미완료면 exit 2; 정상 검사 실행과 제출 완성은 별개
./test-submission-readiness.ps1
./dev.ps1 verify
```

검사는 파일·기존 기록만 읽고 네트워크·모델·게시를 호출하지 않습니다. 설정 원문·키·토큰·입력 URL을 출력하지 않습니다. FORMAT_ONLY는 형식만, DRAFT는 초안, REVIEW는 수동 증거 검토 필요를 뜻합니다. required=false인 시험 빌드 URL·보조 음성 기록은 권장 항목으로 별도 집계합니다. `speech_rules`는 Android 음성·얼굴 탐지와 ML Kit·OpenCV를 포함한 보조 추론 경로의 미확정 상태를 표시합니다.

실제 추론 플래그는 [검증 요약](verification-summary.json)에서 읽습니다. App Check는 app_check_runtime을 우선하고 이전 implementation_review.appcheck는 호환용으로만 사용합니다. 실제 토큰 교환과 서버 적용은 각각 boolean으로 기록하며 미확정 값은 false를 유지합니다. 성공 주장은 수동 검토 대상으로 표시하고 적격 확정으로 승격하지 않습니다.

## 일정과 운영

- 마감 **2026-12-01 07:00 KST**. 마감 뒤 push한 변경은 원칙적으로 평가되지 않으므로 제출 버전을 고정합니다.
- Quota 신청 **11월 19일 03:00 KST**, 최종 **11월 26일 03:00 KST**. [양식](https://forms.gle/uPcDhaYW3iVo2AYw5). 발급 후 4일·승인 재량·할당 밖 비용 책임을 확인하고 신청/결제/유료 사용은 승인 후 진행합니다.
- 핵심 프로젝트는 임시 Quota 계정 만료와 구분해 심사 종료인 **12월 17일 07:00 KST**까지 필요한 접근을 유지합니다.
- 공개 저장소·영상·폼·시험 안내에 실제 대화·App Check secret·서비스 계정 키·라이브 클라우드 비밀을 넣지 않습니다. token을 포함한 Logcat을 그대로 공개하지 않습니다.
- 규정에 위협·혐오·권리 침해 콘텐츠 제한이 있습니다. MIRA 공포 테마의 적격을 자동 보장하지 않고, 허구의 표현·일시 연출·복구·사용자 제어를 명확히 합니다.
- 라이선스 선택·실제 API 호출·게시·외부 문의 전송은 이 문서를 작성했다고 승인된 것이 아닙니다.

## 다음 실제 작업

1. 심사에 사용될 Firebase 프로젝트와 Android 앱 등록을 확정하고, 해당 설정 파일을 비공개 경로에 준비합니다. 현재 파일은 형식과 앱 ID를 확인했습니다.
2. S25+에서 SDK 모델 이름과 실제 `ON_DEVICE` 응답을 확인합니다. Nano 4가 확인되지 않으면 공식 FAQ에 명시된 기기로 재검사합니다.
3. 최종 빌드에서 실제 Nano와 클라우드 장면이 결합된 흐름을 확인합니다. 운영 앱의 서명·Play 배포 설정과 Play Integrity 등록을 맞추고 AI Logic 서버 강제 적용을 별도로 확인합니다. 요청 검증이 필요하면 승인 후 인증 앱 요청의 허용과 미인증 요청의 거부를 기록합니다.
4. 실제 근거로 영문 자료·공개 라이선스·기간 중 변경 내역을 완성합니다.
5. 사용자가 승인한 자료만 게시하고, 영어·영상 길이·공개 접근을 직접 확인합니다.

권장 주최측 질문(초안, 전송하지 않음): “Does the Firebase AI Logic requirement cover auxiliary Android on-device speech recognition and TTS, Android face detection, ML Kit OCR and image labeling, and bundled OpenCV face detection/recognition models? If so, is removing these inference paths from the submitted build sufficient?”
