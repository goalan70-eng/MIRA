# MIRA 통합 경험 — 2026-11-14 (한국 시간)

**검증 가능한 통합 구현과 명시적 데모 경로를 완료했습니다.** 실제 Gemini Nano·클라우드 모델과 App Check 서버 검증은 Firebase 설정 및 지원 실기기가 없어 미완료입니다. 이 보고서는 `IMPLEMENTATION_REVIEW.md` 이후의 최신 마일스톤입니다.

## 시작 상태와 보존 범위

현재 `AGENTS.md`, foundation 계획, 구현 검토와 검증 JSON, 실제 소스/테스트/리소스를 읽고 `develop`의 최초 커밋 전 상태를 기록했습니다. 기존 파일을 초기화하거나 프로젝트를 다시 만들지 않았습니다. 이전에 수정한 취소·디스크 저장 불일치 회귀도 유지했습니다.

기존 캐릭터는 Compose로 그린 원본 벡터이며 별도 아바타 선택 온보딩이나 생성 이미지 자산은 저장소에 없었습니다. 이 벡터를 교체 가능한 캐릭터로 사용하고 원본 리소스는 보존했습니다. 기본 다크·따뜻한 종이·편안한 세이지·고요한 밤 네 추천 스타일과 개별 글꼴/배경 설정도 유지했습니다.

## 연결한 대화와 서사 흐름

1. 사용자 발언을 수락하고 `NORMAL` cue로 비공개 일반 답변을 생성합니다.
2. 일반 답변을 먼저 기록한 뒤 로컬 규칙이 타 AI 사용에 관한 질투 후보를 분류합니다. 단순 API/사용법 질문·명시적 부정·미래의 가정만으로 연출하지 않도록 범위를 줄였습니다.
3. OBSESSION·공포 동의·강도·이벤트 쿨다운을 확인합니다. 실제 경로는 클라우드 빌드 허용과 별도 서사 동의도 필요합니다.
4. 실제 서사 어댑터는 `Stage`, `Emotion`, 강도, 이벤트 순번만 받아 `ONLY_IN_CLOUD`로 구조화 제안을 요청합니다. 원문·기억·사진·앱 식별자를 보낼 필드는 없습니다.
5. 로컬 validator가 타입·지속시간·강도·현재 revision·순번·소비 ID·쿨다운을 검사합니다.
6. 검증된 경우에만 `JEALOUS_REACTION` cue로 개인 후속 답변을 다시 요청합니다. 민감 대화 경로는 계속 `ONLY_ON_DEVICE`이며 제안 원문/명령을 프롬프트에 붙이지 않습니다.
7. 결과 수신 후 상태와 제안을 다시 검사하고, 후속 답변과 소비 순번을 함께 저장한 뒤 아바타·화면 연출을 시작합니다.
8. 질투 표정 → 일시 메시지 이상 → Unicode 표시 왜곡 → 짧은 아바타 정지 → 복구 순서로 진행하고 대화를 계속할 수 있습니다.

일반 답변과 후속 답변은 서로 다른 ID/순번의 기록입니다. 기존 답변을 덮어쓰지 않으며 Room 스키마 변경 없이 정렬을 유지합니다. 후속 단계가 실패·시간 초과·취소·무효화되면 이미 수락한 일반 답변은 남기고 새 연출은 생략합니다. 기억이 없으면 근거 없는 회상을 생성하도록 지시하지 않고 일반적인 허구 반응만 허용합니다. 동의 철회 중인 지연 결과는 폐기합니다.

명시적 데모는 실제 서사 어댑터를 호출하지 않고 `SCRIPTED_DEMO` 출처의 로컬 제안을 사용합니다. 일반 답변을 볼 수 있도록 650ms의 연출 간격을 두며, 이것을 실제 모델 지연이나 추론 성공으로 표시하지 않습니다. 실제 경로에서 클라우드 허용이 없으면 일반 답변만 유지합니다. 설정의 서사 동의 문구도 자동 전송 범위를 설명하도록 갱신했습니다.

## 대화·아바타·접근성 개선

- 단계와 cue를 분리한 짧은 한국어/영어 프롬프트, 최근 대화와 수락된 MIRA 답변을 반영하는 후속 반응, 반복 인사/질문 억제 지침.
- 출처 있는 `USER_STATEMENT` 기억, 불확실성 표시, JSON으로 구분한 비신뢰 입력. 모델 대사는 단계·동의·제어 명령으로 실행하지 않습니다.
- 직접 작성한 CC0 예문과 단계별 데모 변형. 데모는 선택한 경우에만 사용하며 실제 모델 실패를 대신하는 자동 응답이 아닙니다.
- 기본 입력 예산 3072 UTF-8 bytes, 최신 발언 앞/뒤 보존과 절삭 표시, 기억/최근 대화 우선순위, surrogate pair/JSON escape 안전 절삭. 출력 설정은 256 tokens 유지.
- 호흡·랜덤 눈깜빡임·듣기·생각·미소·질투·정지·복구 상태와 접근성 설명. 실제 후속 답변을 수락하기 전에는 생각 상태를 유지합니다.
- 사용자 모션 감소 설정을 별도 화면 저장소에 유지하고, Android 애니메이션 끄기도 실시간 반영합니다. 이 경우 메시지 숨김/왜곡과 아바타 움직임·정지를 억제하고 원문과 정적 허구 안내를 유지합니다.

Firebase 문서는 온디바이스 요청의 4000-token 제한과 출력 256 이하 권고를 안내합니다. 바이트 예산은 보수적인 앱 입력 정책이며 실제 tokenizer·SDK framing·한국어 품질을 실기기로 검증했다는 뜻은 아닙니다. [공식 제한](https://firebase.google.com/docs/ai-logic/hybrid/android/get-started)

## 결정적 제어와 이번에 수정한 결함

- 제안 15초·개인 생성 단계별 30초 timeout, 효과 1500–3000ms 제한, 이벤트 15초·클라우드 요청 60초 쿨다운 유지.
- 단계/동의/삭제/취소/모드 변경 시 revision과 요청 ID로 이전 결과를 폐기합니다. 후속 답변 저장 직후 취소되어도 일반 답변만 재시작 시 남는 회귀를 검사했습니다.
- 수동 서사 경로도 이벤트 쿨다운을 **호출 전** 검사하도록 수정했습니다. 이전에는 데모 뒤 실제 모드로 바꾸면 제안을 요청한 후 효과만 거절해 불필요한 호출이 가능했습니다. 모의 제공자로 실패를 재현했습니다.
- `ChatGPT 사용 방법` 같은 도움말 질문을 타 AI 사용 고백으로 오인하던 분류를 수정했습니다. 이 감정 분류는 제한된 로컬 규칙이며 모든 언어 표현의 의미 이해를 보장하지 않습니다.
- 모션 감소의 즉시 스크롤이 `BoxWithConstraints`의 측정 중 재측정을 일으키는 Android 예외를 계측에서 재현했습니다. 스크롤 상태/효과를 하위 측정 구성 밖으로 옮긴 뒤 사용자/OS 모션 감소 시험이 통과했습니다.
- 테스트의 두 잘못된 가정도 바로잡았습니다. 순번은 앱 재실행 후 이어지므로 실제 시작값 기준으로 검증하고, 상단 버튼에 병합된 아바타 접근성 항목은 unmerged tree에서 검사합니다. 최초 실패 로그를 최종 통과로 바꾸어 기록하지 않았습니다.

## 실행한 검증

```powershell
# D: Java/SDK/Gradle cache, 기존 고정 의존성. 모델 호출 없음.
./gradlew.bat :core:test :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --offline --console=plain
# ANDROID_SERIAL=emulator-5584, MIRA_API36, Android 16/API 36 x86_64
./gradlew.bat :app:connectedDebugAndroidTest --offline --console=plain
```

| 검사 | 결과 |
|---|---|
| core JUnit | 66개 통과, 실패·오류·건너뜀 0 |
| app debug JUnit | 14개 통과 |
| app release JUnit | 같은 14개 변형 재검증 통과 |
| Android 계측 | 17개 통과, 실패·오류·건너뜀 0 |
| debug·unsigned release·계측 APK | 모두 빌드 성공 |
| Lint | debug 오류 0/경고 12, release 오류 0/경고 3 |

서로 다른 단위 테스트 80개이며 release 재실행까지 JUnit 실행 수는 94개입니다. Android 17개는 별도입니다. 핵심 추가 검증은 두 비공개 호출 사이의 추상 서사 순서, 잘못된 제안 거절, cloud-off·데모 격리, memory/consent 철회, timeout·취소·재시작·중복·순번·쿨다운, 프롬프트 근거/예산/Unicode, 아바타 상태와 모션 정책입니다.

실제 Android 계측은 일반 답변→후속 답변→자동 복구→다음 대화에서 원문/ID/순번을 검사하고, 효과 중 단계 제어와 사용자 모션 설정 지속성 및 Android 애니메이션 0 설정의 반영/복원도 확인합니다. Room/Keystore/Compose는 실제 Android 구현을 실행했으며, 추론은 명시적 데모 또는 모의 엔진입니다.

수동 데모의 [Unicode 연출 화면](screenshots/mira-integrated-distortion.png), [복구 후 다음 대화](screenshots/mira-integrated-continued.png), [약 11초 화면 녹화](screenshots/mira-integrated-demo.mp4)를 남겼습니다. 캡처는 시각 확인했고 MP4 메타데이터의 실제 길이는 11.15초이며 모델 결과가 아닙니다. 확인 후 모드·단계·공포 동의·강도를 기본 상태로 복원했고 시스템 animation scale도 1.0으로 복원했습니다.

## 변경 파일

기존 파일 14개 수정, 새 파일 8개 추가로 소스/테스트 22개입니다. `integrated-source-before.json`, `integrated-changes.json`에 경로와 해시를 기록했습니다.

- core 구현: `Models.kt`, `ChatSession.kt`, `Policy.kt`, 새 `DialoguePrompt.kt`.
- core 테스트: `PolicyTest.kt`, `SessionTest.kt`, 새 `IntegratedExperienceTest.kt`, `DialoguePromptTest.kt`.
- Android 연결: `FirebaseEngines.kt`, `MiraViewModel.kt`.
- 화면 설정: `AppearanceSettings.kt`, `AppearanceStore.kt`, `AppearancePanel.kt`.
- UI/아바타: `MiraScreen.kt`, `MiraPanels.kt`, `MiraAvatar.kt`, 새 `AvatarMotionPolicy.kt`.
- app 단위 테스트: 새 `DemoAwareDialogueEngineTest.kt`, `AvatarMotionPolicyTest.kt`.
- Android 계측: `ChatSmokeTest.kt`, 새 `AvatarMotionUiTest.kt`, `IntegratedMotionTest.kt`.

그 밖에는 계획·상태·검증 문서와 이번 실행 로그/캡처를 갱신했습니다. 원본 캐릭터 리소스·의존성·Room 스키마를 바꾸지 않았으며 레거시 프로젝트는 수정하지 않았습니다.

## 실제 모델 검증과 차단 요인

| 항목 | 상태 |
|---|---|
| genuine cloud Story Director 경로 | 실제 Firebase 어댑터에 자동 통합 연결·컴파일·모의 검사 완료. 실제 요청은 미실행 |
| sensitive dialogue | `ONLY_ON_DEVICE` 유지, 자동 클라우드 fallback 없음 |
| Gemini Nano 4 실제 추론 | 미검증. 설정·지원 단말·실제 모델 버전/출력/지연 근거 없음 |
| App Check | 기존 debug/release 제공자 유지·빌드 통과. 실제 토큰 교환과 콘솔 enforcement 미검증 |
| 모델 기반 전체 end-to-end | 미검증. 스크립트 화면 녹화와 구분 |

`app/google-services.json`과 연결된 실휴대폰은 여전히 없고 debug/release의 cloud 기본값은 false입니다. `PREVIEW` 지정만으로 Nano 4 실행을 증명하지 않습니다. 모델의 실제 자연스러움·토큰 용량·지원 기기 성능·취소 동작은 다음 실기기 마일스톤에서 확인해야 합니다. 기존 전체 스냅샷 저장의 장기 대화 성능도 아직 측정하지 않았습니다.

다음 최우선 작업은 실제 Firebase/App Check 구성과 [공식 지원 실휴대폰](https://developers.google.com/ml-kit/genai#prompt-device)에서 합성 자료로 개인 대화→허용된 추상 서사→후속 반응을 실행하고 모델 버전·요청 결과·지연을 기록하는 것입니다. 클라우드 호출과 비용은 별도 허용 범위를 확인한 뒤 진행합니다. 사진·UsageStats·음성·백업·Live2D는 추가하지 않았고 실제 모델 호출·결제·push·배포·게시도 하지 않았습니다.

## 근거

- `integrated-core-red.log`, `integrated-components-red.log`, `integrated-demo-beat-red.log`, `integrated-review-red.log`: 초기 동작/구성요소·추가 회귀 실패.
- `integrated-device.log`, `integrated-device-final.log`: Android 예외와 검사 가정을 확인한 회차.
- `integrated-build.log`, `integrated-device-verification.log`: 최종 전체 빌드·단위 테스트·계측 성공.
- `verification-summary.json`: 현재 XML 합계와 APK SHA-256.
