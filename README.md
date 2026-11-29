# MIRA

MIRA는 개인 정보를 기기 안에서 다루는 AI 도우미입니다. 글리치 모드에서도 대화는 평소처럼 이어집니다. 답변이 끝난 뒤 커서가 엉뚱한 곳에 나타나거나, 지워진 글자의 잔상이 다른 말풍선에 남는 식으로 인터페이스가 공포의 무대가 됩니다.

외형 설문의 회전 복귀와 저장소 오류 복구를 수정했습니다. [최신 버그 점검·검증 결과](docs/BUG_AUDIT_2026-11-15.md)를 확인하세요.

첫 실행 외형 질문과 후보 3장 선택 흐름을 추가했습니다. [기능·검증·실제 생성에 필요한 준비](docs/FIRST_RUN_AVATAR_ONBOARDING.md)를 확인하세요. Sprint 3 에뮬레이터에서 실제 클라우드 이미지 후보 3장을 생성하고, 선택한 후보가 다시 로드되는 것을 확인했습니다. [검증 기록](docs/FEATURE_VERIFICATION_2026-11-28.md)

개발자 **SUNGHO CHOI**, 현재 패키지 **`com.aislebyte.mira`**, 프로젝트 **`D:/Project/MIRA`**. [패키지·폴더 변경과 최신 검증](docs/IDENTITY_MIGRATION.md)을 확인하세요. 과거 로그·해시 원본은 당시 식별자를 유지합니다.

**MIRA-Memory-Integrated Relationship Assistant**

[English overview and setup](README_EN.md)

Firebase Hybrid AI Hackathon 2026을 위한 Android 심리 공포 챗봇 MVP. 화면 효과와 별도 허용한 앱 밖 알림은 허구의 연출이며 사용자는 언제든 중단하거나 나갈 수 있습니다.

## 개발 도구 경로

사용자 요청에 따라 기존 D드라이브 도구를 사용합니다. C드라이브의 기존 설치·캐시는 이동하지 않았습니다.

| 구성 | 경로 |
|---|---|
| 프로젝트 | `D:\Project\MIRA` |
| Android Studio / Java 21 | `D:\Android\Android Studio1` / `jbr` |
| Android SDK | `D:\Android\Sdk` |
| Gradle 전역 캐시 | `D:\DevCaches\gradle` |
| 프로젝트 작업 캐시·빌드 | 프로젝트 `.gradle`, `core/build`, `app/build` |
| 전용 테스트 AVD | `D:\Android\AVD\MIRA_API36.avd` |

Android Studio에서 이 폴더를 엽니다. 로컬 SDK 경로는 Git에서 제외한 `local.properties`에 설정했습니다. 다음 스크립트는 프로세스에만 D드라이브 경로를 적용하며 전역 사용자 환경을 바꾸지 않습니다.

```powershell
.\dev.ps1 test      # 제출 점검 도구 회귀 검사 + core·앱 JUnit, 모델 호출 없음
.\dev.ps1 verify    # 점검 도구 검사, JUnit, debug APK, 계측 APK 컴파일, Android Lint
.\dev.ps1 build
.\dev.ps1 studio
.\dev.ps1 readiness # 외부 접속 없이 제출 준비의 누락·미검증 항목 표시
```

## 처음 실행

실제 Firebase 설정 파일 없이도 앱과 스크립트 데모를 사용할 수 있습니다. 기본값은 **실제 온디바이스 경로, 저장 꺼짐, 공포 연출 꺼짐, 클라우드 꺼짐**입니다. 설정이 없는 실제 추론 요청은 설정 필요 안내로 끝납니다. AI 응답처럼 보이는 대체 문장을 자동 생성하지 않습니다.

UI를 시험하려면 상단 `MIRA` 메뉴에서 `스크립트 데모`를 직접 선택합니다. 데모 모드는 상단에, 개별 데모 응답은 본문 옆에 표시됩니다. 설정 → **대화 모드**에서 일반 또는 글리치를 바로 고를 수 있습니다. 글리치를 선택하고 설정을 닫으면 모션이 허용된 채팅 상단이 잠시 어긋났다 돌아옵니다. 빈 채팅 화면에서도 대화 모드를 선택할 수 있습니다. 글리치 모드의 가벼운 연출은 3~7턴 간격으로 나타나며 직전 효과는 연속으로 고르지 않습니다. 데모에서 `다른 AI와 이야기했어`를 보내면 답변 한 개가 표시되고, 화면 연출이 끝나면 원문으로 대화를 계속할 수 있습니다. `즉시 복구`, 요청 취소, 앱 종료 또는 백그라운드 전환은 연출을 중단합니다. 사진 정리와 추억 퀴즈에서 갤러리에 접근할 때는 Android 버전별 사진 권한을 요청합니다. 위치 단서를 사용할 때는 사진 위치 접근을 별도로 요청합니다. 앱 사용정보는 설정에서 별도 동의와 OS 접근을 직접 허용한 경우에만 확인합니다.

모션 감소는 설정 → `글꼴 · 배경 꾸미기`에서 켤 수 있습니다. Android의 애니메이션 끄기도 반영하며, 이때 원문을 그대로 보여주고 움직임·메시지 숨김·왜곡을 억제합니다. 실제 통합 경로는 기존 클라우드 빌드 허용과 별도 서사 동의가 있어야 추상 상태를 자동 전송합니다. 기본 빌드의 데모는 실제 클라우드나 Nano를 호출하지 않습니다.

[통합 경험 검증](docs/INTEGRATED_MIRA_EXPERIENCE.md) · [명시적 데모 영상](docs/screenshots/mira-integrated-demo.mp4)

글리치 모드에서는 설정 → **대화 모드**에서 `갑작스러운 MIRA 확대`, `오류 문자 연출`, `앱 밖의 이야기 알림`을 선택할 수 있습니다. 확대와 알림은 기본적으로 꺼져 있고 이번 실행에만 적용됩니다. 확대는 공포 동의·보통 강도에서 현재 아바타를 220ms 표시하며 모션 감소 시 생략합니다. 알림에는 별도 Android 권한이 필요합니다. 현재 대화 상황에 맞춘 고정 문구를 사용하며 다른 앱 내용을 조회하거나 모델을 호출하지 않습니다. Android가 시점·배너를 결정하므로 즉시 표시는 보장하지 않습니다. [3단계 공포 구현·검증](docs/STAGE3_HORROR_EFFECTS.md)을 확인하세요.

**오류 연출 스타일**에는 문자 균열·메아리·신호 끊김과 사건마다 번갈아 고르는 `상황에 따라`가 있습니다. 별도 **화면 잔상·속삭임**을 켜면 보통 강도 사건에 옅은 균열 띠·어긋난 테두리·주사선과 짧은 허구 자막을 추가합니다. 속삭임은 문자 자막이며 추가 음성은 없습니다. 모션 감소·즉시 복구를 따르고 복사·음성·화면 읽기·기록에는 원문을 사용합니다. 데모도 선택 강도를 따르도록 수정했습니다. [효과 설명·샘플·검증](docs/HORROR_VARIETY.md).

**AI 자동 연출 감독**을 켜면 허용된 효과의 종류·순서·시간을 계획하고 검증 후 자동으로 재생합니다. 이 모드의 `상황에 따라`는 감독에게 스타일 선택을 맡기며, 직접 고른 스타일·효과 허용·강도는 지킵니다. 클라우드에는 별도 동의 후 추상 상태와 허용 효과·직전 장면 계획/중단 요약만 보냅니다. 기본 꺼짐·세션 전용이고 중단 후 다음 계획은 약한 강도로 제한합니다. Firebase 없이 직접 선택하는 스크립트 데모에서는 **모의 자동 연출**로 표시합니다. [사용 방법·검증·실제 연결 한계](docs/AUTOMATIC_SCENE_DIRECTOR.md).

대화 저장에 동의하면 **현재 대화와 이후 대화**가 기기에 암호화 저장됩니다. 기억 저장에 별도로 동의한 뒤 사용자 발언의 `이 발언 기억하기`를 누릅니다. 기억은 사용자 진술과 원문 출처를 보존하며 객관적으로 검증된 사실로 표시하지 않습니다. 설정에서 회상 허용·기억 수정·삭제·전체 삭제를 제어합니다. 저장 동의 철회 시 연결된 기록을 삭제합니다.

기본 기기 모델은 Nano 4 Fast 프리뷰입니다. 프리뷰를 사용할 수 없으면 설정 → 기기 AI·음성 진단에서 이번 앱 실행에 사용할 안정 버전을 직접 선택할 수 있습니다. 두 모델 모두 온디바이스 전용이며 다운로드는 별도 버튼으로 시작합니다.

## 나만의 MIRA 이미지 생성

설정 → **MIRA 외형**에서 그림 스타일을 고르거나 취향 질문에 답할 수 있습니다. 별도 동의와 생성 버튼으로 요청을 시작하면 정해진 외형 선택지만 Firebase에 전달합니다. 미리보기를 확인하고 적용할 PNG를 선택하면 앱 전용 백업 제외 저장소에 보관합니다.

이미지 생성은 Firebase AI Logic의 별도 클라우드 경로입니다. 기본 빌드에서는 꺼져 있어 Firebase 설정이 없는 상태에선 생성 버튼을 사용할 수 없습니다. 실제 호출·과금 승인 및 아래 Firebase/App Check 설정을 준비한 후 `-PenableAvatarCloud=true`로 빌드해야 활성화됩니다. 서사 생성의 `-PenableCloud=true`와는 별개입니다. 자동 재시도·자동 생성은 없습니다.

채팅에서 `우주 퀴즈 내줘` 또는 `Make a moon base survival game`을 입력하거나 첨부 메뉴의 **미니게임 만들기**를 누를 수 있습니다. 기기 생성은 기존처럼 오프라인으로 작동합니다. 클라우드 게임 생성을 제공하려면 Firebase AI Logic과 App Check를 설정한 프로젝트에서 `.\gradlew.bat :app:assembleDebug -PenableGameCloud=true`로 빌드하세요. 게임 생성은 공포 감독과 아바타 빌드 옵션에서 독립적입니다.

채팅에서 `클라우드로 등대 대화형 모험 만들어줘`라고 요청하거나 미니게임 메뉴에서 **클라우드 Gemini**를 선택하면 채팅 원문과 분리된 빈 칸에 공유할 가상 게임 설명을 작성한 뒤 전송할 수 있습니다. 모델에는 해당 설명, 장르, 언어와 게임 형식 지침만 전달됩니다. 앱이 설계를 검사합니다. 대화형 모험은 구조화된 응답 1회로 생성하고, 다른 형식은 검증 실패 시 최대 한 번 다시 요청합니다. 클라우드 감독은 대사와 문제, 선택에 따른 점수, 분기·합류·결말을 최대 8개 장면으로 설계할 수 있습니다. 게임 설명에 맞춰 도형의 색과 경로도 정합니다. 기기는 기존 화면 연출 엔진을 게임 영역으로 한정해 도형을 그리고, 도달할 수 없는 장면·잘못된 명령은 거절합니다. 자유 제작에서는 움직이는 맵이나 자원·턴 규칙도 설계할 수 있습니다. 퀴즈 풀이·채점, 모험의 선택과 재플레이, 게임 조작은 기기에서 진행합니다. 사진 추억 퀴즈에서 Gemini는 사용자가 요청한 경우에만 날짜·장소 중 어떤 문제를 우선할지와 보기 수(2~4개)를 제안합니다. 매번 같은 규칙 요청을 보내며 사진 선택, 촬영 정보, 위치 권한, 문제 수, 정답, 점수는 전달하지 않습니다. 출제와 채점은 오프라인에서도 기기에서 처리합니다.

기본 표정은 기기 안에서 만듭니다. 클라우드 감독과 이미지 생성을 모두 켠 빌드(`-PenableCloud=true -PenableAvatarCloud=true`)에서는 이 버전에서 생성해 적용한 AI 아바타로 **감독에게 글리치 초상화 맡기기**를 사용할 수 있습니다. 사용자가 확인하면 Gemini가 연출안을 쓰고, 이미지 모델이 그 지시로 초상화 한 장을 편집합니다. 완성되면 공포 표정으로 저장해 글리치 장면에서 다시 사용합니다. 갤러리에서 가져온 사진과 출처를 확인할 수 없는 이전 아바타는 기기에서만 처리합니다.

개발 우선순위는 [개발 로드맵](docs/DEVELOPMENT_ROADMAP.md)을 따릅니다. 실제 모델 생성 성공과 모의 제공자 테스트는 구분합니다.

## 다른 AI 앱 사용 후 나타나는 화면 글리치

설정 → **다른 AI 앱 사용에 따른 연출**에서 앱 내 허용을 켜고, Android 사용정보 접근을 직접 허용하세요. **글리치 모드**에서만 작동합니다. MIRA로 돌아와 확인을 시작한 뒤 ChatGPT/Claude/Gemini 공식 앱을 합계 2분 이상 사용하고 다시 돌아오면, 최근 15분 창과 허용 중 30분 쿨다운 안에서 기존 검증된 연출 경로를 실행합니다. 기본값은 꺼짐이며 글리치 모드 진입에 이 권한은 필요하지 않습니다.

현재 기본 빌드에서는 스크립트 데모를 직접 선택해야 모델 호출 없이 경로를 체험할 수 있습니다. 데모도 실제 사용량 조건과 OS 접근을 요구하며 가짜 사용량을 자동 만들지 않습니다. 개발 중 양성 테스트는 합성 사용량임을 별도로 표시했습니다. 실제 사용량 기반 장면은 기기 내 규칙으로 선택하고, 반응은 설치된 온디바이스 모델로 생성합니다.

앱/패키지명·사용 시간·상세 기록은 모델로 보내거나 사용 이력으로 저장하지 않습니다. 앱 내 동의를 끄면 수집과 진행 중 연출을 중단하고 로컬 확인/쿨다운 시점을 삭제합니다. Android 접근은 시스템 설정에서 별도로 회수할 수 있습니다. 자세한 [구현·검증과 집계 한계](docs/APP_USAGE_JEALOUSY.md)를 확인하세요.

## 로컬 음성 대화

채팅창의 마이크 또는 설정 → **로컬 음성 대화**에서 이번 실행의 음성 사용을 켭니다. 전용 온디바이스 STT와 설치된 오프라인 TTS만 사용하며 기본값은 꺼짐입니다. 마이크 권한을 허용한 뒤 시작을 다시 눌러야 인식합니다. 결과는 확인 후 입력창으로 가져와 수정·전송하며 자동 전송하지 않습니다. 답변 옆 스피커는 저장된 원문을 읽고, 새 답변 자동 읽기는 따로 켤 수 있습니다.

기본 아바타의 입은 재생 상태에 맞춰 움직이며 모션 감소·정지 시 닫힙니다. 생성 이미지에는 테두리 표시를 사용합니다. 앱 이탈·중단·삭제·권한/상태 변경은 음성을 취소합니다. 미지원 기기는 안내와 텍스트 채팅을 유지합니다. 실제 기기의 음성 품질·인식 성공과 정밀 립싱크는 자동화 결과로 주장하지 않습니다. [구현·검증 상세](docs/LOCAL_VOICE.md)를 확인하세요.

## 실제 Firebase 추론 설정

새 프로젝트 생성부터 S25+ 연결·App Check 등록까지는 [Firebase 설정 안내](docs/FIREBASE_SETUP_KO.md)를 따르세요. `./dev.ps1 firebase`로 로컬 상태를 확인하고 `./dev.ps1 signatures`로 현재 debug 지문을 볼 수 있습니다. [로컬 준비 검증 결과](docs/FIREBASE_PREPARATION_RESULTS.md)는 실제 서버 연결 검증과 구분합니다.

1. Firebase 콘솔에서 Android 앱 `com.aislebyte.mira`를 등록하고 AI Logic의 Gemini Developer API를 구성합니다.
2. 내려받은 실제 설정 파일을 `app/google-services.json`에 둡니다. 설정이 있을 때만 Google Services 플러그인을 적용합니다. 파일은 Git에 포함하지 않습니다.
3. App Check를 등록·적용합니다. debug는 Debug provider, release는 Play Integrity provider를 사용합니다. debug 토큰은 콘솔에 직접 등록하고 문서·Git·공유 로그에 넣지 않습니다.
4. 공식 지원 단말에서 AICore·OS·모델 준비 상태를 확인합니다. 다운로드 가능한 상태에는 앱의 다운로드 버튼을 사용합니다.
5. 실제 추론 결과·한국어 품질·대화 길이·지연을 별도로 측정합니다. 에뮬레이터나 스크립트 테스트는 Nano 검증이 아닙니다.

개인 대사는 `ONLY_ON_DEVICE`입니다. 모델 준비 실패·미지원·타임아웃에도 클라우드로 전환하지 않습니다. Nano 4를 겨냥해 `OnDeviceModelOption.PREVIEW_FAST`를 지정하되 실제 모델은 AICore가 지원 단말에 따라 선택합니다. Nano 4 사용을 강제하거나 지원하지 않는 단말에서 보장하지 않습니다.

클라우드는 기본적으로 비활성화되어 있습니다. **추가 사용자 승인 후에만** `-PenableCloud=true`로 빌드하고 UI의 추상 상태 전송 동의를 켭니다. 글리치 모드에서 자동 감독을 켜면 일반 대화도 장면 후보가 되며 설정에서 수동 요청도 가능합니다. 앱은 자유 입력·대화·기억·앱 식별자·사진을 받지 않는 타입을 전송하며 60초 쿨다운과 요청별 타임아웃을 둡니다. 실제 Gemini 호출·결제·배포·푸시는 별도 승인 전 수행하지 않습니다. Android 음성 엔진의 실제 로컬 합성/인식 시험은 Gemini 호출과 구분합니다.

## 버전

| 구성 | 고정 버전 |
|---|---|
| Gradle / AGP | 8.14.4 / 8.13.1 |
| Kotlin / Compose compiler | 2.4.0 |
| D8/R8 override | 9.1.57 |
| Compile / target / min SDK | 36.1 / 36 / 31 |
| Build Tools | 36.1.0 |
| Compose BOM | 2025.10.01 |
| Activity / Lifecycle | 1.11.0 / 2.9.4 |
| Room | 2.8.3 |
| Room 처리기용 kotlin-metadata-jvm | 2.4.0 |
| Firebase AI / ondevice | 18.2.0 / 16.0.0-beta08 |
| Firebase App Check | 20.1.0 |
| Coroutines / JUnit | 1.10.2 / 4.13.2 |

현 Firebase 의존성의 ML Kit `genai-schema`가 Kotlin 2.4 메타데이터를 사용하므로 컴파일러도 2.4로 고정했습니다. [Kotlin 공식 호환성 안내](https://kotlinlang.org/docs/whatsnew24.html), [Android Kotlin/D8/R8 호환표](https://developer.android.com/build/kotlin-support), [R8 공식 배포 안내](https://r8.googlesource.com/r8/+/refs/heads/main/README.md)를 확인해 호환 dex 도구도 지정했습니다.

기존에 만든 가상 기기를 다시 띄우려면 다음을 실행합니다. Android Studio를 `dev.ps1 studio`로 열어도 D드라이브 AVD 경로를 사용합니다.

```powershell
$env:ANDROID_AVD_HOME = 'D:\Android\AVD'
& 'D:\Android\Sdk\emulator\emulator.exe' -avd MIRA_API36 -gpu swiftshader
# 별도 PowerShell에서 .\dev.ps1 install
```

## 디자인 개선

채팅 내용을 중심으로 화면을 다시 정리했습니다. 작은 MIRA 상단 메뉴, 오른쪽 사용자 말풍선, 넓은 문단형 MIRA 답변, 텍스트 선택·원문 복사, 여러 줄 입력과 응답 준비 표시를 적용했습니다. 캐릭터는 상단과 첫 화면에 작게 배치하고, 모드 전환은 상단 메뉴에 모았습니다. 첫 화면의 네 가지 대화 제안은 입력창만 채우며 자동 전송하지 않습니다. 개인정보·기억 하단 패널, 표정이 바뀌는 아바타, 데모 표시와 종료·즉시 복구 경로를 유지합니다.

[첫 화면](docs/screenshots/mira-chat-home.png) · [대화 화면](docs/screenshots/mira-chat-conversation.png) · [모드 선택](docs/screenshots/mira-chat-modes.png) · [키보드 화면](docs/screenshots/mira-chat-keyboard.png)

색상·타이포그래피는 `MiraTheme.kt`, 원본 라인 아이콘은 `MiraIcons.kt`, 기본 캐릭터는 `MiraAvatar.kt`에 모았습니다. `GeneratedPortrait.kt`는 사용자가 적용한 이미지를 표시합니다. 기존 UI 의존성을 사용하며 복잡한 리깅은 없습니다.

## 글꼴·배경 사용자 설정

추천 스타일 카드에서 `기본 다크`(잉크·고딕), `따뜻한 종이`(크림·명조), `편안한 세이지`(연한 세이지·고딕), `고요한 밤`(네이비·고딕)을 미리 보고 한 번에 적용할 수 있습니다. 글자 크기는 사용자가 정한 값을 유지합니다. 아래 개별 설정을 바꾸면 현재 조합에 맞춰 선택 표시도 갱신합니다.

[추천 스타일 미리보기](docs/screenshots/mira-curated-styles.png)

설정 → `글꼴 · 배경 꾸미기`에서 고딕·명조·고정폭 글꼴, 90–140% 글자 크기, 배경 프리셋 6종 또는 직접 입력한 `#RRGGBB` 색상을 적용할 수 있습니다. 휴대폰의 글자 크기 설정도 함께 반영합니다. 글자·말풍선·입력창·패널과 시스템 표시줄 아이콘은 배경에 맞춰 자동 조정합니다.

선택은 기기에 별도 저장되어 앱 재실행 후에도 유지됩니다. `기본 화면으로 복원`은 화면 설정만 되돌리며 대화·기억·동의를 변경하지 않습니다. 기기 내장 글꼴을 사용하므로 한국어 모양은 기기의 글꼴 지원에 따라 달라집니다. 외부 폰트 파일 가져오기는 포함하지 않습니다.

[꾸미기 화면](docs/screenshots/mira-appearance-controls.png) · [크림 배경·명조](docs/screenshots/mira-appearance-light.png) · [직접 색상 입력](docs/screenshots/mira-appearance-custom-settings.png)

## 라이선스

Copyright 2026 SUNGHO CHOI. MIRA의 자체 소스에는 [Apache License 2.0](LICENSE)을 적용합니다([NOTICE](NOTICE)). 외부 SDK·모델·데이터·이미지는 각자의 라이선스와 약관을 따릅니다. 외부 구성요소 검토 상태는 [라이선스 상태](docs/LICENSING_STATUS.md)를 확인하세요.

## 문서

- [추가 기능 전체 재검증·수정 결과](docs/FEATURE_VERIFICATION.md)
- [음성·채팅 흐름 다듬기와 검증](docs/VOICE_CHAT_POLISH.md)
- [설정 화면 개편과 검증](docs/SETTINGS_REDESIGN.md)
- [타 챗봇 앱 참고 전반 UI 조정](docs/CHAT_APP_REFERENCE_REFRESH.md)
- [허용 데이터 활용·기억 검색과 실제 추론 한계](docs/DATA_USABILITY.md)
- [코드 검토 5개 개선점 수정·검증](docs/FIVE_REVIEW_FIXES.md)
- [확정된 공모전 요건과 제출 준비](docs/SUBMISSION_READINESS.md)
- [대회 기준 준비 작업과 실제 검증 결과](docs/CONTEST_PREPARATION_RESULTS.md)
- [대회 기준 개발 우선순위](docs/DEVELOPMENT_ROADMAP.md)
- [영문 2분 50초 시연 대본](docs/DEMO_SCRIPT_EN.md) · [실제 증거 체크리스트](docs/CONTEST_EVIDENCE.md)
- [기존 작업·대회 기간 변경 고지 초안](docs/BUILD_PERIOD_DISCLOSURE_EN.md) · [제출 URL·영상 길이 입력](docs/submission-manifest.json)
- [영문 제출 설명 초안](docs/SUBMISSION_EN.md) · [영문 설치·검증/시연 안내](docs/TESTING_EN.md)
- [한국어 음성 모델 설치·실제 오프라인 검증](docs/KOREAN_VOICE_VERIFICATION.md)
- [프로젝트 라이선스·외부 구성요소 상태](docs/LICENSING_STATUS.md)
- [구조와 데이터 경계](docs/ARCHITECTURE.md)
- [실제 개발 상태](docs/DEVELOPMENT_STATUS.md)
- [실행한 검증과 한계](docs/TEST_RESULTS.md)
- [최초 요구사항 대비 재검증](docs/INITIAL_DEVELOPMENT_VERIFICATION.md)
- [초기 전체 구현 검토·취소 결함 수정](docs/IMPLEMENTATION_REVIEW.md)
- [최신 통합 MIRA 경험·검증과 한계](docs/INTEGRATED_MIRA_EXPERIENCE.md)
- [레거시 교훈 적용](docs/LEGACY_LESSONS_APPLIED.md)

Firebase API 근거: [Android 하이브리드 시작](https://firebase.google.com/docs/ai-logic/hybrid/android/get-started), [추론 모드·모델 선택](https://firebase.google.com/docs/ai-logic/hybrid/android/configuration-options), [ML Kit 지원 기기](https://developers.google.com/ml-kit/genai#prompt-device), [구조화 출력](https://firebase.google.com/docs/ai-logic/generate-structured-output?platform=android). 공식 대회의 기술·자료 요건은 확인했으며 [제출 준비 상태](docs/SUBMISSION_READINESS.md)에 연결했습니다. 실제 모델·App Check·공개 저장소·영상과 음성 허용 범위가 남아 있어 참가 적격 또는 제출 완료로 판정하지 않습니다.
