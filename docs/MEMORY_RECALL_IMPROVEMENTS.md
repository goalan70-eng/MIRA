# 로컬 장기 기억·회상 개선 — 2026-11-14

이미지 생성은 기존 구현과 우선순위를 유지했습니다. 실제 이미지 생성에 필요한 Firebase/App Check 설정·호출 비용 승인이 아직 없어, 외부 호출 없이 가능한 다음 순위의 로컬 기억 검색을 개선했습니다. 이미지 생성이나 실제 Nano 회상 품질을 검증한 것으로 간주하지 않습니다.

## 구현한 개선

기존 검색은 공백으로 나눈 질문 단어가 기억 본문에 부분 문자열로 있으면 선택했습니다. 한국어 조사·문장부호 때문에 필요한 기억을 놓치고, 영문 단어 일부나 일반 표현 때문에 무관한 기억을 선택할 수 있었습니다. 동점은 입력 순서에 의존해 세션의 추가 순서와 Room의 역순 로드 사이에서도 결과가 달라졌습니다.

- **검색용 정규화:** NFKC·대소문자·문장부호·제한된 한국어 조사를 처리합니다. `보리차를`과 `보리차는?`, `보리차에는?`을 연결하고 `Rust를`을 전각 `ＲＵＳＴ？` 질문으로 찾습니다. 원문을 수정하거나 의미가 같다고 판단해 사실을 다시 쓰지는 않습니다.
- **오탐 감소:** 영어 토큰 경계를 비교해 `car`와 `scar`, `tea`와 `teaching`을 구분합니다. 일반 질문/선호 표현을 제외하며, ‘선호’처럼 이름으로도 쓰이는 명사는 유지합니다.
- **출처·동의 우선:** history/memory/recall 동의를 모두 확인합니다. 소유자·USER_STATEMENT 근거·실제 사용자 발언·원문 일치를 검사하며 모호한 중복 ID와 잘못된 출처를 선택하지 않습니다. history가 꺼졌는데 memory/recall만 켜진 불일치 스냅샷도 차단합니다. 기존 세션은 이미 동의 정규화와 초기화 필터를 적용했으므로 이 불일치 사례를 실제 앱의 유출이 관찰된 것으로 보고하지 않습니다.
- **명시적 정정:** 유효한 사용자 기억의 더 높은 revision에 있는 `supersedes`만 적용합니다. 다른 소유자·모델 추론·오래된 수정 레코드가 기존 사용자 기억을 숨기지 못합니다. 문장 의미를 추측해 자동 정정하지 않습니다.
- **순서·중복:** 일치 주제어 수 → 기억 revision → 출처 turn → ID 순으로 정렬하고, 동일 출처/동일 진술의 반복을 제거합니다. revision/turn은 날짜가 아니며 달력상 시점을 추정하지 않습니다.
- **온전한 프롬프트 근거:** 세션은 최대 8개 후보를 검토하고 실제 프롬프트에는 예산 안에 온전히 들어가는 최대 3개 기억을 넣습니다. 본문이나 출처 ID가 잘리면 해당 기억을 건너뛰고 뒤의 후보를 검토합니다. 긴 상위 기억 4개 때문에 뒤의 짧은 근거가 누락되는 경계도 수정했습니다. 기본 3072 UTF-8 bytes 예산은 유지했습니다.
- **대화 연결:** 최근 8개 발언 밖에 있는 옛 출처도 전체 저장 자료에서 먼저 검증합니다. 재시작 후 정정된 기억·회상 동의 해제·기억 삭제가 다음 비공개 대화 컨텍스트에 반영되는 것을 검사했습니다. 기억 항목 삭제와 원본 대화 삭제는 별도이며, 기록이 남아 있으면 허용된 최근 대화에는 그 사용자 발언이 남을 수 있습니다.

개인 기억은 계속 `ONLY_ON_DEVICE` 대화 경로에만 들어갑니다. 이미지 생성·추상 서사의 입력 계약, 동의/단계/취소 revision, 원본 대화·Room 스키마·Keystore 형식은 유지했습니다. 새 서버·외부 모델·임베딩·자동 기억 추출·권한은 추가하지 않았습니다.

## 실제 검증

| 검사 | 최종 결과 |
|---|---|
| core JUnit | 기존 66개+신규 14개=80개 통과 |
| app JUnit | debug 23개·release 같은 23개 통과 |
| 서로 다른 단위 테스트 | 103개; release 재검증 포함 JUnit 실행 126개 |
| Android 계측 | 기존 32개+기억 DB 재열기 1개=33개 통과 |
| 최종 테스트 실패·오류·건너뜀 | 모두 0 |
| debug·unsigned release·계측 APK | 빌드 성공 |
| Lint debug / release | 오류 0, 기존 경고 13 / 4개 |
| 실제 Nano / 클라우드 모델 추론 | 미실행 |

신규 core 회귀 12개를 먼저 실행해 11개 실패를 확인했습니다. 추가 검토에서 복합 조사/일반 표현 2개, 후보 예산 경계 1개, 이름 필터 경계 1개도 실패로 재현한 뒤 수정했습니다. 신규 core 14개는 검색 10개·프롬프트 2개·세션 2개입니다. 합성 회귀의 통과율을 실제 사용자/모델의 회상 정확도 점수로 일반화하지 않습니다.

새 Android 계측은 실제 디스크 Room DB와 Android Keystore를 사용합니다. 사용자 발언 60개, 출처 있는 기억 2개를 저장하고 DB를 재열어 순서가 같은지, 최근 창 밖의 옛 출처가 온전하게 프롬프트에 들어가는지, recall만 껐을 때 저장된 기억은 유지되고 검색이 차단되는지 확인했습니다. 추론 엔진의 응답은 모의이며 `Provider.ON_DEVICE` 열거값 자체는 실제 모델 증거가 아닙니다.

최종 명령은 D드라이브 Java·SDK·Gradle 캐시와 Android 16/API 36 x86_64 에뮬레이터로 실행했습니다.

```powershell
.\gradlew.bat :core:test :app:testDebugUnitTest :app:testReleaseUnitTest :app:assembleDebug :app:assembleRelease :app:assembleDebugAndroidTest :app:lintDebug :app:lintRelease --offline --console=plain
.\gradlew.bat :app:connectedDebugAndroidTest --offline --console=plain
```

근거: `memory-recall-red.log`, `memory-recall-edge-red.log`, `memory-recall-candidate-red.log`, `memory-recall-name-red.log`, `memory-recall-build.log`, `memory-recall-device.log`, `memory-recall-results.json`과 각 빌드 폴더 XML. APK 크기·해시는 `verification-summary.json`을 따릅니다. 에뮬레이터 부팅의 시스템 UI 지연 대화상자는 시작 전에 Wait로 닫고 앱 테스트 포커스를 확보했습니다.

## 변경 파일

| 파일 | 변경 |
|---|---|
| `core/.../MemoryRetrieval.kt` | 독립 검색 정책 파일 추가 |
| `core/.../Policy.kt` | 기존 검색 객체를 전용 파일로 이동; 다른 정책 유지 |
| `core/.../DialoguePrompt.kt` | 완전한 기억/출처만 선택·후보 건너뛰기·상충 시 추측 대신 확인 지침 |
| `core/.../ChatSession.kt` | 일반 답변과 후속 반응의 기억 후보를 최대 8개로 지정 |
| `MemoryRetrievalTest.kt`, `MemoryPromptTest.kt`, `SessionTest.kt` | 검색·출처·예산·수정/삭제/동의·재시작 회귀 |
| `app/.../MemoryRecallStorageTest.kt` | 실제 암호화 DB 재열기 회귀 |

변경 전 상태는 `memory-recall-git-before.txt`, `memory-recall-source-before.json`, 변경 목록은 `memory-recall-changes.json`에 보관했습니다. 기존 아바타·UI·자산·Firebase 어댑터·저장소 제품 코드는 바꾸지 않았습니다. 커밋·push·게시·배포·유료 호출을 수행하지 않았습니다.

## 남은 한계와 다음 단계

이 구현은 제한된 키워드/조사 규칙입니다. 일반 형태소 분석·동의어·의미 검색·모든 이름/문장 이해를 제공하지 않습니다. 짧은 주제어, 다른 표현만 사용하는 질문, 예산보다 긴 기억은 여전히 누락될 수 있습니다. 긴 기억은 저장소에 그대로 남으며 임의의 요약·부분 인용을 사실 근거로 만들지 않습니다. 전체 기록 읽기와 선형 검색의 실휴대폰 성능도 별도 평가가 필요합니다.

실제 Nano의 한국어/영어 회상·부정 표현·상충 진술 처리·환각 억제는 미검증입니다. Firebase/App Check 설정과 지원 실휴대폰을 준비해 합성 다중 턴으로 별도 평가해야 합니다. 최우선 이미지 생성도 설정/호출 승인 대기 상태를 유지합니다. 이후 개발 순서는 [개발 로드맵](DEVELOPMENT_ROADMAP.md)을 따릅니다.
