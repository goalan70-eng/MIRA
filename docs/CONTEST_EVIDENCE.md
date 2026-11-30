# MIRA — 실제 증거 체크리스트

Firebase 클라우드 장면 생성과 에뮬레이터 디버그 App Check 토큰 교환 기록을 확보했습니다. 2026-11-30 Galaxy S25+ 계측에서 런타임 모델 `nano-v4-fast`의 기기 내 추론을 확인했고, 장면 재생 판단은 수정 후 통과했습니다. 같은 휴대폰에서 Nano와 클라우드 결합 흐름을 임시 계측으로 확인했으나 App Check 토큰 교환은 거절됐습니다. Play Integrity, 서버 강제 적용, 커밋한 최종 제출 빌드의 손 조작 시연은 미검증입니다.

## 기록 원칙

- 소스·컴파일·스크립트/모의 제공자·Android 음성 엔진·실제 Gemini를 구분합니다.
- 프로젝트 코드와 SDK 버전·빌드 해시·대상 기기·시험 날짜를 기록합니다. 공개 자료에는 기기 serial·키·토큰·개인 대화 원문을 넣지 않습니다.
- 모델 버전은 실제 지원되는 runtime/SDK 근거로 확인합니다. PREVIEW 설정·ON_DEVICE 표시·AICore 앱 버전만으로 Nano 4를 확정하지 않습니다.
- raw Logcat은 debug secret을 포함할 수 있습니다. 공개에는 필요한 상태·시간·검증 결과만 사용합니다.
- 성공 플래그는 시험 뒤에만 갱신하며 실패·미실행·취소를 지우지 않습니다.

## 다음 시험 기록표

| ID | 실행할 확인 | 보관할 안전한 근거 | 현재 |
|---|---|---|---|
| F01 | 실제 Android 설정과 프로젝트 일치 | 키를 제외한 로컬 검사 결과, 앱 초기화 | 대기 |
| A01 | 설치별 App Check 토큰 교환 | opt-in 검사 성공 boolean·소요 시간, 토큰 원문 제외 | 디버그 교환 기록 확보. 운영 Play Integrity 대기 |
| A02 | AI Logic의 서버 App Check 적용 | 콘솔 제품/정책 상태와 확인 일시; secret 없는 화면 | 대기 |
| N01 | 실제 Nano 4·Firebase AI Logic | 모델 버전 확인 방법·결과, 빌드/SDK·실제 ON_DEVICE 성공 | [S25+ 기록](LOCAL_MODEL_DEVICE_VERIFICATION.md): `nano-v4-fast`, ON_DEVICE, 장면 판단(수정 후) 확인 |
| N02 | 영어 응답과 출처 있는 기억 회상 | 공개 합성 진술에 대한 판정·지연; 공개 영상용 장면 별도 검토 | 대기 |
| N03 | 중간 동의/단계 변경과 취소 | 오래된 응답 거부·중복 없음·민감 대화 cloud fallback 없음 | 대기 |
| C01 | 승인된 실제 클라우드 서사 | stage/emotion/intensity/sequence 계약, structured proposal 판정·소요 시간 | [에뮬레이터 실측](CLOUD_DIRECTOR_LIVE_CHECK.md) |
| I01 | 질투 장면 전체 | 정상 답변·로컬 검증·로컬 반응·표정/Unicode/정지·정상 복구·계속 대화 | [S25+ 임시 계측](LOCAL_MODEL_DEVICE_VERIFICATION.md)에서 결합 흐름·복구 확인. 손 조작 촬영 대기 |
| I02 | 접근성·중간 철회 | 즉시 복구·퇴장·감소된 모션·기억 삭제 가능 | 플랫폼 시험 이력만 있음 |
| S01 | 게시한 소스·라이선스 | 실제 공개 URL, 소스/자산/실행 안내, 라이선스 검토 | 대기 |
| V01 | 실제 시연 영상 | 공개 YouTube·실측 전체 길이 180초 이하·영어/자막·권리 검토 | 대기 |

App Check 토큰 교환은 AI Logic 서버 정책을 증명하지 않으며, 실제 클라우드 제안은 Nano 4 실행을 증명하지 않습니다. 각 항목을 따로 확인합니다. 단일 서버 요청의 무토큰 거부 시험이 필요하면 범위·프로젝트를 먼저 정하고 검증하며, 이를 위해 기존 보호를 해제하지 않습니다.

## 로컬 준비로 이미 확인된 범위

최근 에뮬레이터 기능별 결과와 실패 후 재검사 범위는 [11월 28일 검증 기록](FEATURE_VERIFICATION_2026-11-28.md)에 있습니다. 한국어 음성은 합성 PCM을 설치된 Android 음성 엔진으로 처리한 기록입니다.

## 메타데이터와 공개 확인

submission-manifest.json은 실제 저장소·영상 URL과 길이를 담는 입력 파일입니다. 점검 도구는 URL에 접속하지 않으므로 FORMAT_ONLY 결과 뒤에도 로그아웃 상태에서 공개 접근·영상 길이·내용을 직접 확인해야 합니다. 가짜 URL이나 다른 Firebase 프로젝트의 성공 기록을 재사용하지 않습니다.

App Check는 verification-summary.json의 app_check_runtime에 real_token_exchange_verified, server_enforcement_verified와 증거 보고서를 기록합니다. 기존 boolean 플래그를 true로 쓰는 것만으로 적격이나 전체 성공을 선언하지 않습니다.

[Firebase 연결 안내](FIREBASE_SETUP_KO.md) · [영문 시험 안내](TESTING_EN.md) · [제출 준비](SUBMISSION_READINESS.md).
