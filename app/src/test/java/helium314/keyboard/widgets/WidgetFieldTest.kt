// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import android.text.InputType
import android.view.inputmethod.EditorInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class WidgetFieldTest {
    @Test fun `an app is named by its kind, never by its package`() = assertEquals(
        listOf("messenger", "messenger", "mail", "browser", "other", "other"),
        listOf("org.telegram.messenger", "com.google.android.apps.messaging", "com.google.android.gm", "com.android.chrome",
            "com.example.bank", null).map { WidgetField.appKind(it) })

    @Test fun `a package that only starts like a known one is not it`() = assertEquals("other", WidgetField.appKind("com.whatsappfake.app"))

    @Test fun `the kind of text a field takes`() = assertEquals(
        listOf("password", "password", "password", "number", "phone", "email", "url", "multiline", "text"),
        listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL,
            InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).map { WidgetField.textKind(it) })

    @Test fun `the field's own action`() = assertEquals(
        listOf("send", "search", "go", "next", "done", "none", "none"),
        listOf(EditorInfo.IME_ACTION_SEND, EditorInfo.IME_ACTION_SEARCH, EditorInfo.IME_ACTION_GO, EditorInfo.IME_ACTION_NEXT,
            EditorInfo.IME_ACTION_DONE, EditorInfo.IME_ACTION_NONE,
            // a chat that keeps Enter for new lines says so, whatever action it names
            EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_ENTER_ACTION).map { WidgetField.action(it) })
}
