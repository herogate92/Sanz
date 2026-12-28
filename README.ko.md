<p align="center">
  <img src="brand/Sanz-Icon-512.png" width="108" alt="SANZ">
</p>

<h1 align="center">샌즈 · SANZ</h1>

<p align="center">
  한국어로 명령하고, 화면을 함께 살펴보고, 사진에 대해 질문하는 안드로이드 온디바이스 AI 도우미
</p>

<p align="center">
  <a href="README.md">English</a> ·
  <a href="https://github.com/herogate92/Sanz/releases/tag/v1.5.1">v1.5.1 다운로드</a> ·
  <a href="docs/USAGE.ko.md">사용 설명서</a> ·
  <a href="LICENSE">Apache 2.0</a>
</p>

시계 앱에서 **“타이머 버튼이 어디 있어?”**라고 물어보세요. 샌즈가 화면에서 버튼을 찾아 노란 테두리로 표시하면 직접 눌러 이동할 수 있습니다. 자주 하는 작업은 루틴으로 묶어 실행 전에 순서와 내용을 검토할 수 있습니다.

한국어 화면과 명령을 지원합니다. Android 12 이상에서 설치할 수 있고 화면 동행은 Android 14 이상에서 사용할 수 있습니다. APK는 인터넷 권한을 요청하지 않습니다.

| 현재 화면에 질문 | 버튼 위치 확인 | 루틴 순서 편집 |
|:---:|:---:|:---:|
| <img src="docs/question.png" width="222" alt="타이머 버튼 위치 질문"> | <img src="docs/marked.png" width="222" alt="시계 앱 타이머 탭에 표시된 노란 테두리"> | <img src="docs/editor.png" width="222" alt="세 단계로 구성된 루틴 편집 화면"> |

## 처음 사용하기

1. [Sanz-1.5.1.apk](https://github.com/herogate92/Sanz/releases/download/v1.5.1/Sanz-1.5.1.apk)를 다운로드해 ARM64 또는 x86_64 기기에 설치합니다. 파일 확인용 SHA-256은 [릴리스 페이지](https://github.com/herogate92/Sanz/releases/tag/v1.5.1)에 있습니다.
2. **샌즈 → 추천 → 계산기에서 12 더하기 7 계산해 줘**를 선택합니다. 작업 미리보기까지는 모델, 마이크, 접근성 권한 없이 체험할 수 있습니다.
3. 실행할 내용을 확인한 뒤 **실행**을 누릅니다. **설정 보기**가 나오면 화면 도우미가 필요한 작업입니다. 접근성을 켜지 않고 취소해도 됩니다.

## 기능별 준비 사항

| 기능 | 필요한 조건 |
|---|---|
| 한국어 명령 검토, 최대 5단계 루틴 편집 | 기본 규칙 모드 |
| 계산기, 시계, 설정 화면, 연습장 작업 | 실행할 때마다 승인 필요. 화면 조작에는 접근성 서비스도 필요 |
| 저장된 이미지 요약, 번역, 질문 | [Gemma 4 E2B](models/README.md)와 PNG, JPEG 또는 WebP 이미지 한 장 |
| 선택한 앱의 변화 설명, 추가 질문, 버튼 위치 표시 | Android 14 이상, Gemma, 화면 도우미. 한 번에 최대 90초 |
| 한국어 받아쓰기 | 마이크 권한과 Gemma 또는 기기 내 한국어 음성 인식기 |

### Gemma 사용하기

[지정된 LiteRT-LM 모델](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/blob/ee5aff3ceb300961612fa38b314dd4ff8dfabea0/gemma-4-E2B-it.litertlm)을 별도로 받으세요. 2.48 GB 파일을 저장한 뒤에도 **2.75 GB 이상**의 여유 공간이 필요합니다. **설정 → 모델 파일 가져오기**를 누르면 샌즈가 파일의 해시를 검증합니다. **모델 미리 준비**로 CPU에서 실행되는지 확인할 수 있습니다. GPU 가속은 실험 기능입니다.

## 권한과 한계

- **샌즈 · 화면 도우미**는 창 내용을 읽고 지원하는 버튼을 누르거나 스크롤할 수 있는 접근성 서비스입니다. 필요할 때만 켜고 금융, 인증, 개인 대화 등 민감한 화면에서는 사용하지 마세요.
- 화면 설명이나 버튼 위치가 틀릴 수 있습니다. 앱은 허용된 동작만 검토하고 실행합니다. 전송, 결제, 삭제, 설정값 변경은 지원하지 않습니다. **중지**를 누르면 이후 단계가 멈추며 이미 실행한 작업은 유지됩니다.
- 앱에서 캡처한 창과 마이크 입력은 메모리에서 처리합니다. 가져온 모델, 설정과 직접 저장한 루틴은 앱 전용 공간에 보관합니다. 선택한 원본 파일은 그대로 유지됩니다.
- 개발용 인증서로 서명한 실험 버전입니다. 실제 기기에서 확인한 범위는 [검증 기록](docs/TESTING.md)을 참고하세요.

## 소스 빌드

JDK 21, Android SDK Platform 34와 Build Tools 34.0.0을 설치하고 `ANDROID_HOME`을 SDK 폴더로 지정합니다. 프로젝트 루트에서 실행하세요.

```sh
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

Windows에서는 Build Tools 35 이상도 설치한 뒤 PowerShell에서 `.\tools\verify.ps1`을 실행하면 테스트, APK 서명, 런처, ABI, 정렬과 권한을 검증할 수 있습니다. 의존성이 캐시에 있으면 `-Offline`을 추가합니다. APK는 `app/build/outputs/apk/release/app-release.apk`에 생성됩니다.

기존 설치본과의 호환성을 위해 앱 ID는 `kr.s25.hanmadi`를 유지합니다. 직접 빌드하면 로컬 개발 키를 사용합니다. 공개 APK와 서명이 다르면 기존 앱에 덮어 설치할 수 없습니다.

## 프로젝트 자료

- [Android 소스](app/src/main/java/kr/s25/hanmadi) · [테스트](app/src/test/java/kr/s25/hanmadi) · [상세 사용 설명서](docs/USAGE.ko.md)
- [모델 및 파일 검증](models/README.md) · [브랜드 자료](brand/README.md) · [외부 구성요소](THIRD_PARTY.md)

샌즈는 [Apache License 2.0](LICENSE)으로 공개합니다. 모델 가중치는 원 배포처에서 별도로 제공합니다.
