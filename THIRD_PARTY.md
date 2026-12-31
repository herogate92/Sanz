# Third-party components · 외부 구성요소

SANZ uses [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) for on-device inference, AndroidX for Android integration and Kotlin for the app. The table lists dependencies from the Gradle release runtime report for SANZ 2.11.0. The direct dependencies are unchanged in 2.16.0-beta.3. The list includes metadata and compatibility artifacts.

샌즈 2.11.0 빌드에 사용한 외부 구성요소를 기록했습니다. 목록에는 호환성 및 의존성 관리용 항목도 있습니다. 각 프로젝트의 저작권과 라이선스는 원 배포처에서 확인할 수 있습니다.

| Maven group | Artifacts | Version |
|---|---|---|
| `androidx.annotation` | `annotation`, `annotation-jvm` | 1.9.1 |
| `androidx.arch.core` | `core-common`, `core-runtime` | 2.2.0 |
| `androidx.concurrent` | `concurrent-futures` | 1.1.0 |
| `androidx.core` | `core-viewtree` | 1.0.0 |
| `androidx.lifecycle` | `lifecycle-common`, `lifecycle-common-jvm`, `lifecycle-runtime`, `lifecycle-runtime-android` | 2.10.0 |
| `androidx.profileinstaller` | `profileinstaller` | 1.4.0 |
| `androidx.startup` | `startup-runtime` | 1.1.1 |
| `androidx.tracing` | `tracing` | 1.0.0 |
| `com.google.ai.edge.litertlm` | `litertlm-android` | 0.21.0 |
| `com.google.ai.edge.litert` | `litert-api`, `litert-gpu`, `litert-ynnpack` | 2.5.0 |
| `com.google.code.gson` | `gson` | 2.14.0 |
| `com.google.errorprone` | `error_prone_annotations` | 2.48.0 |
| `com.google.guava` | `failureaccess` | 1.0.3 |
| `com.google.guava` | `guava` | 33.5.0-android |
| `com.google.guava` | `listenablefuture` | 9999.0-empty-to-avoid-conflict-with-guava |
| `com.google.j2objc` | `j2objc-annotations` | 3.1 |
| `org.jetbrains.kotlinx` | `kotlinx-coroutines-android`, `kotlinx-coroutines-bom`, `kotlinx-coroutines-core`, `kotlinx-coroutines-core-jvm`, `kotlinx-coroutines-guava` | 1.11.0 |
| `org.jetbrains.kotlin` | `kotlin-reflect`, `kotlin-stdlib` | 2.4.0 |
| `org.jetbrains` | `annotations` | 23.0.0 |
| `org.jspecify` | `jspecify` | 1.0.0 |

## Optional local builds · 직접 만드는 빌드

The published APK contains none of these components. 공개 APK에는 아래 구성요소가 들어 있지 않습니다.

- [Kanana speech build](tools/kanana/README.ko.md) · Powered by Kanana. Kanana model weights under the Kanana Open License Agreement, [llama.cpp](https://github.com/ggml-org/llama.cpp) and [ONNX Runtime](https://github.com/microsoft/onnxruntime)
- [PC control experiment](docs/pc-control/README.ko.md) · [FreeRDP](https://github.com/FreeRDP/FreeRDP) and the packages listed in [packages.json](tools/pc/packages.json)

## Sources and notices

- Google AI Edge · [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM) and [LiteRT](https://github.com/google-ai-edge/LiteRT)
- Android Open Source Project · [AndroidX](https://android.googlesource.com/platform/frameworks/support/)
- JetBrains · [Kotlin](https://github.com/JetBrains/kotlin), [Coroutines](https://github.com/Kotlin/kotlinx.coroutines) and [Annotations](https://github.com/JetBrains/java-annotations)
- Google · [Guava](https://github.com/google/guava), [Gson](https://github.com/google/gson), [Error Prone](https://github.com/google/error-prone) and [J2ObjC](https://github.com/google/j2objc)
- [JSpecify](https://github.com/jspecify/jspecify)
- Build and test tools · [Gradle wrapper 8.10.2](https://github.com/gradle/gradle/tree/v8.10.2) and [JUnit 4](https://github.com/junit-team/junit4)
- [Apache License 2.0 text](LICENSE) · [Separate Gemma model download and license](models/README.md)

The [build configuration](app/build.gradle) resolves libraries from Google and Maven Central. The repository includes the Gradle wrapper. Model weights are a separate, optional download.
