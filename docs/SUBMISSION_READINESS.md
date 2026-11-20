# MIRA — 대회 제출 준비

**2026-11-15 확인. 현재는 준비 단계이며 참가 적격·제출 완료 판정이 아닙니다.** 공식 [안내](https://firebasehybridaihackathon.devpost.com/), [규정](https://firebasehybridaihackathon.devpost.com/rules), [FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs)를 기준으로 합니다.

별도 요청한 [3단계 공포 효과](STAGE3_HORROR_EFFECTS.md)는 로컬 연출과 선택적 Android 알림입니다. 알림은 고정 문구이며 Gemini 추론 증거가 아닙니다. 핵심 제출 우선순위인 실제 Firebase/App Check·S25+ Nano·클라우드 통합 증거는 여전히 필요합니다.

## 필수 요건과 현재 상태

| 필수 항목 | 준비된 내용 | 남은 근거 |
|---|---|---|
| Android에서 Firebase AI Logic으로 Nano 4 실행 | ONLY_ON_DEVICE 어댑터·순서/동의/출처 제어 | S25+ 실제 모델 버전·추론·영어 품질·취소 |
| 온디바이스·클라우드 활용 | 개인 대화 로컬, 추상 서사 ONLY_IN_CLOUD | 실제 클라우드 제안과 전체 복구 장면 |
| App Check | debug/release 제공자 분리·opt-in 토큰 검사 | 해당 설치의 토큰 교환과 AI Logic 서버 적용을 별도로 확인 |
| 공개 GitHub/GitLab·오픈소스 라이선스 | 로컬 소스·재현 안내 | 라이선스/권리자 결정·공개 승인·실제 접근 |
| 영어 앱·제출 자료 | 언어 전환·MIRA 영문 초안 | 실제 답변·설명·시험 안내 최종 검토 |
| 공개 YouTube·3분 이하·영어/자막 | 2분 50초 대본·샷 목록 | 실제 장면 촬영·권리 검토·업로드·URL |
| 기존 작업·기간 중 변경 고지 | 영문 고지 초안·기록 목록 | 출처·기존 코드·기간 내 작업을 사용자 검토 |

한 플랫폼으로 참가할 수 있습니다. Codex 사용은 허용됩니다. 멀티플랫폼·Google IDE·Firebase Agent Skills·다른 Firebase 제품은 권장 항목이며, 이들을 모두 구현하는 작업을 핵심 기능보다 앞세우지 않습니다. 호스팅 URL은 권장되지만 소스의 재현 안내와 작동 가능한 시험 접근 조건은 준비해야 합니다.

FAQ가 기능별 ONLY_ON_DEVICE·ONLY_IN_CLOUD 구성을 허용하므로 개인 대화의 자동 cloud fallback은 추가하지 않습니다. 다만 앱 AI 추론 전체가 Firebase AI Logic을 거쳐야 한다는 조건이 있습니다. 기존 Android STT/TTS 보조 기능이 예외인지는 확인되지 않았습니다. 핵심 시연에서 제외하는 것만으로 참가 적격을 보장하지 않으며, 주최측 해석을 확인하고 필요하면 제출 구성을 조정해야 합니다.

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

검사는 파일·기존 기록만 읽고 네트워크·모델·게시를 호출하지 않습니다. 설정 원문·키·토큰·입력 URL을 출력하지 않습니다. FORMAT_ONLY는 형식만, DRAFT는 초안, REVIEW는 수동 증거 검토 필요를 뜻합니다. required=false인 시험 빌드 URL·보조 음성 기록은 권장 항목으로 별도 집계합니다. 허용 여부 미확정인 speech_rules는 계속 조치 대상으로 남습니다.

실제 추론 플래그는 [검증 요약](verification-summary.json)에서 읽습니다. App Check는 app_check_runtime을 우선하고 이전 implementation_review.appcheck는 호환용으로만 사용합니다. 실제 토큰 교환과 서버 적용은 각각 boolean으로 기록하며 미확정 값은 false를 유지합니다. 성공 주장은 수동 검토 대상으로 표시하고 적격 확정으로 승격하지 않습니다.

## 일정과 운영

- 마감 **2026-12-01 07:00 KST**. 마감 뒤 push한 변경은 원칙적으로 평가되지 않으므로 제출 버전을 고정합니다.
- Quota 신청 **11월 19일 03:00 KST**, 최종 **11월 26일 03:00 KST**. [양식](https://forms.gle/uPcDhaYW3iVo2AYw5). 발급 후 4일·승인 재량·할당 밖 비용 책임을 확인하고 신청/결제/유료 사용은 승인 후 진행합니다.
- 핵심 프로젝트는 임시 Quota 계정 만료와 구분해 심사 종료인 **12월 17일 07:00 KST**까지 필요한 접근을 유지합니다.
- 공개 저장소·영상·폼·시험 안내에 실제 대화·App Check secret·서비스 계정 키·라이브 클라우드 비밀을 넣지 않습니다. token을 포함한 Logcat을 그대로 공개하지 않습니다.
- 규정에 위협·혐오·권리 침해 콘텐츠 제한이 있습니다. MIRA 공포 테마의 적격을 자동 보장하지 않고, 허구의 표현·일시 연출·복구·사용자 제어를 명확히 합니다.
- 라이선스 선택·실제 API 호출·게시·외부 문의 전송은 이 문서를 작성했다고 승인된 것이 아닙니다.

## 다음 실제 작업

1. 사용자가 프로젝트 MIRA와 Android 앱 com.aislebyte.mira를 등록하고 실제 설정 파일을 비공개 경로에 준비합니다.
2. S25+ 연결 후 App Check 토큰 교환과 Nano 모델 버전·실제 응답을 구분해 확인합니다.
3. 별도 승인한 추상 서사를 1회 실행해 검증·후속 반응·일시 연출·복구를 기록합니다.
4. 실제 근거로 영문 자료·공개 라이선스·기간 중 변경 내역을 완성합니다.
5. 사용자가 승인한 자료만 게시하고, 영어·영상 길이·공개 접근을 직접 확인합니다.

권장 주최측 질문(초안, 전송하지 않음): “Does the requirement that all AI inference use Firebase AI Logic also cover optional Android on-device SpeechRecognizer and TextToSpeech services? If so, should those integrations be removed from the submitted build or routed through Firebase AI Logic?”
