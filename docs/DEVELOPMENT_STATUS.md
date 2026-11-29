# 개발 상태 — 2026-11-29 (한국 시간)

사진 중복·인물 정리와 추억 퀴즈, 문서 격리·OCR, 캡처 검색과 가림 공유, 공유 릴레이, 알림 브리핑은 [기능별 에뮬레이터 검증](FEATURE_VERIFICATION_2026-11-28.md)에 정리했다. 실제 한국어 퀴즈와 영어 모험 생성은 [클라우드 게임 검증](CLOUD_GAME_DIRECTOR_VERIFICATION.md)에 기록했다.

클라우드 장면·게임과 디버그 App Check 토큰 교환은 기존 실측 기록이 있다. 실기기 Nano 4, 운영 Play Integrity·서버 강제 적용, 공개 제출 자료는 남아 있다.

11월 29일 로컬 검사에서 core 229개와 앱 단위 테스트 317개가 통과했다. Gradle 8.14.4로 디버그 앱·계측 APK를 빌드했다. 후속 정리로 Lint 경고가 35개에서 25개로 줄었고 오류와 참고는 0개다. 범용 디버그 APK는 275.6 MiB이며 ABI별 디버그 APK는 ARM64 105.6 MiB, x86_64 138.1 MiB다. 채팅·아바타 등 오프라인 API 36 선택 계측은 최종 43개 통과, 실패 0개, 조건 불충족 3개였다. x86_64 APK도 설치해 채팅 시작 문구 검사를 통과했다. 후속 점검에서 기본 빌드와 대회 영어 전용 빌드의 선택 계측이 각각 2건 통과했다. 이 점검 후 다시 빌드한 기본 APK는 278.8 MiB다. [검증 요약](verification-summary.json)

## 11월 16일까지의 개발 기록

홈 화면 아이콘 점검 5개를 수정했습니다. 저장 실패 재시도·처리 중 중단·복구 경고·시험 대기시간·중복 갱신을 보완하고, 저장 완료 직후 ViewModel 취소도 처리합니다. 앱 debug 169개 재실행·core 123개 결과 재사용·최종 에뮬레이터 27개 통과, debug/test APK 성공·Lint 오류 0/경고 9입니다. [수정·검증 기록](HOME_SHORTCUT_POLISH.md).

선택한 MIRA 얼굴의 홈 화면 바로가기와 별도 동의 기반 아이콘 공포 연출을 추가했습니다. core 123개·앱 debug 158개·API36 에뮬레이터 20개(새 기능 6개 포함)가 통과했고 debug/test APK 성공·Lint 오류 0/기존 경고 9를 확인했습니다. 실제 홈 앱의 추가 확인·이미지 갱신·원상 복구·앱 실행은 합성 이미지로 검증했습니다. S25+ 및 실제 Gemini 결합 검증은 대기 중입니다. [사용 방법·검증·한계](PERSONAL_HOME_SHORTCUT.md).

클라우드 자동 감독은 기존 자동 설계·검증·실행 경로를 확인했고, 실제 Firebase 생성 1회와 로컬 검증을 확인하는 전용 계측 검사를 추가·컴파일했습니다. 현재 요금제 확인 대기로 실제 요청은 0회이며 기본 APK의 클라우드/이미지 비활성 상태를 유지합니다. [실제 연결 검증 준비](CLOUD_DIRECTOR_LIVE_CHECK.md).

대화 성격 지침과 설정 끝 스크롤의 늘어남·상세창 닫힘·복귀 위치를 수정했습니다. core 123개·앱 debug 144개와 에뮬레이터 설정 10개가 통과했고, debug APK·계측 APK·Lint 오류 0개를 확인했습니다. S25+용 모델 요청은 PREVIEW_FAST로 맞췄으며 실제 새 모델 응답·실기기 스크롤 재검증은 대기 중입니다. [최신 수정·검증](PERSONALITY_SETTINGS_FIX_2026-11-16.md).

외형 설문의 회전 복귀와 저장소 오류 복구를 수정했습니다. [최신 버그 점검·검증 결과](BUG_AUDIT_2026-11-15.md)를 확인하세요.

첫 실행 외형 질문과 후보 3장 선택 흐름을 추가했습니다. [기능·검증·실제 생성에 필요한 준비](FIRST_RUN_AVATAR_ONBOARDING.md)를 확인하세요. 실제 클라우드 이미지 생성은 아직 검증하지 않았습니다.

개발자 **SUNGHO CHOI**, 현재 패키지 **`com.aislebyte.mira`**, 프로젝트 **`D:/Project/MIRA`**. [패키지·폴더 변경과 최신 검증](IDENTITY_MIGRATION.md)을 확인하세요. 과거 로그·해시 원본은 당시 식별자를 유지합니다.

앱 이름은 **MIRA**, 풀네임은 **MIRA-Memory-Integrated Relationship Assistant**로 변경했습니다. 기본·한국어 앱 라벨과 앱 정보·설정 안내에 반영했고 debug APK 라벨을 확인했습니다. 이름 변경 검증 당시 debug 빌드·계측 컴파일·Lint 오류 0/경고 8, 제출 점검 도구 12개가 통과했습니다. 이후 검증 수치는 아래 최신 기록을 따릅니다. 패키지는 `com.aislebyte.mira`이며 Firebase 프로젝트 표시 이름·앱 닉네임은 `MIRA`를 사용합니다. [이름 변경 검증](mira-name-results.json). 이번 3단계 공포 작업에서 unsigned release도 다시 빌드했습니다.

## 결과 구분

현재 구현과 최신 증거는 다음처럼 구분합니다. 아래 기능별 과거 실행 수치는 이력이며 서로 합산하지 않습니다.

| 대상 | 현재 확인된 상태 |
|---|---|
| 최신 AI 자동 장면 감독 | 허용 효과 2–4개의 순서·시간·스타일 설계 → 검증 → 기기 내 반응 → 자동 재생/복구 연결. 별도 기본 꺼짐·세션 전용, 중단 후 다음 강도 제한. core 121개·앱 debug/release 각 123개 통과. 전체 계측 85개 중 83개 통과·2개 skip, 큰 글꼴 11/11. APK 3종 성공·Lint 오류 0·경고 17/8. 실제 Firebase/Nano/App Check·S25+는 미검증. [구현·검증](AUTOMATIC_SCENE_DIRECTOR.md) |
| 최신 문자·화면 공포 확장 | 균열·메아리·신호 끊김, 별도 허용 화면 잔상/주사선/허구 자막, 접근성 원문 유지. 데모 강도 1 고정 결함 수정. core 99개·앱 debug/release 각각 120개 통과. 전체 계측 81개 중 79개 통과·2개 skip, 선택 검사 8/8. 이후 시험 보완 후 기본 통합 3/3·큰 글꼴 12/12. APK 3종 성공·Lint 오류 0·경고 17/8. 실제 모델·실기기 미검증. [설명·검증](HORROR_VARIETY.md) |
| 최신 3단계 공포 검증 | 현재 아바타 220ms 확대·문자 표시 선택·상황별 선택 알림 연결. 새 확대/알림은 기본 꺼짐·실행 중만 유지. 앱 debug/release JUnit 각 110개 통과, core 98개는 UP-TO-DATE. 전체 계측 76개 중 74개 통과·2개 skip, 큰 글꼴 12/12. 실제 Android 알림 게시·취소와 권한 거절 확인, 자연 알람 시점·실기기·Gemini 미검증. debug/release/test APK 성공, Lint 오류 0·경고 17/8. [구현·한계](STAGE3_HORROR_EFFECTS.md) |
| 최신 대회 준비 검증 | 로드맵·MIRA 영문 자료·시연/증거/고지 초안·제출 메타데이터 정리. 제출 도구 31개·Firebase 도구 14개 통과. Gradle verify 94개 중 5개 실행. JUnit 결과 재사용, 앱/시험 소스·debug APK 유지. Lint 오류 0·경고 17. 실제 추론·계측 실행 없음 |
| 최신 설정 준비 검증 | Firebase 로컬 도구 14개·기존 제출 점검 12개 통과. APK 3종·계측 컴파일·Lint 오류 0/경고 각각 8. JUnit 결과 재사용. 새 App Check 계측은 opt-in으로 컴파일만 확인 |
| 최근 전체 회귀 이력 | 검토 5개 개선점 수정: core 98개, 앱 debug/release 각각 99개 통과. 네트워크 차단 전체 계측 68개 중 67개 통과·설치 관리 1개 skip. 작은 화면·큰 글씨 8/8. 이후 추가된 App Check 검사는 이 실행에 포함되지 않음 |
| 한국어 음성 모델 | 전용 API36 에뮬레이터에 STT 37.57MB·TTS 약 12MB 설치. 이후 네트워크 차단 선택 계측 7/7 통과 |
| 실제 음성 엔진 | 한국어 TTS 134,060 bytes, 알려진 합성 PCM의 실제 온디바이스 STT 한글 내용 일치. 사람의 마이크·청취·실휴대폰 품질 미검증 |
| Firebase/Gemini | 로컬 설정 도구·debug 지문·S25+ 연결 안내 준비. 새 콘솔 프로젝트·실제 설정 파일·debug 토큰 등록 대기. 실제 토큰 교환·Gemini 추론·모델 버전·서버 적용 미검증 |
| 제출 자료 | 영문 설명·설치/시험 안내·3분 이내 시연 구성안 초안 준비. 공개 라이선스·저장소·영상·실제 추론 증거는 미완료 |
| 음성 모델 대체 | 오픈소스 후보 조사만 수행. 새 모델은 추가하지 않았고, 보조 STT/TTS 대회 허용 범위는 주최측 확인 전 |

최신 UI 개선과 공식 참고 자료는 [챗봇 앱 참고 조정](CHAT_APP_REFERENCE_REFRESH.md)에 기록했습니다. 넓은 입력 영역과 별도 조작 줄·한도 표시, 답변 조작 피드백, 공통 헤더와 외형·음성 흐름을 정리했습니다. 앞선 [설정 화면 개편](SETTINGS_REDESIGN.md)의 상세 탐색·복귀·시스템 바와 [음성·채팅 다듬기](VOICE_CHAT_POLISH.md)의 초안 보존·길이 초과 시 미소비·고정 중지 버튼은 유지했습니다.

앞선 제출 점검 도구의 엄격 모드 누락 필드·앱 식별자 대소문자·종료 코드 문제 수정과 회귀 12개는 `dev.ps1 test/verify`에 연결돼 있습니다. 해당 작업에서는 앱·테스트·core 코드를 유지했으며 [추가 기능 재검증](FEATURE_VERIFICATION.md)에 당시 실제 실행 결과를 기록했습니다.

[한국어 음성 근거](KOREAN_VOICE_VERIFICATION.md) · [검증 기록](TEST_RESULTS.md) · [확정 요건과 제출 준비](SUBMISSION_READINESS.md). `dev.ps1 readiness`는 파일과 기존 기록만 확인하며 모델 호출이나 적격 판정을 하지 않습니다.

최신 [허용 데이터 활용·기억 검색](DATA_USABILITY.md)은 기존 데이터의 동의·활용 상태를 모아 보여주고 회상 동의 없이 저장 기억을 검색·관리하도록 개선했습니다. 새 Android 권한은 추가하지 않았으며, 일정·문서 등 새 연결 범위는 선택 대기 중입니다. 실제 모델 대화는 Firebase 설정과 지원 기기 검증이 여전히 필요합니다.

최신 [코드 검토 개선점 수정](FIVE_REVIEW_FIXES.md)은 긴 기억의 원문·전체 용량 제한을 지키며 배분을 개선하고, 기억 수정 성공 확인·실패 시 입력 보존·재시도를 연결했습니다. 상태 확인의 중복·시간 초과·다운로드 경합과 중첩 설정 Back도 검증했습니다. 실제 모델·실휴대폰 검증은 여전히 미완료입니다.

## 기능별 검증 이력

최신 [대회 기준 준비](CONTEST_PREPARATION_RESULTS.md)는 Firebase/App Check와 실제 로컬·클라우드 연결을 우선으로 재정렬하고 영문 자료·실제 증거·기간 중 작업 고지를 준비했습니다. 제출 URL·영상 길이는 아직 null이며 읽기 전용 점검기는 형식 확인과 실제 공개/추론 검증을 구분합니다. 문서·도구 준비를 참가 적격 또는 실제 Gemini 성공으로 표시하지 않았습니다.

최신 [Firebase·App Check 로컬 준비](FIREBASE_PREPARATION_RESULTS.md)에서는 실제 설정을 가장하지 않고 파일 검사·가져오기·서명 지문과 명시적 토큰 교환 검사를 준비했습니다. [사용자 작업 안내](FIREBASE_SETUP_KO.md)를 따라 새 프로젝트와 실제 Android 설정 파일을 준비해야 합니다. 앱·core 본문과 개인 대화 ONLY_ON_DEVICE 경계는 유지했습니다.

최신 사용량 질투 이벤트: 별도 앱 동의·OS 사용정보 접근·전면 확인·로컬 임계값/재시작 쿨다운과 기존 공포 파이프라인을 연결했습니다. 저장 중 OS 접근 회수도 화면 공개 전에 롤백합니다. 단위 테스트 148개와 release 재검증 53개, Android 계측 38개, debug/release/test APK와 Lint(오류 0, 경고 16/7)가 통과했습니다. 실제 OS API/권한과 합성 사용량/모의 모델을 구분했으며, 실제 다른 AI 앱의 양성 사용과 실제 모델은 미검증입니다. [사용량 이벤트 보고서](APP_USAGE_JEALOUSY.md)를 따릅니다.

최신 로컬 기억 회상 개선: 한국어 조사·문장부호·Unicode·영문 토큰 매칭, 일반 표현 오탐 감소, 동의/출처/명시적 정정 우선 검사, 재열기와 무관한 순서·중복 제거를 적용했습니다. 프롬프트에는 온전한 기억·출처만 넣습니다. core 80개+app 23개=103개 단위 테스트와 release 재검증 23개, Android 계측 33개 및 APK·Lint 검증이 통과했습니다. 실제 모델 회상 품질과 최우선 이미지 생성의 실제 호출은 아직 미검증입니다. [기억 회상 개선 보고서](MEMORY_RECALL_IMPROVEMENTS.md)에 근거와 한계를 기록했습니다.

최신 사용자 생성 아바타: 앱에서 외형 설명과 그림 스타일로 클라우드 이미지를 요청하고 미리보기·직접 적용·기기 저장·기본 벡터 복원하는 경로를 추가했습니다. 이미지 전송 허용과 빌드 플래그는 서사와 분리했고 기본값은 꺼짐입니다. 서로 다른 단위 테스트 89개, release 중복 23개, Android 계측 32개 및 APK·Lint 검증을 통과했습니다. 실제 생성은 설정/과금 승인 전이라 미실행입니다. [구현·검증 보고서](CLOUD_AVATAR_IMPLEMENTATION.md)와 [변경된 개발 순서](DEVELOPMENT_ROADMAP.md)를 따릅니다.

최신 로컬 저장 개선: 전체 대화·기억 재암호화/교체를 변경 행 저장으로 바꿨습니다. 동일 스냅샷은 쓰기 0회, 대화 120개에 1개 추가 시 대화 행 변경은 241회에서 1회로 줄었습니다. core 66개, app debug/release 각 14개, Android 계측 27개와 APK·Lint 검증을 통과했습니다. 동의 철회·취소·손상/중복·롤백·대량 삭제도 검사했습니다. 전체 기록 읽기·선형 비교는 남으며, 자세한 근거는 [로컬 저장 개선](LOCAL_STORAGE_IMPROVEMENTS.md)을 따릅니다.

최신 통합 마일스톤: 일반 답변→추상 서사→검증→비공개 후속 반응→아바타/Unicode→복구/계속 대화를 연결했습니다. core 66개, app debug/release 각 14개, Android 계측 17개 통과, debug·unsigned release·계측 APK 빌드 통과입니다. 사용자/OS 모션 감소, 잘못된 제안·지연 결과·중간 취소와 순서도 검사했습니다. 실제 모델/서버 App Check는 미검증이며 [통합 경험 보고서](INTEGRATED_MIRA_EXPERIENCE.md)에 구현과 차단 요인을 구분했습니다.

이전 전체 구현 검토: 취소된 응답이 디스크 저장 직후 재실행 시 복원되는 결함을 회귀 실패로 재현하고 수정했습니다. core 42개, app debug/release 각 6개, Android 계측 13개 통과, debug·unsigned release·계측 APK 빌드 통과, Lint debug 오류 0/경고 12·release 오류 0/경고 3입니다. 실제 Room 재열기 회귀와 App Check 제공자/의존성 분리를 확인했으며 모델 실행과 서버 App Check는 미검증입니다. [전체 구현 검토](IMPLEMENTATION_REVIEW.md)에 근거와 남은 복잡성을 정리했습니다.

1차 초기 개발 재검증 기록(2026-11-14): 제품 코드 변경 없이 빌드 작업 113개를 재실행해 단위 테스트 46개·APK·release Kotlin·Lint(오류 0/경고 12)를 확인했고 Android 계측 12개도 재실행해 통과했습니다. 설정 없는 기기 AI의 안내와 무동의 대화의 강제 종료 후 비복원도 직접 확인했습니다. 실제 추론은 여전히 미검증이며 이 회차의 판정은 [초기 개발 검증 보고서](INITIAL_DEVELOPMENT_VERIFICATION.md)를 따릅니다.

| 마일스톤 | 구현·검증 상태 | 외부 의존·제한 |
|---|---|---|
| Phase 0 환경·Firebase 타당성 | 새 Android 프로젝트, Gradle Wrapper, 실제 Firebase 의존성·개별 어댑터, debug/release 별 App Check, 빌드 검증 | Firebase 프로젝트 설정 없음. 실제 추론의 타당성 검증은 완료되지 않음 |
| Phase 1 최소 MIRA | Compose 채팅, 한국어/영어 전환, 세 단계, 기본 감정·관계 상태, 순서/중복 제어, 가벼운 아바타, 미지원/설정 없음 안내, 명시적 데모 | 실제 Nano 대화 품질·속도·지원 단말 평가 전 |
| Phase 2 로컬 기억 | Room 기록/기억 분리, 사용자 발언 출처, 명시적 저장·회상 동의, 수정·삭제, 버전 무효화, Keystore 필드 암호화 | 단일 기기 로컬 프로필. 의미 검색·자동 추출·물리적 삭제 보장은 없음 |
| Phase 3 서사·연출 기반 | 추상 클라우드 계약·스키마, 엄격 파서/검증, 질투 트리거·표시 glitch·Unicode 장식·아바타 정지·자동/즉시 복구 | 클라우드 어댑터는 컴파일만 검증. 실제 요청 꺼짐. 실단말 시연·별도 허구 복구 화면은 미완료 |
| Phase 4 선택 개인화·음성 | 네 가지 추천 스타일·글꼴/배경, 아바타 생성/적용 경로, UsageStats 선택 동의·로컬 집계, 로컬 STT/TTS·근사 입 움직임 구현 | 실제 클라우드 이미지 생성·다른 AI 앱 양성 사용·사람의 마이크 품질 미검증. Photo Picker·사진 기억 미구현. 단계 3 진입에 선택 권한 불필요 |

## 생성·변경 파일

- 프로젝트: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, Gradle Wrapper, 모듈별 Gradle, `.gitignore`, `dev.ps1`, 로컬 SDK 설정.
- core: `Models.kt`, `Policy.kt`, `ChatSession.kt`, `PolicyTest.kt`, `SessionTest.kt`.
- Android: `MiraApplication.kt`, `MiraViewModel.kt`, `MainActivity.kt`, `ai/FirebaseEngines.kt`, `data/KeystoreCipher.kt`, `data/MiraDatabase.kt`, `data/RoomLocalStore.kt`, `ui/MiraScreen.kt`, `ui/MiraAvatar.kt`.
- 보호·리소스: debug/release `AppCheckInstaller.kt`, AndroidManifest, 앱 이름, 원본 벡터 아이콘, 클라우드 백업·단말 전송 제외 규칙.
- 계측: `PrivacyStorageTest.kt`, `ChatSmokeTest.kt`.
- 문서: README, AGENTS, ARCHITECTURE, DEVELOPMENT_STATUS, TEST_RESULTS, LEGACY_LESSONS_APPLIED, 구현 계획, 실제 실행 로그·스크린샷.

`D:/Project/MIRA`는 착수 당시 존재하지 않아 새 프로젝트와 로컬 `develop` Git 저장소를 만들었습니다. 기존 커밋·기존 사용자 코드를 덮어쓰지 않았습니다. 커밋·push·배포·게시를 수행하지 않았습니다.

## D드라이브 개발 환경

기존 Android Studio `D:/Android/Android Studio1`, Java 21.0.10, SDK `D:/Android/Sdk`, Gradle 캐시 `D:/DevCaches/gradle`을 재사용했습니다. 새 테스트 가상 기기와 데이터는 `D:/Android/AVD/MIRA_API36.avd`에 두었습니다. 추가 Android Studio나 시스템 이미지를 C드라이브에 설치하지 않았고, 기존 C드라이브 환경을 이동하지 않았습니다. `dev.ps1`은 프로세스 범위에서 D드라이브 도구 경로를 설정합니다.

기존 SDK의 Android 36 Google Play x86_64 이미지와 WHPX를 사용했습니다. 최초 비상승 ADB 서버 시작은 실패했으나 도구 승인 범위에서 다시 시작한 뒤 가상 기기가 연결되었습니다. 가상 기기 첫 부팅의 System UI/Phone/GMS 응답 지연 이벤트가 있었으며, 계측시험은 이후 부팅 완료 상태에서 실행했습니다. 실휴대폰 성능 검증으로 일반화하지 않습니다.

## 참조와 누락 문서

사용자 실행 요청과 `D:/Project/aiproject/exports/LEGACY_CHATBOT_KNOWLEDGE_TRANSFER.md`를 읽었습니다. 착수 시 기존 target AGENTS, `MIRA_CODEX_DEVELOPMENT_PLAN.md`, `MIRA_개발계획서_한국어.md`, target 내 legacy 보고서는 없었습니다. 누락 문서로 개발을 중단하지 않고 새 AGENTS와 현 상태 문서를 만들었습니다. 레거시 프로젝트의 코드·서버·데이터는 수정하지 않았습니다.

## 수정한 주요 결함

독립 검토 후 모의 저장소를 지연시켜 동의 토글 간 철회 복원, 취소 중 Mutex 경쟁, 추론 후 응답 수락 대기 중 취소, 복호화 실패 시 삭제 차단을 실제 JUnit 실패로 재현했습니다. 최신 동의의 필드별 잠금 갱신, 전체 수락 요청 구간의 NonCancellable 취소 정리, 복호화 없는 명시적 빈 스냅샷 삭제로 수정했습니다. 화면 확인에서는 아바타 그리기 범위와 어두운 상태 표시줄 대비도 조정했습니다.

## 디자인 개선

채팅 화면의 정보 우선순위·간격·명암을 정리했습니다. 잉크색 바탕과 단계별 세이지/라벤더/로즈 포인트, 머리카락·눈·의상을 분리한 원본 벡터 MIRA, 발신자별 말풍선, 전송 아이콘과 IME 전송, 자동 전송하지 않는 시작 제안, 스크롤 가능한 설정·기억 하단 패널을 적용했습니다. 키보드·작은 화면·큰 글꼴에서는 큰 인사 영역을 줄입니다. 데모는 입력 중에도 명시적으로 표시하며 개인정보 동의 콜백·삭제 확인·즉시 복구·종료 경로를 보존했습니다.

디자인 변경 전 화면·소스는 `docs/design-before`에 보존했습니다. 새 외부 UI 의존성이나 이미지 서비스를 추가하지 않았습니다. Android 계측은 기존 5개에 시작 제안·영문 키보드 조작 2개를 더해 7개 통과했습니다.

추가 요청에 맞춰 채팅 중심으로 한 번 더 다듬었습니다. 큰 캐릭터 소개 영역과 반복 안내를 작은 상단 메뉴로 줄이고, AI 답변은 넓은 문단형으로, 사용자 발언은 오른쪽 말풍선으로 구분했습니다. 상단 기기 AI/스크립트 데모 선택, 텍스트 선택·원문 복사, 여러 줄 입력, 응답 준비 표시를 연결했습니다. 추론·저장소·동의·공포 정책은 변경하지 않았으며 최신 캡처는 `docs/screenshots/mira-chat-*.png`입니다. 새 메뉴·복사 검증을 포함한 계측 7개가 통과했습니다.

## 글꼴·배경 사용자 설정

설정의 `글꼴 · 배경 꾸미기`에서 내장 글꼴 3종, 90–140% 글자 크기, 배경 프리셋 6종과 직접 HEX 입력을 제공합니다. 밝은 배경과 임의 색상에 맞춰 글자·말풍선·입력창·패널·상태 표시줄 명암을 조정합니다. 기기의 한국어 글꼴 fallback과 시스템 글자 배율을 존중합니다.

화면 설정은 별도 로컬 저장소에 보관하며 대화·기억·동의와 분리했습니다. 화면 기본값 복원이 대화를 지우지 않는지 계측으로 확인했습니다. 기존 core 40개와 색상 정책 6개 단위 테스트, 총 11개 Android 계측이 통과했습니다. 실제 앱을 강제 종료·재실행해 명조·110%·크림 선택이 유지되는 것도 확인했고, 고정폭·직접 HEX 적용 후 기본값으로 복원했습니다. 새 캡처는 `docs/screenshots/mira-appearance-*.png`, 전체 검증 로그는 `docs/appearance-verification.log`입니다. 추론 경로와 개인정보 정책은 변경하지 않았습니다.

## 추천 스타일

추가 요청에 따라 기본 다크·따뜻한 종이·편안한 세이지·고요한 밤 네 가지 글꼴/배경 조합을 실제 색상의 미리보기 카드로 제공합니다. 한 번 누르면 두 필드를 함께 저장하며 기존 글자 크기는 유지합니다. 개별 수정 후 추천 조합과 달라지면 사용자 조합으로 표시합니다. 추천 스타일은 별도 ID를 저장하지 않으므로 기존 설정과 호환됩니다.

추천 색상도 기존 대비 시험에 포함했습니다. 140% 크기에서 네 카드 적용·크기 유지·Activity 재생성 후 선택 복원·개별 수정 후 선택 해제를 추가 검증해 Android 계측 총 12개가 통과했습니다. 단위 테스트는 46개이며 debug/계측 APK·release Kotlin·Lint 검증을 유지했습니다. 최신 로그는 `curated-styles-build.log`, `curated-styles-device.log`입니다.

## 실제 Firebase 상태와 필요한 사용자 작업

실제 Firebase/Gemini 클라우드 추론 **미검증**, 실제 Gemini 온디바이스 추론 **미검증**, Gemini를 포함한 실휴대폰 end-to-end **미검증**입니다. Firebase 생성형 API 호출은 수행하지 않았습니다. Android 한국어 음성 엔진의 로컬 합성/합성 PCM 인식은 실제로 실행했으며 Gemini 증거와 구분합니다.

다음 우선순위는 실제 단말 연결입니다. 사용자가 Firebase Android 앱 `com.aislebyte.mira`를 등록하고 AI Logic·App Check를 설정한 뒤 실제 `app/google-services.json`을 제공해야 합니다. debug App Check 토큰은 콘솔에 직접 등록해야 하며 공유 문서에 넣지 않습니다. 공식 지원 휴대폰의 AICore·모델 준비 상태를 확인하고 한국어 다중 턴·실제 모델 버전·지연을 평가해야 합니다. 클라우드 검증은 별도의 호출 승인 후에만 활성화합니다.

현재 세부 검증 결과와 실행한 명령은 `TEST_RESULTS.md`를 따릅니다. 데모 성공은 모델 성공으로 표시하지 않습니다.


