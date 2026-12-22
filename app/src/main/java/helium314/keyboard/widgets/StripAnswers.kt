// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava modules: answers offered in the suggestion strip, as in «2+2=» → «4»
package helium314.keyboard.widgets

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Two answers the keyboard offers on its own, first in the suggestion strip: the result of a sum typed before
 * «=», and today's date for the word «дата». Nothing leaves the phone and nothing is read but the few
 * characters before the cursor.
 */
object StripAnswers {
    private const val MAX_EXPRESSION = 40
    private val allowed = Regex("[0-9.,+\\-*/×÷:() ]+$")

    /** The result of the sum that [before] ends with, followed by «=»; null when it is not a sum one can trust. */
    fun arithmetic(before: String): String? {
        val head = before.trimEnd()
        if (!head.endsWith("=")) return null
        val expression = allowed.find(head.dropLast(1))?.value?.trim() ?: return null
        if (expression.isEmpty() || expression.length > MAX_EXPRESSION) return null
        if (Regex("^\\d{1,2}:\\d{2}$").matches(expression)) return null // a time of day, not a division
        if (expression.none { it in "+-*/×÷:" } || Regex("^-?[0-9.,]+$").matches(expression)) return null
        val value = try { Parser(expression).parse() } catch (e: IllegalArgumentException) { return null }
        if (value.isNaN() || value.isInfinite() || kotlin.math.abs(value) >= 1e15) return null
        val text = BigDecimal(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
        // the person's own decimal mark: a point if they typed one, else the comma usual in Russian and German
        return if ('.' in expression && ',' !in expression) text else text.replace('.', ',')
    }

    /** Today's date, written as people of [locale] write it, when [word] is the word for «date»; else null. */
    fun date(word: String, today: LocalDate, locale: Locale): String? {
        if (word.lowercase(Locale.ROOT) !in setOf("дата", "date", "datum")) return null
        val pattern = if (locale.language == "en") "yyyy-MM-dd" else "dd.MM.yyyy"
        return today.format(DateTimeFormatter.ofPattern(pattern))
    }

    /** + − × ÷ and brackets over decimal numbers, by the usual order; anything else is an IllegalArgumentException. */
    private class Parser(text: String) {
        private val s = text.replace(" ", "")
        private var i = 0

        fun parse(): Double {
            val v = sum()
            require(i == s.length)
            return v
        }

        private fun sum(): Double {
            var v = product()
            while (i < s.length && s[i] in "+-") v = if (s[i++] == '+') v + product() else v - product()
            return v
        }

        private fun product(): Double {
            var v = unary()
            while (i < s.length && s[i] in "*/×÷:") {
                val op = s[i++]
                val r = unary()
                v = if (op == '*' || op == '×') v * r else { require(r != 0.0); v / r }
            }
            return v
        }

        private fun unary(): Double = if (i < s.length && s[i] == '-') { i++; -unary() } else atom()

        private fun atom(): Double {
            require(i < s.length)
            if (s[i] == '(') {
                i++
                val v = sum()
                require(i < s.length && s[i] == ')')
                i++
                return v
            }
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.' || s[i] == ',')) i++
            val number = s.substring(start, i).replace(',', '.')
            require(number.isNotEmpty() && number.count { it == '.' } <= 1 && number != ".")
            return number.toDouble()
        }
    }
}
