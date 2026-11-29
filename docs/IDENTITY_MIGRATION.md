# MIRA 패키지·프로젝트 이름 변경 — 2026-11-15

개발자는 **SUNGHO CHOI**(2026-11-29 표기 갱신), 앱과 Gradle 프로젝트 이름은 **MIRA**입니다. 기존 구현을 이어서 이름을 변경했으며 새 프로젝트를 만들지 않았습니다.

**패키지명 고정(2026-11-29):** `com.aislebyte.mira`는 개발자 표기가 바뀌어도 변경하지 않습니다. Firebase 앱 등록과 `google-services.json`이 이 값에 연결돼 있습니다.

| 대상 | 현재 값 |
|---|---|
| 프로젝트 폴더 | `D:/Project/MIRA` |
| Android applicationId·namespace | `com.aislebyte.mira` |
| 공통 모듈 패키지 | `com.aislebyte.core` |
| 앱 소스 경로 | `app/src/*/java/com/aislebyte/mira/` |
| 공통 소스 경로 | `core/src/*/kotlin/com/aislebyte/core/` |
| 전용 테스트 가상 기기 | `MIRA_API36` (`D:/Android/AVD/MIRA_API36.avd`) |
| Firebase 설정 보관 위치 | `D:/Project/MIRA/docs/private/google-services.json` |

패키지·import·알림 action·암호화 키 별칭·관련 테스트와 Firebase/제출 점검 도구를 함께 변경했습니다. 설명 문서의 프로젝트명·명령·소스 링크도 새 경로로 정리했습니다. 문서 경로 정리는 과거 검증을 새 패키지의 검증으로 바꾸는 것이 아닙니다.

## 이번에 실행한 검증

| 검사 | 결과 |
|---|---|
| Firebase 설정 도구 | 14개 통과 |
| 제출 점검 도구 | 31개 통과 |
| core JUnit | 121개, 실패 0, 오류 0 |
| app debug JUnit | 123개, 실패 0, 오류 0 |
| app release JUnit | 123개, 실패 0, 오류 0 |
| Android 계측 | 85개 중 80개 통과, 5개 건너뜀, 실패 0, 오류 0 |
| debug·unsigned release·계측 APK | 빌드 성공 |
| debug Lint | 오류 0, 경고 8 |
| release Lint | 오류 0, 경고 8 |

Android 집계는 전체 실행 85개(77개 통과·8개 건너뜀)와 `verifyHorrorNotifications=true`로 별도 실행한 알림 5개를 테스트 이름 기준으로 합친 결과입니다. 기본 실행에서 전용 옵션 때문에 건너뛴 알림 검사를 후속 실행으로 확인했으며 중복 합산하지 않았습니다. [전체 XML](rebrand-instrumentation-full.xml), [알림 XML](rebrand-instrumentation-notifications.xml), [알림 실행 로그](rebrand-notifications.log)를 보존했습니다.

새 APK에서 `com.aislebyte.mira`, `MIRA` 라벨, `com.aislebyte.mira.MainActivity`를 확인하고 에뮬레이터에서 설치·실행했습니다. 전체 clean 빌드 후 위 검사를 실행했습니다. 경고에는 기존 Android AppOps API 사용 등이 있으며 이번에 관련 기능을 확장하지 않았습니다.

첫 계측 실행에서는 에뮬레이터의 **System UI 응답 없음** 대화상자가 앱 포커스를 막아 5개의 UI 검사가 시간 초과됐습니다. 그 실행을 중단하고 창을 닫아 포커스를 확인한 뒤 전체 계측을 다시 실행했습니다. 최초 기록은 [중단된 실행 로그](rebrand-instrumentation-initial-interrupted.log)에 그대로 남겼습니다. 최종 결과는 [빌드 로그](rebrand-build.log), [최종 계측 로그](rebrand-instrumentation.log), [기계 판독 결과](rebrand-results.json)를 따릅니다.

최초 시간 초과 항목: `com.aislebyte.mira.AppearanceUiTest.curatedStylesKeepReadingSizeAndReflectManualChanges`, `com.aislebyte.mira.AppearanceUiTest.appearanceSurvivesRecreationAndResetKeepsConversation`, `com.aislebyte.mira.AutomaticSceneDirectorUiTest.explicitDemoAutomaticallyPlansPlaysAndRecoversWithCanonicalHistory`, `com.aislebyte.mira.AutomaticSceneDirectorUiTest.changingCapabilitiesCancelsTheActivePlanWithoutChangingMessages`, `com.aislebyte.mira.AutomaticSceneDirectorUiTest.reducedMotionSkipsDirectorAndOrdinaryDialogueContinues`.

최종 건너뜀 항목: `com.aislebyte.mira.FirebaseAppCheckConnectionTest.explicitlyAuthorizedTokenExchangeWithoutGeminiCall`, `com.aislebyte.mira.KoreanOfflineRecognitionTest.recognizesKnownKoreanOfflineSynthesisThroughAudioPipe`, `com.aislebyte.mira.KoreanSpeechModelSetupTest.explicitlyRequestKoreanOnDeviceModelAndReportInstalledState`, `com.aislebyte.mira.VoiceOfflineFlowTest.explicitAutoReadConnectsDemoReplyToRealOfflinePlaybackAndLipState`, `com.aislebyte.mira.VoiceOfflineFlowTest.manualPlaybackStopsOnActualActivityBackgroundAndDeletion`. 필요한 외부 설정이나 모델 설치를 이번 작업에서 활성화하지 않았으며, 건너뜀을 통과로 계산하지 않았습니다.

## 데이터·증거 보존과 한계

- 이미지·음성 등 자산 52개와 과거 로그·XML·JSON·해시 원본 355개가 기존 SHA-256과 일치합니다. 현재 종합 검증 JSON은 이번 결과로 갱신했으며 과거 결과의 원본 로그·XML·개별 스냅샷은 그대로 보존했습니다.
- 수정 전 소스·Markdown 문서·AVD 설정 백업: `D:\DevCaches\tmp\mira-rebrand-20261115-state.zip`. 현재 종합 검증 JSON의 수정 전 해시는 로컬 변경 상태 기록에 남겼습니다. Git 상태는 착수 전후 모두 초기 커밋 없는 untracked 상태이며 push·게시·배포는 하지 않았습니다.
- Android 패키지 변경은 별도 앱 설치로 취급됩니다. 이전 앱을 삭제하거나 데이터를 지우지 않았습니다. 기존 앱의 대화·아바타·설정은 새 패키지로 자동 이전되지 않습니다.
- 실제 Firebase 설정 파일은 아직 없습니다. App Check 토큰 교환, 클라우드 Gemini, 실휴대폰 Gemini Nano 추론은 검증하지 않았습니다. 새 패키지 테스트 결과를 실제 모델 실행 증거로 사용하지 않습니다.
- 클라우드 기능과 이미지 생성의 기본 비활성화 설정을 유지했으며 이번 작업에서 유료 API 호출은 하지 않았습니다.

## Firebase에서 이어서 할 일

이미 만든 Firebase 프로젝트를 유지하고 Android 앱을 **`com.aislebyte.mira`**로 등록하세요. 앱 닉네임은 **MIRA**입니다. 이전 패키지로 이미 등록했다면 기존 등록을 삭제할 필요 없이 새 Android 앱을 추가하세요. 설정 JSON의 패키지 문자열을 수동으로 수정하지 말고 새 등록에서 파일을 다시 다운로드하세요. 위 비공개 경로에 보관한 뒤 프로젝트 ID와 파일 경로만 알려주면 연결을 계속할 수 있습니다.
