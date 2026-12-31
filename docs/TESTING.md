# SANZ 2.16.0-beta.3 · Test coverage and limits

[English overview](../README.md) · [한국어 소개](../README.ko.md)

## 2.16.0-beta.3 · Build 39

공개 APK는 단위 테스트 445개를 통과했습니다. Android 16 가상 기기에서 2.14.0 위에 업데이트하고 내 공간, 브리핑, 작업 검토 화면을 확인했습니다. 실물 휴대폰의 음성 시험은 Kanana를 넣은 별도 빌드로 진행했으므로 공개 APK의 받아쓰기 성능을 뜻하지 않습니다.

### Published APK

- All 445 unit tests in 37 suites passed. Release lint reported zero errors and five warnings. The build checks covered the signature, launcher, ABIs, alignment and the unchanged list of three permissions. The SHA-256 is in the [release notes](https://github.com/herogate92/Sanz/releases/tag/v2.16.0-beta.3).
- On an Android 16 x86_64 emulator, the APK updated 2.14.0 in place and kept the original install time. We created three spaces, set dates and times, completed two to-dos and opened the briefing. The to-dos were listed in due order. “뭐부터 할까?” returned the earliest one.
- A calculator request opened the review screen without the screen helper. Nothing was executed.
- Gemma, dictation, spoken replies and phone tasks were not run with this APK. The 2.15.0-beta.1 build passed 12 emulator scenarios with automatic approval on and 13 with it off. We did not repeat them for this version.

### Local build with Kanana

A Galaxy S24+ on Android 17 ran a separate ARM64 build that includes the Kanana speech model. The phone's own speaker played synthetic Korean speech to its microphone.

| Input | Result |
|---|---|
| Clear question, two runs | Transcribed correctly and answered |
| A short “음” or a tap, then a question about two seconds later | Kept listening and answered the question |
| Question mixed with noise at the same level | Misheard. SANZ kept the text in the input box and asked for a check |
| The same noisy question in voice conversation | Asked the user to repeat it and listened again |

These were one or two runs per case. Human voices and spoken instructions during a phone task remain untested.

## 2.14.0 · Build 34

Android 16 전용 가상 기기에서 2.13.0의 타이머 루틴과 Gemma 4 E2B 모델을 유지한 채 테스트 빌드와 최종 APK를 순서대로 덮어 설치했습니다. 단위 테스트 349개와 가상 기기 시나리오 12개가 통과했습니다. 별도 테스트 빌드에 한국어 녹음을 넣어 Gemma 받아쓰기, 기기 내 음성 합성, 다시 듣기, 말과 버튼으로 끼어들기를 확인했습니다. 실물 휴대폰의 마이크와 스피커, 반향 제거 성능은 확인하지 않았습니다.

### Signed APK

- All 349 unit tests in 29 suites passed. Release lint reported zero errors and three existing warnings for the target SDK, compile SDK and available space check. The build verified the signature, alignment, launcher, ABIs and unchanged permissions. The signing certificate matched 2.13.0.
- The installed APK and the release file both had SHA-256 `6f5e3fefc0662c42ee4dcf410ffa029fb0cedfe8aaab0996844a23956a67f0fe`. The APK is non-debuggable. It contains no test recordings, fixture package or simulation hooks.
- The app ID, initial install time and data directory identifiers were unchanged across in-place updates. Settings still showed a verified Gemma 4 E2B model and enabled Gemma dictation. The timer review showed **내 루틴에 저장됨**. This was a dedicated Android 16 x86_64 emulator. Sideloading with the system file manager and Play Protect decisions on other devices remain unverified.
- We started voice conversation from home and the **+** menu, stopped it, switched away while listening and returned. Listening stayed off on return. Tapping the orb still started one-shot dictation.

The [emulator driver](../tools/phone-test) ran these twelve cases with the release APK. The messaging fixture has no external recipients.

| Scenarios | Observed behavior |
|---|---|
| `topic`, `news` | “경제 쪽으로” filled the search goal for a user-selected app and stopped for review. A separate latest-article summary included the Saturday opening time and the ban on bicycles. |
| `timer`, `query`, `dialogue` | A clock follow-up kept the timer target, changing the search to 강아지 required review, and Gemma answered a one-line follow-up without opening another app. |
| `steer`, `chat`, `cancel` | A new instruction replaced an in-flight decision. The local fixture recorded the approved message. Cancelling left it unsent. |
| `files`, `clock` | Files showed the Images folder. Clock showed the stopwatch at zero. |
| `art`, `feed` | SANZ located the correct watercolor and reported 바람관 7층 from the exhibit text. The requested feed opened. |

The retry limit, duplicate tap detection and rejection of stale speech callbacks also have unit tests. We did not induce a real launcher failure.

### Voice and rendering

In a separate debug copy, 16 kHz mono PCM frames replaced microphone reads. Gemma transcribed “안녕하세요”. Without an installed offline Korean voice the answer appeared as text and the next recording was accepted. With the Korean voice pack, Android's local `ko-kr-x-ism-local` voice produced 286,320 bytes of non-silent audio. The completion callback arrived after about six seconds. SANZ reopened listening about 0.3 seconds later, recognized “시계 앱에서 타이머를 열어줘” and stopped at the Clock review. The [reply screenshot](voice/reply.png) comes from this test.

Separate runs interrupted real synthesis by tapping **끼어들기** and by injecting the second recording during playback. Both reached the correct review. Injecting audio bypassed the hardware echo canceller. The emulator had host audio disabled, so these checks do not measure acoustic echo, intelligibility, speaker volume or physical microphone sensitivity.

Two six-second idle samples on the same emulator each produced 182 frames. Listening produced 241 frames in four seconds. Background rendering produced zero frames in two seconds. The median scheduled idle interval remained 33.3 ms. Android still counted 171 and 175 late frames in the two idle runs, compared with 181 of 182 and 182 of 184 on 2.13.0. The listening run had three late frames. These results show steady scheduling with substantial idle deadline misses on this emulator. Real-device frame timing remains unmeasured.

## 2.13.0 · Build 33

All 337 tests in 28 suites passed. Release lint reported zero errors and three existing warnings about SDK versions and storage checks. The APK passed signature, launcher, ABI, alignment and permission checks. Its SHA-256 on the build machine and the Android 16 emulator was `451c5c37888e7e2349da76becf9165cd0a1c0a9c70c8700cdf8058fce8966f45`. The signing certificate matches 2.12.0 and 2.12.0 Quick.

### Release checks

We installed 2.12.0 Quick on a dedicated emulator, imported Gemma 4 E2B and saved a timer routine. We used in-place updates for the comparison builds and the final signed APK. The original installation time and data directories stayed the same. The [emulator driver](../tools/phone-test) runs separately from the release.

| Scenario | What we saw |
| --- | --- |
| Audio file | The signed app transcribed 안녕하세요 from a mono 16 kHz WAV in Downloads. Confirming the text returned the greeting. The imported Gemma model and Korean voice setting were still available. |
| Shuffled menus | The driver asked for the location of a watercolor. The agent found the correct painting and answered 바람관 7층 from the visible text. |
| Timer | After a question about the timer, “그럼 그거 열어 줘” opened the correct review with the saved routine marked as present. |
| Conversation | Gemma summarized a conversation about walking in one line. The phone agent did not start. |
| Change a search | Replaced 고양이 with 강아지 in a new YouTube review. The driver stopped before submitting the search. |
| Files | Reached Images from Downloads in two taps via the drawer. The Images filter was left alone. Starting on Images took zero taps. |
| Clock | The open Stopwatch tab was recognized without starting the stopwatch. |
| Local chat | Entry and sending had separate approvals. Approval produced one local record. Cancellation produced none. No external message was sent. |
| Feed | One launch failed before the fixture screen appeared. Two fresh runs with the same APK each opened the feed in one action. |
| Change a task | A new instruction during planning replaced the feed request. Only the requested conversation was opened. |
| Latest post | The selected post matched the heading after separating the time column. The two excerpts included the opening time and distance. They omitted the bicycle restriction. |

No physical phone was used for this release. The update test used ADB. It does not predict the installation decision of Play Protect for a downloaded APK.

### Korean speech and animation

We compared the Quick and Fast capture paths in a separate debug runner on an Android 16 x86-64 emulator with Gemma 4 E2B on the CPU. We replayed 16 kHz mono PCM in 20 ms chunks at the recorder read boundary. After one warm-up, the run order was Quick, Fast, Fast, Quick. Each run used the same greeting and clock request, plus a copy of the clock request with 450 ms of extra silence between words.

| Input | Quick, ms | Fast, ms |
| --- | --- | --- |
| 안녕하세요 | 1440, 1327 | 997, 850 |
| 시계 앱에서 타이머를 열어 줘 | 1672, 1765 | 1418, 1059 |
| Same request with a pause | 1998, 1726 | 1227, 1137 |
| Median from last voiced frame to transcript | **1699** | **1098** |

All 12 transcripts matched after ignoring spacing. Fast starts inference during silence and discards an interim result if speech resumes. The release also checks that there is room to finish the pause near the recording limit. These measurements cover two phrases, exclude command execution and do not establish live-microphone accuracy or latency on a phone.

On the signed APK, three 6-second home screen samples recorded 180, 183 and 184 frames. Simulating a moderate thermal state reduced the count to 91 frames in 6 seconds. Android recorded zero frames in 4 seconds in the background. It flagged 155, 163 and 163 frames as late in the three idle samples. Drawing frequency does not establish smoothness on a phone. Battery consumption and device temperature were not measured.

## 2.12.0 · Build 32

All 305 tests in 24 suites passed. Release lint reported 0 errors and 3 warnings. The signed APK passed package, launcher, ABI, alignment, permission and signature checks. SHA-256 was `a5064f9903d6e54c13f6c1158376b792ebea1f4cc0f6cccf1a14ef3883507e6e` on the build machine, Galaxy S24+ (Android 17) and Android 16 emulator.

We exercised the signed APK with local Gemma 4 E2B and typed Korean requests on the emulator. The [test app and driver](../tools/phone-test) are separate from the APK. The driver enters requests, checks the target package, responds to confirmation prompts and checks the resulting screen. The agent chooses the navigation steps. See [setup and commands in Korean](PHONE-AGENT.ko.md#재현-방법).

| App or scenario | Observed result |
| --- | --- |
| Android Clock | Opened Stopwatch from the clock face. When Stopwatch was already visible, the agent finished without another tap. |
| Android Files | Reached Images from Downloads after toggling a filter twice and then using the navigation drawer. The result described the menu button “Show roots” as a screen name. A repeat run starting on Images required no tap. |
| Test app with shuffled menus and a changing banner | Found an exhibit through its category and name. Answered 바람관 7층 from the details screen. |
| Test feed and news | Opened the feed. In a separate run, opened today's story and summarized opening time, distance and bicycle restriction. |
| Test chat | Asked separately for text entry and sending. Recorded one local message on approval and none on cancellation. |
| Mid-run change | Replaced a feed request with opening self-chat during inference and reached the chat screen. |

The Galaxy S24+ check covered the update and screen helper connection. Earlier phone trials of KakaoTalk, SAVE and Play Store used a different implementation. The test chat has no network delivery. These runs do not cover microphone recognition, coordinate gestures on a physical phone, live third-party messaging, personal feeds or installation through a store. App layouts, accessibility information and model decisions can change results.

## 2.11.0 · Build 31

All 281 tests in 21 suites passed, including nine tests for the new conversation flow and app selection. Release lint reported 0 errors and 3 warnings. The signed APK passed package, launcher, ABI, alignment and permission checks. It uses the same signing certificate as 2.10.0. The [release](https://github.com/herogate92/Sanz/releases/tag/v2.11.0) includes its SHA-256.

The pre-release build of this interface used version code 30. On an Android 16 emulator we selected Clock, asked about Timer and Stopwatch, revised a search request, saved a routine and checked that it survived an update. We also tested local Gemma follow-ups and image questions, cleared image history and checked keyboard layout at 320 dp with 132% font scaling. The [screenshots](ux-renewal/unified/android.png) show that build.

These checks do not establish answer accuracy or cover physical microphone input and full-length reading in third-party apps on the redesigned interface. The reading results below apply to the versions indicated.

## 2.10.0 · Build 30

The local release passed 272 tests in 20 suites, including ten new tests for paragraph generation and source selection. Release lint reported 0 errors and 5 existing warnings. The APK, signature, launcher, permissions, ABI, alignment and DEX checks passed. The APK installed on the Galaxy S24+ matched SHA-256 `d24329f5e286baba3e3a6874dfc4d50c281db81cbb79c39045836f2e706cac1b`.

### Galaxy S24+ · Android 17 · Gemma 4 E2B on CPU

| Test | Observation |
| --- | --- |
| SAVE 1.2.0 | SANZ covered a public press conference article in 4 screens and 3 actions in 50 seconds. The two sentences kept the same speaker and conditional language. The four selected passages remained available under the paragraph. |
| Samsung Tips 9.0.00.34 | From the Tips home screen, SANZ searched for 배터리, opened 배터리 수명 늘리기 and condensed the visible text to one sentence in 4 actions and 52 seconds. The earlier attempt from an existing detail view stopped before any action. |

The local text turn receives complete, deduplicated sentences within a 1,600-character source budget. It has no tools. The action decoder never consumes its output. The phone tests used typed commands and a single approval per run. They covered paragraph display and toggling excerpts in both reading modes. Automated checks test malformed output, unsupported numbers and partial input. They cannot verify every factual relationship. The 2.9.0 emulator results below cover navigation and excerpt selection only.

## 2.9.0 · Build 29

All 262 tests in 19 suites passed. Release lint reported 0 errors and 5 existing warnings. The package, launcher, ABIs, permissions, signing, alignment and DEX checks passed. The Galaxy S24+ and emulator installations matched the release APK SHA-256 `b2bd08a34ce21a36a1c13e375d6d8215d46f9664e14b069283c6f665dd126412`.

### Reading a document already open in another app

The document was opened at the top or on page 1 before each typed request. After a single approval, SANZ selected passages with Gemma 4 E2B on CPU and performed the forward actions. Each result showed four highlights and a control for the per-screen excerpts.

| Device and app | Observed result |
| --- | --- |
| Galaxy S24+ · Android 17 · SAVE 1.2.0 | Two consecutive runs covered the same 4 screens in 37 and 38 seconds. Each used 2 scrolls and 1 targeted reveal of the clipped final paragraph. |
| Android 16 emulator · Feeder 2.26.0 | A full article from BBC News 코리아 reached the bottom in 7 screens and 6 scrolls in 54 seconds. |
| Android 16 emulator · Readest 0.12.26 | The single-chapter 동백꽃 EPUB advanced from page 1 to 13 in 12 turns and 105 seconds. The reader exposed page 13 of 13. |

Regression tests cover empty comment prompts, protected drafts, recommendation boundaries, clipped final paragraphs, transient missing glyph bounds, changed articles, stale page counters and duplicate turns. A fresh reading still needs content and image checks before a movement. The ten-minute limit applies. Short, clipped or unexposed passages may be omitted. These checks measure navigation and extraction for the specific layouts tested. They do not establish semantic coverage, support for protected books or compatibility with other readers.

## 2.8.0 · Build 28

The release passed 247 tests in 18 suites, including eight motion regressions. Release lint reported 0 errors and 5 existing warnings. The launcher, ABI, permission, signature, alignment and DEX checks passed. The SHA-256 of the APK installed on the Galaxy S24+ matched the local build, `706336b371061ced0f65f21208fc77e8e7430195329cf0887a3b029c607e33cf`.

When the window has one eligible search control, requested tab or exact title, SANZ can recheck its bounds and visual samples independently of a moving background. Reading uses separate regions for the visible title and contributing text nodes. The approved app, window, action set, article state and target geometry must remain consistent. If SANZ cannot map these regions to the screenshot, it compares the entire window. Generic scrolls still use the whole window.

### Samsung Galaxy S24+ · Android 17 · Gemma 4 E2B on CPU

| Test | Observation |
| --- | --- |
| YouTube 21.51.370 | After an interrupted first measurement, SANZ submitted 고양이 twice. The two successful runs took 3 actions each, in 29 and 31 seconds. The UI exposed the submitted query and a results collection. No video was selected. |
| Samsung Tips 9.0.00.34 | SANZ searched for 사진 and opened 라이브 효과로 사진을 더 생생하게 in one run, then used 배터리 and 배터리 수명 늘리기 in another. Both pages contained a video view. Each summary covered a single screen, with 4 actions in 51 and 48 seconds respectively. |
| Offline test app on the same phone | A moving banner changed visually and through accessibility labels. A single 4,753-character text view spanned 21 screens. A single request led to 20 article scrolls and 4 highlights in 268 seconds. The expanded card contained all 21 numbered selections. |

The long article was a synthetic fixture, so these results do not establish compatibility with arbitrary news readers or e-book apps.

### Isolated Android 16 emulator

With the same banner, SANZ read 12 screens of 항해 이야기 in 122 seconds and returned four highlights. The header kept moving during search, selection and reading. A second article, 숲 이야기, changed its title at the first scroll. SANZ stopped without a summary after 5 actions and 64 seconds.

## 2.7.0 · Build 27

### Reading an article after one approval

The release passed 238 tests in 16 suites. Release lint reported 0 errors and 5 existing warnings. The package passed the signature, launcher, ABI, alignment and permission checks. A DEX scan found the article reader and digest with no fixture or temporary diagnostic markers. SHA-256 for `releases/Sanz-2.7.0.apk` is `cad49dfe0e2bd782be46e2d51e0b486a1ac33ad2e1d6631fe979c281aa5446dd`.

Tests used an isolated Android 16 emulator and local Gemma 4 E2B on CPU. A separate offline app, 책마루, supplied synthetic search results and articles. The test driver entered and approved each Korean command once. SANZ opened search, entered the query, submitted it, then opened the single matching result. It handled all article scrolling. The driver observed the toolbar and, after completion, returned to SANZ to inspect the summary. No physical phone or public account was used.

The installed package matched the release SHA-256. The 123-second local recording `demos/Sanz-2.7.0-virtual.mp4` shows the request “책마루에서 항해 검색하고 항해 이야기 열고 전체 요약해 줘”, the approval, twelve screens of reading and the result. The home card expanded to show the twelfth selection and collapsed back to the four highlights. Elapsed times below come from SANZ, starting at approval. The four navigation actions are included in each total.

| Article and request | Observed result | Actions | Elapsed |
| --- | --- | ---: | ---: |
| 항해, 전체 요약해 줘 | Read all 12 screens with 11 body scrolls, then displayed 4 selections in source order | 15 | 94 s |
| 단편, one 4,753-character TextView | Read all 15 screens. The card included days 1, 21, 52 and 63, with no repeat of the opening sentence. | 18 | 123 s |
| 물결, batches of new paragraphs | Stopped on the sixth screen with a partial summary and a message that the article kept growing | 9 | 47 s |
| 숲, title changed after scrolling | Stopped after one body scroll and withheld the card | 5 | 27 s |
| 강물, repeated paragraphs | Detected repeated text after one body scroll and withheld the card | 5 | 22 s |
| 항해, 요약해 줘 | Showed a single-screen summary without scrolling the article | 4 | 20 s |

### What can stop a read

One candidate timed out 11 seconds after approval on the initial window capture during screen recording. It issued zero actions. The first image can now take up to 20 seconds, including one retry after checking the window and frame again. A late reply from the first attempt is discarded. Subsequent captures have the original ten-second limit. This change does not retry a tap or scroll.

Search and opening are limited to eight actions in two minutes, including at most four result scrolls. Only an explicit full summary request with a verified article can enter the separate ten-minute reading period. The timer includes pauses. The only permitted action during reading is a downward scroll of the same verified pane. Fresh window, image and text checks still apply. A change of app, lock, timeout, unconfirmed title, repeated content or failed verification can stop a read without a card.

The 물결 fixture exposed 8, 16, 16, 24, 24 and 32 body nodes on consecutive screens. A candidate that checked for growth on every scroll missed the alternating batches. The release tracks the last eight scrolls. If a pane still has more content and the number of nodes or characters has risen three times without an intervening drop, SANZ stops and labels the result partial. A lazy-loading article can trigger this heuristic. A feed that hides its size or recycles a fixed number of rows can evade it and run until the time limit.

A clipped paragraph requires character positions from the app. A single noninteractive body TextView supports up to 16,384 characters with position requests bounded to 2,048 at a time.

The summary is extractive. Original selections remain in memory for the task and temporary result. Longer articles keep their opening and closing selections and rank the middle passages in batches of up to 12. A missing or invalid ranking uses already selected passages from the relevant sections. Only validated source text can appear on the card. The home card can expand the selections for each screen. Repeated headings with different day numbers can be collapsed in the highlights while the expanded view keeps the original text.

## 2.6.0 · Build 26

### Reading a long article on Android 16

The release passed 224 tests in 15 suites. The 13 additional tests cover explicit requests, scroll and action limits, sentence overlap, page identity, missing characters and a final scroll that only exposes padding. Release lint reported 0 errors and 5 pre-existing warnings. The launcher, ABIs, signature, 16 KB alignment and permission checks passed. The release APK and the copy installed on the isolated emulator had the same SHA-256 (`d32404fbaa0501b5def541f9042819f1d3c0af00629694aeba32dcf400101082`). The DEX files contained the article reader and no fixture package or diagnostic logging markers.

The test driver entered and confirmed Korean requests in SANZ. The target was 책마루, a separate offline app containing synthetic articles. Local Gemma 4 E2B ran on the CPU of a six-core emulator. SANZ verified the requested title, then asked Gemma to pick key sentences from the screenshot and visible text on each screen. Only a validated choice and a fresh image and text check could authorize the next downward scroll in the same article. No model answer could select a button after the title tap.

The command “책마루에서 등대 검색하고 등대 이야기 열고 전체 요약해 줘” opened the fourth result and read 12 paragraphs across three screens. It made two body scrolls. Both the overlay and the SANZ home card quoted passages about the lighthouse going dark, a test lamp powered by a solar panel and battery, and the last fishing boat returning safely.

The local 107-second video `demos/Sanz-2.6.0-virtual.mp4` shows the first two cases and the expanded partial summary on the SANZ home screen. The timing column uses SANZ's elapsed time from approval to completion. Four actions were used to open search, enter text, submit it and open the named result. The remaining actions scrolled the article.

| Article and request | Result on the release APK | Actions | Time |
|---|---|---:|---:|
| 등대, whole article | Three ordered excerpts, with the ending on the last screen | 6 | 36 s |
| 파도, 28 paragraphs | Stopped at the action limit after five screens. The home card showed all five numbered excerpts and the source. | 8 | 40 s |
| 구름, moving title | Three excerpts after a final scroll showed only previously read text and padding | 7 | 34 s |
| 별섬, 끝까지 읽고 요약해 줘 | Three screens from one 796-character text node | 6 | 29 s |
| 해안, clipped paragraphs | Four screens with overlapping paragraph boundaries | 7 | 34 s |
| 강물, repeating text | Stopped after the first body scroll without a result card | 5 | 21 s |
| 숲, changed title | Stopped after a different heading replaced the verified title | 5 | 26 s |
| 바람, two vertical panes | Rejected the ambiguous screen without a body scroll or summary | 4 | 15 s |
| 등대, 요약해 줘 | Summarized only the initial screen without scrolling | 4 | 19 s |

### Coverage limits

In one recorded candidate run, the screen check after the first scroll of 파도 rejected the pending read after 21 seconds. A repeat of the same build reached the action limit and showed a partial summary after 38 seconds. The final build waits 900 ms after a body scroll before polling the next viewport, up from 400 ms. It retains the 600 ms stability check and the image comparison. An earlier version of the home card also nested two vertical scrolling views. The home screen now lays out every selected sentence in a single scrolling page.

An Android text node can keep the same clipped bounds and full text on different screens. An early build stopped on page two of a 796-character node. A separate diagnostic driver measured visible character ranges of 0–320, 295–595 and 495–795. The reader uses visible character positions at the viewport edges, checks overlap before joining sentence fragments, and drops previously covered sentences. A title that moves offscreen can only anchor the same body if its previously verified text and node path remain identifiable.

An article can use up to four downward scrolls within the shared eight-action, two-minute limit. The action limit can produce a partial card. A timeout or a changed article stops the task. An app must expose a readable title, a single vertical body and enough text information to identify visible sentences. Labels over 2,048 characters are blocked. The reader considers up to 16 eligible sentences per scrolling screen. Deduplication compares sentence text. Similar passages with different dates can still appear, as in the numbered journal entries in 파도. Results reflect this fixture and CPU only. The tests did not involve a physical phone, arbitrary third-party layouts, voice input or GPU acceleration.

## 2.5.0 · Build 25

### Android 16 emulator · 6 virtual cores · Gemma 4 E2B on CPU

The release passed 211 unit tests in 14 suites. Lint reported 0 errors and 5 pre-existing warnings. Signature, ABI, 16 KB alignment, launcher, version and permission checks passed. The installed APK matched `releases/Sanz-2.5.0.apk` by SHA-256 (`943e939424e51dff004f6d05109d766d4975c2be8910ec85ac3e705bbc93e49a`). The release DEX files contained the summary reader and card and no diagnostic logging markers or test fixture package.

### Search, open and summarize

The driver entered Korean requests and confirmed them in SANZ. Gemma selected each action inside 책마루, a separate offline app with synthetic books. For “책마루에서 달빛 검색하고 달빛 이야기 열고 요약해 줘”, the model skipped a card titled 시집 모음 with 달빛 이야기 as its subtitle, scrolled once and opened the 11th result. The full run and the first-page case were recorded on the final APK.

| Request | Observed result | Actions | SANZ elapsed |
|---|---|---:|---:|
| 달빛 이야기 | Selected the first and third sentences about a lost turtle finding the sea. | 5 | 26 s |
| 우주 이야기 | Opened the fourth row and selected the first two sentences about repairing a lunar rover. | 4 | 20 s |
| 우주 이야기, open only | Ended on the article without a summary. | 4 | 16 s |
| 사과 이야기 | The selected row opened 과수원의 하루. No summary appeared. | 4 | 22 s |
| 나무 이야기 | Both the title and body changed during inference. The pending summary was discarded. | 4 | 20 s |
| 안개 이야기 | The title appeared without a body. No summary appeared. | 4 | 22 s |
| 바다 이야기 | Waited for the body to replace a loading message after 1.7 s, then showed the excerpt. | 5 | 26 s |
| 은하 이야기 | Stopped at two identical titles after one scroll, leaving both unopened. | 4 | 16 s |

The first two rows appear in the 71-second local demo `demos/Sanz-2.5.0-virtual.mp4`. The remaining six were run without recording. Each timing is a single observation on the emulator. In both recorded cases the card showed the same title and excerpts over the target app and on return to SANZ. The model used the current window image and numbered sentences from visible accessibility text. After the title tap, the reader offered no actions. SANZ checked the window and text again before displaying selected sentences in source order. The selection itself did not count as another tap.

A separate run of 달빛 이야기 verified the card controls. Tapping 닫기 dismissed the overlay and left the original article open. Returning to SANZ showed the excerpt once. Leaving and returning a second time showed no card.

An early diagnostic build returned all three sentence numbers and the parser rejected them. With a revised prompt the same model selected different pairs for the two stories. The release accepts only one or two distinct, in-range indices. A maximum of eight candidates are read from the visible article. Coverage depends on the target app exposing usable text and a distinct title. These tests do not establish behavior on a physical phone, on arbitrary third-party layouts, with speech input or on a GPU.

## 2.4.0 · Build 24

### Android 16 emulator · 6 virtual cores · Gemma 4 E2B on CPU

All 199 tests passed in 13 suites. Release lint reported 0 errors and 5 existing warnings. The APK passed the signature, 16 KB alignment, ABI and permission checks. Its SHA-256 matched the package installed on the isolated emulator. The test driver entered Korean commands and confirmed them in SANZ. The local model chose each target-app action.

### Search timing

The command “책마루에서 고양이 검색하고 고양이 이야기 열어 줘” required six actions. Both builds opened search, filled and submitted the query, scrolled twice and opened the 24th of 28 results. The first row read 고양이 이야기 모음. These are SANZ elapsed seconds on three runs of each release APK on the same emulator, with no screen recording.

| Build | First mission after install | Repeat 1 | Repeat 2 |
|---|---:|---:|---:|
| 2.3.0 | 44 s | 28 s | 29 s |
| 2.4.0 | 30 s | 23 s | 24 s |

The mean elapsed time of the two repeats fell from 28.5 s to 23.5 s (5.0 s, about 17.5%). This comparison uses the second installation of 2.3.0. A Files test ran between the first and second book requests on the final build. The initial 2.3.0 series on a newly booted emulator took 64 and 51 seconds. Host load varied. The two warm runs per version are a small sample, and these figures do not predict performance on a phone. The first mission includes engine preparation. The model file had already been imported.

A separate diagnostic build ran three inferences on each of the six screens. The diagnostic run reached the two-minute limit and is excluded from the comparison. A shorter prompt produced a non-numeric answer on the text-entry step. The final build uses an explicit numbered choice and rejects free-form responses. It keeps the existing picture resolution and requires two stable reads, a fresh image comparison and a live target check before dispatch. SANZ starts checking local changes earlier and allows a short loading interval after submission. In a search field with a live list it waits for 400 ms of stability before filling the field and 800 ms after text entry.

### Result cards

The separate test app uses a clickable list row with Android `title` and `text2` fields and a nested 더보기 button. In build 23 the matching publisher made the exact title unavailable. In another test, a subtitle match caused build 23 to open 시집 모음 instead of 달빛 이야기.

| Build 24 scenario | Observed behavior | Actions | Elapsed |
|---|---|---:|---:|
| 달빛 이야기 | Passed 시집 모음 with a matching subtitle and opened the 11th result, after one scroll. | 5 | 20 s |
| 우주 이야기 | Opened the fourth row even though 우주 출판사 also contained the query. | 4 | 16 s |
| 별빛 이야기 | Stopped when the matching row had the 광고 badge. | 4 | 17 s |
| 은하 이야기 | Stopped with two matching titles visible. | 4 | 16 s |
| 노을 이야기 | Stopped because title and publisher had no distinguishing field identifiers. | 4 | 16 s |
| Search only | Stopped on the first page of results. | 3 | 12 s |

The video shows the two card selection tests in the final APK. In Android Files 16 the visible breadcrumb was Downloads > Cat02 after two scrolls and six actions. The folder opened in 26 s without recording and 28 s during recording. Before the list timing adjustment, two unrecorded runs of a 2.4.0 candidate took 31 and 34 s, and a recorded run took 39 s. The app had discarded a stale decision during text entry. The adjustment leaves the frame and image checks in place.

Field recognition depends on the information each app exposes. A single accessible label can still be used. Conflicting equally ranked labels prevent selection. Ad detection covers recognizable text badges. The runs used test content only and did not include a physical phone, speech input or GPU execution.

## 2.3.0 · Build 23

### Android 16 emulator · 6 virtual cores · Gemma 4 E2B on CPU

All 185 tests passed in 12 suites, including 14 new tests for list navigation, action limits, changed screens and image errors. Release lint reported 0 errors and 5 existing warnings. Signature, ABI, 16 KB alignment and permission checks passed. The installed APK matched the release file by SHA-256.

An instrumentation driver entered the request in SANZ and confirmed the review. The on-device model chose the actions in the target app. Each scroll required a new decision on a stable window, a verified forward action on the result list and a second image check. Elapsed times below are individual runs of the recorded build.

| App | Request | Observed result | Actions | Elapsed |
|---|---|---|---:|---:|
| 책마루, local test app | 고양이 검색하고 고양이 이야기 열어 줘 | Skipped 고양이 이야기 모음, scrolled twice and opened item 24 of 28. The detail screen showed 선택한 도서 · 고양이 이야기. | 6 | 34 s |
| Android Files 16, list view | Cat 검색하고 Cat02 열어 줘 | Scrolled twice. The breadcrumb showed Downloads > Cat02 and the folder was empty. | 6 | 29 s |

### Boundaries and earlier runs

On build 23, “Cat 검색해서 Cat21 찾아서 열어 줘” opened the visible Cat21 folder without scrolling in four actions and 21 seconds. The duplicate-title test stopped after one scroll and four actions in 19 seconds. The first-page test in 책마루 selected the requested 고양이 도감 5권 in four actions. That fixture labels every choice except its preset target as 오류, so the independent Files breadcrumb was used to confirm first-page navigation.

The 2.2.0 baseline stopped on the first page of the same 28-row test. On a 2.3.0 candidate, two copies of the title on the second screen and a 16-row list with no match each stopped after four actions. The 95-row test placed the target at item 79. SANZ stopped after four scrolls and seven actions. Search alone stopped at the results after three actions. Unit tests also cover a changed list or window, repeated rows despite other screen changes, and a return to an earlier page.

The emulator's Files search returned only 23 of 56 test folders. A grid search for Cat30 stopped because that folder was absent from the returned results. Switching to list view placed Cat02 below the fold. Earlier runs included a slow window capture and an unavailable image. Build 23 allows ten seconds per capture and one extra read within that deadline for an internal or rate-limit error on an unchanged window. Secure, invalid or inaccessible windows stop the operation. The actual transient error codes were not forced in the live tests.

Uniqueness applies to visible controls. The assistant cannot detect another copy on a later screen. The target app must expose a recognizable result list and accessible actions. These tests used synthetic folders, a test catalogue and no personal account. Physical phones, Samsung apps, speech and GPU inference were outside this run.

## 2.2.0 · Build 22

### Android 16 emulator · 6 virtual cores · Gemma 4 E2B on CPU

All 171 tests passed in 11 suites. Release lint reported 0 errors and 5 existing warnings. The non-debuggable APK passed signature, 16 KB alignment, ABI and permission checks. Its SHA-256 matched the installed package on the emulator.

An instrumentation driver entered Korean text, reviewed the task and tapped the SANZ start button. Each target action came from the local model, with the app checking the current window before dispatch. The results below are individual SANZ elapsed times from the recorded final build.

| App | Request | Verified destination | Actions | Elapsed |
|---|---|---|---:|---:|
| 책마루, separate test app | 고양이 검색하고 고양이 이야기 열어 줘 | The third result, 고양이 이야기, opened to 책 소개. The first result was 고양이 이야기 모음. | 4 | 19 s |
| Android Files 16 | Cat 검색하고 CatStory 열어 줘 | The breadcrumb and empty folder showed CatStory. CatStoryBook and CatNotes stayed closed. | 4 | 20 s |

Before the change, build 21 stopped after the third action on both runs with three similar titles. A candidate build also stopped after submission when two identical titles were visible and when the requested title was missing. One earlier Files test timed out without issuing an action. Repeating the request succeeded. The release run above succeeded on both apps.

### Search timing

The search-only command “책마루에서 고양이 검색해 줘” used the same emulator, test app, three actions and a loaded model, with recording off. SANZ displays elapsed time in whole seconds. In run order, 2.1.2 took 15, 15 and 15 seconds. Build 22 took 14, 14 and 14 seconds. This small sample does not establish a general speedup on physical phones. Model initialization can now overlap the target app launch. The CPU configuration uses four threads for app control on devices with at least six available processors. A shorter search prompt failed to open search and was discarded.

### Interface and limits

The new home screen, app icons and confirmation controls were checked at the default size. At 320 dp width and 130% font size the long request wrapped and the review opened with both cancel and start visible. The picker opened Chrome to its first-run screen. Cancelling app selection left SANZ in the foreground.

An untitled result grid requires a submitted search, an unfocused field containing the approved query, and a matching visible row. Duplicate or unavailable targets do not trigger a guessed tap. The test does not establish support for arbitrary search providers, scrolling to an off-screen title, or identifying items by ordinal position. Physical phones, Samsung apps, speech input and GPU execution were outside this run.

## 2.1.2 · Build 21

### Android 16 emulator with Gemma 4 E2B on CPU

The signed release APK installed on the emulator matched the local file by SHA-256. All 163 unit tests passed across 11 suites. Release lint reported 0 errors and the same 5 warnings. APK signature, 16 KB alignment, ARM64 and x86_64 libraries and the three manifest permissions passed verification.

An instrumentation test entered Korean requests in SANZ and confirmed the preview. Gemma evaluated the target app's window on the emulator. SANZ performed the actions. The test observed the selected Clock tabs and captured YouTube's result screen. Times include the target app launch and the model's decisions after approval.

| App | Request | What appeared | Actions | Elapsed |
|---|---|---|---:|---:|
| Google Clock 7.5 | 타이머 탭 열어 줘 | Timer selected, duration still zero | 1 | 9 s |
| Google Clock 7.5 | 스톱워치 탭 열어 줘 | Stopwatch selected, still stopped | 1 | 8 s |
| YouTube 21.51.370 | 유튜브에서 고양이 검색해 줘 | Search field, approved phrase, then a list of cat videos after each cold launch | 3 | 39 s each, 2 runs |

Before the fix, Gemma returned 3 for a menu containing only 1 on the numeric Timer screen. SANZ rejected that answer. It now asks for an explicit tap decision when one named destination matches. Two cold launches of YouTube stopped before any action. A diagnostic run traced the interruption to a missing child in Android's accessibility tree while the splash screen disappeared. SANZ now discards incomplete reads before the first action and waits for two matching reads within the existing launch timeout. Sensitive screens remain blocked.

YouTube 19.17.42 returned a server error after submission. The emulator's YouTube app was updated through Google Play. The search result checks above use the updated app. SANZ reported submission and the tester verified the results visually. No result was opened. A unit test covers reporting a visible server error after submission.

The installed-app picker opened Chrome to its first-run screen. The Korean commands “드라이브 열어 줘” and “유튜브 열어 줘” launched Drive and YouTube. Drive proceeded to Google sign-in and the test stopped there. “Calendar 열어 줘” and “Files 열어 줘” reached their respective apps using the installed labels without package aliases. Both cancelling the preview and requesting an absent app kept SANZ in the foreground.

**한국어 요약** · Android 16 가상 기기에서 시계 앱의 타이머 탭과 스톱워치 탭을 각각 한 번 눌러 열었습니다. 시간을 설정하거나 측정을 시작하지 않았습니다. YouTube를 완전히 종료한 뒤 “유튜브에서 고양이 검색해 줘”라고 두 번 요청했고, 두 번 모두 검색 결과 목록을 확인했습니다. 각각 새로 실행하고 세 번 조작했으며 39초가 걸렸습니다.

Build 21 was tested only on the emulator. These timings do not predict phone performance. Samsung Clock, voice recognition and GPU mode were not tested in this run.

## 2.1.1 · Build 20

156 unit tests passed across 11 suites, including checks for the setup sequence, stale approvals and the handoff from opening an app to operating it. Release lint reported 0 errors and 5 existing warnings. APK signing, 16 KB alignment, both ABIs and the three manifest permissions passed verification.

### Galaxy S24+ · Android 17

The physical SM-S926N retained its original install timestamp and local Gemma 4 E2B model across the 1.5.1 → 2.1.0 → 2.1.1 in-place updates. SANZ resolved one launchable entry each for Clock, YouTube, Calculator and Chrome. Resolving a launcher does not confirm a foreground launch.

A temporary Android instrumentation test used four fixed images from the 책마루 emulator run and the corresponding action candidates. Each case used the expected history. The test called the on-device model and checked its chosen action without operating the phone's screen. It removed the test package after each run.

| CPU image inference | Open search | Enter query | Submit | Open result | Sum |
|---|---:|---:|---:|---:|---:|
| 2.1.0 | 8,142 ms | 6,722 ms | 6,781 ms | 6,895 ms | 28,540 ms |
| 2.1.1 | 6,651 ms | 6,404 ms | 6,586 ms | 6,806 ms | 26,447 ms |

Both builds matched 4 of 4 expected choices. These single runs exclude engine loading, app transitions, capture and input. Timings vary. The app-control path uses four CPU threads for both inference and vision when Android reports at least eight processors and GPU mode is off. The shorter experimental prompt missed one submission and was discarded.

The phone was locked and its screen helper was off. Live window capture and control on Samsung apps, voice commands and GPU mode remain unverified on this build.

### Android 16 emulator · Build 20

On a fresh install, the app offered model import. After import, the **설치된 앱 → Gemma로 이 앱 조작** preview opened Android accessibility settings. Returning with the screen helper connected left SANZ idle. After a new review and explicit start, the separate 책마루 app opened search, received “고양이”, submitted the query and opened “고양이 이야기”. The bar showed elapsed analysis time and SANZ reported 4 actions in 23 seconds. This is an emulator result.

### 한국어 검증 요약

갤럭시 S24+에서 2.1.1의 설치 파일과 기기에 설치된 APK 해시가 일치했습니다. 폰에 저장된 Gemma가 같은 테스트 화면 네 장에서 예상 동작을 모두 선택했고 추론 시간 합계는 26.4초였습니다. 실기기가 잠겨 있어 실제 앱 화면을 읽고 누르는 과정은 시험하지 못했습니다. 별도로 Android 16 가상 기기에서는 설정 복귀 시 자동으로 실행되지 않는 것과 사용자가 다시 승인한 뒤 네 단계 조작을 마치는 것을 확인했습니다.

## 2.1.0 · Build 19

| Check | Result |
|---|---|
| Unit tests | 153 passed across 11 suites, 0 failures, 0 skipped |
| Release lint | 0 errors, 5 warnings about SDK levels, build tooling and storage checks |
| APK | Non-debuggable, ARM64 and x86_64. APK v2 signature matches the local 2.0.0 and 2.0.0-apps builds. 16 KB alignment verified |
| Permissions | Same three permissions as build 18. Android 14+ window capture, Gemma and user-enabled accessibility are required for app control |

### App control

An isolated Android 16 emulator ran the imported Gemma 4 E2B model on CPU. The tests used Korean text commands and an accessibility test driver for setup, approval and observation. SANZ handled the target app's controls. No personal phone was used.

- In YouTube, “유튜브에서 고양이 검색해 줘” opened search, entered the approved phrase and submitted it. The emulator was offline, so delivery of online results was not verified. “유튜브에서 쇼츠 탭 열어 줘” selected the English Shorts tab. Google Clock's Bedtime tab was also selected.
- A separate test app named 책마루 provided navigation, search and a long list. “둘러보기 열고 인기 눌러 줘” ended on 인기 in two actions. From **Gemma로 앱 조작**, “고양이 검색하고 고양이 이야기 열어 줘” opened the named result in four actions. The fixture is separate from the SANZ APK.
- A scroll test timed out during frequent external UI inspection. With inspection deferred until after the run, the first visible list item changed from 1 to 12. Pausing during inference and pressing Stop left the test app on its initial page with zero actions.
- Unit tests cover changed windows, ambiguous buttons, sensitive requests, search phrases, model responses outside the menu, repeated actions, review expiry and the eight-action limit.

These checks do not establish support for every app. Protected windows, custom controls without accessibility labels, changing content and slow inference can interrupt the task. Physical devices, microphone commands, GPU performance and online result lists remain unverified for this version.

## 2.0.0 · Build 18

| Check | Result |
|---|---|
| Unit tests | 128 passed, 0 failed, 0 skipped across nine suites |
| Release lint | 0 errors, 5 warnings about platform, build tools, dependencies and storage checks |
| APK | `kr.s25.hanmadi`, version 2.0.0 (18), API 31+, target 34, ARM64 and x86_64 |
| Packaging | Development certificate, APK v2 signature, non-debuggable, ZIP alignment checked for 16 KB pages |
| Permissions | Same three manifest permissions as build 17. Accessibility is a separate opt-in |
| APK SHA-256 | `1bf3de579eb81436d5cee776347fe26b982564c3ef85bdc957d914e00f553ec0` |
| Certificate SHA-256 | `d04b11e36913b9593c61a2d3359342227a8a5116bbb2add2b16e7bd6d007eaec` |

### Android 16 emulator

- Installed 1.5.1, saved a calculator routine, imported the pinned model and updated in place. The original install time, model and saved command were retained. A new nickname survived a subsequent update. The final installed APK matched the SHA-256 above.
- Checked the preview, walkthrough and automatic paths for 12 + 7. The indicator moved from 1 to 2 after the first simulated tap. The walkthrough recognized 19. The automatic path independently produced 19.
- Followed a three-step walkthrough from Calculator to the Stopwatch tab in Clock to Storage settings. Pause hid the outline. Resume restored guidance. The user selected each app transition. The stopwatch stayed at zero.
- With airplane mode enabled, Gemma 4 E2B on CPU answered two questions on a practice image. Both exchanges appeared in history and were cleared. A separate live session described the built-in city exercise. Its history expanded and collapsed in the question view. The follow-up answer was shown on the original screen.
- No physical phone tests for 2.0. Microphone recognition, GPU acceleration, battery use and manufacturer-specific controls still need device validation. The emulator checks included text and shortcut selection. They do not establish speech recognition accuracy.

### 한국어 검증 요약

1.5.1에 저장한 루틴과 모델을 2.0으로 업데이트한 뒤에도 사용할 수 있었습니다. 계산기 → 시계 스톱워치 → 저장 공간 설정의 세 단계를 직접 따라 하면서 중간에 일시정지와 재개를 확인했습니다. 자동 실행 경로도 별도로 계산 결과 19를 확인했습니다.

가상 기기에서 연습용 이미지에 두 번 질문하고 기록을 조회한 뒤 삭제했습니다. 초기 시험에서 모델이 뒤로 가기 버튼의 기능을 추측했습니다. 지시를 보완한 다음 같은 이미지에서 실제 버튼 문구를 읽었습니다. 다른 이미지에서도 항상 정확하다는 의미는 아닙니다.

2.0은 Android 16 가상 기기에서 검증했습니다. 기기별 마이크와 실제 발화 인식, GPU, 배터리, 외부 앱의 접근성 표시는 실기기 검증이 남아 있습니다. 아래 S24+ 기록은 이전 버전의 결과입니다.

The isolated source build also passed all 128 tests. Its release lint reported 3 warnings and no errors. Of 50 unpacked APK entries, only `META-INF/version-control-info.textproto` differed because the exported source directory had no Git metadata. The compiled DEX, resources, manifest and native libraries matched. The checksum above identifies the APK used for the final emulator check.

## 1.5.1 · Build 17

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

### Device coverage

- Galaxy S24+ on Android 17 received an in-place upgrade from 1.5.0 to 1.5.1. The installed APK digest matched the release asset. The original install time was preserved. Launcher registration was verified. Visual inspection and model startup after this upgrade are still untested.
- Earlier 1.5.0 checks on the same device covered CPU model warm-up, typed Korean commands and image questions. Screen guidance and microphone input have only partial test coverage. The screenshots in the overview illustrate earlier emulator runs.
- Galaxy S25 hardware, sustained use, power consumption and GPU acceleration still need validation. Results can vary with the device, locale and version of the target app.

### 검증 범위

단위 테스트 102개가 모두 통과했습니다. Lint 오류는 0개였고 최초 빌드에서 경고 5개, 공개 소스만으로 다시 빌드했을 때 경고 3개가 나왔습니다. 두 APK의 전체 해시는 달랐으며 압축을 푼 내부 파일 50개의 해시는 각각 일치했습니다.

공개 APK는 갤럭시 S24+에 업데이트한 파일입니다. 설치 후 APK 해시와 런처 등록을 확인했습니다. 업데이트 후 실제 화면 표시와 모델 로드는 다시 시험하지 않았습니다.

CPU 모델 준비, 한국어 글자 명령과 이미지 질문은 같은 기기의 1.5.0에서 확인했습니다. 소개 화면의 이미지는 이전 가상 기기 시험 예시입니다. S24+의 마이크와 접근성 조작, S25 실기기, 장시간 사용과 GPU 가속은 추가 검증이 필요합니다.

## Reproduce · 재검증

See the [build instructions](../README.md#build-from-source) or [한국어 빌드 안내](../README.ko.md#소스-빌드). The [verification script](../tools/verify.ps1) runs locally without installing to a device.
