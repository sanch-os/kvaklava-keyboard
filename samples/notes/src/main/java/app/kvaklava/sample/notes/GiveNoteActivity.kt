// SPDX-License-Identifier: GPL-3.0-only
package app.kvaklava.sample.notes

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.util.TypedValue
import android.widget.Button
import android.widget.LinearLayout

/**
 * Opened by KvaKlava when the person taps «Вставить заметку». It gets nothing from the keyboard: it shows the
 * notes, and the one the person taps goes back as Intent.EXTRA_TEXT. Back without a tap inserts nothing.
 */
class GiveNoteActivity : Activity() {
    private val notes = listOf(
        "Купить хлеб, молоко и яблоки",
        "Встреча в пятницу в 15:00, кафе у вокзала",
        "Wi-Fi дома: KvaNet",
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(32, 32, 32, 32) }
        for (note in notes) list.addView(Button(this).apply {
            text = note
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            setOnClickListener {
                setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_TEXT, note))
                finish()
            }
        })
        setContentView(list)
    }
}
