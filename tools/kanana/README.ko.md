# 샌즈의 한국어 받아쓰기

Powered by Kanana

개인용 하이브리드 빌드에서 카나나 음성 모델을 APK에 포함한다. 샌즈의 기존 젬마 파일은 그대로 사용한다. 카나나는 음성을 문장으로 바꾸고, 젬마는 앱 선택과 화면 판단, 대화를 처리한다. 기존에 모델 받아쓰기를 꺼 둔 경우 시스템 음성 인식 설정을 유지한다. WAV 입력은 최대 12초, 16 kHz 모노 16비트 PCM이다.

앱을 열면 기존 음성 파일이 설치되어 있고 모델 받아쓰기와 마이크 권한이 켜져 있을 때 카나나를 별도 스레드에서 준비한다. 메모리가 부족하거나 절전 모드이면 미리 불러오지 않는다. 이 단계에서 녹음하거나 새 모델을 설치하지 않는다. 마이크 입력과 WAV 가져오기는 하나의 카나나 인식기를 공유하고, 카나나를 사용할 수 없으면 기존 젬마 작업 스레드에서 처리한다.

## 준비된 모델 팩으로 빌드

`app/src/main/cpp/kanana.cpp`를 수정한 경우 아래의 `native.ps1` 명령으로 팩의 `libsanz_kanana.so`를 먼저 다시 빌드한다. Gradle은 지정한 팩의 네이티브 라이브러리를 그대로 포함한다.

프로젝트 루트에서 로컬 팩의 경로를 지정한다. 이 옵션을 생략하면 기존 젬마 전용 APK가 생성된다. 두 빌드는 설치 패키지가 같으므로 기기에 넣을 파일을 확인한다.

```powershell
./gradlew.bat "-PkananaDir=.local/hybrid" "-Dorg.gradle.jvmargs=-Xmx6144m -Dfile.encoding=UTF-8" :app:testReleaseUnitTest :app:assembleRelease
```

설치 파일은 `app/build/kanana/outputs/apk/release/app-release.apk`에 생성된다. 서명 인증서와 패키지 이름을 기존 설치본과 대조한 다음 업데이트 설치한다. 앱 삭제 또는 데이터 초기화가 필요하지 않다. 기기에서 처음 사용할 때 모델 두 개와 필터를 앱 내부에 검증 후 복사하므로 APK 외에 약 1.48 GB의 여유 공간이 더 필요하다. 녹음은 메모리에서만 처리한다.

## ARM64와 x86_64를 함께 지원하는 APK

Android x86_64 가상 기기에서 ARM64 전용 APK를 실행하면 LiteRT의 모델 초기화 중 앱이 종료되는 현상이 확인됐다. 이 조합에서는 Gemma 초기화를 건너뛰고 호환 APK 설치 방법을 안내한다. 가상 기기에서도 Gemma를 쓰려면 두 아키텍처를 함께 포함한다. Android가 기기에 맞는 라이브러리를 선택하며 음성 모델 파일은 한 번만 포함된다.

`kananaX64Dir` 아래 `x86_64/`에 같은 소스로 빌드한 `libsanz_kanana.so`, `libllama.so`, `libggml.so`, `libggml-base.so`, `libggml-cpu.so`와 해당 ABI의 `libonnxruntime.so`를 준비한다. 사용한 CPU 명령어 옵션을 가상 기기가 지원하는지 확인한다.

```powershell
./gradlew.bat "-PkananaDir=.local/hybrid" "-PkananaX64Dir=.local/gemma-startup/jni" :app:testReleaseUnitTest :app:assembleRelease
```

결과는 `app/build/kanana-multi/outputs/apk/release/app-release.apk`에 생성된다. `kananaX64Dir`을 생략하면 기존 ARM64 전용 빌드가 유지된다.

## 팩 재생성

`tools/kanana/export.py`의 입력 폴더에 아래 파일을 둔다. 스크립트가 원본 SHA-256을 확인한다.

| 원본 | 입력 파일 |
| --- | --- |
| [Kakao Kanana-2-o](https://huggingface.co/kakaocorp/kanana-2-o-1.3b/tree/5112669c1f031c13c2e648c23fdaaa6e33ad88e3)의 config.json, modeling_audio.py, rope.py | ref-config.json.txt, ref-modeling_audio.py.txt, ref-rope.py.txt |
| [음성 인코더](https://huggingface.co/gatilin/kanana-2-o-1.3b-audio-encoder/tree/703b6af35a4874bc0770a088fccb1994a8f36a2e)의 model.safetensors | audio.safetensors |
| [Xylolabs Q4_K_M](https://huggingface.co/Xylolabs/kanana-2-o-1.3b-GGUF/tree/90855aa26caa79e2a2be975de0cfa6d7a8f0497e) | K.gguf |
| [ASR 참고 구현](https://huggingface.co/JunhoKang/kanana-2-o-1.3b-asr-gguf/tree/7a3920d0209ba35e2d141b55915de31b6d4595e8)의 audio_pack/filters.npy | filters.npy |

Windows에서 Python 3.13, torch 2.8.0 CPU, numpy 2.2.6, onnx 1.18.0, safetensors 0.6.2와 onnxruntime을 사용했다. ONNX 파일의 크기와 해시가 달라지면 원본과 비교 검증 후 `SpeechPack`의 고정값과 캐시 디렉터리 버전을 함께 갱신한다.

[llama.cpp b13837](https://github.com/ggml-org/llama.cpp/releases/tag/b13837)의 Android ARM64 압축 파일에서 libllama 및 libggml 계열 공유 라이브러리를 입력 폴더의 bin에 놓고 같은 태그의 llama.h, ggml 헤더를 입력 폴더에 놓는다. Android 압축 파일 SHA-256은 `4b0b1b4e8c8f75fb6f84a4efed1cb22338b3a5be22aacc4a946ca27c1012d891`이다. ONNX Runtime Android 1.22.0 AAR의 headers 및 jni/arm64-v8a도 같은 입력 폴더에 둔다. 별도 서버나 실행 파일은 필요하지 않다.

```powershell
python tools/kanana/export.py .local/ks-216 .local/hybrid
./tools/kanana/native.ps1 -Inputs .local/ks-216 -Output .local/hybrid -Ndk .local/hybrid/android-ndk-r27c
```

출력 폴더의 assets/notices에 이 폴더의 Notice.txt와 각 원본 라이선스 및 고지를 포함한다. 필수 파일명은 `app/kanana.gradle`을 따른다. 카나나 사용에는 Kanana Open License Agreement 2.2절의 금지된 사용 정책이 적용된다.

## 연동 검증

별도 시험 APK는 `:app:assembleReleaseAndroidTest`로 빌드한다. 팩의 testAssets/clips.bin은 15개 공개용 시험 발화를 순서대로 묶은 입력이다. 각 녹음은 리틀 엔디언 uint32 샘플 개수와 int16 모노 PCM으로 구성한다. 다섯 번째 문장은 “시계 앱에서 타이머를 열어 줘”다. 시험 패키지에만 이 파일이 포함된다.

`kr.s25.hanmadi.test/kr.s25.hanmadi.HybridProbe`는 실제 터치나 전송을 수행하지 않는다. 검증 후 별도 시험 패키지만 제거한다.

- `snapshot` 모드는 루틴 및 내 공간의 비교값과 젬마 파일 해시를 확인한다.
- `launcher` 모드는 설치된 시계 앱에서 한국어와 영어 이름을 읽는다. 두 이름으로 같은 실행 화면을 찾는지, 실행 화면이나 UID가 변경되면 요청을 거부하는지 확인한다. 두 언어의 이름이 다른 시계 앱이 필요하다.
- `hybrid` 모드는 받아쓰기, 설치된 시계 앱 선택, 모의 타이머 탭 판단, 12초 파일 및 취소를 시험한다.
- `direct` 모드는 이미 설치된 카나나로 같은 발화의 앞부분 두 구간과 전체 문장을 차례로 인식한다. 전체를 처음부터 계산한 문장과 일치하는지, 실제 앱 목록에서 시계를 찾는지, 모의 화면의 타이머 탭 한 곳만 선택하는지, 질문 세 건을 실행하지 않는지 확인한다.
- `benchmark` 모드에서는 같은 앞부분을 매회 복원하고 재사용 여부를 바꿔 가며 여섯 쌍을 추가로 측정한다. 측정 범위는 준비가 끝난 카나나의 최종 인식이다. 앞부분에서 이미 수행한 계산과 마이크 입력, 발화 종료 대기, 앱을 여는 시간은 포함하지 않는다.
