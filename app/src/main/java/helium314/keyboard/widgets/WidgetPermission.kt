// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: what a widget may ask the person for
package helium314.keyboard.widgets

/**
 * Everything a widget can be allowed beyond drawing itself and typing text. A widget's file names what it
 * needs in one tag, `<meta name="kvaklava:needs" content="internet, text">`, and the person answers each one.
 *
 * [available] is false for a permission the keyboard cannot give yet: such a need is read from the file and
 * otherwise ignored, so nobody is asked to allow something that does nothing. When the keyboard learns to
 * give it, the widget is asked about it on its next opening, because it has no answer yet.
 *
 * [note] is one more line the question shows under the name, for a permission that costs the person something.
 */
private const val BY_TAP = "Только по твоему нажатию в виджете"

enum class WidgetPermission(val word: String, val available: Boolean, val label: String, val note: String? = null) {
    INTERNET("internet", true, "Интернет"),
    TEXT("text", true, "Читать текст", BY_TAP),
    CLIPBOARD("clipboard", true, "Читать буфер", BY_TAP),
    AI("ai", true, "Нейросеть", "Каждый ответ тратит запрос: по твоему ключу или одну кву Ква+"),
    MICROPHONE("microphone", true, "Микрофон"),
    /** pressing the field's own "send": a sent message cannot be taken back, so it is asked by name */
    SEND("send", true, "Отправлять сообщение", BY_TAP),
    /** only the times the person is busy on one day, merged: never what the meetings are or with whom */
    CALENDAR("calendar", true, "Календарь", "Только когда ты занят, без названий встреч"),
    LOCATION("location", false, "Место"),
    CONTACTS("contacts", false, "Контакты");

    companion object {
        private val yes = setOf("yes", "true", "1", "да")

        /**
         * [needs] is the content of the `kvaklava:needs` tag: words split by commas or spaces, in any case;
         * a word the keyboard does not know is dropped. [internet] is the content of the older
         * `kvaklava:internet` tag, which files written before the list existed still carry.
         */
        fun parse(needs: String?, internet: String?): Set<WidgetPermission> {
            val words = needs.orEmpty().lowercase().split(Regex("[,;\\s]+")).filter { it.isNotEmpty() }
            val asked = entries.filter { it.word in words }.toMutableSet()
            if (internet?.trim()?.lowercase() in yes) asked += INTERNET
            return asked
        }

        /**
         * What the person must be told about this choice. The internet alone is harmless and reading alone is
         * harmless; together a widget could send out what it read. [granted] is what the widget was allowed
         * before this question: half of a pair may have been given long ago.
         */
        fun warnings(chosen: Set<WidgetPermission>, granted: Set<WidgetPermission> = emptySet()): List<String> {
            val all = chosen + granted
            if (INTERNET !in all) return emptyList()
            return listOfNotNull(
                "Сможет отправить в интернет то, что ты пишешь".takeIf { TEXT in all },
                "Сможет отправить в интернет то, что ты говоришь".takeIf { MICROPHONE in all },
                "Сможет отправить в интернет то, что ты скопировал".takeIf { CLIPBOARD in all },
                "Сможет отправить в интернет твои контакты".takeIf { CONTACTS in all },
                "Сможет отправить в интернет, когда ты занят".takeIf { CALENDAR in all },
                "Сможет отправить в интернет, где ты находишься".takeIf { LOCATION in all },
            )
        }
    }
}
