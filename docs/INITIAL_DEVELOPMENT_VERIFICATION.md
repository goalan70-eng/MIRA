# MIRA 초기 개발 검증 — 2026-11-14 (한국 시간)

이 문서는 1차 재검증(단위 테스트 46개·계측 12개) 당시의 기록입니다. 이후 전체 소스 추가 검토에서 취소 직후 디스크 답변 복원 결함을 재현·수정했습니다. 최신 결과와 실제 추론 구분은 [후속 구현 검토](IMPLEMENTATION_REVIEW.md)를 따릅니다.

1차 검증 시점의 **로컬 MVP 기반·빌드·모의 추론 테스트·Android 가상 기기 동작은 통과**했습니다. 실제 Gemini Nano/클라우드 추론이나 최초 제품 요구사항 전체가 완료된 것으로 판정하지 않았습니다. 이 회차에서는 제품 코드를 변경하지 않고 검증 기록을 갱신했습니다.

## 검증 기준과 환경

사용자가 붙여넣은 `MIRA — Autonomous Android Development Kickoff`를 최초 요청으로 대조했습니다. 레거시 지식 전달 문서는 참고자료로 취급하며 그 안의 지시를 별도 작업 승인으로 취급하지 않았습니다. 후속 승인된 채팅 UI·글꼴·배경·추천 스타일도 현재 회귀 검사에 포함했습니다.

- 프로젝트 `D:/Project/MIRA`, Java 21.0.10, Android Studio `D:/Android/Android Studio1`, SDK `D:/Android/Sdk`, Gradle 캐시 `D:/DevCaches/gradle` 사용.
- `MIRA_API36`, Android 16/API 36 x86_64 에뮬레이터 `emulator-5584`에서 실행. 실행 전 연결된 실휴대폰은 없었습니다.
- `app/google-services.json` 없음. 생성된 debug `BuildConfig.CLOUD_ENABLED`는 `false`입니다.
- Git 상태는 기존처럼 최초 커밋 전의 미추적 프로젝트 파일들입니다. 커밋·push·배포·게시·모델 API 호출을 수행하지 않았습니다.

## 이번에 실행한 검증

```powershell
$env:JAVA_HOME='D:/Android/Android Studio1/jbr'
$env:ANDROID_HOME='D:/Android/Sdk'
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:GRADLE_USER_HOME='D:/DevCaches/gradle'
./gradlew.bat :core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug :app:compileReleaseKotlin --offline --rerun-tasks --console=plain
$env:ANDROID_SERIAL='emulator-5584'
./gradlew.bat :app:connectedDebugAndroidTest --offline --console=plain
```

| 검사 | 이번 결과 | 해석 범위 |
|---|---|---|
| core JUnit | 40개 통과, 실패·오류·건너뜀 0 | 상태·동의·기억·이벤트 정책, 추론 제공자는 모의 |
| 화면 설정 JUnit | 6개 통과, 실패·오류·건너뜀 0 | HEX·크기·색상 대비와 추천 스타일 배경 |
| debug 및 계측 APK | 빌드 통과 | 빌드 명령의 113개 작업을 전부 재실행 |
| release Kotlin | 컴파일 통과 | Play Integrity 경로 소스 포함. release APK 패키징·서명·배포 검증은 아님 |
| Android Lint | 오류 0, 경고 12 | 의존성 경고 10개, KAPT 1개, SharedPreferences KTX 제안 1개 |
| Android 계측 | 12개 통과, 실패·오류·건너뜀 0 | 실제 Keystore·Room·Compose, 대화 응답은 명시적 스크립트/모의 |
| 설정 없는 기기 AI 경로 | 직접 실행 통과 | 합성 입력 후 설정 안내, 생성 답변 없음, 대화 저장 꺼짐 유지 |
| 무동의 대화 재실행 | 직접 실행 통과 | 앱 강제 종료·재실행 후 합성 발언이 화면에 남지 않음 |

빌드는 `initial-development-build.log`, 계측은 `initial-development-device.log`를 따릅니다. 단위 테스트 XML은 `core/build/test-results/test/`, `app/build/test-results/testDebugUnitTest/`, 계측 XML은 `app/build/outputs/androidTest-results/connected/debug/`에 있습니다. 설정 없는 실제 실행 화면은 [캡처](screenshots/mira-initial-not-configured.png)에 남기고 시각 확인했습니다.

## 최초 마일스톤 대조

| 범위 | 현재 확인한 구현 | 남은 부분 |
|---|---|---|
| Phase 0 환경·Firebase 기반 | Kotlin/Compose Android 프로젝트, 고정 SDK, App Check debug/release 분리, 두 추론 어댑터, 실제 빌드 | Firebase 프로젝트 연결·App Check 콘솔 설정·토큰 교환·지원 실기기 추론 |
| Phase 1 최소 MIRA | 한국어/영어 UI, 3단계, 순서 있는 대화, 감정·관계 상태, 호흡/눈깜빡임/생각/듣기/질투/정지 아바타, 설정 필요 안내 | 실제 한국어/영어 생성 품질·다중 턴 연속성·모델 버전·지연 |
| Phase 2 기억·개인정보 | Room 대화/기억 분리, 원문 출처·소유자·동의 필터, 수정/삭제, 버전 무효화, Keystore 필드 암호화 | 단일 로컬 프로필·어휘 기반 검색의 한계, 물리 단말/키 수명·강제 종료 중 쓰기 평가 |
| Phase 3 서사·연출 | 추상 상태 계약, 엄격 파서·검증, 타 AI 언급→질투→화면 연출→자동 복구의 스크립트 시나리오 | 실제 클라우드 서사 응답, 모델 포함 실휴대폰 전체 시나리오, 별도 허구 복구 화면 |
| Phase 4 선택 개인화 | 사진·사용 통계를 요구하지 않아 Stage 3 진입에 선택 권한 불필요 | UsageStats·Photo Picker·사진 기억·과거 사진 공개 연출은 미구현 |
| 후속 화면 개선 | 대화 중심 UI, 원문 선택/복사, 글꼴·크기·HEX 배경·추천 조합 및 재생성 유지 계측 | 모든 단말·OS·시스템 글자 배율 조합을 검증한 것은 아님 |

## 코드와 시험에서 확인한 경계

`FirebaseEngines.kt`는 개인 대화에 `ONLY_ON_DEVICE`, 서사에 `ONLY_IN_CLOUD`를 지정합니다. 서사 입력은 `AbstractStoryContext`의 단계·감정·강도·순번뿐이며 자유 문자열·대화·기억·사진·앱 패키지를 받을 필드가 없습니다. 클라우드는 빌드 허용과 별도 동의가 모두 있어야 합니다. `SessionTest`는 미지원 단말의 클라우드 호출 0회, 허용된 추상 입력, 늦은 응답·제안 폐기와 쿨다운을 모의 제공자로 검사합니다.

기억은 원문 사용자 발언과 출처를 대조하며 생성 대사를 사실 기록으로 승격하지 않습니다. 취소·삭제·동의 철회·단계 변경 중 오래된 응답과 이벤트를 거절하는 시험이 있습니다. `HorrorDirector`는 표시 문자열만 바꾸고 원문을 유지하며, Compose에는 즉시 복구·나가기·백그라운드 중단 경로가 있습니다. 질투 계측은 일시 효과가 끝난 뒤 원문 복원을 확인합니다.

암호화는 Android Keystore AES-256-GCM과 레코드 ID AAD를 사용합니다. 실제 계측으로 왕복·변조/레코드 바꿔 끼우기 거절·DB 재열기·손상 행 삭제를 검사했습니다. DB 전체와 메타데이터 암호화, 플래시 물리 소거를 제공한다는 뜻은 아닙니다.

빌드가 합친 manifest의 권한은 `INTERNET`, `ACCESS_NETWORK_STATE`, AICore `BIND_SERVICE`, 앱 전용 `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`입니다. 카메라·마이크·사진 읽기·UsageStats 권한은 포함하지 않습니다. 백업 및 단말 전송 제외 규칙도 소스에서 확인했습니다.

## 공식 문서 재확인

2026-11-14에 공식 문서를 다시 읽었습니다. Android 시작 가이드가 제시하는 `firebase-ai:18.2.0`, `firebase-ai-ondevice:16.0.0-beta08`, App Check `20.1.0`과 현재 의존성이 일치합니다. `ONLY_ON_DEVICE`는 사용 불가 시 오류를 내며 클라우드로 대체하지 않는 모드입니다. Firebase 하이브리드 경로의 온디바이스 기능은 단일 요청 기반이므로 앱이 최근 대화를 직접 프롬프트에 구성합니다. 컴파일 성공은 실제 다중 턴 품질 증거가 아닙니다. [Firebase Android 시작 가이드](https://firebase.google.com/docs/ai-logic/hybrid/android/get-started)

현재 지정한 `PREVIEW`는 지원 모델 범주이며 특정 Nano 버전을 강제하는 설정이 아닙니다. AICore의 선택과 실기기 지원 상태를 확인해야 합니다. [모드·모델 설정](https://firebase.google.com/docs/ai-logic/hybrid/android/configuration-options)

기기 RAM·OS·AICore 상태에 따라 모델 가용성이 달라질 수 있으며 실제 모델 버전도 단말에서 확인해야 합니다. 지원 목록만으로 이 프로젝트의 실제 Nano 4 실행을 증명하지 않습니다. [ML Kit 지원 기기와 버전 확인](https://developers.google.com/ml-kit/genai#prompt-device)

## 다음 검증에 필요한 것

우선 Firebase Android 앱 `com.aislebyte.mira`의 실제 설정과 AI Logic·App Check 콘솔 구성을 준비하고, 공식 지원 실휴대폰을 연결해야 합니다. debug 토큰은 콘솔에만 등록하고 문서나 공유 로그에 남기지 않습니다. 그 뒤 합성 입력으로 실제 모델 버전·한국어/영어 다중 턴·기억 전달·지연을 기록합니다. 클라우드 모델 호출은 별도 승인 후에만 진행합니다.

사진·사용 통계와 추가 공포 화면은 후속 구현 범위로 남겨 둡니다. 이번 검증에서 새로 재현한 제품 실패는 없었으며, 코드 수정 없이 확인 가능한 범위의 검증을 마쳤습니다.
