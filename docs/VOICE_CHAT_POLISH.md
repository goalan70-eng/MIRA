# 음성·채팅 사용 흐름 다듬기 — 2026-11-14

기존 음성 엔진과 개인정보 정책을 유지하면서 초안 손실 방지와 음성 중단 접근성을 개선했습니다. 새 음성 모델·클라우드 서비스는 추가하지 않았습니다.

## 변경 내용

- 인식 결과를 가져오면 작성 중인 초안 뒤에 추가합니다. 기존 공백·줄바꿈·Unicode를 보존하고 자동 전송하지 않습니다.
- 합친 내용이 입력 제한인 UTF-16 1,000자를 넘으면 가져오기를 비활성화합니다. 원문을 잘라내지 않고 인식 결과도 소비하지 않아 미리보기에 남습니다. 인식 미리보기는 기존 정책대로 음성 중단·화면 닫기·대화 상태 변경 시 폐기합니다.
- 음성 설정의 활성 상태·중지 버튼을 스크롤 밖에 고정했습니다. 채팅 입력창 위에서도 듣기·인식·합성 준비·재생 상태를 확인하고 즉시 중지할 수 있습니다.
- 음성 꺼짐·엔진 확인 중·준비 완료·설치 필요 안내를 구분했습니다. 설정 스위치와 설명의 세로 정렬도 맞췄습니다.
- 작은 화면의 큰 글씨에서 제목이 한 글자씩 나뉘는 것을 줄이도록 제목을 짧게 바꾸고, 스위치와 설명 사이 여백을 확보했습니다.
- 초안 병합과 소비는 기존 대화 revision·전면 상태·동의 검사 안에서 실행합니다. 저장 대화·기억·모델 프롬프트·클라우드 payload는 변경하지 않았습니다.

## 수정 파일

- `app/src/main/java/com/aislebyte/mira/voice/VoiceDraftPolicy.kt`: 길이 제한 내 원문 보존 병합.
- `voice/VoiceController.kt`, `MiraViewModel.kt`: 가져오기 시 현재 초안 전달, 병합 성공 후 한 번만 소비.
- `ui/VoicePanel.kt`, `ui/MiraScreen.kt`: 초안 추가 안내, 길이 초과 안내, 고정 음성 상태·중지 버튼.
- `app/src/test/java/com/aislebyte/mira/voice/VoiceDraftPolicyTest.kt`, `VoiceControllerTest.kt`: Unicode·경계 길이·초안 보존·초과 시 미소비 회귀.
- `app/src/androidTest/java/com/aislebyte/mira/VoicePresentationTest.kt`, `VoiceOfflineFlowTest.kt`: 합성 인식 UI, 상태 전환·고정 중지, 실제 오프라인 TTS 중 채팅 중지와 원문 보존.

## 검증

- 앱 debug 단위 94/94, release의 같은 94/94 통과. 새 회귀 6개를 포함합니다.
- core 95개는 이번 Gradle 실행에서 `UP-TO-DATE`였습니다. 이전 전체 재실행 근거는 [추가 기능 재검증](FEATURE_VERIFICATION.md)에 보존합니다.
- debug·unsigned release·계측 APK 빌드 통과. Lint 오류 0, 기존 경고 debug 17/release 8.
- Gradle 총 158개 작업 중 48개 실행·110개 기존 결과 재사용. `voice-polish-build.log` 참조.
- API36 전체 계측은 XML 기준 53개 중 52개 통과, 실패·오류 0, 모델 설치 관리 1개 의도적 skip입니다. 콘솔의 `Finished 54`와 다른 최종 수치는 XML·고유 testcase에 근거합니다(`voice-polish-instrumentation.xml`, `voice-polish-device.log`).
- 실제 한국어 TTS 134,060 bytes, 영어 TTS 115,150 bytes, 한국어 합성 PCM 118,438 bytes의 실제 온디바이스 STT 한글 일치를 다시 확인했습니다. 채팅의 새 중지 버튼이 실제 TTS를 중단하고 저장 원문을 보존하는 검사도 통과했습니다. 비민감 상태값은 `voice-polish-platform-evidence.log`에 보존합니다. 이번 영어 STT 준비 조회는 false이며 영어 음성 인식 성공을 주장하지 않습니다.
- 비행기 모드 1·Wi-Fi 0·mobile data 0으로 실행했습니다. 차단 직후 첫 네트워크 조회에는 아직 100이 표시됐지만, 계측 실행 중에는 활성 기본 네트워크 `none`을 확인했습니다(`voice-polish-network.log`). 실행 뒤 원래 무선 설정을 복구했습니다.
- 360×640dp·글자 배율 1.8에서 음성 표현 검사 5/5도 통과했습니다. 화면 크기·밀도·글자 배율은 시험 후 복구했습니다(`voice-polish-large-font.log`).
- 마지막 제목·간격 변경 뒤 앱 단위 debug/release 각 94개, APK 3종, Lint를 다시 통과했습니다(`voice-polish-final-build.log`, 156개 작업 중 34개 실행). 최종 APK에서도 작은 화면·큰 글씨 검사 5개를 재실행해 통과했습니다(`voice-polish-large-font-final.log`). 전체 53개 계측 결과는 이 마지막 표시 변경 전이며, 이후에는 해당 표현 검사만 재실행했습니다.

[최종 작은 화면 캡처](screenshots/voice-polish-small-large-font.png) · [실행 수치와 APK 해시](voice-polish-results.json)

초기 신규 단위 테스트는 미구현 API로 컴파일 실패한 기록입니다(`voice-polish-red.log`). 수정 전 기본 화면에서의 중지 버튼 위치 검사는 통과했으므로, 그것을 기존 기능 고장의 재현이라고 주장하지 않습니다. 고정 배치는 접근성 개선입니다.

실제 Gemini Nano·클라우드 Gemini·App Check 서버 적용, 사람의 마이크 발화·청취 품질과 실휴대폰 검증은 여전히 별도 과제입니다. 대화 생성의 스크립트/모의 경계와 실제 Android 음성 엔진의 실행 증거를 구분합니다. 유료 호출·push·배포는 하지 않았습니다.
