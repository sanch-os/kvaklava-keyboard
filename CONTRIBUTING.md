# Contributing to KvaKlava

KvaKlava is made by [sanch-os](https://github.com/sanch-os) on top of [HeliBoard](https://github.com/HeliBorg/HeliBoard).
Bugs and ideas go to the [issues](https://github.com/sanch-os/kvaklava-keyboard/issues).

A problem with typing itself (layouts, suggestions, dictionaries, themes) that HeliBoard has too is best fixed
in HeliBoard: it reaches every keyboard built on it, this one included.

# Getting Started

The project is based on Gradle and the Android Gradle Plugin. Install [Android Studio](https://developer.android.com/studio)
and open the project, or work with a text editor and the command line:

```
./gradlew :app:assembleDebugNoMinify
./gradlew :app:testRunTestsUnitTest
```

Needs JDK 17 or newer, Android SDK platform 37 and NDK 28.0.13004108. Four tests open web pages, so the tests need the internet.

# Where KvaKlava's Code Is

* The frog (voice, the panel, providers, the subscription's client): `app/src/main/java/helium314/keyboard/ai/`
* Widgets: `app/src/main/java/helium314/keyboard/widgets/`; what a widget may do is decided in `WidgetRules`,
  and the one door from a widget's page to the keyboard is `WidgetBridge`
* The frog's texts: `app/src/main/res/values*/strings_ai.xml`, in 10 languages
* Edits to HeliBoard's own files are marked with `KvaKlava` or `AI-Klava` comments. Keep them few and marked:
  each one has to be carried over when HeliBoard moves on.

# About the Code

The keyboard under the frog is HeliBoard, which is based on AOSP keyboard, and in many places still contains mostly the original code. There are some extensions, and some parts have been replaced completely.
When working on this app, you will likely notice its rather large size, and quite different code styles and often ancient comments and _TODO_s, where the latter are typically untouched since AOSP times.
Unfortunately a lot of the old code is hard to read or to fully understand with all of its intended (and unintended) consequences.

Some hints for finding what you're looking for:
* Layouts: stored in `layouts` folder in assets, interpreted by `KeyboardParser` and `TextKeyData`
  * Popups: either on layouts, or in `locale_key_texts` (mostly letter variations for specific languages that are not dependent on layout)
* Touch and swipe input handling: `PointerTracker`
* Handling of keycode / text inputs: `InputLogic`
  * chain: `PointerTracker` -> `KeyboardActionListenerImpl` -> `LatinIME` -> `InputLogic`
* Suggestions: `DictionaryFacilitatorImpl`, `Suggest`, `InputLogic`, and `SuggestionStripView` (in order from creation to display, omitting the native library)
* Communication with the app / text field (inputs, reading current text): `RichInputConnection`
* Receiving events and information from the app / text field: `LatinIME`
* Settings are in `SettingsValues`, with some functionality in `Settings` and the default values in `Default`

# Guidelines

A pull request should:

* **Do one thing**, and say what and why in its description.
* **Come with tests** for the rules it adds or changes. Decisions are kept in plain functions apart from the
  views (`WidgetRules`, `KvaModel`, `FrogChoice`), so that they can be tested without a phone.
* **Leave all tests passing**: `./gradlew :app:testRunTestsUnitTest`.
* **Not weaken what protects the person**: nothing is sent while typing, a widget acts only for a person who is
  at it, a key or a password never leaves the phone. A change to such a rule needs its reason spelled out.
* **Carry a licence compatible with GPL-3.0** for any code or library it brings, and name it in
  `Credits.kt` and in the README's table.
* **Keep the frog's texts in step**: a new string in `strings_ai.xml` goes into all 10 languages.

Help from AI tools is fine, see [AI_USAGE.md](AI_USAGE.md).

# Adding / Adjusting Layouts

See [layouts.md](layouts.md#adding-new-layouts--languages) for how to add new layouts to the app. Please stay in line with other layouts regarding the popup keys.

When editing existing layouts, please consider that people should should still get what they're used to. In case of doubt it might be better to add a new layout instead of overhauling existing layouts.
`locale_key_texts` files should only contain letters that are actually part of the language, with exception of the optional `more_popups_<...>.txt` files.

# Update Emojis

See make-emoji-keys tool [README](tools/make-emoji-keys/README.md).

# Translations

The frog's own texts (`strings_ai.xml`) are translated here, in a pull request.
The rest of the keyboard's texts are HeliBoard's and are translated on
[HeliBoard's Weblate](https://translate.codeberg.org/projects/heliboard/); they come to KvaKlava with HeliBoard's updates.

# Dictionaries

Dictionaries are HeliBoard's: please submit dictionaries and wordlists to the
[dictionaries repository](https://codeberg.org/Helium314/aosp-dictionaries).
