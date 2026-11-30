# Galaxy S25+ 로컬 모델 실기기 검증

## 2026-11-30 Galaxy S25+ 실기기 검사

Galaxy S25+(SM-S936N, Android 17)에서 클라우드를 끈 debug 빌드(`df06019`에 미커밋 문서·문구 수정, APK SHA-256 `7b5e1417c1573b65930df237a8ecd2bb147d5df0824aff4a768aa98d50828c8f`)로 `LocalModelConnectionTest`를 실행했다. 입력은 고정된 가상 예문이며 클라우드를 호출하지 않았다.

| 항목 | 결과 |
|---|---|
| 요청한 모델 계열 | `PREVIEW_FAST` |
| 런타임이 보고한 모델 (`local_base_model`) | `nano-v4-fast` |
| 추론 출처 | SDK가 `ON_DEVICE`로 확인 |
| 첫 추론 시간 | 1,638 ms (산술 예문 정답) |
| 앱 대화 엔진의 세 단계 한국어 답변 | 588 / 719 / 1,149 ms, 모두 한국어 응답 |
| 직전 대화 회상(가상 암호) | 정확 |
| **장면 재생 판단(PLAY·HOLD·SKIP) 3개** | **실패.** 세 경우 모두 유효한 판정을 얻지 못함 (`NO_VALID_LOCAL_VERDICT`) |

이 첫 검사의 전체 결과는 마지막 장면 판단 때문에 실패였다. 같은 날 가상 예문으로 원인을 확인했다. 모델은 `PLAY 1:000 2:000`(일부는 `@REPLY` 포함)처럼 재생 시간을 `000`으로 답했고, 앱의 해석기는 100ms 미만 형식을 거절한다. 한 단어(PLAY·HOLD·SKIP)만 요청하는 임시 지시문은 6건 모두 해석됐고 PLAY·HOLD 4건은 맞았지만 SKIP이어야 할 2건(연출 거절, 도움 요청)을 PLAY로 답했다. 이 지시문은 적용하지 않았다. 판정을 얻지 못하면 앱은 장면을 건너뛴다. 수정 결과는 아래에 적었다. 이 판단은 **AI 자동 연출 감독**을 켠 대화 장면에서만 쓰이며, 판정을 얻지 못하면 앱은 장면을 건너뛴다. 감독을 끈 클라우드 장면은 이 판단을 거치지 않지만 휴대폰의 클라우드 결합 흐름은 아직 검사하지 않았다. 영어 대화, 장기 기억 회상과 취소도 이번 검사 범위 밖이다.

### 장면 재생 판단 수정과 재검사 (2026-11-30)

지시문을 한 단어(PLAY·HOLD·SKIP) 요청으로 바꾸고, 해석기는 모든 재생 시간이 0인 응답을 검증된 초안 그대로의 재생으로 처리한다. 아픔·우울·도움 요청이나 평범한 대화를 바라는 표현은 앱 코드에서 장면 계획 전에 차단한다. 같은 기기에서 수정한 빌드(APK SHA-256 `b8f35c53d5ce9810f65188e7592d511c94a01953ad5402f426858184cf39aaab`)로 다시 검사했다.

- `LocalModelConnectionTest`: 통과. 런타임 모델 `nano-v4-fast`, 첫 추론 214 ms, 장면 판단 3건(PLAY·HOLD·SKIP) 일치.
- 앱의 차단 규칙과 기기 판단을 함께 본 가상 예문: 지시문 비교에 사용한 18건은 18건 일치했다. 새로 만든 12건은 11건 일치했고, PLAY여야 할 1건을 SKIP으로 판단했다.
- 두 묶음에서 재생하면 안 되는 20건 중 재생으로 판단한 경우는 없었다.

예문 수가 적고 차단 단어와 지시문은 첫 18건에 맞춰 정했으므로 일반적인 정확도를 보증하지 않는다. 차단 목록에 없는 표현은 모델 판단에 의존한다. 클라우드 결합 흐름은 아래에 따로 기록했다.

### 휴대폰의 Nano·클라우드 결합 흐름 (2026-11-30)

Galaxy S25+에서 `-PenableCloud=true`로 빌드한 debug 앱(작업 중인 미커밋 상태, APK SHA-256 `c37fd90f5b32ff203da90f015d1727c0845fb00e0d7c05df134600ddfdaf0421`, 이미지 클라우드 꺼짐, Firebase `mira-84558`, `gemini-3.5-flash-lite`)으로 확인했다. 임시 계측이 실제 채팅 화면과 대화 세션에 실제 Nano와 실제 클라우드를 연결하고 가상 영어 예문을 보냈다. 대화 저장소는 메모리 대역이어서 휴대폰의 기존 데이터를 쓰지 않았으며, 손으로 화면을 조작한 시험은 아니다. Compose 화면 테스트 도구는 이 휴대폰의 Android 17에서 동작하지 않아 화면 캡처로 확인했다.

| 시나리오 | 결과 |
|---|---|
| 감독 끔: 다른 AI 언급 | Nano 답변 → 클라우드 장면(`JEALOUS_GLITCH`) → 재생 → 복구. 3회 중 3회(마지막 1회가 최종 APK), 검사 시작부터 복구까지 약 9.7·9.1·7.6초, 대화 기록 유지 |
| 감독 켬 3개 예문 | 수정 후 3회 중 3회 클라우드 설계 채택 → Nano `PLAY` → 재생 → 복구. 약 8.1~10.8초, 대화 기록 유지 |
| 아프다고 말함(감독 켬) | 클라우드 요청 0회, 장면 없음 |

감독 켬은 최종 수정 전에 5회 모두 실패했다. Gemini의 자유 형식 설계안이 `PLAY` 대신 구간 이름을 쓰거나 효과 이름을 빠뜨리는 등 앱 검증을 통과하지 못했다. 구간 이름이 순서에 맞으면 받아들이고, 설계안이 수정 후에도 거절되면 제시한 선택지에서만 고르는 방식으로 한 번 더 요청하도록 바꿨다. 수정 후 성공 3회 중 자유 형식 첫 설계안이 채택된 것은 1회이고 2회는 선택지 방식이었다. 감독 장면 한 건은 설계·수정·선택지·검토를 합쳐 클라우드 요청이 최대 4회일 수 있다. 표본이 작아 성공률을 보증하지 않는다.

**App Check:** 같은 휴대폰에서 토큰 교환은 권한 오류로 거절됐다. 그런데도 클라우드 호출은 성공했으므로 이 프로젝트의 AI Logic App Check 강제 적용은 꺼져 있는 것으로 추정한다(콘솔은 확인하지 않았다). 이 설치의 디버그 토큰 등록과 강제 적용 설정이 필요하다.

## 2026-11-29 실기기 재검증 준비

ADB에 연결된 기기가 없어 실기기 검사를 재실행하지 못했다. 공식 FAQ는 Pixel 10/11, Galaxy S26+, Z Fold8, Z Flip8을 지원 예로 든다. S25+에서 Nano 4 모델을 확인할 수 없으면 FAQ에 명시된 기기로 재검사한다. [공식 FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs)

Firebase 설정을 준비하고 `DEVICE_SERIAL`을 연결한 기기의 일련번호로 바꾼다. 기기 AI 진단에서 검사 대상 모델을 직접 다운로드하고 상태를 확인한다. PREVIEW_FAST는 `verifyLocalStable=false`로 선택한다.

```powershell
./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest -PenableCloud=false -PenableAvatarCloud=false
adb devices -l
adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/debug/app-debug.apk
adb -s DEVICE_SERIAL install -r ./app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s DEVICE_SERIAL shell am instrument -w -e class com.aislebyte.mira.LocalModelConnectionTest -e verifyLocalInference true -e verifyLocalStable true com.aislebyte.mira.test/androidx.test.runner.AndroidJUnitRunner
```

SDK 모델 이름, `ON_DEVICE` 출처, 응답 유무, 지연 시간과 전체 검사 종료 상태를 확인한다. 모델 이름에서 Nano 4를 특정할 수 없으면 대회 모델 요건은 미확정으로 둔다. 영어 대화와 취소는 합성 입력으로 별도 검증한다.

## 2026-11-28 PC 로컬 모델 실측

RTX 3060 Ti에 설치된 Gemma 4 E2B (Ollama `gemma4:e2b`, Q4_K_M, 모델 ID `b37049369adf`)로 한국어 답변을 생성했다. MIRA의 JVM 대화 세션, 프롬프트 구성, 기억 조회 및 출처 연결 코드를 사용했다. 추론 부분만 PC의 루프백 서버에 연결했고 가상 예문과 메모리 저장소를 사용했다. Android 앱과 Firebase에는 연결하지 않았다.

- 서로 다른 임의 별칭으로 기본 시나리오를 2회 실행했다. 두 번 모두 한국어로 구슬 수를 맞혔고, 최근 대화에서 별칭이 사라진 뒤에도 허용한 기억으로 별칭을 정확히 회상했다. 답변에 연결된 원문 ID도 일치했다.
- 동일한 과거 대화 상태에서 회상 동의를 철회하고 같은 질문을 다시 보냈다. 두 번 모두 모델 입력과 출력에 별칭이 없었으며 인용된 기억 출처도 없었다.
- 추가 검사에서 기억이 없으면 ‘모름’ 한 단어로 답하도록 요청했다. 별칭 비노출과 출처 검사는 통과했지만 지정한 답변 형식은 첫 시도에 실패했다. 이 결과만으로 자유 응답의 자연스러움이나 사실성을 보증할 수 없다.
- 최초 한국어 대화 요청은 PC 측 28초 제한을 초과했다. 예열 후 기본 시나리오에서 생성한 답변 8개의 서버 처리 시간은 0.26~15.13초였다.

Galaxy에서의 Gemini Nano 추론 및 Android 저장소 연동은 이 실측의 범위 밖이다.

## 2026-11-28 첫 대화와 한국어 기억 회상

Android 에뮬레이터에서 기기 AI를 사용할 수 없는 상태로 한국어 인사를 보냈다. 외형 선택을 건너뛰고 채팅 화면에서 예시 답변을 선택하자 원래 인사가 한 번만 남았고 같은 대화 턴에 SCRIPTED_DEMO 답변 한 개가 표시됐다.

KoreanMemoryJourneyTest의 모의 엔진 검사에서는 임의의 별칭을 기억으로 저장한 후 최근 대화에서 원문과 첫 답변이 밀려난 상태를 만들었다. 새 세션이 별칭과 원문 출처를 회상했고, 동일한 시점에서 회상 동의를 철회하자 답변에 별칭과 출처가 포함되지 않았다. 예문은 테스트 전용 메모리 저장소에서만 처리했다.

실제 모델로 같은 시나리오를 실행하는 검사는 KoreanMemoryJourneyTest#realKoreanConversationRecallsAnAuthorizedSource다. 클라우드 기능을 끈 빌드에서 verifyLocalInference=true로 선택한다. 지원 기기에서 실제 엔진이 세 답변을 생성하고 출처와 동의 검사를 통과해야 korean_source_recall_verified=true를 기록한다. 이번에는 실기기 없이 진행해 한국어 답변의 자연스러움과 실제 Nano 회상 결과는 미측정이다.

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
