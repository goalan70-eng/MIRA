# 추가 기능 재검증 — 2026-11-14

현재 소스에서 단위 테스트·debug/release 빌드·계측 컴파일·Lint를 `--offline --rerun-tasks`로 다시 실행했습니다. 기존 성공 기록을 재사용하지 않고 Gradle 작업 158개를 모두 실행해 통과했습니다. 이어서 전용 API36 AVD에서 네트워크를 차단하고 전체 계측을 실행했습니다.

## 실제 결과

| 검사 | 결과 |
|---|---|
| core JUnit | 95/95 통과 |
| app debug JUnit | 88/88 통과 |
| app release JUnit | 같은 88/88 재검증 통과 |
| 서로 다른 단위 / 중복 포함 실행 | 183개 / 271회 |
| 제출 점검 도구 회귀 | 12/12 통과, 정상 종료 코드 0 |
| 전체 Android 계측 | XML 기준 50개 중 49개 통과, 실패·오류 0, 설치 관리 1개 의도적 건너뜀 |
| 빌드 | debug·unsigned release·계측 APK 통과 |
| Lint | debug 오류 0/경고 17, release 오류 0/경고 8 |
| 개발 진입 명령 | `dev.ps1 readiness`, `dev.ps1 verify` 실제 실행 통과. verify는 도구 12개 검사 후 기존 Android 검사로 이어짐 |
| 영문 자료·안내 | 로컬 문서 링크 유효. 자료는 미완료 항목을 표시한 초안이며 실제 제출 성공을 뜻하지 않음 |

계측은 채팅·세 단계·명시적 데모·기억/저장/동의·암호화 DB·아바타·스타일·모션 감소·사용정보 접근/철회·음성·복구를 포함합니다. 기본 Android 음성 서비스는 실제 엔진이며 대화 생성은 명시적 스크립트 또는 모의 경계입니다. 실제 Gemini 모델이나 클라우드 서사는 호출하지 않았습니다.

`KoreanSpeechModelSetupTest`는 이미 설치된 모델을 다시 다운로드하지 않도록 `installKoreanSpeech=true`를 지정하지 않아 건너뛰었습니다. 이 관리 작업의 설치 성공 증거는 기존 한국어 보고서에 보존돼 있습니다. 콘솔의 `Finished 51 tests` 표시는 XML의 50개 고유 testcase·1개 skip과 다르므로 최종 수치는 XML과 runner의 `numtests=50`에 근거합니다.

## 실제 음성·안전 동작

비행기 모드 on, Wi-Fi/mobile data off, 활성 기본 네트워크 없음 상태에서 실행했습니다. 한국어/영어 TTS의 실제 합성·시작·종료, 한국어 합성 PCM의 실제 온디바이스 STT 문장 일치, 자동/수동 읽기·변하는 입 상태·종료·Activity background에서 중단·resume 후 자동 재생 없음·삭제 시 즉시 중단을 다시 확인했습니다. UI의 모션 감소/정지 시 입 닫힘 픽셀 검사와 원문 보존도 전체 suite에 포함됩니다.

사람의 마이크 발화·청취 품질·실휴대폰 성능은 이 시험의 범위가 아닙니다. 테스트용 임시 마이크 권한은 대상 앱 uninstall과 함께 제거됐습니다. 시험 후 무선 설정을 이전 값으로 복구했습니다. 유료 모델 호출·외부 메시지·push·배포는 하지 않았습니다.

## 발견해 수정한 점검 도구 문제

1. 엄격한 PowerShell 설정에서 보고서·중첩 필드가 없으면 `PropertyNotFoundException`으로 중단됐습니다. JSON 필드를 안전하게 조회해 `MISSING`/`INVALID`/`UNVERIFIED`를 반환하도록 수정했습니다.
2. PowerShell 기본 문자열 비교 때문에 대소문자가 다른 앱 식별자도 일치로 판단했습니다. 정확한 대소문자 비교를 적용했습니다.
3. 일반 점검 실행이 앞서 실행한 네이티브 프로세스의 종료 코드를 물려받을 수 있었습니다. 일반 종료 0, 미완료 `-Strict` 종료 2를 명시했고 회귀 검사 자체도 성공 0/실패 1을 반환합니다.

수정 전 11개 검사 중 4개 실패와 별도 종료 코드 재현을 보존했습니다. 수정 후 12개 모두 통과했습니다. 잘못된 JSON·잘못된 앱 식별자·합성 비밀값 미노출·증거 플래그 형식·수동 검토 상태·종료 코드를 검사하며, `test-submission-readiness.ps1`로 재실행할 수 있습니다. `dev.ps1 test/verify`에도 연결했습니다.

앱·Android 테스트·core 소스는 변경하지 않았습니다. 수정 파일은 점검 도구·개발 명령·그 회귀 검사와 관련 문서입니다.

## 근거와 미완료

- 빌드: `feature-verification-build.log`
- 기기 실행: `feature-verification-device.log`, `feature-verification-instrumentation.xml`
- 점검 도구: `feature-readiness-red.json`, `feature-readiness-exit-red.json`, `feature-readiness-green.json`
- 종합 수치·실제 음성 상태: `feature-verification-results.json`, `feature-verification-platform-evidence.log`
- 실제 개발 명령: `feature-verification-dev-command.log`

Firebase 설정 파일, 실제 Firebase/Gemini Nano·클라우드 추론, App Check 토큰/서버 적용, 사람의 마이크, 공개 라이선스·저장소·영상, 대회 보조 음성 허용 확인은 남아 있습니다. 이번 검증 성공은 이 항목들의 완료 또는 참가 적격 판정을 대신하지 않습니다.
