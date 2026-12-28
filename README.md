<p align="center">
  <img src="brand/Sanz-Icon-512.png" width="108" alt="SANZ">
</p>

<h1 align="center">SANZ · 샌즈</h1>

<p align="center">
  An on-device Android assistant for Korean commands, screen guidance and image questions.
</p>

<p align="center">
  <a href="README.ko.md">한국어</a> ·
  <a href="https://github.com/herogate92/Sanz/releases/tag/v1.5.1">Download v1.5.1</a> ·
  <a href="models/README.md">Model setup</a> ·
  <a href="LICENSE">Apache 2.0</a>
</p>

Ask **“타이머 버튼이 어디 있어?”** (“Where is the timer button?”) while using Clock. SANZ can outline the matching control in yellow. You decide when to tap it. For a repeatable task, assemble a short routine and review the steps before running it.

The interface, commands and model responses are in **Korean**. The app runs on Android 12 or newer. Live screen guidance needs Android 14 or newer. The APK has no `INTERNET` permission.

| Ask about the current window | Find the highlighted button | Arrange a routine |
|:---:|:---:|:---:|
| <img src="docs/question.png" width="222" alt="Asking where the timer button is in Clock"> | <img src="docs/marked.png" width="222" alt="A yellow outline around the Timer tab in Clock"> | <img src="docs/editor.png" width="222" alt="Three steps in the routine editor"> |

## Try it in a minute

1. Download [Sanz-1.5.1.apk](https://github.com/herogate92/Sanz/releases/download/v1.5.1/Sanz-1.5.1.apk) and install it on an ARM64 or x86_64 device. The [release](https://github.com/herogate92/Sanz/releases/tag/v1.5.1) includes its SHA-256 checksum.
2. Open **샌즈**. Under **추천** (Suggestions), choose **계산기에서 12 더하기 7 계산해 줘**. Inspect the proposed calculation. You can try this preview without a model, microphone or accessibility service.
3. To run a supported task, review the requested access and tap **실행** (Run). If **설정 보기** (View settings) appears, the task needs the screen helper. You can always cancel.

## What runs locally

| Feature | What you need |
|---|---|
| Preview Korean commands and edit routines of up to five steps | Built-in rules |
| Run supported calculator, clock, settings and practice tasks | Approval for every run. Screen interaction also needs the accessibility service |
| Summarize, translate or ask about a saved picture | [Gemma 4 E2B](models/README.md) and one PNG, JPEG or WebP file |
| Describe changes in a selected app, ask a follow-up question or locate a button | Android 14+, Gemma and the screen helper. Sessions last up to 90 seconds |
| Dictate a Korean command | Microphone access and either Gemma or a compatible on-device Korean recognizer |

### Enable Gemma

Download the [pinned LiteRT-LM model](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/blob/ee5aff3ceb300961612fa38b314dd4ff8dfabea0/gemma-4-E2B-it.litertlm) separately. Keep at least **2.75 GB free** after saving the 2.48 GB file. In **설정** (Settings), tap **모델 파일 가져오기** (Import model). SANZ checks the file hash before use. Choose **모델 미리 준비** (Warm up) to test the CPU backend. GPU support is experimental.

## Access and limitations

- **샌즈 · 화면 도우미** is an optional Android accessibility service. It can read window content and interact with supported controls. Enable it only when needed. Avoid banking, authentication, private chats and other sensitive screens.
- Screen guidance can miss changes and misidentify controls. The app checks proposed actions against a limited list. Sending messages, making payments, deleting data and changing settings are outside that list. **중지** (Stop) cancels pending actions. Completed steps stay in effect.
- Captured windows and microphone audio are processed in memory. Imported model weights, settings and routines you save stay in app storage. Original files remain where you selected them.
- This is an experimental, development-signed build. See [testing and device coverage](docs/TESTING.md) for what was exercised on physical hardware.

## Build from source

Use JDK 21, Android SDK Platform 34 and Build Tools 34.0.0. Set `ANDROID_HOME` to your SDK directory and run the bundled Gradle wrapper.

```sh
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

On Windows, run `./tools/verify.ps1` in PowerShell with Build Tools 35 or newer also installed. It checks the tests, APK signature, launcher, supported ABIs, alignment and permission list. With dependencies cached, add `-Offline`. Both paths build `app/build/outputs/apk/release/app-release.apk`.

The application ID is `kr.s25.hanmadi` for upgrade compatibility. Local builds use a local development key. A build signed with a different key cannot update the published APK in place.

## Project

- [Android sources](app/src/main/java/kr/s25/hanmadi) · [Tests](app/src/test/java/kr/s25/hanmadi) · [Korean user guide](docs/USAGE.ko.md)
- [Model and integrity checks](models/README.md) · [Brand assets](brand/README.md) · [Third-party components](THIRD_PARTY.md)

SANZ is released under the [Apache License, Version 2.0](LICENSE). The model weights are distributed separately by their publisher.
