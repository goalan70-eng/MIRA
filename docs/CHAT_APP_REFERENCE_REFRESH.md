# 챗봇 앱 참고 UI 조정 — 2026-11-15

## 참고 범위와 적용 판단

공식 Google Play의 공개 소개 이미지와 공식 도움말을 참고했습니다. 소개 이미지에는 홍보용 합성 화면도 포함됩니다. 각 서비스에 로그인해 설치 앱의 모든 화면을 조사한 것은 아닙니다. 아래 적용은 공개 자료에서 확인한 구성을 MIRA의 기존 기능에 맞춰 해석한 설계입니다.

| 참고 자료 | 확인한 구성 | MIRA에 반영한 내용 |
|---|---|---|
| [ChatGPT 공식 Android 소개](https://play.google.com/store/apps/details?id=com.openai.chatgpt&hl=en) | 사용자 말풍선·답변 본문 구분, 둥근 입력창과 입력/조작 영역 | 입력창 본문을 전체 폭으로 넓히고 음성·전송 버튼을 별도 줄에 배치, 시작 제안과 메시지 간격 정리 |
| [ChatGPT 모바일 FAQ](https://help.openai.com/en/articles/8142208-chatgpt-ios-and-android-app-faq) | 답변 아래 복사·읽기 등 조작, 설정과 데이터 관리 | 복사·읽기 버튼의 터치 영역 확대, 복사 완료 체크·접근성 알림, 기존 설정·개인정보 경로 정돈 |
| [Claude 공식 Android 소개](https://play.google.com/store/apps/details?id=com.anthropic.claude&hl=en) | 사용자 말풍선과 여백 있는 답변 본문 | MIRA 답변 본문을 중심으로 두고 장식·테두리·메뉴 밀도를 조정 |
| [Gemini Android 시작 안내](https://support.google.com/gemini/answer/14554984?hl=en&co=GENIE.Platform%3DAndroid) | 음성 입력·정지·직접 전송의 구분 | 음성 사용·입력·결과 확인·답변 읽기를 구분하고 인식 결과를 카드로 표시. 기존 명시적 가져오기/전송 및 중지 정책 유지 |

타사 로고·소개 이미지·앱 코드는 앱 자산에 넣지 않았습니다. 시각 참고 이미지는 앱 프로젝트 밖 `D:/Project/aiproject/.tmp/chat-ui-reference`에만 두었습니다. MIRA 아바타, 사용자 생성 이미지, 네 가지 추천 스타일, 글꼴·크기·배경 선택은 기존 저장 방식을 사용합니다.

## 조정 내용

- 채팅: 전체 폭 입력 영역과 별도의 조작 줄, 큰 글씨에서 입력 영역 내 스크롤, 900자부터 입력 한도 표시, 48dp 음성·전송·중지·답변 조작 버튼.
- 답변: 원문 복사 정책을 유지하며 완료 체크 표시와 접근성 알림 추가. 사용자 말풍선·MIRA 본문 구분과 간격 유지/정돈.
- 첫 화면: 시작 제안을 간단한 가로 구성으로 줄이고 아바타·제목 주변 여백 조정. 제안은 입력창만 채우며 자동 전송하지 않음.
- 설정: 카드·구분선·행 높이를 조정하고 현재 선택값과 기존 상세 탐색 유지.
- 공통 하위 화면: 외형·글꼴·기억·사용정보·음성에 같은 간결한 제목/닫기 헤더 적용.
- 아바타: 설명 입력 후 그림 스타일을 선택하는 흐름으로 배치, 중복 큰 제목 정리. 클라우드 전송 동의와 미리보기 후 직접 적용은 동일.
- 음성: 입력 기능을 먼저 표시하고 자동 읽기는 읽기 영역으로 이동. 녹음 저장 없음·클라우드 자동 전환 없음, 세션 기본 꺼짐·직접 시작·미리보기·가져오기 규칙 유지.

입력 한도는 기존과 같은 UTF-16 길이 1,000입니다. 큰 글씨에서 보이는 줄 수를 줄여도 초안 전체를 보존하고 입력 영역 안에서 스크롤합니다. 저장 대화·기억·동의 revision·공포 실행 제어·추론/음성 어댑터는 이번 UI 변경 대상에 포함하지 않았습니다.

## 검증 기록

- 변경 전 새 한도 표시 회귀가 `draft_counter` 부재로 실패한 기록: `chat-app-refresh-red.log`.
- 빌드·단위·Lint: `chat-app-refresh-build.log`.

| 검사 | 실제 결과 |
|---|---|
| 앱 단위 debug/release | 각각 94/94 통과, 실제 실행 |
| core | 기존 95개 결과 재사용(`UP-TO-DATE`), 코드 변경 없음 |
| 빌드 | debug·unsigned release·계측 APK 성공 |
| Lint | debug/release 각각 오류 0·기존 경고 8 |
| 전체 API36 계측 | XML 기준 60개 중 59개 통과, 실패·오류 0, 모델 설치 관리 1개 의도적 skip |
| 360×640dp·글자 배율 1.8 | 긴 Unicode 입력·키보드 2개, 설정 6개, 음성 표현 5개 = 13/13 통과 |

Gradle는 158개 작업 중 45개를 실행하고 113개를 재사용했습니다. 전체 계측은 네트워크가 실제 `none`인 것을 확인한 후 실행했고, 기존 한국어 온디바이스 STT(알려진 합성 PCM), 한·영 오프라인 TTS, 립싱크·중단·원문 보존 회귀도 포함합니다. 사람의 마이크 발화나 실제 Gemini 추론 검증을 뜻하지 않습니다. 콘솔의 `Finished 61 tests`와 달리 최종 계측 수는 XML의 60개 고유 testcase를 사용합니다.

공개 시험 문구로 스크립트 데모 화면을 열어 실제 배치와 복사 완료 체크를 확인했습니다. 앱 화면의 데모 표시는 유지돼 있습니다. 복사 피드백 캡처에는 민감 클립보드로 표시한 Android의 임시 시스템 알림도 보존했고, 알림이 사라진 깨끗한 대화 캡처를 따로 저장했습니다. 기본·설정·아바타·음성·글꼴·밝은 페이퍼·대화의 일곱 화면을 직접 확인했습니다. 표시 크기·밀도·글자 배율·무선 설정·잠시 바꾼 화면 스타일은 시험 후 복구했습니다.

소스 변경은 아래 UI 8개와 계측 1개입니다. 해시 비교 기록은 `chat-app-refresh-before.json`, `chat-app-refresh-after.json`에 보존합니다.

- `app/src/main/java/com/aislebyte/mira/ui/`: `MiraScreen.kt`, `MiraIcons.kt`, `MiraPanels.kt`, `SettingsPanel.kt`, `AppearancePanel.kt`, `AvatarPanel.kt`, `VoicePanel.kt`, `UsagePanel.kt`.
- `app/src/androidTest/java/com/aislebyte/mira/ChatSmokeTest.kt`: 1,000자 경계·Unicode·설정 이동·자동 전송 없음 회귀 추가.

기기 근거는 `chat-app-refresh-device.log`, `chat-app-refresh-instrumentation.xml`, `chat-app-refresh-large-font.log`, `chat-app-refresh-platform-evidence.log`입니다. 종합 수치와 APK 해시는 [chat-app-refresh-results.json](chat-app-refresh-results.json)에 있습니다.

[첫 화면](screenshots/chat-app-refresh-empty.png) · [대화](screenshots/chat-app-refresh-conversation.png) · [설정](screenshots/chat-app-refresh-settings.png) · [외형](screenshots/chat-app-refresh-avatar.png) · [음성](screenshots/chat-app-refresh-voice.png) · [글꼴](screenshots/chat-app-refresh-appearance.png) · [밝은 화면](screenshots/chat-app-refresh-paper.png) · [복사 피드백](screenshots/chat-app-refresh-copy-feedback.png)

실제 생성 모델 추론 검증과 UI/스크립트/Android 음성 엔진 검증은 구분합니다. 이번 참고 조사와 UI 작업으로 Firebase Gemini·App Check 실검증을 완료한 것으로 간주하지 않습니다. Firebase/생성 모델의 유료 호출, push·게시·배포는 하지 않았습니다.
