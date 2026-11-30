# 선택한 MIRA 이미지의 홈 화면 바로가기 — 2026-11-16

후속 안정성·상태 안내 개선과 최신 검증은 [홈 화면 아이콘 다듬기](HOME_SHORTCUT_POLISH.md)를 따른다. 아래 수치는 최초 구현 이력이다.

선택하고 적용한 MIRA 얼굴로 홈 화면 바로가기를 만들고, 별도로 허용한 경우 검증된 공포 장면과 함께 일시적인 아이콘 변화를 적용한다. 앱 목록의 기존 MIRA 아이콘은 유지한다.

## 공포 초상화 사용 (2026-11-30)

글리치 장면에서 아이콘을 바꿀 때, 현재 얼굴로 클라우드에서 만든 공포 초상화(자동 후보와 직접 요청한 최신 1장)가 저장돼 있으면 그중 하나를 필터 없이 표시한다. 바로 직전 그림은 다른 그림이 있으면 고르지 않는다. 저장된 그림이 없으면 아래의 필터 방식을 쓴다. 아이콘을 바꿀 때 새 모델 호출은 없고, 동의 조건과 1분 간격은 그대로이며 유지 시간은 아래와 같다. 얼굴을 바꾸거나 삭제하면 그 얼굴의 공포 초상화도 삭제한다. 직접 요청한 초상화 중 이 변경 전에 만든 것은 아이콘에 쓰지 않는다. 앱 목록의 아이콘은 바뀌지 않는다. S25+ 홈 화면에서의 모양은 미검증이다.

## 유지 시간 변경 (2026-11-30)

바뀐 아이콘은 약 30초 대신 **약 1시간** 유지한다. 앱을 다시 열거나 화면을 닫아도, 새 메시지를 보내도 유지한다. 복구 버튼, 아이콘 연출 끄기, 글리치 모드 이탈, 공포 동의 철회, 모션 감소, 외형 교체·삭제 때는 바로 복구한다. 복구 시각은 기기에 저장하며 알람이 늦거나 재부팅하면 앱을 다시 열 때 복구한다. 아래 본문의 30초 설명은 최초 구현 기준이다.

## 사용 방법

1. 설정 → MIRA 외형에서 이미지를 선택하고 적용한다.
2. 아래 `홈 화면의 MIRA`에서 `이 모습으로 홈 화면에 추가`를 누른다.
3. 휴대폰 홈 화면 앱의 확인 창에서 추가를 완료한다. 취소하거나 요청만 접수된 경우 추가 성공으로 표시하지 않는다.
4. 외형 변경 시 기존 바로가기를 갱신한다. 같은 ID를 사용하므로 이미 추가된 바로가기에 중복 추가 요청을 하지 않는다.
5. 원하면 `홈 화면 아이콘 공포 연출`을 켠다. 기본값은 꺼짐이며 이번 실행에서만 유지된다.
6. OBSESSION·공포 동의·강도 1 이상·모션 감소 꺼짐 조건에서 검증된 장면의 균열·메아리·신호 끊김 스타일을 아이콘에도 적용한다. `아이콘 연출 시험 · AI 호출 없음`은 명시적인 로컬 시험이다.
7. `아이콘을 원래 모습으로`는 단계·공포 동의와 무관하게 복구에 사용할 수 있다.

## 동작과 복구

- 원본 이미지와 대화 기록을 수정하지 않고 작은 아이콘 복사본에만 로컬 필터를 적용한다. 미적용 후보·외형 설명·대화·기억은 바로가기에 넣지 않는다. 선택한 이미지는 홈 화면 앱에 전달된다.
- 기존 클라우드 서사 계약을 바꾸지 않았다. 검증된 장면 스타일을 이용하며 AI가 임의 코드·파일·아이콘 경로를 실행하지 않는다. 새로운 모델 호출은 없다.
- 아이콘 변화는 1분에 최대 한 번이다. 중복 이벤트 ID와 오래된 revision·복구 티켓은 무시한다.
- 홈 화면으로 나가도 잠시 표시할 수 있도록 일반적인 백그라운드 추론 취소와 아이콘 복구를 구분한다.
- 약 30초 뒤 앱 타이머와 비정확 OS 알람으로 복구를 요청한다. 앱 재진입·아이콘 연출 해제·단계/동의/대화 revision 변경·외형 교체·삭제·즉시 복구 때도 원상 복구한다.
- 복구 티켓만 로컬 저장하며 실패·속도 제한·예외는 복구 대기 상태로 남기고 재시도한다. 프로세스 재시작 직후 OS 예외가 발생하는 회귀를 실패로 재현한 뒤 수정했다.
- 추가 Android 권한, 정확한 알람 권한, 상시 실행 서비스, 외부 콘텐츠 제공자 및 새 유료 서비스는 도입하지 않았다. 복구 수신기는 외부 공개하지 않는다.

## 검증 결과

- core JUnit 123개, app debug JUnit 158개: 실패·오류·skip 0개. 새 바로가기 제어기 검사는 14개다.
- debug APK 및 Android test APK 빌드 성공. 전체 검증 명령은 `home-shortcut-build-2026-11-16.log`에 보관했다.
- Android Lint: 오류 0개, 기존 경고 9개.
- API36 에뮬레이터: 새 renderer 2개·UI 3개·실제 런처 1개, 총 6개 통과.
- 실제 런처 검사는 격리된 ID와 합성 이미지를 사용해 Android 추가 확인 → 홈 화면 표시 → 이미지 갱신 → 원본 복구 → 바로가기로 MIRA 열기를 검증했다. 수정 이미지와 원본은 다르며 복구 후 캡처는 원본 캡처와 일치했다.
- 기존 설정 10개·아바타 4개 회귀 검증 통과. 새 기능 6개를 포함한 최종 묶음 실행은 20/20 통과이며 skip은 없다.

초기 런처 화면 비교 1회에서 원본 해시 일치 대기가 실패했다. 독립된 테스트 ID와 여러 프레임의 안정된 아이콘 비교를 사용한 뒤 실제 런처 검사가 통과했다. 비활성화된 이전 테스트 ID를 다시 고정하려던 진단 실행도 실패했으므로 최종 검사는 실행마다 독립 ID를 사용한다. 기존 설정 뒤로가기 검사도 묶음에서 1회 실패·단독에서 통과해, 네이티브 설정창 포커스와 키보드 숨김 완료를 기다리는 조건을 보완했다. 이들은 제품 복구 성공이나 모델 추론으로 합산하지 않는다.

증거:

- `home-shortcut-verified-2026-11-16.log`: 최종 20/20 통과.
- `home-shortcut-emulator-2026-11-16.log`: 보완 전 묶음 실행의 19/20 이력.
- `home-shortcut-platform-diagnostic-2026-11-16.log`: 실제 런처 검사의 독립 성공.
- `home-shortcut-settings-back-followup-2026-11-16.log`: 기존 뒤로가기 검사의 단독 성공.
- `verification/home-shortcut-2026-11-16/icon-{normal,glitch,restored}.png`: 합성 아이콘만 잘라낸 실제 홈 화면 캡처.
- `home-shortcut-results.json`: 최종 집계, APK 경로·해시 및 실제 모델 호출 여부.

## 변경 파일

- `app/src/main/java/com/aislebyte/mira/shortcut/HomeShortcutController.kt`: 고정·게이트·중복·쿨다운·복구 제어.
- `app/src/main/java/com/aislebyte/mira/shortcut/AndroidHomeShortcutPort.kt`: Android 바로가기·복구 알람·비공개 수신기.
- `app/src/main/java/com/aislebyte/mira/shortcut/HomeIconRenderer.kt`: 원본을 보존하는 작은 아이콘 및 필터.
- `app/src/main/java/com/aislebyte/mira/ui/HomeShortcutControls.kt`: 한국어/영어 조작·상태·동의·복구.
- `app/src/main/java/com/aislebyte/mira/ui/AvatarPanel.kt`: 외형 설정 화면 연결.
- `app/src/main/java/com/aislebyte/mira/MiraApplication.kt`: 앱 수명 제어기와 재시작 복구.
- `app/src/main/java/com/aislebyte/mira/MiraViewModel.kt`: 적용 이미지·전면 복귀·동의·검증된 장면 연결.
- `app/src/main/AndroidManifest.xml`: 비공개 복구 수신기 등록.
- `app/src/test/java/com/aislebyte/mira/shortcut/HomeShortcutControllerTest.kt`: 제어·예외 회귀.
- `app/src/androidTest/java/com/aislebyte/mira/Home{IconRenderer,ShortcutUi,ShortcutPlatform}Test.kt`: 합성 이미지, UI 및 실제 런처 검증.
- `app/src/androidTest/java/com/aislebyte/mira/SettingsNavigationTest.kt`: 시스템 뒤로가기 검사의 네이티브 창/키보드 대기 보완.
- 본 문서·개발 상태·구현 계획·검증 로그·집계.

## 검증 한계

S25+는 이번 작업 중 연결되어 있지 않았고 One UI 홈에서의 모양·갱신 속도·배터리 제한은 미검증이다. Android 홈 화면의 캐시와 알람 지연, 강제 종료·재부팅 때문에 정확히 30초에 시각적으로 복구되는 것은 보장할 수 없다. 앱을 다시 열 때 재복구를 요청한다. 홈 화면 앱이 바로가기 고정을 지원해야 하며 앱 배지가 붙을 수 있다.

실제 Gemini Nano·클라우드 서사·이미지 생성 요청은 실행하지 않았다. 기본 APK의 클라우드와 이미지 생성 플래그는 꺼짐이다. 로컬 시험과 모의 CLOUD 이벤트의 제어기 테스트를 실제 Firebase 추론으로 표시하지 않는다. 유료 호출·배포·push·기존 사용자 자산 덮어쓰기는 하지 않았다.

다음 확인은 S25+에서 새 APK로 현재 적용된 얼굴을 실제로 고정하고 수동 시험·홈 이동·앱 재진입 복구를 확인하는 것이다. 이후 별도 승인된 Firebase 실연결 검증에서 생성된 장면과의 결합을 확인한다.
## Android 참고 문서

- [홈 화면 바로가기 만들기](https://developer.android.com/develop/ui/compose/system/shortcuts/creating-shortcuts): 홈 앱 지원 및 사용자 확인.
- [ShortcutManager](https://developer.android.com/reference/android/content/pm/ShortcutManager): 요청 접수와 고정 완료의 구분, 아이콘 갱신.
- [바로가기 관리](https://developer.android.com/develop/ui/compose/system/shortcuts/managing-shortcuts): 고정된 바로가기 갱신과 속도 제한.