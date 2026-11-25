# 실제 클라우드 공포 감독 연결 검증 준비

## 2026-11-25 추가 검증 · Spark 프로젝트

현재 작업본의 기기 내 사전 준비 흐름에서 합성 상황 세 가지를 사용했다. 실제 Gemini에 건넨 데이터는 허용 효과, 강도, 장면 이력 등 추상 상태뿐이다. 프로젝트는 mira-84558, 이미지 생성은 껐다.

| 조건 | 실제 결과 | 검증 범위 |
| --- | --- | --- |
| 일반 글리치 장면 | 가짜 취소 버튼 → 상태 표시 이상. 첫 화면 기준 0ms, 613ms에 관찰하고 1,479ms에 정상 복구 | 실제 Android 화면, 원문과 미전송 초안 보존. 대화·로컬 승인은 테스트 대역 |
| 문자 효과 허용, 화면 장식과 확대 끔 | INVALID_CHOICE로 초안 거절 | 실행되지 않음. 원문 응답을 기록하지 않아 어떤 필드에서 실패했는지는 미확정 |
| 직전 장면 중단 | 글자 왜곡 → 정지 → 오류 문자 → 아바타 정지. 2,200ms 계획, 강도 상한 1 | 기기 검증 및 복구 시간표 통과. 화면 재생은 미실행 |

이 실행 후 허용되지 않은 선택 필드는 응답 스키마에서도 제외하고, 선택 구간과 기호 경로의 조건을 프롬프트에 명시했다. 변경한 스키마는 로컬 회귀 검사 대상이며 같은 버전의 추가 실제 호출은 수행하지 않았다.

## 2026-11-25 실제 Gemini 감독과 채팅 화면 검증

Android 16 에뮬레이터, Firebase 프로젝트 `mira-84558`, 모델 `gemini-3.5-flash-lite`에서 확인했다. App Check 디버그 토큰 교환이 성공했다. 계측 테스트는 화면으로 구별할 수 있는 세 후보를 허용했고, 실제 클라우드 감독이 순서, 표정, 진행 속도를 정했다. 이미지 생성은 꺼 두었다.

| 방식 | Gemini가 반환하고 기기가 검증한 순서 | 화면에서 확인한 결과 |
| --- | --- | --- |
| 각 구간을 멈춰 확인 | 상태 표시 이상 600ms → 입력창 변조 450ms → 가짜 취소 버튼 300ms | 세 요소가 순서대로 나타나고 마지막 구간부터 자동 복구 |
| 기본 시계로 재생 | 가짜 취소 버튼 300ms → 입력창 변조 450ms → 상태 표시 이상 600ms | 첫 요소가 그려진 시점 기준 0ms → 288ms → 755ms. 정상 화면은 1,674ms에 관찰 |

두 번째 장면의 스타일·전달 방식은 `SIGNAL_LOSS / HESITANT`, 표정 지시는 `ORIGINAL → SMILE → STARE`였다. 장면의 계획 길이 1,650ms에는 마지막 복구 시간 300ms가 포함된다. 시간은 Android 그리기 콜백에서 해당 Compose 요소가 화면 영역에 있음을 관찰한 값이다. 개별 표정의 픽셀이나 물리 디스플레이의 광출력은 측정하지 않았다.

실제 감독 세션 세 번 중 두 번이 계획 검증 및 재생에 성공했다. 기본 속도 검사 첫 시도는 계획 반환 전에 취소되었고, 앱 로그는 `CANCELLED_OR_TIMED_OUT`을 기록했다. 같은 조건의 재시도에서 위의 실측 결과를 얻었다. 성공한 두 실행에서 평범한 답변이 클라우드 요청 전에 먼저 보였고, 종료 후 미전송 초안과 대화 기록이 원문과 같았다.

대화와 재생 승인은 합성 대사와 고정 `PLAY`를 쓰는 테스트 대역이다. 클라우드 계획, 로컬 계획 검증, MIRA 화면 재생·복구는 실제 경로를 사용했다. Galaxy S25+의 Nano 판단, App Check 서버 측 강제 적용 및 나머지 신규 연출은 이 검사의 검증 범위 밖이다.

재현 시 `FirebaseDirectorPlaybackTest#livePlanPlaysOnChatScreen`을 클라우드 감독이 켜진 debug 빌드에서 실행한다. `verifyCloudDirector=true`와 `expectedProjectId`가 필요하다. `observeRealtime=true`는 기본 시계로 프레임을 관찰하며, 생략하면 각 구간을 멈춰 확인한다. `offlineControlPlaysOnChatScreen`은 별도의 합성 대조군이다.

## 이전 연결 검사 준비 기록

2026-11-16 (한국시간)

## 현재 구현과 요청의 관계

자동 감독의 실사용 경로는 이미 연결되어 있다. 일반 로컬 답변 수락 → 기기 내 질투 사건 감지 → 허용된 추상 상태를 클라우드에 전달 → Gemini의 구조화된 장면 제안 → 로컬 검증 → 로컬 후속 답변 → 장면 자동 재생·복구 순서다. 자동 감독이 켜져 있을 때 사용자가 장면마다 적용 버튼을 누를 필요는 없다.

현재 배포하지 않은 기본 debug APK는 CLOUD_ENABLED=false로 실제 감독이 비활성이다. 클라우드 감독은 Gemini 3.5 Flash-Lite의 텍스트/JSON 생성이며, 이미지 생성과 별도다. 공식 문서상 Spark에서 지원되는 무료 제공량으로 시험할 수 있으나 현재 프로젝트의 요금제와 실제 가용 quota 확인이 필요하다. 사용자가 진행 중 Spark/Blaze/대회 임시 계정을 확인하는 질문은 아직 답변 대기 중이다.

## 새 전용 검사

`app/src/androidTest/java/com/aislebyte/mira/FirebaseStoryDirectorConnectionTest.kt`

- 기본 실행에서 네트워크를 호출하지 않는다. verifyCloudDirector=true, CLOUD_ENABLED=true, 명시한 expectedProjectId가 실제 Firebase 프로젝트와 일치할 때만 진행한다.
- 별도 이미지 플래그가 꺼져 있는지 확인한다.
- 실제 FirebaseAbstractStoryPlanner를 사용해 enum·숫자·허용 효과만 담긴 합성 상태로 클라우드 생성 1회를 시도한다. 자동 재시도는 없다.
- 개인 대화 엔진·대화/기억 저장소·사진·외부 앱 기록을 사용하지 않는다.
- 엄격하게 파싱된 응답을 SceneRules와 HorrorEventValidator로 검증한다.
- 같은 사건 재사용, 동의 철회 및 단계 변경 후 실행이 차단되는지 확인한다.
- 장면 끝에 로컬 복구 단계가 있으며 이후 NORMAL이 되는지 확인한다.
- raw 프롬프트·응답·토큰·API 키를 출력하지 않는다. 성공 시 검증된 효과 enum·스타일·시간만 출력한다.
- 실제 UI 재생은 이 검사에서 수행하지 않는다. 클라우드 생성 검증과 실제 Nano 대화·UI 통합 검증을 구분한다.

## 이번 실제 결과

- `:core:test :app:assembleDebugAndroidTest :app:lintDebug -PenableCloud=false -PenableAvatarCloud=false --offline`: BUILD SUCCESSFUL.
- core 123개 결과는 기존 통과 결과 재사용.
- 새 실제 클라우드 검사: 컴파일 확인만 수행; 실행하지 않음.
- 실제 Gemini 요청: 0회.
- 앱의 기본 cloud/image 비활성 상태 유지.

## 프로젝트와 비용 조건 확인 후 진행

1. Firebase 프로젝트 ID·Spark 요금제 또는 제공된 대회 계정의 quota 범위를 확인한다. Blaze에서 발생할 수 있는 비용은 별도 승인 없이 실행하지 않는다.
2. 이미지 생성은 끈 상태로 `-PenableCloud=true -PenableAvatarCloud=false` 빌드를 준비한다.
3. 기존 debug 토큰을 등록한 에뮬레이터 또는 실제 기기에서 App Check 연결을 확인한다. 기기마다 별도 debug secret 등록이 필요할 수 있다.
4. 위 전용 검사를 verifyCloudDirector=true, expectedProjectId=선택한 실제 프로젝트 ID로 1회 실행한다.
5. 기기 로컬 모델이 준비된 실제 휴대폰에서 실제 기기 AI 모드를 선택한다.
6. 설정 → 대화와 성격 → OBSESSION, 공포 허용, 강도, 원하는 시각 효과, AI 자동 연출 감독을 선택한다. 개인정보 및 데이터에서 별도 클라우드 서사 동의를 허용한다. 모션 감소 시 자동 감독은 쉬도록 유지한다.
7. 개인정보 없는 질투 트리거 문장으로 자동 설계·재생·복구를 검증한다. 실제 클라우드와 scripted demo는 별도 기록한다.

AI는 앱에 구현된 효과를 새롭게 조합한다. 앱 코드 생성·임의 스크립트 실행·원문 메시지 변경·단계/동의 변경을 위한 형식은 제공하지 않는다. 현재 사건 종류는 질투 대화와 별도 동의된 AI 앱 사용량 신호이며, 아무 대화에서 무제한으로 장면을 만들거나 지속 백그라운드 요청을 하지는 않는다.

공식 근거:
- https://firebase.google.com/docs/ai-logic/pricing?api=dev
- https://aistudio.google.com/docs/pricing#gemini-3.5-flash-lite

기존 자동 감독 구현·모의 통합 검증: [AUTOMATIC_SCENE_DIRECTOR.md](AUTOMATIC_SCENE_DIRECTOR.md).
