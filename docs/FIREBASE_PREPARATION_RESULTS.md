# Firebase·App Check 로컬 준비 결과 — 2026-11-15

## 준비한 내용

- `firebase-setup.ps1`: 비용 없는 로컬 상태 점검, 실제 설정 파일 가져오기, 기존 debug 서명 지문 확인. 원문·API 키를 출력하지 않고 패키지·선택 프로젝트·앱 ID/번호를 검증하며 기존 다른 설정을 보존합니다.
- `test-firebase-setup.ps1`: 합성 파일로 잘못된 JSON·패키지 대소문자·프로젝트·앱 번호·키 형식·중복 앱·Git 보호 누락·덮어쓰기·엄격 모드를 검사합니다.
- `dev.ps1 firebase/signatures`: 도구 연결. `test/verify`에는 기존 제출 점검과 새 설정 도구 회귀를 함께 연결했습니다.
- `FirebaseAppCheckConnectionTest`: 명시적인 `verifyAppCheck=true`가 있을 때만 토큰 교환. Gemini 호출과 토큰 출력은 하지 않습니다. **현재는 컴파일만 확인했고 실행하지 않았습니다.**
- 설정 파일·변형별 설정·Firebase debug 로그의 Git 제외 보강. 비공개 파일을 받을 `docs/private/` 폴더 준비.
- [사용자 설정 안내](FIREBASE_SETUP_KO.md)와 [실제 debug 지문](FIREBASE_SIGNING_CERTIFICATES.md).

## 수행한 검증

| 항목 | 실제 결과 |
|---|---|
| Firebase 설정 도구 회귀 | 14개 통과·실패 0, 합성 파일·네트워크 사용 없음 |
| 기존 제출 점검 도구 | 12개 통과·실패 0 |
| 개발 명령 통합 | `dev.ps1 test` 성공. 도구 26개 실제 실행, core·앱 JUnit은 기존 통과 결과 재사용 |
| Android 검증 | debug·unsigned release·계측 APK, debug/release JUnit·core·Lint 작업 성공. 158개 중 10개 실행·148개 최신 |
| JUnit 결과 | core 98개·앱 debug/release 각각 99개 통과 결과 재사용. 새 JVM 시험을 추가하거나 다시 실행한 것으로 표시하지 않음 |
| Lint | debug/release 각각 오류 0·기존 경고 8 |
| 서명 확인 | 실제 Gradle signingReport로 debug SHA-1·SHA-256 추출. release는 unsigned |
| 현재 설정 점검 | `MISSING`: 실제 google-services.json 없음. 가짜 설정은 넣지 않음 |
| 기본 빌드 | 생성된 BuildConfig에서 서사·이미지 클라우드 플래그 false 확인 |
| USB 기기 | 확인 당시 연결 기기 없음. 사용자 보유 S25+는 아직 연결·실행하지 않음 |

[도구 시험 로그](firebase-setup-tool-tests.log) · [개발 명령 로그](firebase-preparation-dev-test.log) · [빌드 로그](firebase-preparation-build.log) · [지문 JSON](firebase-debug-signatures.json) · [집계 JSON](firebase-preparation-results.json).

이번에는 에뮬레이터·실휴대폰 계측을 실행하지 않았습니다. 앞선 전체 68개 중 67개 통과·1개 skip은 [이전 수정 검증](FIVE_REVIEW_FIXES.md)의 이력입니다. 새 App Check 검사가 포함된 전체 69개 시험을 실행한 것으로 주장하지 않습니다. 앱·core 본문과 기존 debug APK는 유지됐으며 새 Android 소스는 opt-in 계측 검사 한 파일입니다.

## 남은 외부 작업

브라우저 연결이 허용되지 않아 Firebase 콘솔에서 프로젝트를 생성하지 못했습니다. 사용자는 새 프로젝트가 필요하다고 확인했습니다. 프로젝트 생성·Android 앱 등록·API 준비·실제 파일 다운로드·App Check debug secret 등록이 남아 있습니다.

현재 공식 문서에 Galaxy S25+가 Gemini Nano 4 대상 기기로 포함돼 있음을 확인했습니다. 실제 OS·RAM·AICore 가용성과 모델 버전은 단말에서 확인해야 합니다. [지원 기기](https://developers.google.com/ml-kit/genai#prompt-device)

실제 App Check 토큰 교환·서버 적용·온디바이스/클라우드 Gemini 추론은 모두 미검증입니다. 결제 연결·유료 모델 호출·게시·배포·push는 수행하지 않았습니다. 이미지 생성은 결제 승인이 필요하므로 기본 비활성 상태를 유지했습니다.
