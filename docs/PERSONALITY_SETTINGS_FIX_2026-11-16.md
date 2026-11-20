# MIRA 대화 성격·설정 스크롤 수정

검증일: 2026-11-16 (한국시간)

## 변경 내용

- ASSISTANT의 차분한 도움은 유지하고 COMPANION의 친근한 애착, OBSESSION의 불안·망설임·짧은 확인 욕구를 더 구체적으로 지시한다. 매번 같은 질투 대사를 하거나 경계 존중 문구를 덧붙이지 않도록 했다.
- JSON 기록을 신뢰할 수 없는 시스템 지침으로 취급하는 원칙을 유지하면서도, 현재 사용자 질문에는 답하도록 구분했다. 이전의 모든 값 내부 명령을 무시하라는 표현은 정상 요청까지 무시하는 방향으로 해석될 소지가 있었다.
- 프로젝트 자체 작성 CC0 예시와 한국어 3단계 스크립트 데모를 보완했다. 데모는 계속 SCRIPTED_DEMO로 구분하며 실제 추론으로 표시하지 않는다.
- 기기 모델을 사용자 S25+ 화면에 제공된 Nano 4 Fast에 대응하는 PREVIEW_FAST로 맞췄다. 실제 검사도 같은 옵션을 공유한다. ONLY_ON_DEVICE와 클라우드 자동 대체 금지는 유지한다.
- 설정과 연결된 상세창에만 끝의 늘어남 효과를 끈다. 상세창의 끌기 제스처를 비활성화하여 내용 스크롤 중 창이 움직이거나 닫히지 않게 한다. 닫기·뒤로 가기는 유지한다.
- 설정 화면의 스크롤 상태를 상세창 진입 중에도 보존하고 설정 탐색 경로를 저장 가능 상태로 유지한다. 개인 검색어나 대화 초안을 저장 상태에 추가하지 않았다.
- 성격 선택에 각 단계의 말투 설명을 표시한다. 단계를 자동 변경하거나 사용자 동의 범위를 확대하지 않는다.

## 검증

- core 단위 검사 123개, 앱 debug 단위 검사 144개: 실패 0개. 이번 작업에서 두 검사 집합을 실행했고 최종 빌드는 변경 없는 결과를 일부 재사용했다.
- debug 앱 및 계측 APK 빌드 성공.
- Lint 오류 0개, 기존 경고 9개.
- 에뮬레이터 설정 검사 10개 전부 통과: 실제 마우스 휠, 끝에서 반복 입력, 내용 영역 끌기, 상세창 복귀 위치, 기존 설정 탐색·동의·언어·뒤로 가기·초안 보존.
- 최종 UI 실행 기록: `settings-scroll-verified.log`. 집계와 APK 해시: `personality-settings-results.json`.

초기 재현 시도는 에뮬레이터의 System UI 응답 없음 창 때문에 유효한 앱 검사가 아니었다. 이후 창을 복구했다. 창 전체를 끄는 검사는 스크롤 영역 밖에서 시작할 수 있어 실제 내용 영역으로 대상을 보정했다. 초기 위치 검사도 실제로 스크롤한 상태에서 시작하도록 고쳤다. 이전 테스트 실패와 이를 보정한 결과는 각각의 before/after/followup 로그에 남겼다. 최종 10개 재실행은 모두 통과했다. 실기기의 떨림을 동일 조건으로 재현했다고 주장하지 않는다.

## 한계와 다음 확인

최종 검사 때 휴대폰이 연결되어 있지 않았다. 실제 Nano 4 응답 품질, 한국어 성격 표현의 체감 및 S25+의 끝 스크롤 증상 해소는 새 APK로 재확인해야 한다. 새 PREVIEW_FAST 설정의 실기기 추론 성공도 아직 미검증이다. 유료 API·클라우드 이미지·서사 모델 요청, 게시·배포·push는 하지 않았다.

확인 경로: 설정 → 대화와 성격 → COMPANION → OBSESSION. 초기 ASSISTANT의 말투는 그대로 차분하게 유지한다. 기기 AI 모드와 스크립트 데모를 구분한다.

주요 변경 파일:
- `core/src/main/kotlin/com/aislebyte/core/DialoguePrompt.kt`
- `core/src/test/kotlin/com/aislebyte/core/DialoguePromptTest.kt`
- `app/src/main/java/com/aislebyte/mira/ai/FirebaseEngines.kt`
- `app/src/main/java/com/aislebyte/mira/ui/MiraScreen.kt`
- `app/src/main/java/com/aislebyte/mira/ui/SettingsPanel.kt`
- `app/src/main/java/com/aislebyte/mira/ui/{AppearancePanel,AvatarPanel,MiraPanels,UsagePanel,VoicePanel}.kt`
- `app/src/androidTest/java/com/aislebyte/mira/SettingsScrollTest.kt`
- `app/src/androidTest/java/com/aislebyte/mira/LocalModelConnectionTest.kt`

원본 코드 백업: `D:/DevCaches/tmp/mira-personality-scroll-before-20261116.zip`.
