# 로컬 저장 개선 — 2026-11-14

현재 환경에서 재현·수정할 수 있는 저장 비용 문제를 개선했습니다. 기존 통합 MIRA 흐름과 화면·아바타·프리셋은 유지했습니다. 실제 모델 연결을 완료한 것으로 판정하지 않습니다.

## 수정 내용

기존 `RoomLocalStore.save`는 설정 변경이나 한 문장 추가에도 전체 대화·기억을 삭제한 뒤 새 IV로 재암호화해 다시 저장했습니다. 이제 전체 스냅샷 계약은 유지하면서 현재 DB와 비교하여 달라진 행만 upsert하고 누락된 ID만 삭제합니다. 본문이 같으면 인증된 암호문을 재사용하고, 동일한 설정은 쓰지 않습니다.

- DB 스키마 version 1, 엔티티, AES-GCM 키·AAD·암호문 형식을 유지했습니다. 마이그레이션과 새 의존성은 없습니다.
- 저장소별 메모리 캐시는 현재 DB 행 전체가 일치할 때만 신뢰합니다. 다른 인스턴스가 변경한 행은 복호화·인증한 뒤 비교합니다.
- Mutex 안에서 처리하고 트랜잭션이 정상 복귀한 뒤 캐시를 교체합니다. 실패·취소 시 캐시를 비웁니다. 동의 철회·삭제 후에는 삭제된 본문을 캐시에 남기지 않습니다.
- 중복 대화·기억 ID는 쓰기 전에 거절합니다. 출처 사용자 발언·원문 일치·소유자·저장 동의 필터를 보존했습니다.
- 삭제는 400개 ID씩 처리합니다. 버리는 행은 복호화하지 않아 손상 데이터의 명시적 전체 삭제도 가능합니다. 유지할 손상 행은 오류로 처리합니다.
- 취소된 답변을 마지막 수락 스냅샷으로 복원하는 기존 `ChatSession` 처리는 수정하지 않았으며, 실제 암호화 DB 재열기 회귀도 다시 통과했습니다.

## 재현 및 측정

Android의 실제 Room·Keystore와 합성 데이터로 실행했습니다. 테스트 DB에만 SQL INSERT/UPDATE/DELETE 감사 트리거를 설치했습니다. 아래 횟수는 SQL로 바뀐 행 수이며, 시간·배터리 벤치마크나 실휴대폰 속도 배수는 아닙니다.

| 시나리오 | 수정 전 관찰 | 수정 후 확인 |
|---|---|---|
| 동일 스냅샷 저장: 대화 2개·기억 1개 | 설정 포함 총 8회 행 변경 | 총 0회 |
| 기존 대화 120개에 사용자 발언 1개 추가 | 대화 행 241회 변경 | 대화 1회·기억 0회, 기존 암호문 보존 |
| 출처 발언 1개와 해당 기억 정정 | 대화 행 4회 변경 | 대화 1회·기억 1회, 무관한 행 보존 |
| 기억만 잊기 | 대화 행 4회 변경 | 대화 0회·기억 삭제 1회 |
| 1100개 대화에서 마지막 1개만 유지 | 남길 행도 재암호화 | 삭제 1099회, 유지할 행의 암호문 보존 |

추가한 저장 테스트 10개는 수정 전에 7개 실패했고 수정 후 모두 통과했습니다. 본문 변경 없는 메타데이터 갱신, 동의 철회 후 캐시 비복원, 다른 저장 인스턴스와 캐시 불일치, 손상 행 거절·명시적 삭제, 트랜잭션 실패 롤백·재시도, 중복 대화/기억 ID도 검사했습니다.

## 최종 검증

D드라이브 Java·SDK·Gradle 캐시와 `MIRA_API36` Android 16/API 36 x86_64 에뮬레이터를 사용했습니다.

| 검사 | 실제 결과 |
|---|---|
| core JUnit | 66개 통과 |
| app JUnit | debug 14개·release 같은 14개 통과; 서로 다른 단위 테스트 총 80개 |
| Android 계측 | 기존 17개+신규 저장 10개=27개 통과 |
| 실패·오류·건너뜀 | 각 최종 테스트 모음에서 모두 0 |
| debug·unsigned release·계측 APK | 빌드 성공 |
| Lint debug / release | 오류 0개, 기존 경고 각 12개 / 3개 |

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --offline --rerun-tasks --console=plain
.\gradlew.bat :app:connectedDebugAndroidTest --offline --console=plain
```

첫 명령은 빌드 작업 158개를 재실행해 성공했습니다. 전체 계측도 성공했습니다. 에뮬레이터의 시스템 응답 지연 대화상자는 테스트 시작 전에 Wait로 닫고 런처 포커스를 확인했습니다. 앱 성능 문제나 실기기 안정성의 증거로 해석하지 않았습니다.

근거는 `local-storage-red.log`, `local-storage-green.log`, `local-storage-build.log`, `local-storage-device.log`, `local-storage-results.json`과 빌드 폴더의 JUnit/계측 XML입니다. 최신 APK 크기·SHA-256은 `verification-summary.json`에 기록합니다.

## 변경 파일과 한계

제품 코드 변경은 `data/RoomLocalStore.kt`, `data/MiraDatabase.kt` 두 파일이며 `IncrementalStorageTest.kt`를 추가했습니다. 시작 시 48개 소스·설정 파일의 해시를 기록했고, 기존 파일 중 바뀐 것은 위 제품 코드 두 파일뿐입니다. 자산·UI·core·Firebase 어댑터는 바꾸지 않았습니다. 시작 Git 상태와 파일 해시는 `local-storage-git-before.txt`, `local-storage-source-before.json`, 변경 목록은 `local-storage-changes.json`에 보관합니다. 저장소는 첫 커밋 전 `develop`이며 커밋·push·배포하지 않았습니다.

전체 DB 읽기·선형 스냅샷 비교와 메모리 내 전체 기록 보관은 남아 있습니다. 캐시도 세션 내 원문 참조와 암호화 행을 보관하므로 메모리 비용이 있습니다. 여러 독립 세션이 오래된 전체 스냅샷을 저장하는 충돌을 새로 해결한 것은 아닙니다. 전원 차단·키 분실·실휴대폰 장시간 성능은 별도 평가가 필요합니다.

실제 온디바이스 Gemini Nano와 클라우드 Gemini 호출은 실행하지 않았습니다. 데모·모의 엔진 시험을 실제 추론 증거로 취급하지 않습니다. `google-services.json`·실제 App Check 구성·지원 실휴대폰이 없어 실제 통합 모델 검증은 남아 있습니다. 클라우드 기본 비활성화와 민감 대화 `ONLY_ON_DEVICE` 정책을 유지했습니다.

다음 최우선 마일스톤은 지원 실휴대폰과 Firebase/App Check 설정으로 실제 개인 대화 경로를 검증하는 것입니다. 현재 환경에서는 필요한 저장 구현과 자동 검증을 완료했습니다.
