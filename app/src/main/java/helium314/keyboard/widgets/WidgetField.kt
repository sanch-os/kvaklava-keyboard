// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: what a widget may know about where the person is typing
package helium314.keyboard.widgets

import android.text.InputType
import android.view.inputmethod.EditorInfo

/**
 * A widget learns the kind of app and the kind of field, so "ideas for a reply" can be short in a messenger
 * and formal in mail. It never learns the app's package: which app a person is in is theirs to tell.
 */
object WidgetField {
    private val MESSENGERS = listOf("org.telegram", "org.thunderdog.challegram", "com.whatsapp", "com.viber", "org.thoughtcrime.securesms",
        "com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms", "com.facebook.orca", "com.discord",
        "com.vkontakte.android", "com.vk.im", "ru.oneme.app", "com.Slack", "com.tencent.mm", "jp.naver.line.android", "com.snapchat.android",
        "com.skype.raider", "im.vector.app", "com.microsoft.teams")
    private val MAIL = listOf("com.google.android.gm", "com.microsoft.office.outlook", "ru.yandex.mail", "ru.mail.mailapp",
        "com.yahoo.mobile.client.android.mail", "com.fsck.k9", "com.samsung.android.email.provider", "ch.protonmail.android",
        "me.proton.android.mail", "org.mozilla.thunderbird", "com.android.email")
    private val BROWSERS = listOf("com.android.chrome", "com.chrome", "org.mozilla.firefox", "org.mozilla.fenix", "com.yandex.browser",
        "com.opera", "com.brave.browser", "com.microsoft.emmx", "com.sec.android.app.sbrowser", "com.duckduckgo.mobile.android",
        "com.vivaldi.browser", "org.chromium")

    /** "messenger", "mail", "browser" or "other". A package matches a known one exactly or as its child (name.beta). */
    fun appKind(packageName: String?): String {
        val name = packageName ?: return "other"
        fun among(list: List<String>) = list.any { name == it || name.startsWith("$it.") }
        return when {
            among(MESSENGERS) -> "messenger"
            among(MAIL) -> "mail"
            among(BROWSERS) -> "browser"
            else -> "other"
        }
    }

    /** "password", "number", "phone", "email", "url", "multiline" or "text". */
    fun textKind(inputType: Int): String {
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER -> if (variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) "password" else "number"
            InputType.TYPE_CLASS_PHONE -> "phone"
            InputType.TYPE_CLASS_DATETIME -> "number"
            else -> when (variation) {
                InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD -> "password"
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS -> "email"
                InputType.TYPE_TEXT_VARIATION_URI -> "url"
                else -> if (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0) "multiline" else "text"
            }
        }
    }

    /** The action the field put on the Enter key: "send", "search", "go", "next", "done" or "none". */
    fun action(imeOptions: Int): String {
        if (imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "none"
        return when (imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEND -> "send"
            EditorInfo.IME_ACTION_SEARCH -> "search"
            EditorInfo.IME_ACTION_GO -> "go"
            EditorInfo.IME_ACTION_NEXT -> "next"
            EditorInfo.IME_ACTION_DONE -> "done"
            else -> "none"
        }
    }
}
