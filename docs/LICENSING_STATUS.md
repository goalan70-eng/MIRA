# 라이선스·외부 구성요소 상태

2026-11-29 사용자 결정에 따라 루트에 [Apache License 2.0](../LICENSE) 원문을 추가했습니다. [apache.org의 원문](https://www.apache.org/licenses/LICENSE-2.0.txt)을 수정 없이 사용했으며 SHA-256은 `cfc7749b96f63bd31c3c42b5c471bf756814053e847c10f3eb003417bc523d30`(LF 줄바꿈 기준)입니다. 이 문서는 배포 허락이나 법적 권리 확인을 대신하지 않습니다.

저작권자는 `Copyright 2026 SUNGHO CHOI`이며 루트 [NOTICE](../NOTICE)에 표기했습니다.

- 2026-11-28 검토 기록상 대회는 Apache를 선호하되 다른 오픈소스 라이선스도 허용합니다. 2026-11-29의 자동 재확인은 대회 페이지가 접속을 거부(HTTP 403)해 하지 못했으므로, 제출 전에 브라우저에서 다시 확인합니다.
- 2026-11-29 `releaseRuntimeClasspath`의 좌표 229개를 로컬 POM으로 점검했습니다. 오픈소스가 아닌 약관을 선언한 항목은 ML Kit Terms of Service 13개, Android SDK License 5개, Play Core 약관 1개, Play Integrity 약관 1개입니다. POM이 로컬에 없어 확인하지 못한 41개에는 `play-services-basement`가 포함됩니다. 이 SDK들은 각자의 약관을 따릅니다.
- 실제 의존성은 Gradle 설정과 고정 버전, Firebase/Android SDK 약관 및 각 배포물의 라이선스·고지를 기준으로 검토해야 합니다. 프로젝트 라이선스가 외부 SDK·모델·이미지의 권리를 덮어쓰지 않습니다.
- 현재 음성은 Android/Google 설치형 서비스입니다. 이들 모델 가중치를 앱 저장소에 복사해 배포하지 않았습니다.
- 공식 FAQ는 외부 SDK·오픈소스의 적법한 사용을 허용하면서 앱 AI 추론은 Firebase AI Logic을 거쳐야 한다고 명시합니다. 라이선스가 허용된다는 사실만으로 직접 실행하는 외부 모델의 대회 적격이 확인되지는 않습니다. Android 음성·얼굴 탐지, ML Kit OCR·이미지 라벨링, OpenCV 모델의 대회 적격을 확인해야 합니다. [규정 검토](SUBMISSION_READINESS.md)
- Whisper·MeloTTS·Qwen3-TTS·Supertonic은 조사 후보이며 앱 의존성이나 배포 가중치로 추가하지 않았습니다. 음성 모델 교체는 대회 보조 추론 허용 범위와 배포 조건을 확인한 뒤 별도로 판단합니다.
- 얼굴 검출 YuNet에는 MIT, 얼굴 인식 SFace와 OpenCV에는 Apache-2.0 라이선스 사본이 포함돼 있습니다. 공개 전 선택한 배포 범위에 맞춰 원본 출처와 고지 보존 여부를 검토합니다. [동봉 라이선스](../app/src/main/assets/person_photo_models/)
- 원본 벡터 아바타·아이콘·프로젝트 스크립트와 사용자가 적용한 생성 이미지, 합성 테스트 이미지를 구분합니다. 사용자의 이미지나 대화 자료를 공개 제출 자산으로 자동 포함하지 않습니다.
- 저장소 게시 전 코드·의존성 고지·자산별 권리·생성/기존 코드 사용 내역과 비밀정보 제외를 검토합니다. `origin`의 웹 주소는 인증 없이 접근했을 때 HTTP 404를 반환했습니다. 공개 접근이 확인된 주소를 확보한 뒤 제출 매니페스트에 넣습니다.

Apache License 2.0은 MIRA의 자체 소스에 적용합니다. 소스에 CC0-1.0으로 표시한 예문은 그 표시를 유지합니다. YuNet·SFace·OpenCV, Natural Earth, 계측 테스트용 사진(CC BY 2.0, NASA)은 각자의 출처와 배포 조건을 따릅니다.

프로젝트 기존 작업·기간 중 변경과 출처 정리는 [영문 고지 초안](BUILD_PERIOD_DISCLOSURE_EN.md)에 연결했습니다. 사용자의 실제 생성 이미지·대화나 레거시 프로젝트 자산을 이 작업으로 공개 허락한 것으로 취급하지 않습니다.

공식 근거: [대회 요건과 공개 라이선스](https://firebasehybridaihackathon.devpost.com/), [공식 규정 6항의 외부 통합·오픈소스 조항](https://firebasehybridaihackathon.devpost.com/rules), [외부 AI·SDK FAQ](https://firebasehybridaihackathon.devpost.com/details/faqs).
