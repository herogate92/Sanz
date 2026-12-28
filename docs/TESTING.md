# SANZ 1.5.1 · Test coverage and limits

[English overview](../README.md) · [한국어 소개](../README.ko.md)

## Build 17

| Check | Result |
|---|---|
| Unit tests | 102 passed, 0 failed, 0 skipped across six suites |
| Release lint | 0 errors. Original build had 5 warnings. A clean offline rebuild had 3 warnings about the SDK and storage space check |
| APK | `kr.s25.hanmadi`, version 1.5.1 (17), min API 31, target API 34, ARM64 and x86_64 |
| Packaging | Non-debuggable, APK v2 development signature, ZIP alignment check with 16 KB page size |
| Requested permissions | `RECORD_AUDIO`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE` |
| Accessibility | Optional [screen helper](../app/src/main/res/xml/guide_access.xml) enabled separately in system settings |
| APK SHA-256 | `068305868f5a7f07f695f8aecfde4b35c6d7ae046bd254db916c856803ad887b` |
| Signing certificate SHA-256 | `d04b11e36913b9593c61a2d3359342227a8a5116bbb2add2b16e7bd6d007eaec` |

The published APK is the build installed on the test device. All 50 unpacked entries matched the clean rebuild by SHA-256. The APK containers had different hashes. Use the checksum above to verify the release download.

## Device coverage

- Galaxy S24+ on Android 17 received an in-place upgrade from 1.5.0 to 1.5.1. The installed APK digest matched the release asset. The original install time was preserved. Launcher registration was verified. Visual inspection and model startup after this upgrade are still untested.
- Earlier 1.5.0 checks on the same device covered CPU model warm-up, typed Korean commands and image questions. Screen guidance and microphone input have only partial test coverage. The screenshots in the overview illustrate earlier emulator runs.
- Galaxy S25 hardware, sustained use, power consumption and GPU acceleration still need validation. Results can vary with the device, locale and version of the target app.

## 검증 범위

단위 테스트 102개가 모두 통과했습니다. Lint 오류는 0개였고 최초 빌드에서 경고 5개, 공개 소스만으로 다시 빌드했을 때 경고 3개가 나왔습니다. 두 APK의 전체 해시는 달랐으며 압축을 푼 내부 파일 50개의 해시는 각각 일치했습니다.

공개 APK는 갤럭시 S24+에 업데이트한 파일입니다. 설치 후 APK 해시와 런처 등록을 확인했습니다. 업데이트 후 실제 화면 표시와 모델 로드는 다시 시험하지 않았습니다.

CPU 모델 준비, 한국어 글자 명령과 이미지 질문은 같은 기기의 1.5.0에서 확인했습니다. 소개 화면의 이미지는 이전 가상 기기 시험 예시입니다. S24+의 마이크와 접근성 조작, S25 실기기, 장시간 사용과 GPU 가속은 추가 검증이 필요합니다.

## Reproduce · 재검증

See the [build instructions](../README.md#build-from-source) or [한국어 빌드 안내](../README.ko.md#소스-빌드). The [verification script](../tools/verify.ps1) runs locally without installing to a device.
