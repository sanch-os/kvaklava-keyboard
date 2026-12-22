// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the row above the keys: the "+" menu, a strip widget, the signs and the frog's bar

package helium314.keyboard.widgets

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.webkit.WebView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings

/**
 * Sits between the toolbar and the keys. Two rows, each shown only when needed:
 * the widget menu opened by the "+" key, and a strip widget such as the media remote.
 */
class WidgetStripView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {
    /** the menu's row, and the second one the large menu adds under it; each scrolls by itself, so the upper one stays in sight */
    private val menuRow = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val menuRow2 = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val menu = MenuScroll(context).apply { isHorizontalScrollBarEnabled = false; addView(menuRow) }
    private val menu2 = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(menuRow2) }
    private val menuBox = LinearLayout(context).apply { orientation = VERTICAL; addView(menu); addView(menu2) }
    private var web: WebView? = null

    /** every widget in the menu's order, and how many of them stand in front (pinned or opened last): both as they were when the list was made */
    private var widgets: List<KeyboardWidget> = emptyList()
    private var front = 0

    private fun take(all: List<KeyboardWidget>) {
        widgets = all
        front = WidgetShelf.frontCount(context, all)
    }

    /** The sign that a widget has the keyboard's keys or the microphone now, with the button that ends it. */
    private var onSignButton: () -> Unit = {}
    private val signLabel = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTextColor(android.graphics.Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
    }
    private val signButton = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        gravity = Gravity.CENTER
        setPadding(dp(14), 0, dp(14), 0)
        background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(android.graphics.Color.WHITE) }
        setOnClickListener { onSignButton() }
    }
    private val signRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), 0, dp(8), 0)
        addView(signLabel, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(signButton, LayoutParams(LayoutParams.WRAP_CONTENT, dp(32)))
        visibility = GONE
    }

    /** A line the keyboard says to the person, gone by itself after a few seconds: a button widget's note, a refusal. */
    private val noteRow = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(android.graphics.Color.WHITE)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        setBackgroundColor(0xFF37474F.toInt())
        maxLines = 2
        ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
        minHeight = dp(40)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        visibility = GONE
    }
    private val hideNote = Runnable { noteRow.visibility = GONE; updateVisibility() }

    fun showNote(text: String) {
        noteRow.text = text
        noteRow.visibility = VISIBLE
        removeCallbacks(hideNote)
        postDelayed(hideNote, NOTE_MS)
        updateVisibility()
    }

    /** Above a widget the frog just made or changed: what it is, and the buttons to keep it, redo it or drop it. */
    private val previewLabel = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        setTypeface(typeface, android.graphics.Typeface.BOLD)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(12), 0, dp(12), 0)
    }
    private val previewButtons = LinearLayout(context).apply { orientation = HORIZONTAL; setPadding(dp(4), 0, dp(4), dp(4)) }
    private val previewBox = LinearLayout(context).apply {
        orientation = VERTICAL
        addView(previewLabel, LayoutParams(LayoutParams.MATCH_PARENT, dp(32)))
        addView(previewButtons, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))
        visibility = GONE
    }

    init {
        orientation = VERTICAL
        visibility = GONE
        addView(menuBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) // refreshMenu sets the rows' height
        addView(signRow, LayoutParams(LayoutParams.MATCH_PARENT, dp(40)))
        addView(noteRow, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(previewBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        menuBox.visibility = GONE
    }

    /**
     * Shows [label] and a row of [buttons] (words, a colour or null for a plain key, what a tap does) above the
     * widget; a null label takes the bar away.
     */
    val isPreviewShown get() = previewBox.visibility == VISIBLE

    fun showPreview(label: String?, buttons: List<Triple<String, Int?, () -> Unit>> = emptyList()) {
        previewButtons.removeAllViews()
        if (label != null) {
            val colors = Settings.getValues().mColors
            previewLabel.text = label
            previewLabel.setTextColor(colors.get(ColorType.KEY_TEXT))
            for ((words, color, onTap) in buttons) previewButtons.addView(TextView(context).apply {
                text = words
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                setTypeface(typeface, android.graphics.Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(if (color != null) android.graphics.Color.WHITE else colors.get(ColorType.KEY_TEXT))
                background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(color ?: colors.get(ColorType.KEY_BACKGROUND)) }
                setOnClickListener { onTap() }
            }, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginStart = dp(4); marginEnd = dp(4) })
        }
        previewBox.visibility = if (label == null) GONE else VISIBLE
        updateVisibility()
    }

    /**
     * The list of widgets changed (the frog made or changed one, the person pinned one): an open menu shows it
     * at once, scrolled to [reveal] if that chip went out of sight.
     */
    fun updateWidgets(all: List<KeyboardWidget>, reveal: KeyboardWidget? = null) {
        take(all)
        asking = null
        if (isMenuShown) refreshMenu(reveal)
    }

    /** Shows the sign [text] on [color] with one [button]; a null text takes the sign away. */
    fun showSign(text: String?, button: String = "", color: Int = GREEN, onButton: () -> Unit = {}) {
        signLabel.text = text.orEmpty()
        signButton.text = button
        signButton.setTextColor(color)
        signRow.setBackgroundColor(color)
        onSignButton = onButton
        signRow.visibility = if (text == null) GONE else VISIBLE
        updateVisibility()
    }

    /** The widget whose chip was held: what can be done with it stands beside it; any other tap forgets it. */
    private var asking: KeyboardWidget? = null
    /** The held widget whose "send to the showcase" waits for a yes beside it. */
    private var askingSend: KeyboardWidget? = null

    /** The question about what a widget asks for; while it is up it stands in the menu's place. */
    private var card: WidgetPermissionCard? = null
    private var menuBeforeCard = false

    /**
     * Asks the person about [permissions] of [widget]. [onDone] gets every row's answer, or null when they backed
     * out; using the strip for anything else meanwhile takes the card away without an answer.
     */
    fun askPermissions(widget: KeyboardWidget, permissions: List<WidgetPermission>, initial: Map<WidgetPermission, Boolean>,
                       granted: Set<WidgetPermission>, onDone: (Map<WidgetPermission, Boolean>?) -> Unit) {
        removeCard()
        asking = null
        menuBeforeCard = isMenuShown
        menuBox.visibility = GONE
        card = WidgetPermissionCard(context, widget, permissions, initial, granted) { answers ->
            val menuWasShown = menuBeforeCard
            removeCard()
            if (menuWasShown) { menuBox.visibility = VISIBLE; refreshMenu() }
            updateVisibility()
            onDone(answers)
        }.also { addView(it, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)) }
        updateVisibility()
    }

    private fun removeCard() {
        card?.let { removeView(it) }
        card = null
    }

    fun toggleMenu(all: List<KeyboardWidget>, keepOpen: Boolean = false) {
        take(all)
        asking = null
        removeCard()
        val opens = menuBox.visibility != VISIBLE
        menuBox.visibility = if (keepOpen || opens) VISIBLE else GONE
        // the menu opens at its start, where the pinned widgets are, wherever it was scrolled to last time
        if (opens) { menu.scrollTo(0, 0); menu2.scrollTo(0, 0) }
        refreshMenu()
        updateVisibility()
    }

    /** Back from the file picker: the keyboard window shows again, and a new widget may be waiting. */
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) WidgetHost.onShown() else WidgetHost.onHidden()
        if (visibility == VISIBLE && isMenuShown) {
            take(WidgetHost.widgets())
            refreshMenu()
        }
    }

    private val isMenuShown get() = menuBox.visibility == VISIBLE

    /** What each chip in the menu does, in order; the hold picker uses it to act on the chip under the finger. */
    private val chipActions = mutableListOf<Pair<android.view.View, () -> Unit>>()

    /** the widget of each chip in the menu, and the line after the pinned ones: what a drag moves a chip past */
    private val chipWidgets = mutableMapOf<android.view.View, KeyboardWidget>()
    private var line: android.view.View? = null
    /** the new app button whose question («Разрешить» / «Нет») is shown */
    private var askingOffer: String? = null
    /** the app button just allowed: brought into sight, it is shorter than the question it replaces */
    private var revealOffer: String? = null

    /**
     * Draws the menu again from [widgets], which come in the menu's order; [reveal] is scrolled into sight.
     * One row: the pinned widgets, a line, the rest, then "add" and "larger". The large menu has two rows of
     * bigger chips: the pinned and the recent above, the rest below. While "+" is held it is always one row.
     */
    fun refreshMenu(reveal: KeyboardWidget? = null) {
        menuRow.removeAllViews()
        menuRow2.removeAllViews()
        chipActions.clear()
        chipWidgets.clear()
        val colors = Settings.getValues().mColors
        val large = WidgetShelf.large(context)
        val twoRows = large && !holding
        menu2.visibility = if (twoRows) VISIBLE else GONE
        val rowHeight = dp(if (large) 60 else 48)
        menu.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, rowHeight)
        menu2.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, rowHeight)
        fun chip(row: LinearLayout, label: String, highlighted: Boolean, warning: Boolean = false) = TextView(context).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (large) 22f else 18f) // large on purpose: easy to read and to hit
            maxLines = 1
            // an open widget is frog green, a pending delete red: both with white text, readable in any theme
            setTextColor(if (warning || highlighted) android.graphics.Color.WHITE else colors.get(ColorType.KEY_TEXT))
            background = GradientDrawable().apply {
                cornerRadius = dp(if (large) 26 else 20).toFloat()
                setColor(when { warning -> RED; highlighted -> GREEN; else -> colors.get(ColorType.KEY_BACKGROUND) })
            }
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            row.addView(this, LayoutParams(LayoutParams.WRAP_CONTENT, dp(if (large) 52 else 40)).apply { marginStart = dp(8) })
        }
        // the pinned ones come first in the list; a line after the last of them shows where the person's own order ends
        val pinned = WidgetShelf.pinned(context).toSet()
        val pinnedCount = widgets.takeWhile { it.id in pinned }.size
        val above = if (twoRows) WidgetShelf.rows(widgets.map { it.id }, front).first.size else widgets.size
        // always in the row, so a drag can show it without the row being built again under the finger
        val divider = divider(colors.get(ColorType.KEY_TEXT)).apply { visibility = if (pinnedCount > 0) VISIBLE else GONE }
        line = divider
        var show: android.view.View? = null
        var held: android.view.View? = null // the chip whose actions are shown
        widgets.forEachIndexed { index, widget ->
            if (index == pinnedCount) menuRow.addView(divider)
            val row = if (index < above) menuRow else menuRow2
            val chip = chip(row, "${widget.icon}  ${widget.title}", WidgetHost.isOpen(widget)).apply {
                contentDescription = widget.title
                chipActions += this to { WidgetHost.toggle(widget) }
                setOnClickListener {
                    if (asking != null) { asking = null; refreshMenu(); return@setOnClickListener }
                    WidgetHost.toggle(widget)
                }
                // holding a chip lifts it to be dragged; let go without moving and what can be done with it shows
                setOnLongClickListener {
                    if (twoRows || asking != null) { asking = widget; refreshMenu() } else startDrag(this, widget)
                    true
                }
            }
            chipWidgets[chip] = widget
            if (widget == reveal) show = chip
            // What can be done with the held widget goes BESIDE it, never in its place: a second tap where the
            // finger already is must not delete anything. It used to replace the chip, and a slow tap followed by a tap removed it.
            if (widget == asking) {
                held = chip
                chip(row, if (widget.id in pinned) "📌  Открепить" else "📌  Закрепить", highlighted = false).setOnClickListener {
                    asking = null
                    WidgetHost.togglePin(widget)
                }
                // the person's own file can be sent to someone; the app's own two come with the app anyway
                if (widget.isUser) chip(row, "📤  Поделиться", highlighted = false).setOnClickListener {
                    asking = null
                    refreshMenu()
                    WidgetHost.share(widget)
                }
                // a widget the frog made here may go to the showcase; the question stands beside it, the yes is a second tap
                if (WidgetHost.canSendToShowcase(widget)) {
                    if (askingSend == widget) {
                        chip(row, WidgetHost.showcaseQuestion(widget), highlighted = false)
                        chip(row, "✅  Отправить", highlighted = true).setOnClickListener {
                            asking = null
                            askingSend = null
                            refreshMenu()
                            WidgetHost.sendToShowcase(widget)
                        }
                        chip(row, "✖  Не надо", highlighted = false).setOnClickListener { askingSend = null; refreshMenu() }
                    } else chip(row, "📮  В витрину", highlighted = false).setOnClickListener { askingSend = widget; refreshMenu() }
                }
                if (WidgetHost.canAutoOpen(widget)) {
                    val tied = WidgetHost.autoOpensHere(widget)
                    chip(row, WidgetRules.autoOpenLabel(tied, WidgetHost.hereName()), highlighted = false).setOnClickListener {
                        asking = null
                        WidgetHost.setAutoOpenHere(widget, !tied)
                    }
                }
                if (WidgetAccess.asked(widget).isNotEmpty()) {
                    chip(row, "⚙\uFE0F  Разрешения", highlighted = false).setOnClickListener {
                        asking = null
                        WidgetHost.editPermissions(widget)
                    }
                }
                // only a person's own widget can be removed; the built-in ones stay
                if (widget.isUser) chip(row, "🗑  Удалить", highlighted = false, warning = true).setOnClickListener {
                    asking = null
                    WidgetHost.delete(widget)
                }
                show = chip(row, "Готово", highlighted = false).apply { setOnClickListener { asking = null; refreshMenu() } }
            }
        }
        if (divider.parent == null) menuRow.addView(divider) // every widget is pinned: the line closes the row
        val last = if (twoRows) menuRow2 else menuRow
        // buttons other apps offer: allowed ones open the app, a new one asks first
        AppOffers.shown(context).forEach { (offer, new) ->
            if (!new) chip(last, "📲  ${offer.label}", highlighted = false).also { c ->
                val open = { asking = null; askingOffer = null; WidgetPick.start(WidgetPick.Kind.APP, offer) }
                c.setOnClickListener { open() }
                chipActions += c to open
                if (offer.key == revealOffer) { show = c; revealOffer = null }
            } else {
                val c = chip(last, "🔔  ${offer.appName}: ${offer.label}", highlighted = false)
                c.setOnClickListener { askingOffer = if (askingOffer == offer.key) null else offer.key; refreshMenu() }
                if (askingOffer == offer.key) {
                    chip(last, "✅  Разрешить", highlighted = false).setOnClickListener {
                        askingOffer = null
                        AppOffers.allow(context, offer.key)
                        revealOffer = offer.key
                        refreshMenu()
                    }
                    show = chip(last, "✖  Нет", highlighted = false).apply { setOnClickListener {
                        askingOffer = null
                        AppOffers.refuse(context, offer.key)
                        refreshMenu()
                    } }
                }
            }
        }
        chip(last, "＋  Добавить", highlighted = false).also { c ->
            val add = { asking = null; WidgetHost.addFromFile() }
            c.setOnClickListener { add() }
            chipActions += c to add
        }
        // the picture is picked first; the next "сделай виджет" to the frog takes it along
        chip(last, if (WidgetFrogPicture.isWaiting(context)) "🖼  Картинка у жабки" else "🖼  Виджет по картинке", highlighted = false).also { c ->
            val pick = { asking = null; WidgetPick.start(WidgetPick.Kind.PICTURE) }
            c.setOnClickListener { pick() }
            chipActions += c to pick
        }
        // the showcase: widgets other people sent, each approved before it stands there
        if (Showcase.base() != null) chip(last, "🛍  Витрина", highlighted = false).also { c ->
            val open = { asking = null; WidgetHost.openShowcase() }
            c.setOnClickListener { open() }
            chipActions += c to open
        }
        chip(last, if (large) "🔠  Мельче" else "🔠  Крупнее", highlighted = false).setOnClickListener {
            asking = null
            WidgetHost.setLargeMenu(!large)
        }
        // what was asked for may lie past the screen's edge: bring it into sight
        show?.let { v ->
            val scroller = if (v.parent === menuRow2) menu2 else menu
            val start = held
            scroller.post {
                val to = WidgetShelf.scrollFor(v.left, v.right, start?.left, scroller.width, scroller.scrollX, dp(8)) ?: return@post
                scroller.smoothScrollTo(to, 0)
            }
        }
    }

    /** The line between the pinned widgets and the rest. */
    private fun divider(color: Int) = android.view.View(context).apply {
        setBackgroundColor(color)
        alpha = 0.45f
        layoutParams = LayoutParams(dp(3), dp(28)).apply { marginStart = dp(8) }
    }

    // ---- dragging a chip: left of the line it is pinned, in the place it was left; right of the line it is not ----

    private var dragged: android.view.View? = null
    private var dragMoved = false
    private var dragX = 0f
    private val dragScroll = object : Runnable {
        override fun run() {
            if (dragged == null) return
            val edge = menu.width * 0.15f
            val step = when { dragX < edge -> -dp(10); dragX > menu.width - edge -> dp(10); else -> 0 }
            if (step != 0) { menu.scrollBy(step, 0); dragTo(dragX) }
            postDelayed(this, 16)
        }
    }

    private fun startDrag(chip: android.view.View, widget: KeyboardWidget) {
        dragged = chip
        dragMoved = false
        dragX = chip.left + chip.width / 2f - menu.scrollX
        line?.visibility = VISIBLE
        chip.scaleX = 1.12f; chip.scaleY = 1.12f; chip.alpha = 0.85f
        chip.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        post(dragScroll)
    }

    /** The finger is at [x] of the menu: the chip changes places with a neighbour once the finger is past its middle. */
    private fun dragTo(x: Float) {
        val chip = dragged ?: return
        dragX = x
        if (menuRow.isLayoutRequested) return // the row is still settling from the last change of places
        val at = menuRow.indexOfChild(chip)
        val inRow = x + menu.scrollX
        fun movable(v: android.view.View?) = v != null && (v === line || v in chipWidgets)
        fun middle(v: android.view.View) = (v.left + v.right) / 2f
        val after = menuRow.getChildAt(at + 1)
        val before = menuRow.getChildAt(at - 1)
        val to = when {
            movable(after) && inRow > middle(after) -> at + 1
            movable(before) && inRow < middle(before) -> at - 1
            else -> return
        }
        menuRow.removeView(chip)
        menuRow.addView(chip, to)
        dragMoved = true
        chip.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun endDrag() {
        val chip = dragged ?: return
        dragged = null
        removeCallbacks(dragScroll)
        chip.scaleX = 1f; chip.scaleY = 1f; chip.alpha = 1f
        val widget = chipWidgets[chip] ?: return refreshMenu()
        if (!dragMoved) { asking = widget; refreshMenu(); return }
        val row = (0 until menuRow.childCount).map { menuRow.getChildAt(it) }.filter { it === line || it in chipWidgets }.map { chipWidgets[it]?.id }
        val now = WidgetShelf.pinnedFrom(row)
        // right of the line the order is the keyboard's: a chip left there goes back to its place, and the person is told why
        if (widget.id !in now && now == WidgetShelf.pinned(context).filter { id -> widgets.any { it.id == id } })
            WidgetHost.say("Чтобы закрепить, перетащи левее черты")
        WidgetHost.setPinned(now, reveal = widget)
    }

    /**
     * The menu's scroller. Once a chip is held it takes the rest of the gesture for the drag: the chip itself is
     * moved between places in the row, and a view taken out of its parent would lose the touch.
     */
    private inner class MenuScroll(context: Context) : HorizontalScrollView(context) {
        override fun onInterceptTouchEvent(event: android.view.MotionEvent): Boolean {
            if (dragged == null) return super.onInterceptTouchEvent(event)
            if (event.actionMasked == android.view.MotionEvent.ACTION_UP || event.actionMasked == android.view.MotionEvent.ACTION_CANCEL) endDrag()
            return true
        }

        @Suppress("ClickableViewAccessibility")
        override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
            if (dragged == null) return super.onTouchEvent(event)
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_MOVE -> dragTo(event.x)
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> endDrag()
            }
            return true
        }
    }

    // ---- hold "+": the row appears, the finger slides along it, letting go opens the chip under the finger ----

    private var holding = false
    private var holdStartX = 0f
    private var holdMoved = false
    private var holdX = 0f
    private var picked: android.view.View? = null
    private val edgeScroll = object : Runnable {
        override fun run() {
            if (!holding) return
            val width = resources.displayMetrics.widthPixels
            val edge = width * 0.15f
            val step = when { holdX < edge -> -dp(14); holdX > width - edge -> dp(14); else -> 0 }
            if (step != 0) { menu.scrollBy(step, 0); pickAt(holdX) }
            postDelayed(this, 16)
        }
    }

    fun startHold(all: List<KeyboardWidget>, rawX: Float) {
        holding = true // before the row is drawn: while "+" is held the menu is one row, whatever its size
        toggleMenu(all, keepOpen = true)
        holdStartX = rawX
        holdX = rawX
        holdMoved = false
        picked = null
        post(edgeScroll)
    }

    fun holdMove(rawX: Float) {
        if (!holding) return
        holdX = rawX
        // a still finger picks nothing: letting go right away must not open whatever happens to lie under it
        if (!holdMoved && kotlin.math.abs(rawX - holdStartX) < dp(24)) return
        holdMoved = true
        pickAt(rawX)
    }

    /** Opens the chip under the finger, if any, and always takes the row away. */
    fun endHold() {
        if (!holding) return
        holding = false
        removeCallbacks(edgeScroll)
        val action = chipActions.firstOrNull { it.first == picked }?.second
        picked = null
        menuBox.visibility = GONE
        updateVisibility()
        action?.invoke()
    }

    /** Only across matters: the finger stays on the toolbar, above the row, while it slides. */
    private fun pickAt(rawX: Float) {
        val location = IntArray(2)
        // the chip under the finger, or the nearest one: at the screen's edge the finger is past the last chip
        val under = chipActions.map { it.first }.minByOrNull { chip ->
            chip.getLocationOnScreen(location)
            when {
                rawX < location[0] -> location[0] - rawX
                rawX >= location[0] + chip.width -> rawX - (location[0] + chip.width)
                else -> 0f
            }
        }
        if (under === picked) return
        picked?.let { it.scaleX = 1f; it.scaleY = 1f; it.alpha = 1f }
        picked = under
        under?.let {
            it.scaleX = 1.12f; it.scaleY = 1.12f
            it.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    fun showWidget(widget: KeyboardWidget) {
        removeCard()
        hideWidget()
        web = WidgetHost.createWebView(this, widget).also { addView(it, LayoutParams(LayoutParams.MATCH_PARENT, dp(52 * widget.rows))) }
        updateVisibility()
    }

    fun hideWidget() {
        web?.let { removeView(it); it.destroy() }
        web = null
        updateVisibility()
    }

    private fun updateVisibility() {
        visibility = if (menuBox.visibility == VISIBLE || noteRow.visibility == VISIBLE || web != null || signRow.visibility == VISIBLE || card != null ||
            previewBox.visibility == VISIBLE) VISIBLE else GONE
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        const val GREEN = 0xFF2E7D32.toInt()
        const val RED = 0xFFC62828.toInt()
        private const val NOTE_MS = 3500L
    }
}
