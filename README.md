<p align="center">
  <img src="brand/Sanz-Icon-512.png" width="108" alt="SANZ">
</p>

<h1 align="center">SANZ 2.16 beta · 샌즈</h1>

<p align="center">
  An on-device Android assistant for Korean commands, screen guidance and image questions.
</p>

<p align="center">
  <a href="README.ko.md">한국어</a> ·
  <a href="https://github.com/herogate92/Sanz/releases">Releases</a> ·
  <a href="models/README.md">Model setup</a> ·
  <a href="LICENSE">Apache 2.0</a>
</p>

Ask **“타이머 버튼이 어디 있어?”** (“Where is the timer button?”) on the home screen to see a sample Clock layout. In a walkthrough, SANZ highlights the next control on your device. You decide when to tap it. For a repeatable task, assemble a short routine and review the steps before running it.

The interface, commands and model responses are in **Korean**. The app runs on Android 12 or newer. Live screen guidance needs Android 14 or newer. The APK has no `INTERNET` permission.

> **2.16 beta** · Keep to-dos in **내 공간** (My spaces) and see what is due in **오늘의 브리핑** (Today's briefing). This beta also adds optional automatic approval and a compact task toolbar. [Tests and limits](docs/TESTING.md)

## What's new in the 2.16 beta

Changes since 2.14.0:

- **Spaces and briefing** · Group your own to-dos by space. Ask **뭐부터 할까?** (“What should I do first?”) to see the next one.
- **Automatic approval** · Clear commands and saved routines can start immediately. Automatic approval and each additional permission are off by default.
- **Compact task toolbar** · Tap the orb during a phone task to pause or give a new instruction. Drag it out of the way.
- **Stricter checks before tapping** · Buttons labeled OK, Order or Leave need confirmation. Buttons labeled as payment, deletion or account closure are skipped. The check relies on button names, so icon-only buttons can slip through.
- **Questions stay questions** · Asking how to open the timer gets an answer instead of a phone task.
- **Memory released when idle** · SANZ unloads Gemma about three minutes after you leave the app and loads it again when needed.

## Home and conversation

<p align="center">
  <img src="docs/spaces/home.png" width="30%" alt="Home screen with the blue orb, today's briefing and three spaces">
  <img src="docs/spaces/space.png" width="30%" alt="A book club space with one of three to-dos completed">
  <img src="docs/spaces/briefing.png" width="30%" alt="Today's briefing listing the next to-dos by time">
</p>

Tap the orb to speak or type a message. Tap **음성 대화** for a hands-free conversation. SANZ reads the answer aloud and listens again. Tap **끼어들기** to interrupt or **끝내기** to finish.

Tap **첫 공간 만들기** to create a space, pick a cover and add to-dos. The briefing uses only the to-dos you save on this device. It does not read your calendar or send notifications.

Open **앱으로 시작 → 전체 보기** to pick an app and see suggested tasks. For example, select Clock, tap **타이머 버튼 위치** and follow up with **그럼 스톱워치는?** to see the two tabs in a sample layout. Use **화면 동행** to find a control on the actual screen.

Use **+ → 명령 예시** for all 21 command examples and **+ → 내 루틴** for saved routines. In Gemma mode, open-ended questions can refer to up to six recent exchanges. Try **오늘 뉴스 좀 알려줘** and then **경제 쪽으로** to choose an app for an economic news search. By default, review the task before starting. Read the [Korean guide](docs/USAGE.ko.md#새-홈과-대화) for the full conversation flow.

Use **한 줄로 요약해 줘** for a one-line summary or **더 쉽게 설명해 줘** for a simpler explanation. After asking about a Clock tab, say **그거 열어 줘** to review a request to open that tab.

## App control and reading

- **Phone tasks** show the proposed app and goal by default. Enable **설정 → 화면 도우미 → 작업 자동 승인** to start clear everyday commands and saved routines immediately. Drag the orb to move the compact toolbar or tap it to change the task. Under **추가 권한 설정**, app switching, text entry, sending, saving, downloading and Play Store installation each require a separate opt-in. Switches and checkboxes always ask first. [Phone agent guide in Korean](docs/PHONE-AGENT.ko.md)
- **Search** for a topic, then try **이번에는 강아지로 바꿔 줘** to review a new search for puppies in the same app. The target app may record a search when it runs.
- **글 요약** can summarize a visible page or read a supported article or book from the beginning. Review excerpts from the source and check for the **부분 요약** label if some text could not be read. [Supported readers and limits](docs/USAGE.ko.md#기존-읽기와-검색-기능)

## Walkthroughs and routines

| Follow the next key | Confirm before moving on | Find the Stopwatch tab |
|:---:|:---:|:---:|
| <img src="docs/coach.png" width="222" alt="SANZ outlines the first key of 12 + 7"> | <img src="docs/coach-next.png" width="222" alt="Result 19 verified, waiting for Next app"> | <img src="docs/coach-clock.png" width="222" alt="Stopwatch highlighted in Clock"> |

- **직접 따라하기** (Walkthrough) opens the approved screen, marks the next control and checks your progress. You operate the controls. Pause or stop at any time. Confirm each app switch with **다음 앱**. This mode uses the accessibility service for up to two minutes without microphone input, image capture or model inference during guidance.
- **내 루틴** (My routines) lets you name a saved task. Say or type **아침 준비 루틴** to call a routine named **아침 준비**. You can review it first or turn on **작업 자동 승인** to run it immediately. Up to three named shortcuts appear in the **+** menu.
- **대화 기록** (Conversation history) shows the last six exchanges for one image or screen session. Follow-up questions about a picture can refer to the previous two turns. Tap **대화 지우기** to clear the context. History stays in memory.

## Try it in a minute

1. Install [Sanz-2.16.0-beta.3.apk](https://github.com/herogate92/Sanz/releases/download/v2.16.0-beta.3/Sanz-2.16.0-beta.3.apk) on an ARM64 or x86_64 device. If you already have SANZ, install over it without uninstalling. See the [release notes](https://github.com/herogate92/Sanz/releases/tag/v2.16.0-beta.3) for its SHA-256 or [build from source](#build-from-source). The stable release is [2.14.0](https://github.com/herogate92/Sanz/releases/tag/v2.14.0).
2. Open **샌즈**. Under **+ → 명령 예시 → 추천** (Suggestions), choose **계산기에서 12 더하기 7 계산해 줘**. Inspect the proposed calculation. You can try this preview without a model, microphone or accessibility service.
3. If **설정 보기** (View settings) appears, the task needs the screen helper. For supported steps choose **직접 따라하기** to do it yourself or **자동 실행** for automatic operation. **실행** opens a single destination.

## What runs locally

| Feature | What you need |
|---|---|
| Preview Korean commands and edit routines of up to five steps | Built-in rules |
| Open installed apps | An Android launcher entry. Pick one under **앱으로 시작 → 전체 보기** |
| Spaces and briefing | Nothing extra. Up to eight spaces with 50 to-dos each |
| Phone agent | Android 14+, Gemma and the screen helper. Up to 24 actions or five minutes per session. The separate guided reader has a ten-minute limit. |
| Run supported calculator, clock, settings and practice tasks | Approval for every run. Screen interaction also needs the accessibility service |
| Summarize, translate or ask about a saved picture | [Gemma 4 E2B](models/README.md) and one PNG, JPEG or WebP file |
| Describe changes in a selected app, ask a follow-up question or locate a button | Android 14+, Gemma and the screen helper. Sessions last up to 90 seconds |
| Dictate a Korean command | Microphone access and either Gemma or a compatible on-device Korean recognizer |
| Hands-free conversation | Dictation and an installed offline Korean voice for read-aloud. If no voice is available, the answer appears as text. |

Voice conversation ends on silence, on leaving the app, or after eight replies or three minutes. Spoken interruptions during playback require Gemma dictation and working device echo cancellation. The interrupt button is available during playback. Phone tasks end the voice loop for review unless **작업 자동 승인** is on and the request is a clear command or saved routine.

### Enable Gemma

Download the [pinned LiteRT-LM model](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/blob/ee5aff3ceb300961612fa38b314dd4ff8dfabea0/gemma-4-E2B-it.litertlm) separately. Keep at least **2.75 GB free** after saving the 2.48 GB file. In **설정** (Settings), tap **모델 파일 가져오기** (Import model). SANZ checks the file hash before use. Choose **모델 미리 준비** (Warm up) to test the CPU backend. GPU support is experimental.

## Access and limitations

- **샌즈 · 화면 도우미** is an optional Android accessibility service. It can read window content and interact with supported controls. Enable it only when needed. Avoid banking, authentication, private chats and other sensitive screens.
- The model can choose the wrong recipient, app or control. Check the screen before approving input, sending a message, installing an app, switching apps or tapping or swiping a suggested location. Avoid purchases, deletion and authentication. Stop cancels pending steps only.
- Captured windows and microphone audio are processed in memory. Imported model weights, settings, routines and to-dos you save stay in app storage. Original files remain where you selected them.
- This is an experimental, development-signed build. See [testing and device coverage](docs/TESTING.md) for what was exercised on physical hardware.

## Build from source

Use JDK 21, Android SDK Platform 34 and Build Tools 34.0.0. Set `ANDROID_HOME` to your SDK directory and run the bundled Gradle wrapper.

```sh
./gradlew :app:testReleaseUnitTest :app:lintRelease :app:assembleRelease
```

On Windows, run `./tools/verify.ps1` in PowerShell with Build Tools 35 or newer also installed. It checks the tests, APK signature, launcher, supported ABIs, alignment and permission list. With dependencies cached, add `-Offline`. Both paths build `app/build/outputs/apk/release/app-release.apk`.

An ARM64 build with the Kanana Korean speech model is possible with model files you prepare yourself. The published APK does not include it. [Kanana build guide in Korean](tools/kanana/README.ko.md)

The application ID is `kr.s25.hanmadi` for upgrade compatibility. Local builds use a local development key. A build signed with a different key cannot update the published APK in place.

## Project

- [Android sources](app/src/main/java/kr/s25/hanmadi) · [Tests](app/src/test/java/kr/s25/hanmadi) · [Korean user guide](docs/USAGE.ko.md)
- [Model and integrity checks](models/README.md) · [Brand assets](brand/README.md) · [Third-party components](THIRD_PARTY.md)

SANZ is released under the [Apache License, Version 2.0](LICENSE). The model weights are distributed separately by their publisher.
