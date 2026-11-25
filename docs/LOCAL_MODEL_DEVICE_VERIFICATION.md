# Galaxy S25+ 로컬 모델 실기기 검증

## 2026-11-25 현재 빌드

기본 모델은 PREVIEW_FAST다. 설정 → 기기 AI·음성 진단에서 STABLE을 직접 선택할 수 있으며 선택은 앱 프로세스에서만 유지된다. 두 경로 모두 ONLY_ON_DEVICE를 사용하고 SDK가 ON_DEVICE로 확인한 출력만 처리한다.

실기기 검사는 한국어 응답·문맥 확인과 함께, 가상의 대화 세 개에 대한 PLAY·HOLD·SKIP 판단을 각각 기대값과 비교한다. 미준비, 빈 응답, 잘못된 토큰이나 출처 미확인은 SKIP 정답으로 인정하지 않는다. 기존 LocalModelConnectionTest를 verifyLocalInference=true로 실행하며, 안정 버전을 검사할 때에는 verifyLocalStable=true도 지정한다. 클라우드 서사와 이미지 플래그는 모두 꺼야 한다.

이번 수정 때 연결된 S25+가 없어 현재 기기 상태와 응답 품질은 미측정이다. 아래는 이전 실측 기록이다.

검증일: 2026-11-15 (한국시간)

## 결론

Galaxy S25+ (SM-S936N, Android 17 / API 37)에 Firebase 설정이 포함된 MIRA를 설치했다. Firebase 초기화는 성공했으나 앱이 요청하는 PREVIEW 모델은 UNAVAILABLE이었다. 실제 생성, 한국어 응답, 단계별 대화와 최근 맥락 회상은 실행하지 못했다. Gemini Nano 또는 Nano 4 추론 성공으로 보고할 수 없다.

## 실제 기기 결과

| 항목 | 결과 |
|---|---|
| USB 디버깅 연결 | 승인됨 |
| MIRA 설치 및 전면 실행 | 성공 |
| Firebase 초기화 | 성공 |
| 앱의 PREVIEW 모델 상태 | UNAVAILABLE |
| STABLE 모델 진단 | DOWNLOADABLE |
| PREVIEW_FAST 모델 진단 | UNAVAILABLE |
| 모델 다운로드 | 시도하지 않음 |
| 실제 로컬 추론 | 미검증; 모델 준비 전 건너뜀 |
| 클라우드 모델 호출 | 없음 |
| 검사에 의한 정식 대화 기록 쓰기 | 없음 |

설치된 AICore의 활성 패키지 버전은 `0.release.qc.prod_aicore_20260917.00_RC04`였다. 기본 사용자에서 AICore 실행 아이콘에 해당하는 Activity는 발견되지 않았다. 이 사실만으로 계정의 프리뷰 가입 여부를 확정할 수는 없다.

`local-model-device-test.log`의 마지막 `OK (1 test)`는 추론 성공이 아니다. `local_inference_test_skipped=true`, `real_local_inference_verified=false`가 실제 결과다.

## 추가한 검사

`app/src/androidTest/java/com/aislebyte/mira/LocalModelConnectionTest.kt`

- `verifyLocalInference=true`로 명시적으로 실행할 때만 동작한다.
- 클라우드 서사와 이미지 플래그가 꺼져 있는지 검사한다.
- 실제 앱 엔진의 가용성을 확인하고 미준비 상태는 별도로 보고한다.
- 미준비 상태에서는 다른 모델 카테고리의 가용성만 진단한다. 다운로드나 자동 모델 변경을 하지 않는다.
- 준비된 경우 Firebase SDK의 `inferenceSource=ON_DEVICE`를 확인한 뒤 실제 앱 엔진의 ASSISTANT, COMPANION, OBSESSION 응답과 한국어·임시 문구 회상을 검사한다.
- 준비된 경우에도 모델의 단계별 표현 품질이나 장기 기억 전체가 검증되었다는 뜻은 아니다.
- 임시 입력과 응답은 RAM에서만 사용하고 응답 원문을 보고하지 않는다. 일반 앱 초기화는 기존 저장소를 읽을 수 있으나 검사 자체는 대화를 저장하거나 삭제하지 않는다.

## 빌드와 회귀 확인

명령: `:core:test :app:testDebugUnitTest :app:assembleDebug :app:assembleDebugAndroidTest :app:lintDebug -PenableCloud=false -PenableAvatarCloud=false --offline`

- BUILD SUCCESSFUL
- core 121개, 앱 debug 단위 검사 144개: 실패 없음. 기존 결과를 Gradle이 재사용했으며 이번에 모든 검사를 새로 실행한 것은 아니다.
- debug APK 및 계측 APK 빌드 성공
- Lint: 오류 0개, 경고 9개
- 실기기에서는 전용 로컬 검사만 실행했다. 저장소·설정을 변경할 수 있는 전체 계측 검사는 실행하지 않았다.

## 다음 사용자 준비

현재 PREVIEW 모델 사용 불가의 정확한 계정/배포 원인은 아직 확정되지 않았다. 공식 AICore 절차에서 아래를 확인해야 한다.

1. 휴대폰에서 테스트에 사용할 Google 계정으로 aicore-experimental 그룹에 가입한다.
2. 같은 계정으로 Android AICore 테스트 프로그램에 참여한다.
3. 휴대폰 설정의 Google → 모든 서비스 → 시스템 서비스 → AICore에서 베타 업데이트를 확인한다. 베타 표시 반영은 최대 한 시간 걸릴 수 있다.
4. AICore 앱을 열어 본인이 약관을 확인·수락하고, Wi-Fi에서 프리뷰 모델을 선택해 다운로드한다.
5. 완료 후 동일한 기기 전용 검사를 다시 실행한다.

프리뷰 가입·약관 동의·모델 다운로드는 이번 검사에서 대신 수행하지 않았다. 기본 모델로 앱을 임의 변경하거나 클라우드로 대체하지 않았다.

공식 문서:
- https://developers.google.com/ml-kit/genai/aicore-dev-preview
- https://firebase.google.com/docs/ai-logic/hybrid/android/configuration-options

기존 에뮬레이터 App Check 토큰 교환 성공은 이 휴대폰의 App Check 인증이나 실제 추론 증거와 별개다. 이번 실기기 검사에서는 App Check 토큰 교환이나 유료 모델을 호출하지 않았다.
