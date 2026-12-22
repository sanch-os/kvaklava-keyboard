// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the one question about everything a widget asks for
package helium314.keyboard.widgets

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

/**
 * Shown above the keys before a widget first opens, and again from the menu when the person wants to change
 * their mind. One row per permission, each with its own switch that starts at "Нет"; a dangerous pair of
 * choices is named in red the moment it is made. Nothing is stored here: [onDone] gets every row's answer,
 * or null when the person backed out.
 */
class WidgetPermissionCard(
    context: Context,
    widget: KeyboardWidget,
    private val permissions: List<WidgetPermission>,
    initial: Map<WidgetPermission, Boolean>,
    /** what the widget was allowed before and is not asked about here: it still counts for the warnings */
    private val granted: Set<WidgetPermission>,
    onDone: (Map<WidgetPermission, Boolean>?) -> Unit,
) : LinearLayout(context) {
    private val colors = Settings.getValues().mColors
    private val chosen = permissions.associateWith { initial[it] == true }.toMutableMap()
    private val switches = mutableMapOf<WidgetPermission, TextView>()
    private val warnings = LinearLayout(context).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        setPadding(dp(12), dp(8), dp(12), dp(8))
        addView(text("${widget.icon}  «${widget.title}» просит:", 18f, bold = true), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        // whose program is asking: the app's, the frog's, or a file from somewhere else
        addView(text("Откуда: " + WidgetOrigin.label(WidgetOrigin.of(context, widget)), 16f), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        for (permission in permissions) {
            addView(row(permission), LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
            permission.note?.let { addView(text(it, 16f), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        }
        addView(warnings, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            addView(button("Готово", filled = true) { onDone(chosen.toMap()) }, LayoutParams(0, dp(44), 1f))
            addView(button("Отмена", filled = false) { onDone(null) }, LayoutParams(0, dp(44), 1f).apply { marginStart = dp(8) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(6) })
        refresh()
    }

    private fun row(permission: WidgetPermission) = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(text(permission.label, 18f), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val switch = text("", 18f, bold = true).apply {
            gravity = Gravity.CENTER
            minWidth = dp(84)
            setOnClickListener { chosen[permission] = chosen[permission] != true; refresh() }
        }
        switches[permission] = switch
        addView(switch, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)))
    }

    /** Redraws every switch and the warnings for the choice as it stands. */
    private fun refresh() {
        for ((permission, switch) in switches) {
            val on = chosen[permission] == true
            switch.text = if (on) "Да" else "Нет"
            switch.contentDescription = "${permission.label}: ${if (on) "да" else "нет"}"
            switch.setTextColor(if (on) Color.WHITE else colors.get(ColorType.KEY_TEXT))
            switch.background = pill(if (on) GREEN else colors.get(ColorType.KEY_BACKGROUND), 20)
        }
        warnings.removeAllViews()
        for (line in WidgetPermission.warnings(chosen.filterValues { it }.keys, granted)) {
            warnings.addView(text("⚠  $line", 16f, bold = true).apply {
                setTextColor(Color.WHITE)
                background = pill(RED, 12)
                setPadding(dp(12), dp(8), dp(12), dp(8))
            }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
        }
    }

    private fun button(label: String, filled: Boolean, onClick: () -> Unit) = text(label, 18f, bold = true).apply {
        gravity = Gravity.CENTER
        setTextColor(if (filled) Color.WHITE else colors.get(ColorType.KEY_TEXT))
        background = pill(if (filled) GREEN else colors.get(ColorType.KEY_BACKGROUND), 22)
        setOnClickListener { onClick() }
    }

    private fun text(value: String, size: Float, bold: Boolean = false) = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        setTextColor(colors.get(ColorType.KEY_TEXT))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun pill(color: Int, radius: Int) = GradientDrawable().apply { cornerRadius = dp(radius).toFloat(); setColor(color) }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private companion object {
        const val GREEN = 0xFF2E7D32.toInt()
        const val RED = 0xFFC62828.toInt()
    }
}
