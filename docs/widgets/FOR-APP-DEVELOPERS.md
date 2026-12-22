# Giving KvaKlava a button from your app

For app developers. По-русски: [DLYA-PRILOZHENIJ.md](DLYA-PRILOZHENIJ.md).

Your app can put its own button into the keyboard's «+» menu. A notes app, say, offers «Insert a note». The person taps it, picks a note in your app, and the text goes into the field they are typing in.

## What to do

**1. A screen with the action** in `AndroidManifest.xml`. The screen's label is the button's words.

```xml
<activity android:name=".GiveNoteActivity"
    android:label="Insert a note"
    android:exported="true">
    <intent-filter>
        <action android:name="app.kvaklava.action.INSERT_TEXT" />
        <category android:name="android.intent.category.DEFAULT" />
    </intent-filter>
</activity>
```

**2. The answer.** When the person has picked the text, return it and close the screen:

```kotlin
setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_TEXT, note))
finish()
```

If they go back, return nothing: nothing is inserted.

A working example is the [`samples/notes`](../../samples/notes) module of this repository.

## Rules

| | |
|---|---|
| Permission | A new button is shown with a question. Your screen is never opened before the person taps «Allow». «No» hides the button; it can be turned back on in the widget settings, «Modules». |
| What your app gets | **Nothing.** Not the field's text, not the app the person is typing in. Only the action. |
| Text | Up to 2000 characters. Control characters are removed, line breaks kept. Inserted as plain text. |
| Where it goes | Only into the app where the button was tapped. Forgotten after 2 minutes. |
| Label | Up to 40 characters. Name the action: «Insert a note», «Insert an address». |
| How many | Up to 10 buttons from all apps together. Exported screens only. |

## A ready widget page

If you have a widget as an HTML page, send the file with the ordinary share (`ACTION_SEND`, type `text/html`). The person sees the card «Добавить в КваКлаву»: what is inside and what the widget asks for. How to write such pages (Russian): [KAK-SDELAT-VIDZHET.md](KAK-SDELAT-VIDZHET.md).
