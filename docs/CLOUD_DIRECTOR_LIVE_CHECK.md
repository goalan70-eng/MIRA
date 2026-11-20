# 실제 클라우드 공포 감독 연결 검증 준비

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
