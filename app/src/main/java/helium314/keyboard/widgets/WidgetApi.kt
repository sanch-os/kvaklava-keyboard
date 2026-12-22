// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the one description of what a widget can do

package helium314.keyboard.widgets

/**
 * Everything said about what a widget can do comes from here: the rules the frog's model writes by
 * ([forModel], used by [WidgetMaker]), the rules in the guide for people ([forPeople], kept in
 * docs/widgets/KAK-SDELAT-VIDZHET.md by a test), and the names the file check knows ([WidgetCheck]).
 * The two texts stand side by side, section by section, so a change to one is made next to the other;
 * the numbers in them are the constants of [WidgetRules], and the error words come from [errors].
 *
 * To add a call: write it in [WidgetBridge] and in the dry bridge of [WidgetChecker], list it in [calls], and say
 * what it does in a section below, in both texts. The tests of this file fail until all of that is done.
 */
object WidgetApi {
    /**
     * One call of the object KvaKlava. [helper] is the function a page uses instead, which wraps the callback in
     * a Promise; [needs] is the word that must stand in `kvaklava:needs` before the call does anything.
     */
    class Call(val name: String, val helper: String? = null, val needs: WidgetPermission? = null)

    val calls: List<Call> = listOf(
        Call("insert"), Call("close"), Call("theme"), Call("save"), Call("load"), Call("copy"), Call("vibrate"), Call("media"),
        Call("open"), Call("insertImage"), Call("typing"), Call("online"), Call("speak"), Call("stopSpeaking"), Call("stopListening"),
        Call("cursor"), Call("field"), Call("undoReplace", "kvaUndo"), Call("note"), Call("pickPhoto"), Call("pickContact"), Call("pickLocation"), Call("scanQr"),
        Call("timer"), Call("alarm"), Call("addEvent"),
        // the ones that need the person's "yes", in the order the file check names them
        Call("ask", "kvaAsk", WidgetPermission.AI),
        Call("listen", "kvaListen", WidgetPermission.MICROPHONE),
        Call("readText", "kvaText", WidgetPermission.TEXT),
        Call("replaceText", "kvaReplace", WidgetPermission.TEXT),
        Call("readClipboard", "kvaClipboard", WidgetPermission.CLIPBOARD),
        Call("send", "kvaSend", WidgetPermission.SEND),
        Call("fetch", "kvaGet", WidgetPermission.INTERNET),
        Call("busy", "kvaBusy", WidgetPermission.CALENDAR),
    )

    val names: Set<String> = calls.map { it.name }.toSet()

    /**
     * The words a helper's `error` can be. [told] are the ones a well-made widget meets and should put into
     * words; [quiet] can only come from a page's own mistake or from inside the keyboard, and are kept out of
     * the texts so the rules stay short.
     */
    class Errors(val told: List<String>, val quiet: List<String> = emptyList())

    val errors: Map<String, Errors> = mapOf(
        "kvaAsk" to Errors(
            listOf("no ai permission", "daily limit", "too many requests", "tap the widget first", "no key", "subscription", "network", "timeout", "key rejected", "rate limited"),
            listOf("empty prompt", "prompt too long", "keyboard closed", "server", "empty answer", "failed")),
        "kvaListen" to Errors(
            listOf("no microphone permission", "allow the microphone and tap again", "busy", "no speech", "stopped"),
            listOf("tap the widget first", "failed")),
        "kvaText" to Errors(
            listOf("no text permission", "not in this field", "tap the widget first", "no text", "text too long", "text changed", "read the text first", "nothing to undo")),
        "kvaClipboard" to Errors(listOf("no clipboard permission", "nothing copied", "secret", "not in this field"), listOf("tap the widget first")),
        "kvaSend" to Errors(listOf("no send action here"), listOf("no send permission", "tap the widget first", "failed")),
        "kvaBusy" to Errors(listOf("no calendar permission", "allow the calendar and tap again", "bad date", "tap the widget first"), listOf("failed")),
        "kvaGet" to Errors(emptyList(), listOf("no internet permission", "only https addresses", "only public addresses", "too many requests")),
    )

    private fun inEnglish(helper: String) = errors.getValue(helper).told.joinToString(", ") { "\"$it\"" }
    private fun inRussian(helper: String) = errors.getValue(helper).told.joinToString(", ") { "`$it`" }

    private const val READS = WidgetRules.FETCHES_PER_MINUTE
    private const val ASKS = WidgetRules.ASKS_PER_MINUTE
    private const val ASKS_A_DAY = WidgetRules.ASKS_PER_DAY
    private const val UNDO_SECONDS = WidgetRules.UNDO_OFFER_MS / 1000
    private const val NOTE = WidgetRules.MAX_NOTE
    private const val ABOUT = WidgetRules.MAX_ABOUT

    /**
     * One rule, said twice: to the model in English, to people in Russian. [people] is null for what only the
     * model needs (how to answer the frog). [joins]: in the model's text this rule goes on in the paragraph
     * before it; for people it is still a rule of its own.
     */
    class Section(val model: String, val people: String?, val joins: Boolean = false)

    val sections: List<Section> = listOf(
        Section(
            model = "Styles and script inside the file. No external scripts, fonts or stylesheets.",
            people = "Это один HTML-файл: стили и скрипт внутри, без внешних ссылок (интернета у виджета нет).",
        ),
        Section(
            model = """
                In <head>: <meta charset="utf-8">, <meta name="viewport" content="width=device-width, initial-scale=1, user-scalable=no">,
                <meta name="kvaklava:title" content="short title in the person's language">,
                <meta name="kvaklava:icon" content="one emoji">,
                <meta name="kvaklava:place" content="full"> (covers the keyboard: for tools with many buttons),
                content="strip" (a 52 px bar above the letters, the letter keys stay visible under it)
                or content="side" (a column to the left of the letters, about a third of the keyboard's width and as tall
                as the keys; the keys stay, narrower: for a short list to tap while typing, one button per line).
            """.trimIndent(),
            people = """
                В `<head>` три тега:
                - `<meta name="kvaklava:title" content="Название">`
                - `<meta name="kvaklava:icon" content="один эмодзи">`
                - `<meta name="kvaklava:place" content="full">` — `full` закрывает всю клавиатуру,
                  `strip` — узкая полоска над буквами (высота около 52 пикселей),
                  `side` — столбик слева от букв, около трети ширины, высотой с клавиши; буквы остаются, но становятся у́же.
            """.trimIndent(),
        ),
        Section(
            model = """
                The keyboard gives the object KvaKlava:
                KvaKlava.insert(text) types text where the person writes. It works for a minute after the person touched,
                typed or spoke into the widget, and so do vibrate and media: never call them at opening or from a timer left running.
                KvaKlava.close() closes the widget. Always add a button that calls it.
                KvaKlava.theme() returns JSON with colors background, key, keyText, functionalKey, accent, accentText:
                read it inside try/catch and use it for the look. Pair them only like this, or the text cannot be read:
                keyText on background, key or functionalKey; accentText on accent.
                KvaKlava.save(key, text) and KvaKlava.load(key) (returns "" when nothing was saved) remember small texts
                between openings: use them for history, settings, lists (JSON.stringify / JSON.parse). localStorage does not work.
                KvaKlava.copy(text) puts text on the clipboard; KvaKlava.vibrate() gives a short buzz.
                KvaKlava.media("play_pause"|"next"|"previous"|"volume_up"|"volume_down") controls the music.
                KvaKlava.open(url) opens, from a button tap, an http(s) address in the app that handles it (YouTube, browser),
                "tel:+491701234567" in the dialer (the person still presses call), "sms:+49…?body=…" as a new message,
                "mailto:a@b.de?subject=…&body=…" as a new mail (the person still sends it), "geo:52.52,13.40" or
                "geo:0,0?q=Berlin+Hauptbahnhof" on the map. Encode the text after ? with encodeURIComponent.
                KvaKlava.insertImage(src) puts a picture or GIF into the message, from a button tap; src is a data: URL
                (canvas.toDataURL("image/png")) or, with internet, an https address of a png, jpeg, gif or webp.
            """.trimIndent(),
            people = """
                Клавиатура даёт объект `KvaKlava`:
                - `KvaKlava.insert("текст")` — вставить текст туда, где человек печатает. Работает минуту после того,
                  как человек нажал в виджете, напечатал или сказал в него; так же `vibrate` и `media`. Сам по себе виджет не печатает;
                - `KvaKlava.close()` — закрыть виджет. Кнопка для этого нужна обязательно;
                - `KvaKlava.theme()` — строка JSON с цветами клавиатуры:
                  `background`, `key`, `keyText`, `functionalKey`, `accent`, `accentText`;
                - `KvaKlava.save(ключ, текст)` и `KvaKlava.load(ключ)` — память: небольшие тексты,
                  которые остаются после закрытия (история, настройки). `localStorage` не работает;
                - `KvaKlava.copy("текст")` — положить текст в буфер обмена; `KvaKlava.vibrate()` — короткая вибрация;
                - `KvaKlava.media("play_pause" | "next" | "previous" | "volume_up" | "volume_down")` — музыка;
                - `KvaKlava.open("https://…")` — открыть ссылку в приложении (YouTube, браузер), по нажатию кнопки.
                  Ещё: `"tel:+491701234567"` — набор номера (звонит человек сам), `"sms:+49…?body=…"` — новое сообщение,
                  `"mailto:a@b.de?subject=…&body=…"` — новое письмо (отправляет человек сам),
                  `"geo:52.52,13.40"` или `"geo:0,0?q=Berlin"` — место на карте;
                - `KvaKlava.insertImage(src)` — вставить картинку или гифку в сообщение, по нажатию кнопки.
                  `src` — адрес `data:` (например `canvas.toDataURL("image/png")`) или, с интернетом, адрес `https://`.
            """.trimIndent(),
        ),
        Section(
            model = """
                TYPING. <input> and <textarea> cannot be typed into. To let the person type words into the widget, make it
                a "strip" widget, call KvaKlava.typing(true) and define window.onKvaKlavaKey = function(key) {...}: the
                keyboard's own keys then come to it one by one: a character, "\b" for backspace, "\n" for enter. Show the
                typed text in your own element. KvaKlava.typing(false) gives the keys back to the app.
                The keyboard gives the keys only as an answer to the person: call KvaKlava.typing(true) once when the widget
                opens AND again in the click handler of your text element. Define window.onKvaKlavaTyping = function(on) {...}:
                the keyboard calls it with true when the keys are yours and with false when they are not (the person can take
                them back at any time). Show the blinking cursor only while on; otherwise show the hint "нажми, чтобы печатать".
                A "full" widget hides the keys: there, offer ready-made choices or your own letter buttons instead.
            """.trimIndent(),
            people = """
                Печатать в `<input>` нельзя. Чтобы человек печатал в виджет, сделай его полоской (`strip`),
                вызови `KvaKlava.typing(true)` и напиши `window.onKvaKlavaKey = function(key) {…}`:
                клавиши клавиатуры будут приходить туда по одной — буква, `"\b"` стирание, `"\n"` ввод.
                Показывай набранное в своём элементе. `KvaKlava.typing(false)` возвращает клавиши приложению.
                Клавиатура отдаёт клавиши только в ответ на действие человека: вызывай `KvaKlava.typing(true)` один раз
                при открытии виджета и ещё раз по нажатию на своё поле. Напиши `window.onKvaKlavaTyping = function(on) {…}`:
                клавиатура сообщает туда `true`, когда клавиши у виджета, и `false`, когда нет (человек может забрать их
                кнопкой «Вернуть»). Курсор показывай только пока `on`. В поле пароля клавиши виджету не даются никогда.
            """.trimIndent(),
        ),
        Section(
            model = """
                INTERNET. By default the widget has none. If it needs live data (weather, rates, search, translation, GIFs,
                pictures), add <meta name="kvaklava:needs" content="internet">: the person is asked once to allow it.
                Then use kvaGet(url), already defined, never fetch or XMLHttpRequest: it returns a Promise of
                {ok, status, text, error}; parse text yourself (JSON.parse). Only https, only reading. <img src="https://…"> works too.
                At most $READS reads a minute: past that the answer is status 429, so never read in a loop or on every key.
                KvaKlava.online() says whether the person allowed it: when false, show one line saying the internet is off.
                Use only services that need no key, for example: weather https://api.open-meteo.com/v1/forecast?latitude=…&longitude=…&current=temperature_2m,weather_code
                (find a city: https://geocoding-api.open-meteo.com/v1/search?name=…&count=1&language=ru),
                rates https://open.er-api.com/v6/latest/USD, Wikipedia https://ru.wikipedia.org/api/rest_v1/page/summary/…,
                translation https://api.mymemory.translated.net/get?q=…&langpair=ru|en. If the person named a key, use it.
                GIF search services need a key: without one, make buttons that open https://tenor.com/search/WORDS-gifs or
                https://giphy.com/search/WORDS with KvaKlava.open. Never fake results. Always show loading and errors in words.
            """.trimIndent(),
            people = """
                Интернета по умолчанию нет. Если нужен (погода, курсы, перевод, картинки), добавь в `<head>`
                `<meta name="kvaklava:needs" content="internet">` — человека один раз спросят, разрешить ли.
                (Старая запись `<meta name="kvaklava:internet" content="yes">` тоже работает.)
                Дальше читай адреса через `kvaGet(url)` (уже есть, вместо `fetch`): это Promise с
                `{ok, status, text, error}`. Только `https`, только чтение. `<img src="https://…">` тоже работает.
                `KvaKlava.online()` — разрешён ли интернет. Сервисы бери без ключа.
                Не больше $READS чтений в минуту: дальше приходит ответ со `status` 429.
            """.trimIndent(),
        ),
        Section(
            model = """
                A TALLER STRIP. A "strip" may be two rows high (104 px): add <meta name="kvaklava:rows" content="2">. Use it when
                the widget shows both what the person types or says and a result.
            """.trimIndent(),
            people = """
                Полоска может быть в два ряда (104 px): `<meta name="kvaklava:rows" content="2">`. Удобно, когда нужно показать
                и набранное, и результат.
            """.trimIndent(),
        ),
        Section(
            model = """
                A BUTTON. <meta name="kvaklava:place" content="button"> makes a widget with no page to look at: its icon stands
                in the keyboard's top bar, and each tap on it calls window.onKvaKlavaPress = function() {...}, which you must
                define. Do one thing there (type today's date, fix the text, paste the clipboard) and call KvaKlava.close()
                when it is done, also after a failure. The tap on the icon counts as the person's tap for everything that
                needs one. Nothing of the page is seen, so when something went wrong say it with KvaKlava.note("a few words")
                (at most $NOTE characters; only a button widget has it). A button widget cannot take the keys (no
                KvaKlava.typing). The <body> may be empty. Make a button only when the person asks for one tap and one
                action; anything with choices needs a page.
            """.trimIndent(),
            people = """
                Кнопка (`button`). `<meta name="kvaklava:place" content="button">` — виджет без страницы: его значок стоит
                в верхней полоске клавиатуры, и каждое нажатие зовёт `window.onKvaKlavaPress = function() {…}`.
                Сделай там одно действие (вставить дату, исправить текст) и вызови `KvaKlava.close()`, когда оно закончено.
                Нажатие на значок считается нажатием человека. Страницу никто не видит, поэтому об ошибке скажи через
                `KvaKlava.note("пара слов")` (до $NOTE знаков, есть только у кнопки). Клавиши кнопке не даются
                (`KvaKlava.typing` не работает).
            """.trimIndent(),
        ),
        Section(
            model = """
                ABOUT THE WIDGET. Always put two more tags in <head>:
                <meta name="kvaklava:about" content="one short sentence, in the person's language, saying what the widget does">
                (at most $ABOUT characters) and <meta name="kvaklava:version" content="1">. When you change a widget, raise
                kvaklava:version by one and keep kvaklava:about true to what the widget does now. If the file has
                <meta name="kvaklava:author" content="...">, keep it exactly as it is; never add or invent an author yourself.
            """.trimIndent(),
            people = """
                О виджете. Три строки в `<head>`, все по желанию:
                `<meta name="kvaklava:about" content="что делает виджет, одно предложение">` (до $ABOUT знаков),
                `<meta name="kvaklava:version" content="1">` (число; при каждой правке прибавляй один) и
                `<meta name="kvaklava:author" content="кто сделал">`. Их видит тот, кому прислали файл, перед тем как добавить виджет.
            """.trimIndent(),
        ),
        Section(
            model = """
                PHOTOS AND CONTACTS. From a button tap, KvaKlava.pickPhoto() opens the phone's photo picker and
                KvaKlava.pickContact("phone"|"email") the phone's contacts. The keyboard hides while the person picks;
                the photo, or the number or address of the person picked, goes straight into the message. The widget
                never gets it, so do not wait for an answer: just say on the button what will happen ("📷 Фото").
                KvaKlava.pickLocation() puts the person's place into the message as a map link ("📍 Я тут"); the
                phone asks for permission the first time, and the widget never learns the place either.
                KvaKlava.scanQr() lets the person pick a picture (a screenshot, a photo) and puts the text of the QR
                code in it into the message.
            """.trimIndent(),
            people = """
                Фото и контакты. По нажатию кнопки `KvaKlava.pickPhoto()` открывает галерею телефона,
                `KvaKlava.pickContact("phone" | "email")` — контакты. Пока человек выбирает, клавиатура прячется;
                выбранное фото, телефон или почта сразу встают в сообщение. Виджет их не получает.
                `KvaKlava.pickLocation()` вставляет в сообщение ссылку на карту с местом человека («📍 Я тут»).
                В первый раз телефон спрашивает разрешение. Виджет места не узнаёт.
                `KvaKlava.scanQr()` даёт выбрать картинку (скриншот, фото) и вставляет в сообщение текст QR-кода с неё.
            """.trimIndent(),
        ),
        Section(
            model = """
                CLOCK AND CALENDAR. From a button tap: KvaKlava.timer(seconds, "label") sets a timer and
                KvaKlava.alarm(hour, minute, "label") an alarm in the phone's clock app (they ring with the keyboard
                closed; the keyboard says it was set). KvaKlava.addEvent("title", "2026-12-24T15:00", "2026-12-24T16:00")
                opens the calendar's form for a meeting, which the person saves. To know when the person is busy, put
                calendar into kvaklava:needs and call kvaBusy("2026-12-24") from a tap: a Promise with
                {ok, busy: [{start: "15:00", end: "17:00"}], error}, the busy times of that day only, without titles.
                error is one of ${inEnglish("kvaBusy")}; on "allow the calendar and tap again" say so: the phone has just asked.
            """.trimIndent(),
            people = """
                Часы и календарь. По нажатию: `KvaKlava.timer(секунды, "подпись")` ставит таймер,
                `KvaKlava.alarm(часы, минуты, "подпись")` — будильник в часах телефона (звонят и при закрытой клавиатуре).
                `KvaKlava.addEvent("название", "2026-12-24T15:00", "2026-12-24T16:00")` открывает форму встречи в календаре,
                сохраняет её человек. Чтобы узнать, когда человек занят, добавь слово `calendar` в `kvaklava:needs` и по
                нажатию вызови `kvaBusy("2026-12-24")`: Promise с `{ok, busy: [{start: "15:00", end: "17:00"}], error}` —
                только занятое время этого дня, без названий встреч. `error` — одно из: ${inRussian("kvaBusy")}.
            """.trimIndent(),
        ),
        Section(
            model = """
                SOUNDS. A widget may play short sounds, started from a tap: Web Audio (new AudioContext(), an oscillator
                for beeps and tones) or new Audio("data:audio/wav;base64,...") for a sound written into the file. They play
                at the media volume. Never start a sound by itself (at opening or by a timer): the phone does not let it.
            """.trimIndent(),
            people = """
                Звук. Виджет может играть короткие звуки по нажатию: Web Audio (`new AudioContext()`, осциллятор — для
                сигналов и тонов) или `new Audio("data:audio/wav;base64,…")` — звук, записанный прямо в файл.
                Громкость — как у музыки. Сам по себе (при открытии, по таймеру) звук не заиграет: телефон не даст.
            """.trimIndent(),
        ),
        Section(
            model = """
                AI. If the widget needs a model to write, translate, rephrase, answer or decide, put the word ai into
                <meta name="kvaklava:needs" content="ai"> (words go together: content="ai, microphone, internet"). The person is
                asked once and pays for every answer. So call it only from a button tap, or when the person finished typing
                (enter) or speaking; never on every key, never on a timer. At most $ASKS a minute and $ASKS_A_DAY a day.
                kvaAsk(prompt, system), already defined, returns a Promise of {ok, text, error}: prompt is the person's
                words, system tells the model what to do with them. While waiting show "думаю…". When ok is false, show the
                reason in words; error is one of ${inEnglish("kvaAsk")}.
            """.trimIndent(),
            people = """
                Нейросеть. Если виджет должен писать, переводить, переформулировать, отвечать — добавь слово `ai`:
                `<meta name="kvaklava:needs" content="ai">` (слова можно вместе: `content="ai, microphone, internet"`).
                Человека один раз спросят. Каждый ответ тратит его запрос, поэтому спрашивай только по нажатию кнопки,
                по вводу (Enter) или после сказанных слов. Никогда на каждую букву и никогда по таймеру.
                Не больше $ASKS в минуту и $ASKS_A_DAY в день на виджет.
                `kvaAsk(prompt, system)` (уже есть) — Promise с `{ok, text, error}`: `prompt` — слова человека,
                `system` — что с ними сделать. Пока ждёшь, пиши «думаю…». Если `ok` ложно, покажи причину словами;
                `error` — одно из: ${inRussian("kvaAsk")}.
            """.trimIndent(),
        ),
        Section(
            model = """
                VOICE. To let the person speak instead of typing, put the word microphone into kvaklava:needs and add a 🎤
                button. In its click handler call kvaListen(function(partial) { /* show the words so far */ }): it returns a
                Promise of {ok, text, error} with everything that was said. KvaKlava.stopListening() ends it early (make the
                same button do it while listening). error is one of ${inEnglish("kvaListen")}.
                KvaKlava.speak(text, "en") reads text aloud with the phone's voice (a language tag such as "en", "de", "ru",
                or "" for the phone's own language); KvaKlava.stopSpeaking() stops it. It needs no permission and works
                after a tap.
            """.trimIndent(),
            people = """
                Голос. Чтобы человек мог говорить, добавь слово `microphone` в `kvaklava:needs` и кнопку 🎤.
                По нажатию вызови `kvaListen(function(partial) { … })`: приходят слова по ходу речи, а Promise даёт
                `{ok, text, error}` со всем сказанным. `KvaKlava.stopListening()` заканчивает раньше.
                Пока микрофон открыт, над клавишами горит красная строка «Слушаю для …» с кнопкой «Стоп».
                `error` — одно из: ${inRussian("kvaListen")}.
                `KvaKlava.speak(text, "en")` читает текст вслух голосом телефона (язык: `"en"`, `"de"`, `"ru"` или `""`),
                `KvaKlava.stopSpeaking()` останавливает. Разрешение не нужно, работает после нажатия.
            """.trimIndent(),
        ),
        Section(
            model = """
                THE PERSON'S TEXT. A widget can work with what the person wrote in the app. Put the word text into
                kvaklava:needs (the person is asked once). In a button's click handler call kvaText(), already defined:
                a Promise of {ok, text, selected, error} with the selected text, or the whole text of the field when
                nothing is selected. Then kvaReplace(newText), a Promise of {ok, error}, puts newText in its place: it
                works once after each kvaText and is refused if the person changed the text meanwhile. kvaUndo() takes the
                replacement back: after a replace show a button "↩ Как было" that calls it, and hide the button after $UNDO_SECONDS
                seconds (the way back lasts that long, or until the person types on). Read only from a click handler,
                never on opening and never on a timer. error is one of ${inEnglish("kvaText")}
                ("not in this field" is a password or private field). To change the text with a model: kvaText, then kvaAsk, then kvaReplace.
            """.trimIndent(),
            people = """
                Текст человека. Чтобы виджет работал с тем, что человек написал в приложении, добавь слово `text`
                в `kvaklava:needs`. По нажатию кнопки вызови `kvaText()`: Promise с `{ok, text, selected, error}` —
                выделенный текст или весь текст поля. `kvaReplace(новыйТекст)` ставит новый текст на его место:
                работает один раз после каждого `kvaText` и отказывает, если человек успел изменить текст.
                `kvaUndo()` возвращает как было: после замены покажи кнопку «↩ Как было» и убери её через $UNDO_SECONDS секунд.
                Вернуть можно это время и пока человек не начал печатать дальше. Клавиатура и сама
                это время держит над клавишами строку «… изменил текст» с кнопкой «Как было».
                Читать можно только по нажатию: не при открытии и не по таймеру. В поле пароля и в режиме инкогнито нельзя.
                `error` — одно из: ${inRussian("kvaText")}.
            """.trimIndent(),
        ),
        Section(
            model = """
                KvaKlava.cursor(action) moves the cursor, from a button press, no permission: "left", "right",
                "word_left", "word_right", "start", "end", "select_all", "delete_word".
            """.trimIndent(),
            people = """
                Курсор. `KvaKlava.cursor(действие)` по нажатию кнопки, без разрешения: `left`, `right`, `word_left`,
                `word_right`, `start`, `end`, `select_all`, `delete_word`. Пока палец на кнопке, можно повторять.
            """.trimIndent(),
            joins = true,
        ),
        Section(
            model = """
                kvaClipboard() (word clipboard in kvaklava:needs) gives a Promise of {ok, text, error} with the copied
                text, from a click handler; error may be ${inEnglish("kvaClipboard")}.
            """.trimIndent(),
            people = """
                Буфер обмена. Слово `clipboard` в `kvaklava:needs`, по нажатию `kvaClipboard()`: Promise с `{ok, text, error}`.
                `error`: ${inRussian("kvaClipboard")} (`secret` — скопировано как секрет).
            """.trimIndent(),
            joins = true,
        ),
        Section(
            model = """
                kvaSend() (word send in kvaklava:needs) presses the app's own send button, from a click handler; a Promise
                of {ok, error}; error ${inEnglish("kvaSend")} means this field cannot be sent from the keyboard.
            """.trimIndent(),
            people = """
                Отправить. Слово `send` в `kvaklava:needs`, по нажатию `kvaSend()`: Promise с `{ok, error}`. Работает только там,
                где у поля есть своё действие «отправить»; иначе `error` — ${inRussian("kvaSend")}. Одно нажатие — одна отправка.
            """.trimIndent(),
            joins = true,
        ),
        Section(
            model = """
                KvaKlava.field() returns JSON {app, kind, action, canSend, incognito}: app is "messenger", "mail",
                "browser" or "other"; kind is "text", "multiline", "number", "phone", "email", "url" or "password".
            """.trimIndent(),
            people = """
                Где человек. `KvaKlava.field()` — строка JSON `{app, kind, action, canSend, incognito}`:
                `app` — `messenger`, `mail`, `browser` или `other` (название приложения виджет не узнаёт);
                `kind` — `text`, `multiline`, `number`, `phone`, `email`, `url`, `password`.
            """.trimIndent(),
            joins = true,
        ),
        Section(
            model = """
                Big buttons (at least 40 px high), contrasting text (dark on light or white on dark, never grey on grey),
                everything fits without scrolling the page, html and body 100% high.
            """.trimIndent(),
            people = "Кнопки крупные, текст контрастный, всё должно помещаться без прокрутки страницы.",
        ),
        Section(model = "All texts in the language the person spoke.", people = null),
        Section(
            model = """
                WHAT A WIDGET CANNOT DO: read other apps, incoming messages or notifications; see the screen; work while
                the keyboard is closed, in the background or on a schedule; use the camera, files, contacts or the
                person's location; send or pay anything without the person's tap. If the person asks for one of these,
                write no file. Reply with one line: CANNOT: <one or two short sentences in the person's language: what a
                widget cannot do, and the nearest thing a widget could do instead>.
            """.trimIndent(),
            people = null,
        ),
        Section(
            model = """
                If the request is so unclear that any widget would be a guess (for example just "make a widget"), write
                no file. Reply with one line: ASK: <one short question in the person's language>. Ask only then: when a
                sensible default exists, build it.
            """.trimIndent(),
            people = null,
        ),
    )

    private const val MODEL_OPENING = "You write widgets for the KvaKlava phone keyboard. Reply with ONE complete HTML file and nothing else:\n" +
        "no explanations, no markdown fences.\nRules:"

    /** The rules the frog's model writes a widget by: a bulleted list, lines after the first set in by two spaces. */
    val forModel: String = MODEL_OPENING + sections.joinToString("") { section ->
        (if (section.joins) "\n  " else "\n- ") + section.model.lines().joinToString("\n  ")
    }

    /** The rules as the guide for people carries them: a numbered list, lines after the first set in under the text. */
    val forPeople: String = sections.mapNotNull { it.people }.withIndex().joinToString("\n") { (index, text) ->
        val number = "${index + 1}. "
        number + text.lines().joinToString("\n" + " ".repeat(number.length))
    }

    /** The lines of the guide the rules stand between; a test keeps what is between them equal to [forPeople]. */
    const val GUIDE_START = "<!-- правила: начало. Этот список пишется из WidgetApi.kt, руками его не правят -->"
    const val GUIDE_END = "<!-- правила: конец -->"
}
