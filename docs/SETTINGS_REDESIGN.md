# 설정 화면 개편 — 2026-11-15

긴 하단 설정 창을 전체 화면 메뉴로 바꿨습니다. 기존 화면 스타일·아바타·동의 정책을 활용하며 설정을 찾고, 현재 값을 확인하고, 상세 화면에서 돌아오는 흐름을 정리했습니다.

## 사용 흐름

- MIRA 카드: 현재 아바타를 표시하고 외형 생성·적용 화면으로 연결합니다.
- 개인 설정: 화면 및 글꼴, 언어, 음성 대화. 현재 스타일·글자 크기·언어·이번 실행의 음성 상태를 표시합니다.
- MIRA와의 대화: 대화와 성격, 기억 관리. 성격 단계·연출 강도·공포 동의는 상세 화면에 모았습니다.
- 개인정보: 대화 저장·선택 기억·회상 동의와 삭제 확인, 다른 AI 앱 사용정보의 별도 동의 화면으로 연결합니다.
- 앱 정보: 버전과 실제 대화 처리 상태, 스크립트 데모 구분을 표시합니다.

상세 화면에서 뒤로 가면 해당 설정 메뉴로 돌아갑니다. 개인정보에서 기억 관리에 들어갔다가 닫아도 개인정보 화면으로 돌아옵니다. 상단 X는 설정 전체를 닫습니다. 음성 인식 결과를 입력창으로 가져오는 경우에는 초안을 확인할 수 있도록 채팅으로 돌아갑니다. 키보드를 닫아 설정으로 이동해도 작성 중인 초안은 보존합니다.

아바타·앱 사용정보 화면의 닫기 버튼은 스크롤 밖 상단에 고정했습니다. 단계 이동 순서, 동의 의존성, 저장 철회 시 삭제, 삭제 확인과 요청/연출 중단은 기존 로컬 제어를 사용합니다. 계정·구독 등 서비스가 없는 기능은 추가하지 않았습니다.

## 실제 검증

| 검사 | 결과 |
|---|---|
| 앱 debug / release 단위 | 각각 94/94 통과, 최종 코드에서 실행 |
| core | 기존 95개 결과 재사용(`UP-TO-DATE`), 소스 변경 없음 |
| debug·unsigned release·계측 APK | 빌드 통과 |
| 최종 Lint | debug/release 각각 오류 0·경고 8 |
| 전체 Android 회귀 | XML 58개 중 57개 통과·실패/오류 0·모델 설치 관리 1개 의도적 skip |
| 시스템 바 대비 회귀 | 수정 전 밝은 창 아이콘 플래그 24 예상/실제 0으로 실패, 수정 후 밝음·어두움 전환 1/1 통과 |
| 최종 설정 UI | 360×640dp·글자 배율 1.8에서 6/6 통과 |

전체 회귀는 시스템 바 대비 수정 전 실행이며, 그 뒤 실행 코드 변경은 설정창 자체의 상태/내비게이션 바 밝기 동기화뿐입니다. 이후 최종 빌드·단위·Lint와 설정 검사 6개를 다시 실행했습니다. 전체 58개를 최종 수정 후 다시 실행한 것으로 집계하지 않습니다. 콘솔의 `Finished 59 tests` 대신 XML의 58개 고유 testcase 수를 사용합니다.

설정 검사는 초안/대화 보존, 시스템 뒤로 가기, 다섯 연결 화면의 복귀, 개인정보 부모 화면 복귀, 언어 변경, 단계 이동 제한, 동의 의존성, 삭제 취소, 밝은색·어두운색 시스템 바를 포함합니다. 시스템 키 검사는 창·키보드 접근성 이벤트가 안정된 뒤 Android 시스템 Back을 한 번 실행합니다. 직접 키 주입에서 발생한 동기화 실패와 최종 실행 결과는 별도 로그로 보존합니다.

밝은 페이퍼 스타일에서는 새 Dialog 창의 상태 표시줄 아이콘이 흰색으로 남는 문제를 실제 캡처로 발견했습니다. 앱 본창과 별도로 설정창의 시스템 바를 동기화하고, 테마를 바꿔도 갱신하도록 수정했습니다. 기본·밝은·개인정보·큰 글씨 화면을 직접 확인했습니다. 시험 뒤 화면 크기·밀도·글자 배율·무선 설정과 일시적으로 바꾼 스타일을 복구했습니다.

## 변경 파일과 증거

- `ui/SettingsPanel.kt`: 전체 화면 목록·상세 화면·현재 값·설정창 시스템 바.
- `ui/MiraScreen.kt`: 설정 탐색, 연결 화면 복귀, 키보드 정리와 초안 보존.
- `ui/MiraPanels.kt`: 기존 설정 구현을 분리하고 공통 헤더·기억 화면 유지.
- `ui/AvatarPanel.kt`, `ui/UsagePanel.kt`: 상단 고정 닫기.
- `SettingsNavigationTest.kt`: 새 계측 6개. 기존 `AppearanceUiTest.kt`, `ChatSmokeTest.kt`, `IntegratedMotionTest.kt`는 새 탐색 경로로 갱신했습니다.

모든 실행 코드 경로는 `app/src/main/java/com/aislebyte/mira/` 아래이며 계측은 `app/src/androidTest/java/com/aislebyte/mira/` 아래입니다. 해시 비교로 소스 9개만 추가/수정한 것을 확인했습니다. core·ViewModel·추론·저장 어댑터·원본 아바타 자산은 변경하지 않았습니다.

- 빌드: `settings-final-build.log` — 158개 작업 중 31개 실행·127개 재사용.
- 전체 기기 실행: `settings-device.log`, `settings-instrumentation.xml`.
- 밝은 창 재현/수정: `settings-system-bars-red.log`, `settings-system-bars-green.log`, `settings-system-bars-green.xml`.
- 최종 큰 글씨 검사: `settings-large-font-final.log`.
- 종합 결과·APK 해시: [settings-results.json](settings-results.json).
- 화면: [기본](screenshots/settings-home.png) · [밝은 페이퍼](screenshots/settings-home-paper.png) · [개인정보](screenshots/settings-privacy.png) · [큰 글씨](screenshots/settings-home-large-font.png).

추가 모델 호출·유료 호출·push·배포는 하지 않았습니다. 전체 회귀의 실제 Android 로컬 음성과 스크립트/모의 대화 경계는 `settings-platform-evidence.log`에 구분해 보존했습니다. 실제 Gemini Nano·클라우드 추론·App Check 서버 적용·실휴대폰 검증은 이번 설정 개편에서 추가 검증하지 않았습니다.
