# 앱 내 MIRA 이미지 생성 — 2026-11-14

사용자가 원하는 챗봇 외형을 앱 안에서 클라우드로 생성하고 적용하는 경로를 구현했습니다. 기본 공용 이미지를 개발 중 한 번 생성하는 방식이 아닙니다. 실제 유료 생성은 실행하지 않았으며 현재 결과는 SDK 컴파일·모의 생성·실제 Android 저장/UI 검증입니다.

## 2026-11-28 추가 검증 — 감독이 발상하는 글리치 초상화

아바타 설정에서 클라우드 전송을 허용하고 현재 AI 아바타를 보내기로 확인하면 텍스트 감독이 시각적 착시를 발상합니다. 감독에게는 가상의 초상화를 위한 작업 지시만 전달합니다. 이미지 모델은 검증된 연출안과 앱에서 생성한 원본을 받습니다. 완성한 이미지는 원본과 미소를 보존하면서 기존 공포 표정 자리에 저장합니다. 이미지 생성 또는 저장이 실패하면 이전 표정을 유지합니다. 글리치 장면 재생 중에는 이미지를 새로 생성하지 않습니다.

Sprint 3 에뮬레이터에서 App Check 토큰 교환 후 텍스트 감독 1회와 이미지 편집 1회를 요청했습니다. 감독은 축소해서 볼 때 미소로 읽히고 확대하면 도자기 표면의 선으로 보이는 장면을 제안했습니다. 같은 연출안이 편집 요청에 전달됐으나 앱에서 쓸 이미지는 얻지 못했습니다. 이 실행에서는 제공자의 세부 실패 사유를 확인할 수 없었습니다. 감독이 은발 원본의 머리색을 잘못 가정한 점을 반영해, 이후 지시에서는 머리색·의상·배경을 원본에 맡기고 표면에서 보이는 착시만 설계하도록 수정했습니다. 수정된 지시로 유료 호출을 추가 실행하지 않았습니다.

## 구현한 흐름

설정 → `나만의 MIRA 만들기` → 그림 스타일/외형 설명 → 별도 전송 허용 → `이미지 생성` → 미리보기 → `이 이미지 적용` 순서입니다. 그림 스타일은 일러스트·애니메이션풍·수채화·3D 캐릭터이며 기존 글꼴/배경 네 추천 스타일과 별개입니다.

- 입력은 최대 300자의 외형 설명과 그림 스타일뿐입니다. 요청 인터페이스에는 대화·기억·사진·서사 상태·앱 사용 정보를 받을 필드나 저장소 의존성이 없습니다.
- Firebase AI Logic의 `ResponseModality.IMAGE`와 `ImagePart`를 사용하고 `ONLY_IN_CLOUD`를 명시했습니다. 모델은 확인한 공식 문서의 `gemini-nano-banana-2.1`로 고정했습니다. 이 클라우드 이미지 모델은 개인 대화용 온디바이스 Gemini Nano와 별개입니다. [공식 이미지 생성 가이드](https://firebase.google.com/docs/ai-logic/generate-images-gemini)
- `AVATAR_CLOUD_ENABLED`는 기본 `false`이며 서사 `CLOUD_ENABLED`와 독립입니다. Firebase 준비·이미지 빌드 허용·사용자의 이미지 전송 동의를 모두 확인합니다. 기존 App Check 초기화를 사용합니다. 클라우드 서사 동의나 채팅 데모가 이미지 생성을 자동 실행하지 않습니다.
- 생성은 한 번의 사용자 조작으로 요청하고 자동 재시도하지 않습니다. 중복 요청을 차단하고 60초 대기 제한·취소·동의 해제·기본 아바타 복원 때 요청 버전을 무효화합니다. 늦은 결과가 현재 미리보기/선택을 덮어쓰지 않습니다.
- 생성 결과는 먼저 메모리의 미리보기로만 보관합니다. 직접 적용해야 앱 전용 `noBackupFilesDir/avatar/selected-avatar.png`에 저장합니다. 설명과 미적용 미리보기는 디스크나 saved state에 저장하지 않습니다. 원격 서비스의 보관 정책을 변경하거나 취소한 원격 요청의 과금 취소를 보장하는 기능은 아닙니다.
- PNG 서명·실제 디코딩·파일 4 MiB 한도·읽기 이미지 한 변 1536px 한도를 검사합니다. SDK Bitmap은 긴 변 768px 이하로 축소해 PNG로 저장합니다. `AtomicFile`로 교체하며 잘못된 파일을 적용하지 않습니다. 손상 파일은 오류를 표시하고 명시적 기본 아바타 복원으로 삭제할 수 있습니다.
- 기본 벡터·기존 화면 설정·대화/기억 DB 형식은 보존했습니다. 선택한 이미지는 채팅 헤더와 첫 화면에서 호흡·감정 테두리·공포 연출 중 정지·모션 감소를 반영합니다. 한 장의 이미지에서 눈·입 표정이 자동 생성되지는 않습니다. 기본 벡터의 눈깜빡임·표정은 그대로 지원합니다.

## 실제 검증 결과

| 검사 | 결과 |
|---|---|
| core JUnit | 66개 통과 |
| app JUnit | debug 23개·release 같은 23개 통과 |
| 서로 다른 단위 테스트 | 89개; release 중복 포함 JUnit 실행 112개 |
| Android 계측 | 기존 27개+신규 5개=32개 통과 |
| 최종 실패·오류·건너뜀 | 모두 0 |
| debug·unsigned release·계측 APK | 빌드 성공 |
| Lint debug / release | 오류 0개, 경고 13개 / 4개 |
| 실제 클라우드 이미지 생성 | 미실행 |
| 실제 개인 대화 Nano / 클라우드 서사 | 이번 작업에서도 미실행 |

신규 컨트롤러 JUnit 9개는 구현 전 모두 실패하는 것을 확인했습니다. 별도 전송 동의/빌드 차단·설명 제한·적용 전 미저장·실패 후 재시도·동의 해제 중 지연 결과·중복 요청·복원 중 지연 결과·취소·시간 초과를 검증합니다.

신규 Android 계측 5개는 실제 Bitmap/PNG·앱 파일 저장·재열기·삭제·손상 거절·축소, 모의 생성 제공자를 연결한 실제 Compose 미리보기/적용/기본 아바타 복원, 실제 앱의 설정 없음 안내와 생성 버튼 차단을 검사했습니다. 긍정 생성 시나리오의 이미지는 단색 합성 Bitmap이며 모델 출력이 아닙니다.

최초 전체 계측은 화면 캡처 보조 코드가 앱/하단 패널의 두 루트 중 하나를 고르지 못해 1개 실패했습니다. 루트를 명시한 뒤 전체 32개를 다시 실행해 통과했습니다. Compose 캡처는 실제 모달 창 대신 아래의 앱 창을 담아, 최종적으로 이 보조 코드를 테스트에서 제거하고 Android 화면 자체를 별도로 캡처했습니다. 동작 검사는 유지하고 설정 화면 시험 1개를 추가 재실행했습니다. 이 문제를 모델 생성 실패나 앱 기능 결함으로 분류하지 않았습니다. `avatar-device-initial.log`, `avatar-device.log`, `avatar-manual-setup.log`에 기록합니다.

신규 Lint 경고 1개는 Bitmap 축소에 `Bitmap.scale` KTX 사용을 권하는 항목입니다. 기존 버전/KAPT/KTX 권고를 포함해 debug 13개·release 4개이며 숨기지 않았습니다.

근거: `avatar-controller-red.log`, `avatar-controller-green.log`, `avatar-build.log`, `avatar-device.log`, `avatar-results.json`, 각 빌드 폴더 JUnit/Android XML. APK 해시는 `verification-summary.json`을 따릅니다. Android 플랫폼 검사는 D드라이브 SDK와 Android 16/API 36 x86_64 에뮬레이터에서 실행했습니다.

설정 미완료 상태의 실제 새 패널을 Android 화면으로 캡처해 레이아웃을 확인했습니다: [아바타 생성 설정 화면](screenshots/mira-avatar-setup.png). 이 화면은 모델 생성 결과의 증거가 아닙니다.

## 변경 파일

| 파일 | 내용 |
|---|---|
| `avatar/AvatarController.kt` | 외형 요청·4개 스타일·별도 동의·상태/버전·미리보기/적용/취소/복원 |
| `avatar/FirebaseAvatarGenerator.kt` | Firebase 클라우드 이미지 전용 어댑터 |
| `avatar/FileAvatarAssetStore.kt` | 제한된 PNG 검증·축소·원자적 저장·삭제 |
| `ui/AvatarPanel.kt`, `ui/GeneratedPortrait.kt` | 한국어/영어 생성 UI와 선택 이미지 렌더링 |
| `MiraApplication.kt`, `MiraViewModel.kt` | 전용 저장소/컨트롤러·요청 수명 연결 |
| `ui/MiraScreen.kt`, `ui/MiraPanels.kt`, `ui/MiraAvatar.kt` | 설정 진입점·선택 이미지 전달·기본 벡터 보존 |
| `app/build.gradle.kts` | 독립 이미지 생성 활성화/모델 설정; 새 의존성 없음 |
| `AvatarControllerTest.kt` | 신규 JVM 회귀 9개 |
| `AvatarStorageTest.kt`, `AvatarPanelTest.kt`, `AvatarSetupTest.kt` | 신규 Android 계측 5개 |

변경 전 Git/소스 해시는 `avatar-git-before.txt`, `avatar-source-before.json`, 실제 변경 목록은 `avatar-changes.json`에 기록합니다. 기존 core·데이터 저장 코드·사용자 자산은 변경하지 않았습니다. 저장소는 첫 커밋 전 `develop`이고 커밋·push·배포하지 않았습니다.

## 실제 생성에 남은 준비

현재 `app/google-services.json`이 없고 debug/release의 이미지/서사 클라우드 플래그는 모두 `false`입니다. 실제 생성 호출·사용 비용 승인과 Firebase/App Check 구성이 필요합니다. 준비 후 `-PenableAvatarCloud=true`로 이미지 경로만 활성화해 합성 외형 설명으로 실제 출력·거절·지연·재시도·적용/재실행을 검사해야 합니다. 앱에 별도 비밀 API 키를 하드코딩하지 않습니다.

지원 실휴대폰이 필요한 개인 대화 Nano 검증과 이미지 클라우드 검증은 별도 항목입니다. 실제 이미지 생성 성공·모델 품질/캐릭터 일관성·과금·서버 App Check enforcement는 이번 로컬 시험으로 입증하지 않았습니다. 표정별 추가 이미지, 사진 업로드, 복잡한 리깅, UsageStats, 음성 기능은 구현하지 않았습니다.

다음 순서는 [개발 로드맵](DEVELOPMENT_ROADMAP.md)에 반영했습니다. 실제 생성 경로를 검증한 뒤 장기 기억·과거 대화 회상 정확도 개선으로 이어갑니다.
