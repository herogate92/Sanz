<p align="center">
  <img src="brand/Sanz-Icon-512.png" width="108" alt="SANZ">
</p>

<h1 align="center">SANZ 2.11 · 샌즈</h1>

<p align="center">
  An on-device Android assistant for Korean commands, screen guidance and image questions.
</p>

<p align="center">
  <a href="README.ko.md">한국어</a> ·
  <a href="https://github.com/herogate92/Sanz/releases">Releases</a> ·
  <a href="models/README.md">Model setup</a> ·
  <a href="LICENSE">Apache 2.0</a>
</p>

Ask **“타이머 버튼이 어디 있어?”** (“Where is the timer button?”) while using Clock. SANZ can outline the matching control in yellow. You decide when to tap it. For a repeatable task, assemble a short routine and review the steps before running it.

The interface, commands and model responses are in **Korean**. The app runs on Android 12 or newer. Live screen guidance needs Android 14 or newer. The APK has no `INTERNET` permission.

## Home and conversation

![Selecting Clock from the home screen and asking about the Timer and Stopwatch tabs](docs/ux-renewal/unified/android.png)

Tap the orb to speak or type a message. Open **전체 보기** to pick an app and see suggested tasks. For example, select Clock, tap **타이머 버튼 위치** and follow up with **그럼 스톱워치는?** to see the two tabs in a sample layout. Use **화면 동행** to find a control on the actual screen.

Use **+ → 명령 예시** for all 21 command examples and **+ → 내 루틴** for saved routines. In Gemma mode, open-ended questions can refer to the last two exchanges. Running a task requires separate approval. Read the [Korean guide](docs/USAGE.ko.md#새-홈과-대화) for the full conversation flow.

## App control and reading

Open a news article in SAVE or Feeder at the top, or an EPUB in Readest on the first page. Return to SANZ and request **SAVE에서 현재 기사 전체 요약해 줘**, **Feeder에서 현재 글 전체 요약해 줘** or **Readest에서 현재 책 전체 요약해 줘**. Check the chosen app and approve the request. SANZ can advance through the article or turn verified pages for up to ten minutes. Gemma writes a single Korean paragraph on the device.

SANZ can work beside a moving video preview or banner. When there is a single matching search control, tab or requested title, it rechecks that control’s position and appearance before acting. For reading, it checks the article title and visible text regions. It discards an earlier decision if the target moves or the text changes.

Use **전체 보기** to launch an installed app or **+ → Gemma로 앱 조작** to ask Gemma to work inside it. For “고양이 검색하고 고양이 이야기 열어 줘” (search for cats and open the item titled 고양이 이야기), review the search phrase and the requested title separately.

If the title is off screen, Gemma can scroll down a recognized result list up to four times. Searching and opening the result have a combined limit of eight actions and two minutes. SANZ opens a title only when exactly one matching control is visible. A repeated page or a change of list stops the search. A search-only request stops at the results.

Ask “등대 검색하고 등대 이야기 열고 **전체 요약해 줘**” once to search for 등대, open 등대 이야기 and read to the end. After checking the title, SANZ can scroll down inside that article for up to ten minutes. You can pause or stop it from the toolbar. It stops on repeated content or a change of article. If content keeps loading or some text could not be read, the card labels any result **부분 요약** (partial summary).

The card shows the summary first. Return to SANZ within two minutes and tap **화면별 발췌 …개 보기** to compare it with selected passages from each screen. For long documents Gemma uses selections from the beginning, middle and end, plus context that fits. Summaries can omit details or misstate the source. If generation fails or the output fails basic checks, the card shows original excerpts.

Ending the request with **요약해 줘** keeps the summary to one visible screen. SANZ withholds the summary if it cannot verify the same title and text after inference.

SANZ uses the title, subtitle and publisher fields that an app exposes through Android accessibility. A subtitle match alone cannot select a row when the fields are distinguishable. SANZ checks the window again before each action.

Choose **+ → Gemma로 앱 조작** and select an app, or type “유튜브에서 고양이 검색해 줘” (search YouTube for cats). Review the app and search phrase, then tap **조작 시작**. Gemma reads the current window on the device and chooses one action at a time. It can tap a navigation control, scroll a list or enter and submit your approved search phrase. The target app receives the phrase and may store it or send it to a server. See the [Korean guide](docs/USAGE.ko.md) for details.

You can also select an app under **전체 보기**, tap **열기** and then **Gemma로 이 앱 조작** and enter your goal. The home screen and preview show the next setup step. Review the task again after changing settings. During operation, the top bar shows how long Gemma has been evaluating the current screen.

In 2.1.2, SANZ waits up to ten seconds for the first screen to settle if controls disappear during launch. When a single navigation button matches the requested destination, Gemma checks its on-screen label alongside its Korean name. See [test results](docs/TESTING.md) for the apps and devices tested.

## New in 2.0

| Follow the next key | Confirm before moving on | Find the Stopwatch tab |
|:---:|:---:|:---:|
| <img src="docs/coach.png" width="222" alt="SANZ outlines the first key of 12 + 7"> | <img src="docs/coach-next.png" width="222" alt="Result 19 verified, waiting for Next app"> | <img src="docs/coach-clock.png" width="222" alt="Stopwatch highlighted in Clock"> |

- **직접 따라하기** (Walkthrough) opens the approved screen, marks the next control and checks your progress. You operate the controls. Pause or stop at any time. Confirm each app switch with **다음 앱**. This mode uses the accessibility service for up to two minutes without microphone input, image capture or model inference during guidance.
- **내 루틴** (My routines) lets you name a saved task. Say or type **아침 준비 루틴** to review a routine called **아침 준비**. Every run still requires approval. Up to three named shortcuts appear in the **+** menu.
- **대화 기록** (Conversation history) shows the last six exchanges for one image or screen session. Follow-up questions about a picture can refer to the previous two turns. Tap **대화 지우기** to clear the context. History stays in memory.

## Try it in a minute

1. Install [Sanz-2.11.0.apk](https://github.com/herogate92/Sanz/releases/download/v2.11.0/Sanz-2.11.0.apk) on an ARM64 or x86_64 device. See the [release notes](https://github.com/herogate92/Sanz/releases/tag/v2.11.0) for its SHA-256 or [build from source](#build-from-source).
2. Open **샌즈**. Under **+ → 명령 예시 → 추천** (Suggestions), choose **계산기에서 12 더하기 7 계산해 줘**. Inspect the proposed calculation. You can try this preview without a model, microphone or accessibility service.
3. If **설정 보기** (View settings) appears, the task needs the screen helper. For supported steps choose **직접 따라하기** to do it yourself or **자동 실행** for automatic operation. **실행** opens a single destination.

## What runs locally

| Feature | What you need |
|---|---|
| Preview Korean commands and edit routines of up to five steps | Built-in rules |
| Open installed apps | An Android launcher entry. Pick one under **전체 보기** |
| Let Gemma operate an app | Android 14+, Gemma and the screen helper. One approved app, up to two minutes and eight actions for navigation. Full article reading has a separate ten-minute limit |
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
