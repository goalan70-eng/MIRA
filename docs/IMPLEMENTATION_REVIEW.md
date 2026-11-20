# MIRA 구현 검토 — 2026-11-14 (한국 시간)

초기 구현 전체를 추가 검토해 **취소된 답변이 재실행 후 복원되는 결함 1개를 재현·수정**했습니다. 수정 후 debug·unsigned release 빌드와 모든 적용 가능한 자동 검증이 통과했습니다. 실제 Gemini Nano 4·클라우드 모델 실행과 App Check 토큰/서버 검증은 완료되지 않았습니다.

## Git와 검토 범위

검토 시작 시 브랜치는 `develop`이고 첫 커밋이 없으며, Git 상태에는 미추적 파일 104개가 있었습니다. 기존 파일을 삭제하거나 일괄 복원하지 않았습니다. 코드·설정·테스트·리소스와 관련 문서를 검토하고, 과거 로그·이미지·Wrapper를 포함한 파일 목록과 해시를 기록했습니다. `implementation-review-file-inventory.json`의 105개에는 Git 상태를 저장한 이번 검토용 파일 1개가 포함됩니다. 두 기존 실행 로그는 공유 읽기로 해시를 얻었으며 작성 프로세스를 중단하지 않았습니다.

변경 전 해시와 비교해 코드/설정 중 수정된 파일은 다음 3개뿐입니다.

- `core/src/main/kotlin/com/aislebyte/core/ChatSession.kt`: 취소 시 디스크 상태 정리.
- `core/src/test/kotlin/com/aislebyte/core/SessionTest.kt`: 회귀 2개 추가.
- `app/src/androidTest/java/com/aislebyte/mira/PrivacyStorageTest.kt`: 실제 암호화 DB 회귀 1개 추가.

승인된 채팅·글꼴·배경·단계·동의 기능과 Firebase 어댑터는 보존했습니다. 그 밖의 변경은 검증 문서와 실행 산출물입니다. 선택 기능 추가·커밋·push·배포·게시·실제 모델 API 호출은 하지 않았습니다.

## 수정한 중대한 결함

대화 저장에 동의한 상태에서 응답의 디스크 저장이 끝났지만 호출 코루틴이 복귀하기 전에 취소되면, 기존 `finishCancelled`는 RAM만 정리했습니다. 재시작한 `ChatSession`은 디스크의 취소된 MIRA 답변을 복원했습니다. 저장소 쓰기의 완료와 호출자의 취소 예외는 함께 발생할 수 있습니다. [공식 withContext의 취소 동작](https://kotlinlang.org/api/kotlinx.coroutines/kotlinx-coroutines-core/kotlinx.coroutines/with-context.html)

수정 전 테스트에서 재시작 후 역할 목록은 기대 `[USER]`와 달리 `[USER, MIRA]`였고, 정리 쓰기 실패 시 요청을 닫는 추가 시험도 실패했습니다. 두 실패를 `implementation-review-cancellation-red.log`에 남겼습니다.

수정은 기존 잠금과 `NonCancellable` 정리 경로 안에서 마지막으로 수락된 상태를 저장소에도 반영하도록 제한했습니다. 정리 쓰기 실패 시 `FAILED` 및 `loaded=false`로 새 요청을 막습니다. 기존 동의·단계 변경이 먼저 완료됐으면 요청 ID가 달라지므로 그 상태를 덮어쓰지 않습니다.

수정 후 core 42개가 통과했고, Android 계측에서도 실제 Room·Keystore로 답변을 디스크에 기록한 후 취소하고 DB를 닫았다 다시 열어 사용자 발언만 남는지 확인했습니다. 취소 타이밍은 시험용 경계에서 제어했고 모델 응답은 합성값입니다. 실제 모델이나 전원 차단 내구성 시험으로 분류하지 않습니다. 저장 장치 자체의 실패·정리 도중 프로세스 사망까지 데이터 정리를 보장한다는 뜻은 아닙니다.

## 구현된 기능

- Kotlin·Compose·ViewModel·StateFlow 기반 한국어/영어 채팅, 사용자 제어 3단계, 기본 감정/관계 상태 및 가벼운 벡터 아바타.
- 명시적 스크립트 데모, 응답 출처 표시, 원문 선택/복사, 여러 줄 입력, 요청 취소와 앱 종료.
- Room 대화/기억 분리, 원문 출처·소유자·동의 검사, 기억 수정/삭제, 버전 기반 지연 응답 무효화.
- Keystore AES-256-GCM 필드 암호화, 백업 제외, 동의 철회 시 기록 삭제. DB 전체/메타데이터 암호화와 물리적 소거는 제공하지 않음.
- 추상 상태만 받는 클라우드 계약, 엄격한 이벤트 파서·검증, 제한된 질투 연출·Unicode 표시 효과·자동/즉시 복구.
- 기존 승인 범위의 글꼴·크기·HEX 배경·추천 스타일과 독립 로컬 저장.

## 실제 실행한 빌드와 테스트

D드라이브 Java 21.0.10·SDK·Gradle 캐시·AVD를 사용했습니다. 실제 명령은 다음과 같습니다.

```powershell
./gradlew.bat :core:test :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --offline --rerun-tasks --console=plain
./gradlew.bat :app:dependencies --configuration releaseRuntimeClasspath --offline --console=plain
# ANDROID_SERIAL=emulator-5584, MIRA_API36, Android 16/API 36 x86_64
./gradlew.bat :app:connectedDebugAndroidTest --offline --console=plain
```

| 검사 | 최종 결과 |
|---|---|
| core JUnit | 42개, 실패·오류·건너뜀 0 |
| app debug JUnit | 6개, 실패·오류·건너뜀 0 |
| app release JUnit | 같은 화면 정책 6개 재검증, 실패·오류·건너뜀 0 |
| Android 계측 | 13개, 실패·오류·건너뜀 0 |
| debug·release·계측 APK | 빌드 성공, 주 빌드 158개 작업 모두 재실행 |
| release 서명 | `app-release-unsigned.apk` 생성. 서명/배포하지 않음 |
| Lint debug | 오류 0, 경고 12 |
| Lint release | 오류 0, 경고 3 |
| App Check 변형 | 컴파일된 debug는 Debug provider, release는 Play Integrity provider. release 의존성에 debug provider 없음 |

서로 다른 단위 테스트는 48개이며, release에서 같은 6개를 더 실행해 JUnit 실행 합계는 54개입니다. Android 13개는 별도입니다. Lint 경고는 의존성 버전·KAPT·KTX 제안이며 숨기지 않았습니다. release 패키징에서 일부 native 라이브러리 심볼을 제거하지 못해 그대로 포함한 경고와 향후 Gradle 지원 종료 예고도 남아 있습니다. 빌드 실패는 아닙니다.

## 실제 AI 추론과 App Check 증거

| 경로 | 확인한 증거 | 아직 없는 증거 |
|---|---|---|
| 개인 대화 | `ONLY_ON_DEVICE`, `PREVIEW` 설정, SDK 컴파일, 설정 미완료 UI 실제 실행 | Gemini Nano 4 실제 출력·모델 버전·지연·지원 실휴대폰 결과 |
| 클라우드 서사 | `ONLY_IN_CLOUD`, 추상 입력 DTO·파서·동의/빌드/쿨다운 검사, 모의 제공자 시험 | 실제 Gemini 요청/응답·서버 성공·실제 구조화 출력 |
| App Check | debug/release 바이트코드의 제공자 선택과 release 의존성 분리 | 콘솔 앱 등록·enforcement 상태·debug 토큰 등록·토큰 교환·Play Integrity attestation |

현재 `app/google-services.json`은 없고, 생성된 debug/release `BuildConfig.CLOUD_ENABLED`는 모두 `false`입니다. 연결된 실휴대폰도 없습니다. 따라서 현재 실행에서 실제 모델 추론을 입증할 수 없습니다. 설정이 없는 최신 debug 앱에 합성 입력을 보내 설정 안내만 나오고 생성 답변이 없음을 확인했으며, 저장 꺼짐 상태에서 강제 종료·재실행 후 입력도 복원되지 않았습니다. 근거는 `implementation-review-runtime.json`과 `.log`입니다. UI 자동화의 일시적인 빈 트리는 재시도 후 해소됐습니다.

`DemoAwareDialogueEngine`의 데모 응답은 고정 대사입니다. JUnit/새 암호화 DB 계측의 `Provider.ON_DEVICE`도 모의 엔진이 붙인 시험용 열거값으로, SDK의 실제 추론 증거가 아닙니다. 기존 질투 UI 시나리오는 스크립트 데모입니다. Room/Keystore/Compose는 Android에서 실제 실행됐지만 실제 모델을 사용한 실휴대폰 end-to-end 시험으로 승격하지 않습니다.

같은 날 재확인한 공식 Firebase 가이드의 SDK 버전과 고정 의존성이 일치합니다. `ONLY_ON_DEVICE`는 사용 불가 시 클라우드 대체 없이 오류를 내는 모드이며, `PREVIEW`는 특정 Nano 버전의 실행을 보장하지 않는 모델 범주입니다. [Firebase 시작 가이드](https://firebase.google.com/docs/ai-logic/hybrid/android/get-started), [모드·모델 설정](https://firebase.google.com/docs/ai-logic/hybrid/android/configuration-options)

## 미완료·복잡성·남은 한계

| 항목 | 판정 및 처리 |
|---|---|
| 실제 온디바이스/클라우드 추론 | 핵심 외부 차단 요인. 어댑터 구현·컴파일과 실제 실행 완료를 분리 |
| App Check 서버 구성 | 클라이언트 제공자 설치만으로 성공 판정 불가. 실제 Firebase 설정과 콘솔/기기 검증 필요 |
| 대화 저장 비용 | `RoomLocalStore.save`가 저장 때마다 전체 대화/기억을 재암호화·교체. UI 페이지 제한은 전체 DB 로드를 제한하지 않음. 긴 대화의 성능/메모리 병목 가능성이 있으나 이번에 측정하지 않음 |
| 프롬프트·회상 품질 | 최근 대화의 문자 예산과 어휘 검색을 사용. 실제 Nano 토큰 한도·한국어 품질·허위 회상 방지 능력은 미검증 |
| 추가 제품 범위 | 별도 허구 복구 화면, 사진·UsageStats·사진 기억 미구현. 요청대로 추가하지 않음 |
| 운영 준비 | Git 첫 커밋 전, 실휴대폰·장시간·OS별·키 분실·전원 차단 시험 미완료 |

전체 스냅샷 저장은 향후 기록량이 커지면 개선할 후보입니다. 반면 추론/통제 분리, 동의·버전·잠금, 작은 이벤트 허용목록은 현재 개인정보 경계를 지키는 데 쓰이고 있어 제거하지 않았습니다. 모델 연동이 검증되기 전에 대규모 저장소 개편이나 선택 기능을 추가하지 않았습니다.

## 다음 최우선 마일스톤

**실제 Firebase 설정·App Check 구성과 공식 지원 실휴대폰으로 개인 대화 경로를 검증하는 것**입니다. 앱 `com.aislebyte.mira`의 설정을 준비하고, debug 토큰을 콘솔에만 등록한 뒤 실제 모델 이름/버전·한국어/영어 다중 턴·메모리 전달·지연을 합성 자료로 기록해야 합니다. 단말 모델 가용성은 RAM·OS·AICore 상태에 따라서도 달라집니다. [공식 지원 기기와 모델 버전 확인](https://developers.google.com/ml-kit/genai#prompt-device)

이후 클라우드 호출 승인 범위를 확인해 추상 입력만으로 Gemini·App Check 요청을 검증합니다. 현재 프로젝트 설정과 하드웨어가 없어 이 단계를 진행하지 않았으며 콘솔 설정을 임의로 만들거나 클라우드를 활성화하지 않았습니다.

## 근거 파일

- `implementation-review-git-before.txt`, `implementation-review-file-inventory.json`: 시작 Git 상태와 파일 해시.
- `implementation-review-cancellation-red.log`, `implementation-review-cancellation-green.log`: 수정 전 재현과 수정 후 core 전체 검사.
- `implementation-review-build.log`, `implementation-review-device.log`: 최종 빌드·계측.
- `implementation-review-release-dependencies.log`, `implementation-review-appcheck-debug.txt`, `implementation-review-appcheck-release.txt`: App Check 구성 근거.
- `implementation-review-runtime.json`, `.log`: 설정 없는 최신 APK의 직접 실행 검사.
- `verification-summary.json`: 최종 XML 합계·구분·APK 해시.
