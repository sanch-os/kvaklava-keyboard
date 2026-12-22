# КваКлава (KvaKlava)

An open-source Android keyboard with one extra key: a frog. Tap the frog and speak. It writes down what you say,
or does to your text what you ask.

Made by [sanch-os](https://github.com/sanch-os). Built on [HeliBoard](https://github.com/HeliBorg/HeliBoard) v4.2:
the typing itself (layouts, suggestions, themes, clipboard) is HeliBoard's work; the frog, the voice,
the widgets and the simpler settings are KvaKlava's.

Status: early version 0.4.4, see `versionName` in `app/build.gradle.kts`.
This repository is published as snapshots of released versions; development happens elsewhere.

## What the frog does

- **The field is empty:** the frog writes down what you say.
- **There is text already:** say what to do with it. "Translate into English", "fix the mistakes", "make it shorter".
- **Hold the frog** to dictate while you hold; let go to stop.
- **Undo** puts the previous text back.

Swipe up or down on the frog to pick who answers: your own AI key, dictation only, or the Kva+ subscription
where a build has it.

Speech can be recognized by the phone's own service, by a model downloaded to the phone (no internet at all),
or by the AI service you chose.

## Widgets

The "+" above the keys opens small tools that live inside the keyboard: a calculator, a translator, your own phrases,
a dice. A widget is one HTML file. You can ask the frog to make one by voice, add a file somebody sent you,
or write one yourself: [how to make a widget](docs/widgets/KAK-SDELAT-VIDZHET.md) (in Russian).

A widget from outside is somebody's program, so the keyboard shows a card about it before adding it, and asks
about each thing it wants (internet, reading your text, the microphone) by name. It reads and sends nothing
unless you allowed it and tapped it.

## Setting it up

1. Install the APK (Android 8.0 or newer), then enable and select КваКлава in the Android keyboard settings.
2. Dictation works at once. For editing and translating, open the app, go to **AI assistant**, pick a provider
   and paste your API key. Any service with an OpenAI-compatible API works: OpenAI, OpenRouter, Groq,
   Google Gemini, Anthropic, or a local Ollama.
3. Tap **Check connection**. If the default model name is out of date, tap **Load model list** and pick one.
4. Allow microphone access.

## Privacy

HeliBoard has no internet permission. KvaKlava adds it, with these rules:

- Nothing is sent while you type. There is no analytics.
- Text and audio leave the device only when you press the frog or use a widget you allowed, and go only to
  the service you chose.
- A widget has no internet unless you allowed that widget.
- The frog does not start in password fields.
- The API key is stored encrypted with the Android Keystore.
- Unencrypted HTTP is allowed only for `localhost`, `127.0.0.1` and `10.0.2.2`.
- "Built into the phone" speech recognition uses the recognition service installed on the device
  (usually Google's), under that service's own privacy terms.

The full privacy policy: [English](docs/PRIVACY.en.md), [Russian](docs/PRIVACY.md).

## Limits of this version

- A keyboard cannot press another app's send button. Sending works only in fields that declare a send action,
  such as Telegram or WhatsApp with "send with Enter" switched on.
- Texts longer than 4000 characters before or after the cursor are not edited as a whole; select a part instead.
- Glide typing needs the same separately loaded library as in HeliBoard.
- The frog's own texts are in 10 languages; the rest of the keyboard is in about 100, as in HeliBoard.

## Building

```
./gradlew :app:assembleDebugNoMinify
./gradlew :app:testRunTestsUnitTest
```

`testRunTestsUnitTest` is HeliBoard's own way to check itself: the two tests it knows to fail skip themselves there.
`testDebugUnitTest` runs them too. Four tests open web pages, so both need the internet.

Needs JDK 17 or newer, Android SDK platform 37 and NDK 28.0.13004108.

A build made from this source has no subscription and asks no server of ours: the Kva+ server's address is
given only when a release is built.

## What is KvaKlava's and what is HeliBoard's

KvaKlava's changes began in December 2026, on top of HeliBoard v4.2. The frog's code lives in
`app/src/main/java/helium314/keyboard/ai/`, the widgets' in `app/src/main/java/helium314/keyboard/widgets/`.
Edits to HeliBoard's own files are marked with `KvaKlava` or `AI-Klava` comments (the project's earlier name).

Everything about layouts, dictionaries, themes and the keyboard's hidden features works as in HeliBoard and is
described in [HeliBoard's wiki](https://github.com/HeliBorg/HeliBoard/wiki) and in [layouts.md](layouts.md).
Dictionaries come from [HeliBoard's dictionary repository](https://codeberg.org/Helium314/aosp-dictionaries).

## Third-party components

The app shows the same list under **About → Libraries and models**, with the full licence texts
(they are in `app/src/main/assets/licenses/`). Every entry was checked against the licence that its code
or its download page publishes.

| Component | By | Licence | Used for |
|---|---|---|---|
| [sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx) | k2-fsa | Apache-2.0 | speech recognition on the phone |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | Microsoft | MIT | runs the speech model; built into the sherpa-onnx library |
| [MediaPipe LLM Inference](https://github.com/google-ai-edge/mediapipe) | Google | Apache-2.0 | runs the punctuation model on the phone |
| [Protocol Buffers](https://github.com/protocolbuffers/protobuf) | Google | BSD-3-Clause | needed by MediaPipe |
| [Guava](https://github.com/google/guava) | Google | Apache-2.0 | needed by MediaPipe |
| [Apache Commons](https://commons.apache.org/) Compress, IO, Codec, Lang | The Apache Software Foundation | Apache-2.0 | unpacks downloaded models |
| AndroidX, Jetpack Compose, Material 3 | The Android Open Source Project | Apache-2.0 | settings screens |
| Kotlin, kotlinx.coroutines, kotlinx.serialization | JetBrains | Apache-2.0 | the language and its libraries |
| [ColorPicker Compose](https://github.com/skydoves/colorpicker-compose) | skydoves | Apache-2.0 | colour settings, from HeliBoard |
| [Reorderable](https://github.com/Calvin-LL/Reorderable) | Calvin Liang | Apache-2.0 | drag to reorder, from HeliBoard |
| [ZXing](https://github.com/zxing/zxing) core | ZXing authors | Apache-2.0 | QR codes in the widgets |

The two native engines carry more open-source code inside them, each part under its own licence.
Going by the names found in the library file, sherpa-onnx 2.0.4 contains, besides ONNX Runtime:
kaldi-native-fbank, kaldi-decoder, kaldifst and OpenFst, simple-sentencepiece, XNNPACK, RE2, Abseil,
Protocol Buffers, FlatBuffers, Eigen, nlohmann/json, Microsoft GSL and cpuinfo.
Their notices are in the source trees of those projects and are not repeated in the app.

All other Maven dependencies of the release build (149 modules) declare Apache-2.0 in their published
metadata, except `protobuf-javalite` (BSD-3-Clause) and two annotation-only artifacts,
`checker-compat-qual` and `animal-sniffer-annotations` (MIT).

Models are not part of the app. Each one is downloaded only when the user asks for it:

| Model | By | Licence | Downloaded from |
|---|---|---|---|
| Vosk small streaming Russian | Alpha Cephei | Apache-2.0 | sherpa-onnx releases on GitHub |
| Kroko streaming English | Banafo | the author's own terms: its pages name both CC-BY-SA and a licence for non-commercial use only | sherpa-onnx releases on GitHub |
| Qwen2.5-1.5B-Instruct, LiteRT build | Alibaba Cloud; converted by the LiteRT community | Apache-2.0 | Hugging Face, `litert-community` |

## Contributing

Bugs and ideas: [issues](https://github.com/sanch-os/kvaklava-keyboard/issues). Code: see [CONTRIBUTING.md](CONTRIBUTING.md).
A problem with typing itself that HeliBoard has too is best reported to [HeliBoard](https://github.com/HeliBorg/HeliBoard/issues).

# License

KvaKlava is licensed under the GNU General Public License v3.0 only, like HeliBoard and OpenBoard before it.
See the [LICENSE](/LICENSE) file.

The app is based on the Apache 2.0 licensed AOSP Keyboard, so an [Apache 2.0](LICENSE-Apache-2.0) licence file is provided.
HeliBoard's icon and artwork that remain in the source are under
[Creative Commons BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/); that [licence file](LICENSE-CC-BY-SA-4.0) is included too.

# Credits

KvaKlava: [sanch-os](https://github.com/sanch-os). The frog is drawn by the author.

KvaKlava stands on the work of:

- [HeliBoard](https://github.com/HeliBorg/HeliBoard) by Helium314 and its [contributors](https://github.com/HeliBorg/HeliBoard/graphs/contributors)
- [OpenBoard](https://github.com/openboard-team/openboard)
- [AOSP Keyboard](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/)
- [LineageOS](https://review.lineageos.org/admin/repos/LineageOS/android_packages_inputmethods_LatinIME),
  [Simple Keyboard](https://github.com/rkkr/simple-keyboard),
  [Indic Keyboard](https://gitlab.com/indicproject/indic-keyboard) and
  [FlorisBoard](https://github.com/florisboard/florisboard/), whose code HeliBoard uses
- HeliBoard's icon by [Fabian OvrWrt](https://github.com/FabianOvrWrt) with contributions from
  [The Eclectic Dyslexic](https://github.com/the-eclectic-dyslexic)
- the libraries and models listed under [Third-party components](#third-party-components)
