// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the place of a widget that covers the keys or stands beside them

package helium314.keyboard.widgets

import android.content.Context
import android.util.AttributeSet
import android.webkit.WebView
import android.widget.FrameLayout

/** Holds a side widget to the left of the narrowed keys. KeyboardWrapperView places it. */
class WidgetSideView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {
    private var web: WebView? = null

    fun showWidget(widget: KeyboardWidget) {
        hideWidget()
        web = WidgetHost.createWebView(this, widget).also { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        visibility = VISIBLE
    }

    fun hideWidget() {
        web?.let { removeView(it); it.destroy() }
        web = null
        visibility = GONE
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        // as wide as the host says, exactly as tall as the keys (measured before us): never taller,
        // or the widget runs under the navigation bar and the whole keyboard grows
        val keys = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().visibleKeyboardView
        val height = keys?.let { it.measuredHeight - it.paddingBottom } ?: 0 // the padding is the navigation bar's room
        val width = if (WidgetHost.coversKeys) keys?.measuredWidth ?: 0 else WidgetHost.sideWidth
        super.onMeasure(
            MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY)
        )
    }
}
