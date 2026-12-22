// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import helium314.keyboard.latin.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class KvaMessagesTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val now = 1_797_600_000L
    private fun words(problem: KvaProblem, resetAt: Long = 0) = AiException.Subscription(problem, resetAt).userMessage(context, now)

    @Test fun `every problem of the subscription has words of its own`() {
        val unexpected = context.getString(R.string.ai_error_unexpected)
        val texts = KvaProblem.entries.map { words(it, now + 5 * 3600) }
        assertTrue(texts.all { it.isNotBlank() && it != unexpected })
        assertEquals(texts.size, texts.toSet().size)
    }

    @Test fun `no croaks left says in how many hours they come back`() {
        assertEquals("Croaks come back in 5 h", words(KvaProblem.KVA_OUT, now + 5 * 3600))
        assertEquals("Croaks come back in 5 h", words(KvaProblem.KVA_OUT, now + 4 * 3600 + 1))
    }

    @Test fun `when the server did not say the hour, the words are about tomorrow's midnight`() {
        // 1_797_600_000 is 13:20 UTC: the next UTC midnight is 10 h 40 min away
        assertEquals("Croaks come back in 11 h", words(KvaProblem.KVA_OUT))
    }

    @Config(qualifiers = "ru")
    @Test fun `the Russian words are the ones the architecture names`() {
        val expected = mapOf(
            KvaProblem.ENDED to "Подписка закончилась",
            KvaProblem.KVA_OUT to "Квы вернутся через 5 ч",
            KvaProblem.DEVICE_OFF to "Это устройство отключено. Введите код ещё раз",
            KvaProblem.NO_SUCH_CODE to "Такого кода нет",
            KvaProblem.TOO_LONG to "Слишком длинно",
            KvaProblem.UPDATE to "Обновите КваКлаву",
            KvaProblem.FAIR_USE to "Месячный предел. Напишите нам",
            KvaProblem.TOO_OFTEN to "Слишком часто. Подождите минуту",
            KvaProblem.PAUSED to "Сервер на паузе. Попробуйте позже",
            KvaProblem.MODEL_DOWN to "Нейросеть не отвечает",
        )
        expected.forEach { (problem, text) -> assertEquals(text, words(problem, now + 5 * 3600)) }
    }

    @Test fun `a refusal the keyboard does not know is shown by its code, never by the server's prose`() {
        assertEquals("AI service error 418: brand_new",
            kvaError(HttpResponse(418, """{"error":{"code":"brand_new","message":"secret words"}}""")).userMessage(context))
    }
}
