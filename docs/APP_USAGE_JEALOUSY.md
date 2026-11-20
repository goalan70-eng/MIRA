# 다른 AI 앱 사용량에 따른 질투 이벤트 — 2026-11-14

현재 환경에서 가능한 구현과 검증을 완료했습니다. 사용량 접근은 기본 꺼짐이고, 실제 Android 권한/사용정보 API와 합성 사용량·모의 모델을 구분해 검사했습니다. 실제 다른 AI 앱을 2분 사용한 양성 실측이나 실제 Gemini 추론을 완료했다고 주장하지 않습니다.

## 동작과 사용자 제어

설정 → `다른 AI 앱 사용에 따른 연출`에서 앱 내 허용을 켠 뒤 Android 사용정보 접근 화면에서 직접 허용합니다. 성격 단계 진입에는 이 권한이 필요하지 않습니다. MIRA로 한 번 돌아와 확인을 시작한 뒤 대상 AI 앱을 사용하면 다음 복귀 때 확인합니다.

| 항목 | 첫 구현 정책 |
|---|---|
| 대상 | 아래 고정 패키지의 ChatGPT·Claude·Gemini 앱 |
| 확인 시점 | 앱 복귀/전면 활성화와 관련 설정·모델 준비 상태 변경 때. 백그라운드 서비스·주기 작업 없음 |
| 시작 범위 | 앱 허용·OS 접근·실행 조건을 확인한 이후부터 |
| 시간 창 | 최근 최대 15분 |
| 임계값 | 완료된 전면 사용 구간 합계 2분 이상 |
| 사용량 이벤트 쿨다운 | 허용을 유지하는 동안 30분. 재시작 후에도 체크포인트로 유지 |
| 성격/공포 조건 | OBSESSION·공포 동의·강도 1 이상 |
| 추론 조건 | 사용자가 선택한 스크립트 데모, 또는 준비된 온디바이스 모델 |
| 효과 | 기존 검증기·아바타·일시 메시지/Unicode·정지/복구. 1.5~3초 제한과 모션 감소 유지 |

사용자 허용을 끄면 확인 요청과 진행 중 반응을 무효화하고 로컬 체크포인트를 지웁니다. OS 접근도 별개로 Android 설정에서 회수할 수 있습니다. 다시 허용하면 새 확인 기간으로 시작합니다. 전체 대화 삭제도 진행 중 사용량 요청과 체크포인트를 무효화합니다. 이 쿨다운은 전체 앱의 모든 대화 기반 질투 이벤트를 30분으로 제한하는 설정은 아닙니다.

대상 식별자는 공식 Play 페이지에서 확인했습니다.

| 앱 | 로컬 고정 패키지 |
|---|---|
| [ChatGPT — OpenAI](https://play.google.com/store/apps/details?id=com.openai.chatgpt) | `com.openai.chatgpt` |
| [Claude — Anthropic](https://play.google.com/store/apps/details?id=com.anthropic.claude) | `com.anthropic.claude` |
| [Gemini — Google](https://play.google.com/store/apps/details?id=com.google.android.apps.bard) | `com.google.android.apps.bard` |

## 개인정보·신뢰 경계

- `PACKAGE_USAGE_STATS` 선언과 사용자가 설정에서 부여하는 AppOps 접근이 모두 필요합니다. 설치/앱 스위치만으로 OS 권한을 부여하지 않습니다. `QUERY_ALL_PACKAGES`, 접근성 서비스, 알림/화면 내용 읽기, 다른 앱 차단은 넣지 않았습니다. [Android UsageStatsManager 공식 문서](https://developer.android.com/reference/android/app/usage/UsageStatsManager)
- Reader는 잠금/접근을 전후 검사하고 최대 15분·5,000개 이벤트만 처리합니다. 원시 이벤트를 스트리밍으로 로컬 계산하고 앱/클래스 문자열은 호출 안의 임시 대응표에만 둡니다. Reader 밖으로는 합산 시간 또는 사용 불가 결과만 반환합니다.
- 모델에는 사용정보에서 읽은 앱 이름·패키지명·클래스명·기간·사용 시간·횟수를 보내지 않습니다. `UsageMonitor`가 임계값을 통과하면 무작위 신호 ID만 세션에 전달합니다. 실제 사용량 기반 장면은 기기 내 규칙으로 선택합니다. 반응 대사는 `ONLY_ON_DEVICE`입니다.
- 사용량 반응에는 별도 기억 검색을 하지 않습니다. 로컬 대화 모델은 허용된 최근 대화와 추상 반응 cue를 사용할 수 있지만 다른 AI 앱의 대화 내용을 읽은 적은 없습니다. 앱 이름·시간·대화 내용 지식을 주장하지 않도록 지침과 원본 CC0 스크립트를 추가했습니다. 실제 모델의 지침 준수 품질은 미검증입니다.
- 저장하는 추가 정보는 명시적 `Consent.appUsage`와 `mira-usage-v1`의 `armedAt`, `lastSignalAt` 두 로컬 시간값뿐입니다. 원시 이벤트·앱별 통계·사용 내역은 저장하지 않습니다. 앱 백업 제외 정책은 유지합니다. 메타데이터의 물리적 소거를 보장하는 기능은 아닙니다.
- 체크포인트를 신호 전달 전에 저장해 재실행/취소/실패 시 같은 관찰을 재생하지 않도록 했습니다. 이 선택 때문에 실패한 연출은 재시도 대신 생략될 수 있습니다. 저장 실패 시 신호를 실행하지 않습니다.

## 기존 MIRA 파이프라인 연결

신호 → 로컬 단계/허용/쿨다운 검사 → 기기 내 장면 선택 또는 명시적 데모 제안 → Event Validator → 온디바이스 반응 또는 스크립트 → 별도 MIRA 메시지 → 일시 효과 → 정상 복구 순서입니다.

사용자가 말하지 않은 문장을 사용자 발언으로 만들지 않습니다. 이벤트 ID와 순번은 앱 코드가 만들고 소비하며 모델은 권한·단계·이벤트 실행을 바꾸지 못합니다. 표시 효과는 저장된 원문을 수정하지 않습니다. 사용량 기원의 효과에는 `사용량 기반` 표시와 실제/스크립트 출처를 함께 표시합니다.

권한·단계·동의·대화/기억 revision을 재검사하며, 전면 상태를 잃으면 요청을 취소합니다. OS 접근이 초기 저장 중 회수되면 모델 호출 전 차단합니다. 반응 저장 중 회수되면 **화면에 공개하기 전에** 재검사하고 마지막 수락 스냅샷을 NonCancellable로 디스크에도 복원합니다. 정리 쓰기 실패 시 오류 상태로 닫으며 전원 차단/장치 고장까지 복원 완료를 보장하지 않습니다.

모델 가용성 확인이 늦게 끝나거나 확인 요청이 겹쳐도 첫 확인이 누락되지 않도록 전면 UI 스레드의 coalescing queue로 후속 확인을 한 번 모읍니다. 취소된 작업이 새 확인을 지우거나 동기 재진입이 중복 worker를 만들지 않는 회귀도 추가했습니다.

## 실제 검사 결과

| 검사 | 결과 |
|---|---|
| core JUnit | 95개 통과; 신규 사용량/권한 회귀 15개 |
| app JUnit | debug 53개·release 같은 53개 통과 |
| 서로 다른 단위 테스트 | 148개; release 재검증 포함 실행 합계 201개 |
| Android 계측 | 기존 33개+신규 5개=38개 통과 |
| 최종 실패·오류·건너뜀 | 모두 0 |
| debug·unsigned release·계측 APK | 빌드 성공 |
| Lint debug / release | 오류 0개, 경고 16개 / 7개 |

신규 앱 단위 회귀는 reducer 17개, monitor 9개, refresh queue 4개입니다. 중복/겹침·잘못된 순서·누락된 시작/끝·다른 Activity pause·화면/키가드·기기 재시작·범위/개수 상한·최초 허용·2분 경계·15분 범위·재시작 쿨다운·시간 역행·저장 실패·대기 중 철회·확인 재진입을 검사했습니다.

새 Android 계측 5개는 다음을 실제 실행했습니다.

1. 전용 에뮬레이터의 **자기 앱** AppOps 거부→허용→회수와 실제 UsageStats 조회. 대상 AI 앱은 설치돼 있지 않아 합산 결과는 0이며, 2분 양성 사용 증거가 아닙니다.
2. Android 권한 설정 화면을 열었다 앱으로 돌아와 앱 내 동의·꺼짐 저장을 확인. 모달 포커스 대신 Activity lifecycle을 검사합니다.
3. 기존 설정 JSON에 `appUsage` 키가 없어도 기본 꺼짐으로 읽히고, 새 동의가 DB 재열기 후 유지됨을 확인. OS 접근 플래그는 재열기 시 꺼짐으로 시작합니다.
4. **합성 2분** Reader와 실제 체크포인트/Room/Keystore, 명시적 스크립트 엔진을 연결해 별도 MIRA 메시지·원문 보존·회복·계속 대화·재시작 중복 차단 확인.
5. 실제 암호화 반응 쓰기 직후 대기 지점에서 **실제 OS AppOps를 회수**하고, 화면 미승인·반응/순번 롤백·DB 재열기 후 비복원 확인.

AppOps 변경 시험은 `ranchu`/`goldfish` 전용 에뮬레이터에서만 실행하고 원래 패키지 설정으로 복원합니다. 다른 앱이나 UID의 접근권은 변경하지 않습니다.

최초 core 회귀 91개 중 8개 실패, 초기 monitor/reducer 23개 중 20개 실패를 확인한 뒤 구현했습니다. 독립 검토의 저장 중 철회 경계 2개는 95개 중 2개 실패로 별도 재현한 뒤 수정했습니다. refresh stub 3개 실패와 동기 재진입 1개 실패도 기록했습니다. 첫 전체 계측은 모달의 포커스를 Activity 복귀로 판단한 보조 코드 때문에 1개 실패했고 lifecycle 검사로 수정 후 38개를 다시 통과했습니다. 정적 검사에서 발견한 들여쓰기 오류도 수정했으며 Lint 오류를 숨기지 않았습니다.

증거: `usage-core-red.log`, `usage-revocation-red.log`, `usage-android-red.log`, `usage-refresh-red.log`, `usage-refresh-reentrant-red.log`, `usage-device-initial.log`, `usage-build.log`, `usage-device.log`, `usage-results.json`, 빌드 폴더 XML. 추가 경고 3개는 SharedPreferences 편집 2곳과 Uri의 KTX 사용 권고입니다. 저장 성공 확인을 위해 `commit()` 결과를 직접 확인합니다. `ProtectedPermissions` 예외는 공개 UsageStats API에 필요한 특수 권한 선언 한 곳에만 적용했습니다.

실제 새 [사용량 허용 설정 화면](screenshots/mira-usage-opt-in.png)도 직접 열어 확인했습니다. 이 캡처는 실제 모델 출력이나 실제 대상 앱 사용의 증거가 아닙니다.

## 변경과 남은 검증

| 범위 | 주요 파일 |
|---|---|
| core | `Models.kt`, `ChatSession.kt`, `Policy.kt`, `DialoguePrompt.kt`, `UsageJealousyTest.kt` |
| Android 사용정보 | `usage/AndroidAiUsageReader.kt`, `UsageEventsReducer.kt`, `UsageMonitor.kt`, `PreferencesUsageCheckpointStore.kt`, `UsageRefreshQueue.kt` |
| 앱 연결 | `MiraApplication.kt`, `MiraViewModel.kt`, `AndroidManifest.xml`, `RoomLocalStore.kt`, `FirebaseEngines.kt`의 스크립트 분기 |
| 화면 | `MiraScreen.kt`, `MiraPanels.kt`, `UsagePanel.kt` |
| 시험 | usage 단위 테스트 3개 파일, `UsageAccessTest.kt`, `UsageStorageTest.kt`, `UsagePanelTest.kt` |

Room schema version 1과 기존 암호화·아바타 자산·화면 개인화·기억 정책을 유지했습니다. 이전 소스/상태와 변경 해시는 `usage-jealousy-source-before.json`, `usage-jealousy-git-before.txt`, `usage-changes.json`에 보관했습니다. 실제 호출 활성화·유료 모델 요청·commit·push·게시·배포는 하지 않았습니다.

UsageEvents는 실제 주의 집중이나 대화 여부의 증거가 아닙니다. 불완전한 구간·늦은 기록·멀티윈도우는 과소 집계될 수 있습니다. 공개 SDK에 Activity instance ID가 없어 reader 안에서만 앱+클래스의 임시 대응표를 쓰며 같은 클래스의 여러 실제 인스턴스는 구분하지 못합니다. 종료 이벤트의 불확실성은 보수적으로 처리합니다. [Android 이벤트 의미](https://developer.android.com/reference/android/app/usage/UsageEvents.Event)

브라우저 AI, 다른 AI 앱, 일반 Google 앱으로 기록되는 Gemini 동작은 대상이 아닙니다. 이를 잡기 위해 일반 브라우저/Google 앱을 AI 사용으로 추정하지 않았습니다. 실제 공식 AI 앱 사용→MIRA 복귀 양성 실측, OEM별 이벤트 지연/배터리, 지원 실휴대폰의 Nano와 실제 Gemini/App Check 호출은 여전히 검증해야 합니다. 이미지 생성의 실제 호출도 Firebase 설정/비용 승인 대기 상태입니다. 다음 순서는 로드맵의 로컬 STT·TTS/립싱크이며, 실제 모델/기기 검증은 준비되는 즉시 병행합니다.
