# 검증 결과 — 2026-11-14 (한국 시간)

## 검증 분류

| 대상 | 결과 종류 | 결과 |
|---|---|---|
| Kotlin 핵심·통합·프롬프트·기억·사용량 이벤트 | 실제 JUnit 실행 / 추론 경계는 모의 | 95개 통과, 실패·오류·건너뜀 0 |
| 화면·모션·데모·아바타·사용량·음성 상태/입 모양/voice 선택 | 실제 JVM JUnit 실행 / 음성 포트는 모의 | debug 88개·release 같은 88개 재검증, 서로 다른 단위 테스트 총 183개 |
| debug APK와 계측 APK | 실제 Android 빌드 | 빌드 통과 |
| release APK와 App Check | 실제 Android 빌드·컴파일 산출물 확인 | unsigned APK 빌드, Play Integrity provider 및 debug provider 의존성 제외 확인. 서명·배포하지 않음 |
| Android Lint debug | 실제 정적 검사 | 오류 0, 경고 17 |
| Android Lint release | 실제 정적 검사 | 오류 0, 경고 8 |
| Keystore·Room·통합 채팅·모션·설정·아바타·기억·사용정보·음성 | 실제 Android 36 x86_64 가상 기기 전체 계측 | 50개 중 49개 통과, 실패·오류 0, 재다운로드 관리 1개 의도적 건너뜀 |
| 제출 준비 점검 명령 | 격리 PowerShell 회귀 검사 | 수정 전 실패 재현 후 12/12 통과 |
| 로컬 음성 플랫폼 | 실제 OS 서비스/설치 언어·TTS 합성·합성 PCM의 실제 STT | 한국어 설치·준비 true, TTS 134,060 bytes, 한국어 합성 PCM 인식 정확 일치. 영어 TTS 115,150 bytes. 실제 마이크 발화·청취 미검증 |
| Android 화면 | 가상 기기 직접 실행·시각 확인 | 설정 없음 안내, 명시적 데모 스위치, 앱 레이아웃 확인 |
| 실제 cloud Gemini | 미실행 | 설정 없음, 기본 빌드에서 비활성화 |
| 실제 클라우드 아바타 이미지 생성 | 미실행 | 전용 어댑터/미리보기/적용 구현·모의/플랫폼 시험. 설정/호출 승인 필요 |
| 실제 on-device Nano | 미실행 | Firebase 설정과 지원 휴대폰 없음 |
| 실제 모델을 포함한 실휴대폰 end-to-end | 미실행 | 데모·가상 기기 결과와 구분 |

## 실행 명령

최신 추가 기능 재검증은 `feature-verification-build.log`에서 **158개 Gradle 작업을 모두 재실행**해 core 95개·app debug/release 각 88개, APK·Lint를 확인했습니다. 전체 기기 계측 XML은 50개 중 실패 0/오류 0/skip 1이며 실제 통과 49개입니다. 네트워크 차단 중 한국어 합성 PCM의 실제 STT와 한·영 TTS, 앱 음성/채팅/복구를 포함합니다. 점검 명령의 엄격 모드·앱 식별자·종료 코드 결함도 수정 후 도구 회귀 12개를 통과했고 `dev.ps1 test/verify`에 연결했습니다. [추가 기능 검증](FEATURE_VERIFICATION.md), `feature-verification-results.json`을 따릅니다. 아래 이전 회차의 실행 수치와 합산하지 않습니다.

최신 한국어 모델 설치 후 **선택 계측 7/7 통과**했습니다. 한국어/영어 실제 TTS, 설치 준비·권한 거부, 한국어 앱 자동/수동 읽기·입 상태/중단/복구, 알려진 합성 PCM의 실제 한국어 온디바이스 STT를 네트워크 차단 상태에서 실행했습니다. `korean-voice-results.json`, `korean-voice-final-verification.log`, [한국어 검증](KOREAN_VOICE_VERIFICATION.md)을 따릅니다. 외부 PCM 테스트의 빈 결과 실패 1개는 분할 세션 콜백 계약으로 수정한 뒤 재검증했습니다. 이전 전체 46개 suite를 다시 실행한 것으로 합산하지 않으며 core/app 단위 작업은 변경 없어 UP-TO-DATE였습니다.

추가 에뮬레이터 검사에서는 **비행기 모드·Wi-Fi/모바일 데이터 꺼짐·활성 기본 네트워크 없음**에서 선택 음성 계측 6/6을 통과했습니다. 신규 실제 앱 데모 답변→offline TTS 자동/수동 읽기→입 상태 변화·종료·background/resume·삭제 중단 2개와 플랫폼 STT/TTS 4개 재검증입니다. `voice-offline-results.json`, `voice-offline-verification.log`, [추가 오프라인 검증](LOCAL_VOICE.md#추가-에뮬레이터-오프라인-검증)을 따릅니다. 데모 대화/실제 합성/마이크 미실행을 구분하며 일반 실행에서 opt-in 없는 추가 2개는 건너뜁니다. 이전 전체 46개 XML은 `voice-full-instrumentation.xml`에 보존했습니다.

최초 로컬 음성 근거는 `voice-final-verification.log`, `voice-results.json`, `voice-platform-evidence.log`, [로컬 음성 보고서](LOCAL_VOICE.md)입니다. core 95+app 88=183개 단위 테스트와 release 중복 88개로 JUnit 실행 271개, Android 계측 46개가 통과했습니다. 이 회차의 한국어 모델과 음성 인식 미검증은 위의 최신 한국어 설치 후 시험으로 보완됐으며, 사람의 마이크 발화·청취 품질·실제 Nano 음성 왕복은 여전히 미검증입니다.

최신 사용량 이벤트 근거는 `usage-build.log`, `usage-device.log`, `usage-results.json`, [사용량 질투 보고서](APP_USAGE_JEALOUSY.md)입니다. 단위 테스트 148개와 release 중복 53개로 JUnit 실행 201개, Android 계측 38개가 통과했습니다. 실제 OS AppOps/빈 UsageStats 조회와 합성 2분/모의 모델을 구분합니다. 저장 도중 실제 OS 권한을 회수한 암호화 DB 롤백도 통과했습니다. 첫 모달 복귀 판정 실패 1개는 lifecycle 판정으로 수정 후 전체 재검증했으며, 실제 타 AI 앱의 2분 양성 사용과 실제 Gemini 추론은 미실행입니다.

최신 로컬 기억 검색 개선은 `memory-recall-build.log`, `memory-recall-device.log`, `memory-recall-results.json`, [회상 개선 보고서](MEMORY_RECALL_IMPROVEMENTS.md)를 따릅니다. 서로 다른 단위 테스트 103개, release 중복 23개로 JUnit 실행 126개, Android 계측 33개가 통과했습니다. 실제 DB를 재열어 회상 순서·옛 출처·동의 차단을 검사했으며, 실제 Nano 생성 품질로 일반화하지 않습니다.

최신 아바타 마일스톤의 근거는 `avatar-build.log`, `avatar-device.log`, `avatar-results.json`, [아바타 구현 보고서](CLOUD_AVATAR_IMPLEMENTATION.md)입니다. core 66개+app 23개=89개 단위 테스트와 release 중복 23개로 JUnit 실행 112개, Android 계측 32개가 통과했습니다. 최초 캡처 루트 선택 오류 1개는 보조 코드를 수정한 뒤 전체 계측을 다시 통과했습니다. 실제 클라우드 이미지 생성은 실행하지 않았으며 긍정 UI 시험은 합성 Bitmap을 반환하는 모의 제공자입니다.

최신 로컬 저장 개선에서는 `--offline --rerun-tasks`로 빌드·JUnit·Lint 작업 158개를 다시 실행했습니다. 서로 다른 단위 테스트 80개와 release 중복 14개, Android 계측 27개가 통과했습니다. 신규 저장 테스트 10개 중 수정 전 7개가 실패했고, 수정 후 모두 통과했습니다. 동일 스냅샷 쓰기 0회·한 발언 추가 대화 행 변경 1회 및 캐시/동의/롤백/삭제를 실제 Room·Keystore로 검사했습니다. `local-storage-build.log`, `local-storage-device.log`, `local-storage-results.json`, [로컬 저장 보고서](LOCAL_STORAGE_IMPROVEMENTS.md)가 최신 근거입니다.

최신 통합 마일스톤의 근거는 `integrated-build.log`, `integrated-device-verification.log`, [통합 경험 보고서](INTEGRATED_MIRA_EXPERIENCE.md)입니다. core 66개+app 14개=80개 단위 테스트와 release 재검증 14개로 JUnit 실행 합계 94개, Android 계측 17개가 통과했습니다. 단위·모의 엔진·실제 Android 플랫폼과 실제 모델 실행을 구분합니다.

이전 전체 구현 검토에서는 취소 저장 경계 결함을 먼저 실패 2개로 재현해 수정한 뒤 빌드 작업 158개를 재실행했습니다. `implementation-review-build.log`, `implementation-review-device.log`, [구현 검토 보고서](IMPLEMENTATION_REVIEW.md)가 이 회차의 근거입니다. core 42개와 app 6개가 서로 다른 단위 테스트 48개이며, release에서 같은 6개를 더 실행한 JUnit 실행 합계는 54개입니다.

초기 개발 재검증에서는 아래 빌드·단위 테스트·Lint·release Kotlin 명령을 `--offline --rerun-tasks`로 실행한 뒤 계측을 별도 실행했습니다. 총 단위 테스트 46개와 Android 계측 12개가 통과했습니다. `initial-development-build.log`, `initial-development-device.log` 및 [최초 요구사항 대조 보고서](INITIAL_DEVELOPMENT_VERIFICATION.md)에 이번 근거를 남겼습니다. 제품 코드는 변경하지 않았습니다.

프로젝트 폴더에서 D드라이브 Java·SDK·Gradle 캐시를 사용했습니다.

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --offline --console=plain
.\gradlew.bat :app:connectedDebugAndroidTest --offline --console=plain
```

가상 기기 대상은 `ANDROID_SERIAL=emulator-5584`, `MIRA_API36`, Android 16/API 36, x86_64, WHPX입니다. 신규 기기는 기존 D드라이브 시스템 이미지를 사용했으며 실휴대폰을 연결한 결과가 아닙니다. 모델 요청은 모의·스크립트이며 계측의 Room/Keystore/Compose 자체는 실제 Android 구현입니다. 코드 수정 후 전체 검증을 재실행했으며 release Kotlin 컴파일도 최종 전체 명령에 포함했습니다.

## 기존 핵심 JUnit: 40개

`PolicyTest` 15개: 허용된 사용자 원문 기억 검색, UI 페이지 밖의 오래된 기억, 타인·누락/불일치 출처·생성 대사 거절, 독립 회상 동의, 단계 진행/복귀, 로컬 질투, 클라우드 허용 필드, 엄격 JSON, 현재 이벤트 허용, 동의·버전·순서·중복·강도·지속시간·쿨다운 거절, Unicode 원문 보존과 복구.

`SessionTest` 25개: 순서·중복·활성 요청 제한, 추론 중 대화 삭제/기억 삭제/동의 철회/단계 변경/취소, 타임아웃, 미지원 시 클라우드 0회, 무동의 비영속 대화, 출처 있는 정정, 생성 대사의 기억 승격 거절, 재시작 중복 거절, 질투 데모와 원문 보존, 재시작 이벤트 재생 방지, cloud build/consent gate, 늦은 cloud 제안 폐기, 추상 상태 및 쿨다운, 저장 실패 닫힘 처리, 경쟁 중 동의 갱신, 취소 정리의 잠금 경쟁 3경로, 복호화 실패 후 명시적 삭제.

실제 모델의 한국어 이해·대화 품질·허위 회상 방지 능력·지원 휴대폰 범위를 이 시험으로 증명하지 않습니다. 프롬프트 길이는 문자 예산이며 실제 Nano 토큰 한도 보장이 아닙니다.

## 기존 Android 계측: 7개

1. AES-GCM 실제 Keystore 암호화 왕복, 레코드 AAD 불일치 및 암호문 변조 거절.
2. Room의 저장 동의 필터, 암호문 필드, 저장 철회 후 행 삭제.
3. 실제 디스크 DB 닫기·재열기 후 기억 복원, 손상된 암호문 읽기 실패와 복호화 없는 명시적 삭제. 테스트에서 만든 고유 DB는 시험 후 삭제.
4. 사용자가 스크립트 데모를 켠 뒤 합성 입력 전송 및 데모 표시.
5. COMPANION→OBSESSION, 허구 연출 동의·강도 설정, `다른 AI와 이야기했어` 입력, 일시 연출 발생, 자동 복구 후 원문 표시.
6. 대화 시작 제안을 눌렀을 때 입력창만 채우고 사용자·MIRA 메시지를 자동 생성하지 않음.
7. 영문 전환과 키보드 입력 중 입력창·전송·설정·종료 조작 가능. 시험 후 한국어로 복귀.

디자인 개선 후 기존 5개에 2개 상호작용 시험을 추가했습니다. 데모 입력 중에도 `스크립트 데모 · 실제 AI 추론 아님` 표시가 유지되는지 기존 채팅 시험을 강화했습니다. `design-verification.log`가 이 디자인 회차의 전체 검증 출력이며 `design-final-build.log`는 마지막 Compose Modifier 정리 후 APK·계측 APK·release Kotlin·Lint 재검증 결과입니다. 추론·저장소·core 정책은 이번 디자인 회차에서 변경하지 않았습니다.

추가 수동 검증: 설정에서 빈 기억 패널로 이동하고 닫는 동작을 확인했습니다. 전용 가상 기기를 840×1680px(320dp 폭), 글꼴 배율 1.3으로 변경하고 키보드를 연 상태에서 입력창·전송·설정·종료의 접근성 bounds가 화면 안에 있는지 검사했습니다. 데모 안내도 유지되었습니다. 이후 가상 기기의 화면 크기와 글꼴 배율을 원래대로 복원했습니다. 이 결과는 가상 기기의 해당 조건 확인이며 모든 단말·글꼴 배율 검증이 아닙니다.

## 채팅 중심 UI 추가 검증

큰 소개 카드와 반복 모드 안내를 줄이고 상단 모드 메뉴·문단형 AI 답변·사용자 말풍선·텍스트 선택·원문 복사를 적용했습니다. 기존 채팅 시험을 새 모드 메뉴에 맞게 갱신하고, 복사한 시스템 클립보드 내용이 표시된 원문 응답과 일치하는지 검사했습니다. 계측 총 7개가 통과했으며 핵심 40개 회귀 결과도 유지했습니다. `chat-refinement-verification.log`가 이 회차의 전체 빌드·계측·Lint·release Kotlin 검증 출력입니다.

첫 복사 시험은 앱에 포커스가 없어 클립보드 읽기가 거절되면서 실패했습니다. Android 창 목록과 실제 화면에서 가상 기기 부팅의 `System UI isn't responding` 대화상자가 포커스를 잡고 있음을 확인했습니다. 시스템 대화상자를 닫고 시험 시작·클립보드 읽기 전에 앱 창 포커스를 확인하도록 보강한 뒤 7개 전체가 통과했습니다. 이 시스템 오류를 앱의 허구 연출로 취급하지 않았습니다.

최신 채팅 화면도 320dp 폭·글꼴 130%·키보드 표시 상태에서 입력창·전송·설정·종료의 화면 내 bounds와 데모 안내를 수동 확인하고 가상 기기 표시 설정을 복원했습니다. `screenshots/mira-chat-home.png`, `mira-chat-conversation.png`, `mira-chat-modes.png`, `mira-chat-keyboard.png`, `mira-chat-small-keyboard.png`에 실제 캡처를 남겼습니다.

## 글꼴·배경 설정 검증

`AppearancePolicyTest` 6개가 HEX 정규화·거절, 크기 범위, 손상 색상 기본값, 밝은/어두운 글자 선택, 대비 기준점을 검사합니다. 6개 프리셋·중간 명도 사용자 색상·216개 RGB 조합에서 본문·보조·강조 글자의 대비가 배경·패널·입력 영역·사용자 말풍선 각각에 4.5 이상인지 확인했습니다.

계측 4개를 추가해 총 11개가 통과했습니다. `AppearancePersistenceTest` 3개는 동시 필드 갱신과 디스크 재열기, 손상/미래 설정의 안전한 복구, 화면 기본값 복원 후 암호화 대화·동의 보존을 검사합니다. `AppearanceUiTest` 1개는 설정 진입, 글꼴·크기·프리셋, 잘못된 HEX 거절, 직접 HEX 적용, Activity 재생성 후 값 유지, 기본값 복원 후 대화 보존을 확인합니다.

첫 UI 시험은 TextField의 라벨·안내문까지 합친 문자열을 기대값과 비교해 실패했습니다. 당시 복원된 실제 입력값은 이미 `#123456`이었으며, 검사를 정확한 `EditableText` 의미 속성으로 수정한 뒤 전체 11개가 통과했습니다. 최종 전체 명령은 `appearance-verification.log`에 기록했고 debug APK·계측 APK·release Kotlin 컴파일·Lint도 통과했습니다.

수동 검증에서는 명조·110%·크림 선택 후 앱을 강제 종료하고 다시 실행했습니다. 알려진 화면 설정 파일의 세 필드만 읽어 `SERIF`, `110`, `#F5F0E7` 유지와 실제 밝은 화면을 확인했습니다. 이어 고정폭·사용자 색상 `#273746` 적용을 확인하고 `SANS`, `100`, `#0C1018`로 복원했습니다. 캡처 `screenshots/mira-appearance-controls.png`, `mira-appearance-light.png`, `mira-appearance-custom.png`, `mira-appearance-custom-settings.png`를 남겼습니다. 모델 API는 호출하지 않았습니다.

## 추천 스타일 추가 검증

`curated-styles-build.log`는 추천 조합 변경 후 핵심/화면 정책 JUnit(총 46개), debug/계측 APK, release Kotlin, Lint 검증 결과입니다. `curated-styles-device.log`는 Android 계측 12개 통과 결과입니다. 새 `curatedStylesKeepReadingSizeAndReflectManualChanges` 시험은 140% 글자 크기에서 네 조합을 선택하고 글꼴·HEX·크기 유지, Activity 재생성 후 종이 스타일 선택 유지, 개별 글꼴 변경 후 추천 선택 해제와 사용자 조합 안내를 확인합니다. 새 세이지 색상도 기존 대비 JUnit에 포함했습니다. 시스템 글자 배율이나 모든 단말 조합을 새로 검증한 결과는 아닙니다.

기본 글자 크기의 추천 카드 전체와 종이·세이지를 적용한 첫 화면을 가상 기기에서 직접 캡처하고 시각 확인했습니다. `screenshots/mira-curated-styles.png`, `mira-curated-paper-settings.png`, `mira-curated-paper-home.png`, `mira-curated-sage-home.png`에 남겼고 확인 후 화면 설정을 기본값으로 복원했습니다. 실제 모델 요청은 수행하지 않았습니다.

## 취소 저장 경계 추가 검증

`cancellationAfterResponseDiskWriteDoesNotRestoreReplyOnRestart`는 수정 전 재시작 후 `[USER, MIRA]`가 복원돼 실패했습니다. `cancellationCleanupStorageFailureFailsClosed`도 정리 쓰기 실패 시 차단하지 않아 실패했습니다. 취소 정리를 RAM과 디스크에 함께 반영하고 실패를 닫힘 상태로 처리한 뒤 두 회귀와 기존 40개가 통과했습니다. 이 모의 저장소 회귀는 실제 ChatSession을 실행하지만 모델은 모의입니다.

`cancelledReplyIsAbsentAfterEncryptedDatabaseReopens` 계측은 실제 Room·Keystore로 응답 저장을 완료한 지점에서 취소 타이밍을 제어하고 DB를 닫았다 재열어 사용자 원문만 남는지 확인합니다. 합성 엔진의 `Provider.ON_DEVICE` 표시는 실제 모델 사용 증거가 아닙니다. 기존 12개와 함께 계측 13개가 통과했습니다. red/green 로그는 `implementation-review-cancellation-red.log`, `implementation-review-cancellation-green.log`입니다.

최신 APK를 별도 실행해 Firebase 설정 없음 안내·생성 답변 없음·저장 꺼짐·강제 종료 후 무동의 입력 비복원도 확인했습니다. `implementation-review-runtime.json`과 `.log`에 기록했으며 모델 API는 호출하지 않았습니다.

## 실패를 재현한 뒤 수정한 기록

- 초기 정책 테스트: 15개 중 미구현 동작 7개 실패 → 정책 구현 후 통과.
- 독립 검토 회귀: 39개 중 동의·취소·손상 저장소 4개 실패 → 수정 후 39개 통과.
- 응답 수락 대기 중 취소 추가 회귀: 40개 중 1개 실패 → 수락 구간까지 취소 정리를 확대해 40개 통과.
- 초기 Kotlin 2.2 빌드: 현 ML Kit 의존성의 2.4 메타데이터 불일치로 실패. Kotlin 2.4, 호환 R8, Room 처리기 metadata 2.4를 고정한 뒤 Android 빌드 통과.

최초 실패를 실제 통과처럼 재분류하지 않았습니다. 현재 최종 결과는 위 통과 수치이며 원 로그는 별도 파일로 남겼습니다.

## 남은 경고와 한계

Lint 경고는 `GradleDependency`, `NewerVersionAvailable`, `KaptUsageInsteadOfKsp`, `UseKtx`입니다. 기존 경고 11개에 SharedPreferences KTX 제안 1개가 추가됐습니다. 저장 성공 여부를 확인하기 위해 직접 `commit()`의 반환값을 검사합니다. 검증한 버전을 고정했으며 경고를 숨기거나 최신 버전으로 무조건 변경하지 않았습니다. Gradle 8.14는 Kotlin 플러그인에서 향후 지원 종료 예고 경고가 있고, 기존 SDK 도구의 XML 스키마 경고도 관찰했습니다. 현재 빌드 실패는 아닙니다.

가상 기기 첫 부팅에서 System UI/Phone/GMS 응답 지연 이벤트가 관찰되었습니다. 앱 ANR로 판정할 근거로 사용하지 않았으며 가상 기기의 장시간 안정성·물리 단말 성능을 검증했다고 주장하지 않습니다. 실제 App Check 토큰 교환, Nano 다운로드, 메모리/열/배터리, 프로세스 강제 종료 중 DB 쓰기, 키 분실 복구, 물리적 데이터 소거, 사진·사용 통계 기능은 추가 평가 대상입니다.

## 근거 산출물

- `final-verification.log`, `release-compile.log`: 실제 Gradle 명령 출력.
- `core/build/test-results/test/TEST-*.xml`, `core/build/reports/tests/test/index.html`: JUnit 결과.
- `app/build/test-results/testDebugUnitTest/TEST-*.xml`: 화면 설정 JUnit 결과.
- `appearance-verification.log`: 글꼴·배경 변경 후 최종 전체 검증 출력.
- `curated-styles-build.log`, `curated-styles-device.log`: 추천 스타일 변경 후 빌드·단위 테스트·실제 가상 기기 계측 결과.
- `app/build/outputs/androidTest-results/connected/`: 실제 계측 XML 결과.
- `app/build/reports/androidTests/connected/debug/index.html`: Android 계측 HTML.
- `app/build/reports/lint-results-debug.html`, `.xml`: Lint 세부 결과.
- `app/build/outputs/apk/debug/app-debug.apk`: 검증용 APK.
- `screenshots/mira-api36.png`: 가상 기기 화면.
- `screenshots/mira-design-*.png`: 개선된 첫 화면·채팅·설정·개인정보·기억·320dp/130% 키보드 화면의 실제 캡처.
- `verification-summary.json`: 최종 테스트 합계·검증 구분·APK SHA-256.
- `implementation-review-*.log`, `implementation-review-*.json`, `implementation-review-appcheck-*.txt`: 전체 구현 검토와 수정 후 최종 결과.
