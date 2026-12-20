# КваКлава (KvaKlava)
KvaKlava is an open-source Android keyboard with an AI button. It is a fork of
[HeliBoard](https://github.com/HeliBorg/HeliBoard) v4.2: everything about typing comes from HeliBoard,
and KvaKlava adds a panel that edits, translates and dictates text through a model provider of your choice.

Status: early version 0.3.3, see `versionName` in `app/build.gradle.kts`.
This repository is published as snapshots of released versions; development happens elsewhere.

## What the AI button does

Hold ✨ in the toolbar above the keys, slide your finger onto a mode and lift it. Recording starts at once.

- **Input**: dictate, or say what to write ("write politely that I'll be ten minutes late"). The text goes in at the cursor.
- **Edit**: say what to do with the text already in the field ("fix the mistakes", "make it shorter").
- **Translate**: translates the text in the field into the language set in the settings.
  With an empty field it listens and inserts the translation of what you say.

A short tap on ✨ starts the mode you picked last. Recording stops by itself after a pause, or when you tap the icon.
**Undo** puts the previous text back.

## Setting it up

1. Install the APK (Android 8.0 or newer), then enable and select КваКлава in the Android keyboard settings.
2. Open the app, go to **AI assistant**, pick a provider and paste your API key.
   Any service with an OpenAI-compatible API works: OpenAI, OpenRouter, Groq, Google Gemini, Anthropic,
   or a local Ollama.
3. Tap **Check connection**. If the default model name is out of date, tap **Load model list** and pick one.
4. Allow microphone access.

## Privacy

HeliBoard has no internet permission. KvaKlava adds it, with these rules:

- Text and audio leave the device only when you start an AI mode, and go only to the API address you set.
- Nothing is sent while you type. There is no analytics and no account.
- AI does not start in password fields.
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
- The app icon and most of the settings still carry HeliBoard's look.

## Building

```
./gradlew :app:assembleDebugNoMinify
./gradlew :app:testRunTestsUnitTest
```

`testRunTestsUnitTest` is HeliBoard's own way to check itself: the two tests it knows to fail skip themselves there.
`testDebugUnitTest` runs them too. Four tests open web pages, so both need the internet.

Needs JDK 17 or newer, Android SDK platform 37 and NDK 28.0.13004108.

## Changes to HeliBoard

All AI code lives in `app/src/main/java/helium314/keyboard/ai/`. Edits to HeliBoard's own files are marked
with `AI-Klava` comments (the project's earlier name): a new key code and toolbar key, the panel view in the keyboard layout,
hooks to open and close it, a settings page, two permissions, and the application id and name.

KvaKlava is licensed under GPL-3.0-only, like HeliBoard. See [License](#license) and [Credits](#credits).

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

The rest of this file is HeliBoard's README, kept for reference.

---

# HeliBoard
HeliBoard is a privacy-conscious and customizable open-source keyboard, based on AOSP / OpenBoard.
HeliBoard itself does not use internet permission; KvaKlava adds it for the AI features (see above).

HeliBoard itself is available from [its own page](https://github.com/HeliBorg/HeliBoard#heliboard).

## Table of Contents

- [Features](#features)
- [Contributing](#contributing-)
   * [Reporting Issues](#reporting-issues)
   * [Translations](#translations)
   * [To Community](#to-community)
   * [Code Contribution](CONTRIBUTING.md)
- [Links](#links)
- [License](#license)
- [Credits](#credits)
  * [Funding](#funding)

# Features
<ul>
  <li>Add dictionaries for suggestions and spell check</li>
  <ul>
    <li>build your own, or get them  <a href="https://codeberg.org/Helium314/aosp-dictionaries#dictionaries">here</a> (quality may vary)</li>
    <li>additional dictionaries for emojis or scientific symbols can be used to provide suggestions (similar to "emoji search")</li>
    <li>note that for Korean layouts, suggestions only work using <a href="https://github.com/openboard-team/openboard/commit/83fca9533c03b9fecc009fc632577226bbd6301f">this dictionary</a>, the tools in the dictionary repository are not able to create working dictionaries</li>
  </ul>
  <li>Customize keyboard themes (style, colors and background image)</li>
  <li>Emoji search (inline and separate, requires <a href="https://codeberg.org/Helium314/aosp-dictionaries">emoji dictionary</a>)</li>
  <ul>
    <li>can follow the system's day/night setting on Android 10+ (and on some versions of Android 9)</li>
    <li>can follow dynamic colors for Android 12+</li>
  </ul>
  <li>Customize keyboard <a href="https://github.com/HeliBorg/HeliBoard/blob/main/layouts.md">layouts</a> (only available when disabling <i>use system languages</i>)</li>
  <li>Customize special layouts, like symbols, number,  or functional key layout</li>
  <li>Multilingual typing</li>
  <li>Glide typing (<i>only with closed source library</i> ☹️)</li>
  <ul>
    <li>library not included in the app, as there is no compatible open source library available</li>
    <li>can be extracted from GApps packages ("<i>swypelibs</i>"), or downloaded <a href="https://github.com/erkserkserks/openboard/tree/46fdf2b550035ca69299ce312fa158e7ade36967/app/src/main/jniLibs">here</a> (click on the file and then "raw" or the tiny download button)</li>
  </ul>
  <li>Clipboard history</li>
  <li>One-handed mode</li>
  <li>Split keyboard</li>
  <li>Number pad</li>
  <li>Backup and restore your settings and learned word / history data</li>
</ul>

For [FAQ](https://github.com/HeliBorg/HeliBoard/wiki/FAQ), [hidden features](https://github.com/HeliBorg/HeliBoard/wiki/9.-Hidden-features) and more information about the app and features, please visit the [wiki](https://github.com/HeliBorg/HeliBoard/wiki)

# Contributing ❤

## Reporting Issues

Whether you encountered a bug, or want to see a new feature in HeliBoard, you can contribute to the project by opening a new issue [here](https://github.com/HeliBorg/HeliBoard/issues). Your help is always welcome!

Before opening a new issue, be sure to check the following:
 - **Does the issue already exist?** Make sure a similar issue has not been reported by browsing [existing issues](https://github.com/HeliBorg/HeliBoard/issues?q=). Please search open and closed issues. In case of feature requests you could also check the [FAQ](https://github.com/HeliBorg/HeliBoard/wiki/FAQ) and [hidden features](https://github.com/HeliBorg/HeliBoard/wiki/9.-Hidden-features).
 - **Is the issue still relevant?** Make sure your issue is not already fixed in the latest version of HeliBoard.
 - **Is it a single topic?** If you want to suggest multiple things, open multiple issues.
 - **Did you use the issue template?** It is important to make life of our kind contributors easier by avoiding issues that miss key information to their resolution.
 - **Is it written by a human?** Do not use LLMs or similar to generate issues. Having LLMs help with translation or similar is acceptable, but must be disclosed. See also [AI_USAGE.md](AI_USAGE.md)
Note that issues that that ignore part of the issue template will likely get treated with very low priority, as often they are needlessly hard to read or understand (e.g. huge screenshots, not providing a proper description, or addressing multiple topics). Blatant violation of the guidelines may result in the issue getting closed.

If you're interested, you can read the following useful text about effective bug reporting (a bit longer read): https://www.chiark.greenend.org.uk/~sgtatham/bugs.html

## Translations
Translations can be added using [Weblate](https://translate.codeberg.org/projects/heliboard/). You will need an account to update translations and add languages. Add the language you want to translate to in Languages -> Manage translated languages in the top menu bar.
Updating translations in a PR will not be accepted, as it may cause conflicts with Weblate translations.

Some notes on translations
* when translating metadata, translating the changelogs is rather useless. It's available as it was requested by translators.
* the `hidden_features_message` is horrible to translate with Weblate, and serves little benefit as it's just a copy of what's already in the wiki: https://github.com/HeliBorg/HeliBoard/wiki/9.-Hidden-features. It's been made available in the app on user request/contribution.

## To Community
There is the [discussions on GitHub](https://github.com/HeliBorg/HeliBoard/discussions), or if you prefer a more open network there is [Lemmy](https://lemmy.world/c/Heliboard).
You can share your themes, layouts and dictionaries with other people:
* Themes can be saved and loaded using the menu on top-right in the _adjust colors_ screen
  * you can share custom colors in a separate [discussion section](https://github.com/HeliBorg/HeliBoard/discussions/categories/custom-colors)
  * there are theme collections available at [Star-Trowa/heliboard-themes](https://github.com/Star-Trowa/heliboard-themes) and [PickleHik3/droid-tings](https://github.com/PickleHik3/droid-tings)
* Custom keyboard layouts are text files whose content you can edit, copy and share
  * this applies to main keyboard layouts and to special layouts adjustable in advanced settings
  * see [layouts.md](layouts.md) for details
  * you can share custom layouts in a separate [discussion section](https://github.com/HeliBorg/HeliBoard/discussions/categories/custom-layout)
  * [Roccobot's Layout Maker](https://github.com/HeliBorg/HeliBoard/discussions/2494) is a browser-based editor for json layout files
* Creating dictionaries is a little more work
  * first you will need a wordlist in the format from [here](https://codeberg.org/Helium314/aosp-dictionaries/src/branch/main/wordlists/sample.combined) and in the repository readme
    * you can load the wordlist dictionary directly in HeliBoard like you would load a dictionary, but other AOSP keyboard forks will likely need the .dict file
  * then you need to compile the dictionary using [external tools](https://github.com/remi0s/aosp-dictionary-tools)
    * when you want to add the dictionary to the [repository](https://codeberg.org/Helium314/aosp-dictionaries/), no need to compile to a .dict file
  * the resulting file (and ideally the wordlist too) can be shared with other users
  * note that there will not be any further dictionaries added to this app, but you can add dictionaries to the [dictionaries repository](https://codeberg.org/Helium314/aosp-dictionaries)

## Code Contribution
See [Contribution Guidelines](CONTRIBUTING.md)

# Links
* Info
  * [Wiki](https://github.com/HeliBorg/HeliBoard/wiki), including FAQ, help on customizing layouts, and gesture data gathering
  * [Layout documentation](layouts.md) (more technical info regarding layout customization)
  * [For creating custom dictionaries](https://codeberg.org/Helium314/aosp-dictionaries#wordlist-information) (see also top of the linked readme)
* Community
  * [Lemmy](https://lemmy.world/c/Heliboard)
  * [Reddit](https://www.reddit.com/r/HeliBoard)
  * GitHub [discussions](https://github.com/HeliBorg/HeliBoard/discussions)
* Other
  * [Translations](https://translate.codeberg.org/projects/heliboard/)
  * [Dictionaries](https://codeberg.org/Helium314/aosp-dictionaries)
  * [k3lp](https://codeberg.org/k3lp/k3lp) is a WIP library for keyboard layout parsing that will be implemented in HeliBoard when ready (created by [FlorisBoard](https://github.com/florisboard/florisboard/) maintainers)
  * [swipe-o-scope](https://codeberg.org/eclexic/swipe-o-scope) for visualizing gesture data as created when using gesture data gathering

# License

HeliBoard (as a fork of OpenBoard) is licensed under GNU General Public License v3.0.

 > Permissions of this strong copyleft license are conditioned on making available complete source code of licensed works and modifications, which include larger works using a licensed work, under the same license. Copyright and license notices must be preserved. Contributors provide an express grant of patent rights.

See repo's [LICENSE](/LICENSE) file.

Since the app is based on Apache 2.0 licensed AOSP Keyboard, an [Apache 2.0](LICENSE-Apache-2.0) license file is provided.
The icon is licensed under [Creative Commons BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). A [license file](LICENSE-CC-BY-SA-4.0) is also included.

# Credits
- Icon by [Fabian OvrWrt](https://github.com/FabianOvrWrt) with contributions from [The Eclectic Dyslexic](https://github.com/the-eclectic-dyslexic)
- [OpenBoard](https://github.com/openboard-team/openboard)
- [AOSP Keyboard](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/)
- [LineageOS](https://review.lineageos.org/admin/repos/LineageOS/android_packages_inputmethods_LatinIME)
- [Simple Keyboard](https://github.com/rkkr/simple-keyboard)
- [Indic Keyboard](https://gitlab.com/indicproject/indic-keyboard)
- [FlorisBoard](https://github.com/florisboard/florisboard/)
- Our [contributors](https://github.com/HeliBorg/HeliBoard/graphs/contributors)

## Funding

This project is funded through [NGI Mobifree Fund](https://nlnet.nl/mobifree), a fund established by [NLnet](https://nlnet.nl) with financial support from the European Commission's [Next Generation Internet](https://ngi.eu) program. Learn more at the [NLnet project page](https://nlnet.nl/project/GestureTyping).

[<img src="https://nlnet.nl/logo/banner.png" alt="NLnet foundation logo" width="20%" />](https://nlnet.nl)

Further the project benefits from donations provided by many users (thank you all!).
