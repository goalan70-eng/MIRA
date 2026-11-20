# Firebase·App Check 연결 안내 — MIRA

앱 이름은 **MIRA**, 풀네임은 **MIRA-Memory-Integrated Relationship Assistant**입니다. Firebase 프로젝트 이름은 4~30자 제한이 있으므로 **MIRA**를 사용하세요. 풀네임은 앱 정보·소개 문서에 표시합니다. [프로젝트 이름 제한](https://cloud.google.com/resource-manager/docs/creating-managing-projects)

2026-11-15 실제 설정 파일을 검사해 `mira-84558` 프로젝트를 앱에 연결했습니다. 에뮬레이터의 App Check 토큰 교환은 성공했습니다. Galaxy S25+에도 앱을 설치했으나 PREVIEW 모델은 UNAVAILABLE, STABLE은 DOWNLOADABLE이어서 실제 추론은 아직 미검증입니다. 최신 근거는 [실기기 검증 보고서](LOCAL_MODEL_DEVICE_VERIFICATION.md)를 확인하세요. 사용자 기기는 **Galaxy S25+**입니다. Android 앱은 **com.aislebyte.mira**로 등록하고 아래 새 폴더에 설정을 저장하세요.

## 1. 먼저 사용자가 진행할 작업

1. [Firebase 콘솔](https://console.firebase.google.com/)에서 이미 만든 **MIRA** 프로젝트를 선택하고 **프로젝트 ID**를 기록하세요. 프로젝트를 다시 만들 필요는 없습니다.
2. 시작은 **Spark 요금제**로 유지하고 결제 계정을 연결하지 마세요. 이 앱 연결에는 Google Analytics가 필요하지 않으므로 생성 과정에서 생략할 수 있습니다.
3. Android 앱을 추가하세요. 패키지명은 **`com.aislebyte.mira`**로 정확히 입력합니다. 앱 닉네임은 **`MIRA`**로 정하세요. 서명 지문은 [현재 debug 지문](FIREBASE_SIGNING_CERTIFICATES.md)을 사용하세요.
4. 내려받은 실제 `google-services.json`을 다음 비공개 로컬 위치에 저장하세요. 파일 내용이나 API 키를 채팅에 붙이지 마세요.

   ```text
   D:\Project\MIRA\docs\private\google-services.json
   ```

5. 콘솔의 **AI Services → AI Logic → Get started**에서 **Gemini Developer API**를 선택하고 안내에 따라 필요한 API를 준비하세요. 이 앱은 `GenerativeBackend.googleAI()`를 사용합니다. Gemini API 키를 앱 코드에 직접 붙이는 작업은 필요하지 않습니다.

공식 [시작 안내](https://firebase.google.com/docs/ai-logic/get-started?platform=android)는 Firebase 프로젝트·Android 앱 연결과 AI Logic API 설정을 설명합니다. 현재 모델 안내에서 `gemini-3.5-flash-lite`는 결제 연결이 필요 없는 모델로, `gemini-nano-banana-2.1` 이미지 생성은 결제 연결이 필요한 모델로 분류됩니다. 실제 제공량·프로젝트별 접근은 콘솔에서 확인해야 하며, 이번 준비에서는 모델을 호출하지 않았습니다. [모델 요건](https://firebase.google.com/docs/ai-logic/models)

**우선 프로젝트 ID와 파일을 저장한 경로만 알려주면 다음 연결 작업을 진행할 수 있습니다.** 계정 비밀번호·App Check 토큰·서비스 계정 키는 보내지 마세요.

## 2. 로컬 파일 연결

PowerShell에서:

```powershell
Set-Location D:\Project\MIRA
./dev.ps1 firebase
./firebase-setup.ps1 -Task ImportConfig `
  -ConfigPath '.\docs\private\google-services.json' `
  -ExpectedProjectId '콘솔에서-확인한-실제-ID'
./dev.ps1 firebase
```

도구는 패키지명·명시한 프로젝트 ID·프로젝트 번호/앱 ID 일치·API 키 형식을 검사하고 `app/google-services.json`으로 복사합니다. 키 값과 파일 원문은 출력하지 않습니다. 다른 기존 설정이 있으면 덮어쓰지 않습니다. `FORMAT_ONLY`는 로컬 형식 확인이며 API 키의 실제 유효성·콘솔 권한·App Check·모델 성공을 뜻하지 않습니다.

`app/google-services.json`과 `docs/private/`는 Git 제외 대상입니다. 프로젝트는 이 파일이 있을 때 Google Services Gradle 플러그인을 적용합니다. 별도 Firebase CLI 설치나 서비스 계정 파일은 이 연결에 필요하지 않습니다.

## 3. App Check 설정

1. Firebase 콘솔 **Security → App Check → APIs**에서 **Firebase AI Logic**의 적용 상태를 확인하세요. 현재 공식 절차는 **Baseline protection: Enforced**, 초기 **Replay protection: Disabled**입니다. 새 AI Logic 설정에서는 기본 적용될 수 있습니다. 이 앱은 현재 일반 session token을 사용하므로, limited-use token 대응 없이 replay protection을 강제하지 마세요. [공식 AI Logic App Check 절차](https://firebase.google.com/docs/ai-logic/app-check)
2. 개발 APK는 이미 **Debug provider**, release는 **Play Integrity provider**를 사용합니다. 개발 시험은 Debug provider로 진행할 수 있습니다.
3. 실제 설정 파일을 연결해 debug APK를 빌드·설치·실행하세요. Android Studio Logcat에서 `DebugAppCheckProvider`를 검색해 **해당 설치의 debug secret**을 확인하세요.
4. 콘솔 **App Check → Apps → 해당 Android 앱의 메뉴 → Manage debug tokens**에 그 값을 직접 등록하세요. 토큰은 콘솔에만 입력하고 채팅·Git·화면 캡처·공유 로그에 넣지 마세요. 설치 데이터를 지우거나 앱을 재설치하면 다른 토큰이 만들어질 수 있습니다. [Debug provider 안내](https://firebase.google.com/docs/app-check/android/debug-provider)

SDK가 debug secret을 기기 Logcat에 표시하므로 실제 설정 후의 원본 Logcat을 공개 검증 자료로 내보내지 마세요. 이번 도구와 검사는 토큰 값을 읽어 출력하거나 파일로 저장하지 않습니다. 토큰이 아직 보이지 않을 경우 아래 전용 검사로 App Check 요청을 시작할 수 있습니다. 첫 교환은 등록 전이라 실패할 수 있으며, Gemini 요청은 하지 않습니다.

### 모델 호출 없이 토큰 교환 확인

다음 전용 계측 검사는 **직접 opt-in했을 때만** App Check 서버를 호출합니다. 일반 자동화에서는 skip합니다. 먼저 실제 설정으로 앱과 계측 APK를 빌드한 뒤, `S25_SERIAL`을 `adb devices`에 표시된 기기 값으로 바꿔 실행하세요.

```powershell
$env:JAVA_HOME = 'D:\Android\Android Studio1\jbr'
$env:ANDROID_HOME = 'D:\Android\Sdk'
$env:GRADLE_USER_HOME = 'D:\DevCaches\gradle'
./gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest --offline
$adb = 'D:\Android\Sdk\platform-tools\adb.exe'
& $adb devices
& $adb -s S25_SERIAL install -r .\app\build\outputs\apk\debug\app-debug.apk
& $adb -s S25_SERIAL install -r .\app\build\outputs\apk\androidTest\debug\app-debug-androidTest.apk
& $adb -s S25_SERIAL shell am instrument -w `
  -e class com.aislebyte.mira.FirebaseAppCheckConnectionTest `
  -e verifyAppCheck true `
  com.aislebyte.mira.test/androidx.test.runner.AndroidJUnitRunner
```

성공하면 `appcheck_token_exchange_verified=true`, `gemini_called=false`를 보고합니다. 토큰 자체는 출력하지 않습니다. 이 성공은 **App Check 토큰 교환** 증거이며 **AI Logic 서버 적용·Gemini 추론**의 증거와 구분합니다. 실제 설정이 없거나 등록에 실패하면 성공으로 표시하지 않습니다. 실제 연결 검사는 원본 Logcat을 모으는 전체 Gradle 계측 대신 위의 개별 runner 명령으로 실행하세요.

출시용 Play Integrity는 실제 release/App Signing 인증서 SHA-256과 배포 경로에 맞는 별도 설정이 필요합니다. 현재 release는 unsigned이며 개발용 debug 지문을 출시용 지문으로 대신할 수 없습니다. 이번 작업에서는 서명 키 생성·Play Console 등록·배포를 하지 않았습니다. [Play Integrity 절차](https://firebase.google.com/docs/app-check/android/play-integrity-provider)

## 4. Galaxy S25+에서 실제 로컬 Gemini 시험

현재 공식 Gemini Nano 4 목록에 Galaxy S25+가 포함돼 있습니다. 실제 가용성은 RAM·OS·AICore 상태에 따라 달라지므로 모델 버전까지 별도 확인해야 합니다. `OnDeviceModelOption.PREVIEW` 지정만으로 Nano 4 실행을 입증하지 않습니다. [지원 기기·버전 확인](https://developers.google.com/ml-kit/genai#prompt-device)

1. 휴대폰 OS·Google Play 시스템·AICore 업데이트를 확인하고 Wi-Fi에 연결하세요.
2. 개발자 옵션의 **USB 디버깅**을 켜고 데이터 전송 가능한 USB 케이블로 PC에 연결합니다. 휴대폰에 표시되는 이 PC의 디버깅 허용 요청을 직접 확인·허용하세요. `adb devices`에서 `device` 상태인지 확인합니다. `unauthorized`면 휴대폰의 허용 화면을 확인하세요.
3. 위 debug APK를 설치·실행하고 **스크립트 데모를 선택하지 않은 ‘기기 AI’ 모드**를 사용합니다. 설정 → 내 데이터 활용 → **기기 AI 상태 다시 확인**에서 상태를 확인하세요.
4. 다운로드 가능 상태이면 채팅 화면의 **기기 AI 다운로드**를 직접 시작합니다. 준비됨으로 바뀐 뒤 첫 시험은 개인정보 없는 짧은 문장으로 진행하세요.
5. 앱이 가장 앞에 있는 상태에서 응답 성공·지연·기기 AI 제공자 표시를 확인합니다. 모델 버전 확인은 공식 절차를 별도로 따릅니다. 원본 응답은 공개 로그에 남기지 않고 결과·소요 시간·모델 버전 등 필요한 사실만 기록합니다.

개인 대화는 계속 `ONLY_ON_DEVICE`이며 지원 불가·다운로드 실패·시간 초과에도 클라우드로 자동 대체하지 않습니다. App Check·클라우드 경로는 에뮬레이터에서도 시험할 수 있지만 실제 S25+의 로컬 Nano 실행과 구분합니다.

## 5. 클라우드 Gemini와 이미지 생성

기본 빌드의 클라우드 서사·이미지 생성 플래그는 계속 꺼져 있습니다. Firebase 연결만으로 유료 호출을 켜지 않습니다. 클라우드 시험을 별도로 진행할 때 프로젝트가 Spark인지, 모델 접근·무료 제공량이 있는지 먼저 확인하고 범위를 정합니다.

추상 서사만 준비하는 빌드 명령은 다음과 같습니다. **이 명령은 아직 실행하지 않았습니다.** 실제 요청은 별도 승인을 받은 시험에서 진행하세요.

```powershell
./gradlew.bat :app:assembleDebug '-PenableCloud=true' --offline
```

이후 앱에서 서사·공포 동의와 OBSESSION 조건을 설정해 수동 **추상 서사 1회 요청**으로 검사할 수 있습니다. 허용된 추상 상태만 전송하며 개인 대화·기억을 전송하지 않습니다. 이미지 생성은 별도 플래그와 결제 승인이 필요해 이번 시험에서 제외합니다.

## 현재 검증 구분

- 실제 debug 지문 추출·로컬 설정 도구 14개 회귀 시험·앱 빌드·계측 컴파일을 수행했습니다. [로컬 준비 결과](FIREBASE_PREPARATION_RESULTS.md).
- Firebase 프로젝트 생성은 사용자 완료 보고이며, 실제 설정 가져오기·App Check 토큰 교환·서버 적용·실제 Gemini 호출은 아직 검증하지 않았습니다.
- 설정 파일과 S25+ 연결이 준비되면 먼저 App Check 토큰 교환, 다음으로 비공개 로컬 대화, 마지막으로 별도 승인한 추상 클라우드 서사를 확인합니다.

