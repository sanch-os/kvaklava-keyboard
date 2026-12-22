/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */
package helium314.keyboard.latin.suggestions

import helium314.keyboard.latin.utils.ResourceUtils
import android.graphics.drawable.InsetDrawable
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.SharedPreferences.OnSharedPreferenceChangeListener
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.View.OnLongClickListener
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.view.doOnNextLayout
import androidx.core.view.isVisible
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.R
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.SuggestedWords.SuggestedWordInfo
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.common.Colors
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.DebugSettings
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.ToolbarMode
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.createToolbarKey
import helium314.keyboard.latin.utils.dpToPx
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.removeFirst
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.latin.utils.setToolbarButtonsActivatedStateOnPrefChange
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.min
import androidx.core.view.isGone
import helium314.keyboard.latin.utils.onClickToolbarKey
import helium314.keyboard.latin.utils.getCodeForToolbarKey
import helium314.keyboard.latin.utils.onLongClickToolbarKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@SuppressLint("InflateParams")
class SuggestionStripView(context: Context, attrs: AttributeSet?, defStyle: Int) :
    RelativeLayout(context, attrs, defStyle), View.OnClickListener, OnLongClickListener, OnSharedPreferenceChangeListener {

    /** Construct a [SuggestionStripView] for showing suggestions to be picked by the user. */
    constructor(context: Context, attrs: AttributeSet?) : this(context, attrs, R.attr.suggestionStripViewStyle)

    interface Listener {
        fun pickSuggestionManually(word: SuggestedWordInfo?)
        fun onCodeInput(primaryCode: Int, x: Int, y: Int, isKeyRepeat: Boolean)
        fun removeSuggestion(word: String?)
        fun removeExternalSuggestions()
        fun onSwipeDownOnToolbar()
    }

    private val moreSuggestionsContainer: View
    private val wordViews = ArrayList<TextView>()
    private val debugInfoViews = ArrayList<TextView>()
    private val dividerViews = ArrayList<View>()

    init {
        val inflater = LayoutInflater.from(context)
        inflater.inflate(R.layout.suggestions_strip, this)
        moreSuggestionsContainer = inflater.inflate(R.layout.more_suggestions, null)

        val colors = Settings.getValues().mColors
        colors.setBackground(this, ColorType.STRIP_BACKGROUND)
        repeat(SuggestedWords.MAX_SUGGESTIONS) {
            val word = TextView(context, null, R.attr.suggestionWordStyle)
            word.contentDescription = resources.getString(R.string.spoken_empty_suggestion)
            word.setOnClickListener(this)
            word.setOnLongClickListener(this)
            colors.setBackground(word, ColorType.STRIP_BACKGROUND)
            wordViews.add(word)
            val divider = inflater.inflate(R.layout.suggestion_divider, null)
            // AI-Klava: the words lie on the strip's plate, so the lines between them only showed on an empty strip
            divider.visibility = View.INVISIBLE
            dividerViews.add(divider)
            val info = TextView(context, null, R.attr.suggestionWordStyle)
            info.setTextColor(colors.get(ColorType.KEY_TEXT))
            info.setTextSize(TypedValue.COMPLEX_UNIT_DIP, DEBUG_INFO_TEXT_SIZE_IN_DIP)
            debugInfoViews.add(info)
        }

        DEBUG_SUGGESTIONS = context.prefs().getBoolean(DebugSettings.PREF_SHOW_SUGGESTION_INFOS, Defaults.PREF_SHOW_SUGGESTION_INFOS)
    }

    // toolbar views, drawables and setup
    private val toolbar: ViewGroup = findViewById(R.id.toolbar)
    private val toolbarContainer: View = findViewById(R.id.toolbar_container)
    private val pinnedKeys: ViewGroup = findViewById(R.id.pinned_keys)
    private val suggestionsStrip: ViewGroup = findViewById(R.id.suggestions_strip)
    private val toolbarExpandKey = findViewById<ImageButton>(R.id.suggestions_strip_toolbar_key)
    private val incognitoIcon = KeyboardIconsSet.instance.getNewDrawable(ToolbarKey.INCOGNITO.name, context)
    private val toolbarArrowIcon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_TOOLBAR_KEY, context)
    private val defaultToolbarBackground: Drawable = toolbarExpandKey.background
    private val enabledToolKeyBackground = GradientDrawable()
    private var direction = 1 // 1 if LTR, -1 if RTL

    private val toolbarKeyLayoutParams = LinearLayout.LayoutParams(
        resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_edge_key_width),
        LinearLayout.LayoutParams.MATCH_PARENT
    )

    init {
        val colors = Settings.getValues().mColors

        // expand key
        // weird way of setting size (default is config_suggestions_strip_edge_key_width)
        // but better not change it or people will complain
        val toolbarHeight = min(toolbarExpandKey.layoutParams.height, resources.getDimension(R.dimen.config_suggestions_strip_height).toInt())
        toolbarExpandKey.layoutParams.height = toolbarHeight
        toolbarExpandKey.layoutParams.width = toolbarHeight // we want it square
        colors.setBackground(toolbarExpandKey, ColorType.STRIP_BACKGROUND) // necessary because background is re-used for defaultToolbarBackground
        colors.setColor(toolbarExpandKey, ColorType.TOOL_BAR_EXPAND_KEY)
        colors.setColor(toolbarExpandKey.background, ColorType.TOOL_BAR_EXPAND_KEY_BACKGROUND)

        // background indicator for pinned keys
        val color = colors.get(ColorType.TOOL_BAR_KEY_ENABLED_BACKGROUND) or -0x1000000 // ignore alpha (in Java this is more readable 0xFF000000)
        enabledToolKeyBackground.colors = intArrayOf(color, Color.TRANSPARENT)
        enabledToolKeyBackground.gradientType = GradientDrawable.RADIAL_GRADIENT
        enabledToolKeyBackground.gradientRadius = resources.getDimensionPixelSize(R.dimen.config_suggestions_strip_height) / 2.1f

        val mToolbarMode = if (isGone) ToolbarMode.HIDDEN else Settings.getValues().mToolbarMode
        if (mToolbarMode == ToolbarMode.TOOLBAR_KEYS) {
            setToolbarVisibility(true)
        }

        // toolbar keys setup (no need to hide them any more when locked, because then suggestion strip is gone anyway
        for (key in getEnabledToolbarKeys(context.prefs())) {
            val button = createToolbarKey(context, key)
            button.layoutParams = toolbarKeyLayoutParams
            setupKey(button, colors)
            toolbar.addView(button)
        }
        for (pinnedKey in getPinnedToolbarKeys(context.prefs())) {
            if (pinnedKey == ToolbarKey.AI && helium314.keyboard.ai.KvaBuild.available) pinnedKeys.addView(aiCounter(colors)) // KvaKlava
            val button = createToolbarKey(context, pinnedKey)
            button.layoutParams = toolbarKeyLayoutParams
            setupKey(button, colors)
            pinnedKeys.addView(button)
            val pinnedKeyInToolbar = toolbar.findViewWithTag<View>(pinnedKey)
            if (pinnedKeyInToolbar != null && Settings.getValues().mQuickPinToolbarKeys)
                pinnedKeyInToolbar.background = enabledToolKeyBackground
        }
        toolbarContainer.doOnNextLayout {
            // set min with of the toolbar so the weight of the toolbar keys actually does something
            // todo: results in requestLayout() improperly called by android.widget.LinearLayout during layout: running second layout pass
            toolbar.minimumWidth = toolbarContainer.width
        }

        updateKeys()
        kvaLook(colors)
    }

    private lateinit var listener: Listener
    private var suggestedWords = SuggestedWords.getEmptyInstance()
    private var startIndexOfMoreSuggestions = 0
    private var isExternalSuggestionVisible = false // Required to disable the more suggestions if other suggestions are visible
    private val layoutHelper = SuggestionStripLayoutHelper(context, attrs, defStyle, wordViews, dividerViews, debugInfoViews)
    private val moreSuggestionsView = moreSuggestionsContainer.findViewById<MoreSuggestionsView>(R.id.more_suggestions_view).apply {
        val slidingListener = object : SimpleOnGestureListener() {
            override fun onScroll(down: MotionEvent?, me: MotionEvent, deltaX: Float, deltaY: Float): Boolean {
                if (down == null) return false
                val dy = me.y - down.y
                val dx = me.x - down.x

                if (Settings.getValues().mToolbarSwipeDownToHide && dy > 50.dpToPx(resources) && abs(dy) > abs(dx)) {
                    listener.onSwipeDownOnToolbar()
                    return true
                }

                return if (!isExternalSuggestionVisible && toolbarContainer.visibility != VISIBLE && deltaY > 0 && dy < (-10).dpToPx(resources)) showMoreSuggestions()
                else false
            }
        }
        gestureDetector = GestureDetector(context, slidingListener)
    }

    // public stuff

    val isShowingMoreSuggestionPanel get() = moreSuggestionsView.isShowingInParent

    /** A connection back to the input method. */
    fun setListener(newListener: Listener, inputView: View) {
        listener = newListener
        moreSuggestionsView.listener = newListener
        moreSuggestionsView.mainKeyboardView = inputView.findViewById(R.id.keyboard_view)
    }

    fun setRtl(isRtlLanguage: Boolean) {
        val newLayoutDirection: Int
        if (!Settings.getValues().mVarToolbarDirection)
            newLayoutDirection = LAYOUT_DIRECTION_LOCALE
        else {
            newLayoutDirection = if (isRtlLanguage) LAYOUT_DIRECTION_RTL else LAYOUT_DIRECTION_LTR
            direction = if (isRtlLanguage) -1 else 1
            toolbarExpandKey.scaleX = (if (toolbarContainer.visibility != VISIBLE) 1f else -1f) * direction
        }
        layoutDirection = newLayoutDirection
        suggestionsStrip.layoutDirection = newLayoutDirection
    }

    /** KvaKlava widgets: a button widget as the top bar shows it: its emoji, pale while its page is still at work. */
    class WidgetButton(val icon: String, val title: String, val busy: Boolean, val onPress: () -> Unit)

    /**
     * KvaKlava widgets: the button widgets stand before the pinned keys. A tap presses the widget and nothing opens.
     * Called by WidgetHost whenever the set changes; an empty list takes them all away.
     */
    fun setWidgetButtons(buttons: List<WidgetButton>) {
        for (i in pinnedKeys.childCount - 1 downTo 0) if (pinnedKeys.getChildAt(i).tag == WIDGET_BUTTON_TAG) pinnedKeys.removeViewAt(i)
        buttons.forEachIndexed { index, button ->
            pinnedKeys.addView(TextView(context).apply {
                tag = WIDGET_BUTTON_TAG
                text = button.icon
                contentDescription = button.title
                gravity = android.view.Gravity.CENTER
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 22f)
                setTextColor(Color.BLACK) // an emoji keeps its own colours; this only keeps a plain sign visible
                alpha = if (button.busy) 0.4f else 1f
                layoutParams = LinearLayout.LayoutParams(toolbarKeyLayoutParams.width, LinearLayout.LayoutParams.MATCH_PARENT)
                setOnClickListener {
                    AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
                    button.onPress()
                }
            }, index)
        }
    }

    fun setToolbarVisibility(toolbarVisible: Boolean) {
        pinnedKeys.isVisible = !toolbarVisible
        suggestionsStrip.isVisible = !toolbarVisible
        toolbarContainer.isVisible = toolbarVisible

        if (DEBUG_SUGGESTIONS) {
            for (view in debugInfoViews) {
                view.visibility = suggestionsStrip.visibility
            }
        }

        toolbarExpandKey.scaleX = (if (toolbarVisible) -1f else 1f) * direction
    }

    fun setSuggestions(suggestions: SuggestedWords, isRtlLanguage: Boolean) {
        clear()
        setRtl(isRtlLanguage)
        suggestedWords = suggestions
        startIndexOfMoreSuggestions = layoutHelper.layoutAndReturnStartIndexOfMoreSuggestions(
            context, suggestedWords, suggestionsStrip, this
        )
        isExternalSuggestionVisible = false
        updateKeys()
        // KvaKlava 0.4: an empty list comes often while the field settles; the hint stays through it, words end it
        hintView?.let { if (suggestions.isEmpty) putHint(it) else hintView = null }
    }

    fun setExternalSuggestionView(view: View?, addCloseButton: Boolean) {
        clear()
        isExternalSuggestionVisible = true

        if (addCloseButton) {
            val wrapper = LinearLayout(context)
            suggestionsStrip.doOnNextLayout {
                wrapper.layoutParams = LinearLayout.LayoutParams(suggestionsStrip.width - 30.dpToPx(resources), LayoutParams.MATCH_PARENT)
            }
            wrapper.addView(view)
            suggestionsStrip.addView(wrapper)

            val closeButton = createToolbarKey(context, ToolbarKey.CLOSE_HISTORY)
            closeButton.layoutParams = toolbarKeyLayoutParams
            setupKey(closeButton, Settings.getValues().mColors)
            closeButton.setOnClickListener {
                listener.removeExternalSuggestions()
            }
            suggestionsStrip.addView(closeButton)
        } else {
            suggestionsStrip.addView(view)
        }

        if (Settings.getValues().mAutoHideToolbar) setToolbarVisibility(false)
    }

    fun setMoreSuggestionsHeight(remainingHeight: Int) {
        layoutHelper.setMoreSuggestionsHeight(remainingHeight)
    }

    fun dismissMoreSuggestionsPanel() {
        moreSuggestionsView.dismissPopupKeysPanel()
    }

    // overrides: necessarily public, but not used from outside

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        setToolbarButtonsActivatedStateOnPrefChange(pinnedKeys, key)
        setToolbarButtonsActivatedStateOnPrefChange(toolbar, key)
        if (key == Settings.PREF_ALWAYS_INCOGNITO_MODE)
            GlobalScope.launch { delay(10); withContext(Dispatchers.Main) { updateKeys() } }
    }

    override fun onVisibilityChanged(view: View, visibility: Int) {
        super.onVisibilityChanged(view, visibility)
        // workaround for a bug with inline suggestions views that just keep showing up otherwise, https://github.com/HeliBorg/HeliBoard/pull/386
        if (view === this)
            suggestionsStrip.visibility = visibility
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        dismissMoreSuggestionsPanel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        // Called by the framework when the size is known. Show the important notice if applicable.
        // This may be overridden by showing suggestions later, if applicable.
    }

    override fun dispatchPopulateAccessibilityEvent(event: AccessibilityEvent): Boolean {
        // Don't populate accessibility event with suggested words and voice key.
        return true
    }

    override fun onInterceptTouchEvent(motionEvent: MotionEvent): Boolean {
        // Detecting sliding up finger to show MoreSuggestionsView.
        return moreSuggestionsView.shouldInterceptTouchEvent(motionEvent)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(motionEvent: MotionEvent): Boolean {
        moreSuggestionsView.touchEvent(motionEvent)
        return true
    }

    override fun onClick(view: View) {
        val tag = view.tag
        if (tag == ToolbarKey.AI && helium314.keyboard.ai.AiPrefs.frogSpot(context) == helium314.keyboard.ai.FrogSpot.FROG)
            hintLearned(helium314.keyboard.ai.KeyHint.TAP) // KvaKlava: the first hint is done with
        if (tag == ToolbarKey.AI && spotTap(view)) return // KvaKlava: the key may be the settings or the plus now
        if (tag == ToolbarKey.AI && dictationTap(view)) return // KvaKlava
        if (tag is ToolbarKey) {
            onClickToolbarKey(view) { listener.onCodeInput(it, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false) }
            return
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        if (view === toolbarExpandKey) {
            setToolbarVisibility(toolbarContainer.visibility != VISIBLE)
        }

        // tag for word views is set in SuggestionStripLayoutHelper (setupWordViewsTextAndColor, layoutPunctuationSuggestions)
        if (tag is Int) {
            if (tag >= suggestedWords.size()) {
                return
            }
            val wordInfo = suggestedWords.getInfo(tag)
            listener.pickSuggestionManually(wordInfo)
        }
    }

    override fun onLongClick(view: View): Boolean {
        if (view.tag is ToolbarKey) {
            onLongClickToolbarKey(view)
            return true
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
        return if (view is TextView && wordViews.contains(view)) {
            onLongClickSuggestion(view)
        } else {
            showMoreSuggestions()
        }
    }

    // actually private stuff

    @SuppressLint("ClickableViewAccessibility") // the tap itself is still handled by the click listener
    private fun onLongClickToolbarKey(view: View) {
        var tag = view.tag as? ToolbarKey ?: return
        if (tag == ToolbarKey.AI) when (helium314.keyboard.ai.AiPrefs.frogSpot(context)) {
            helium314.keyboard.ai.FrogSpot.SETTINGS -> return // the settings key has nothing to hold
            helium314.keyboard.ai.FrogSpot.WIDGETS -> tag = ToolbarKey.WIDGETS // held like the plus itself
            helium314.keyboard.ai.FrogSpot.FROG -> Unit
        }
        if (tag == ToolbarKey.AI) { // AI-Klava: hold the frog to speak, let go to finish
            val ime = listener as? helium314.keyboard.latin.LatinIME ?: return
            AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
            val switcher = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance()
            // the dictation frog writes down on the phone; the others ask whoever they are, without the big screen
            val request = helium314.keyboard.ai.HoldDictation.action(ime) == helium314.keyboard.ai.HoldAction.REQUEST
            // what the run said last, and what to do with it once the finger is up
            var ended: helium314.keyboard.ai.HeldLook? = null
            var onEnd: ((helium314.keyboard.ai.HeldLook) -> Unit)? = null
            if (request) {
                val started = switcher.startAiHeld { look ->
                    if (look == helium314.keyboard.ai.HeldLook.HAPPY || look == helium314.keyboard.ai.HeldLook.FAILED) {
                        ended = look
                        onEnd?.invoke(look)
                    }
                }
                if (!started) return
            } else if (!helium314.keyboard.ai.HoldDictation.start(ime)) return
            view.isActivated = true
            // the held frog sings on a green glow: its mouth opens and shuts and the glow pulses for as long as the
            // recording runs. It never grows past its own size: the strip cuts off whatever sticks out of the key
            val skin = helium314.keyboard.ai.FrogSkin.of(context)
            val key = view as? ImageButton
            val oldBackground = view.background
            val glow = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(androidx.core.content.ContextCompat.getColor(context, R.color.ai_frog))
            }
            view.background = glow
            key?.setColorFilter(android.graphics.Color.WHITE) // a green frog would vanish on its own green glow
            var mouthOpen = false
            val sing = object : Runnable {
                override fun run() {
                    mouthOpen = !mouthOpen
                    key?.setImageResource(if (mouthOpen) skin.open else skin.closed)
                    view.postDelayed(this, 260)
                }
            }
            sing.run()
            val pulse = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520
                repeatMode = android.animation.ValueAnimator.REVERSE
                repeatCount = android.animation.ValueAnimator.INFINITE
                addUpdateListener {
                    val t = it.animatedValue as Float
                    glow.alpha = (150 + 105 * t).toInt()
                    view.scaleX = 1f - 0.12f * t
                    view.scaleY = 1f - 0.12f * t
                }
                if (helium314.keyboard.ai.animationsEnabled(context)) start() else glow.alpha = 220
            }
            view.setOnTouchListener { held, event ->
                if (event.action == MotionEvent.ACTION_UP || event.action == MotionEvent.ACTION_CANCEL) {
                    pulse.cancel()
                    held.removeCallbacks(sing)
                    held.background = oldBackground
                    key?.clearColorFilter()
                    held.animate().scaleX(1f).scaleY(1f).setDuration(helium314.keyboard.ai.Motion.SHORT).start()
                    // a face for a moment says how it went: pleased when the words were taken, closed when not
                    fun finish(look: helium314.keyboard.ai.HeldLook) {
                        held.animate().cancel()
                        held.alpha = 1f
                        key?.setImageResource(if (look == helium314.keyboard.ai.HeldLook.FAILED) skin.closed else skin.happy)
                        held.postDelayed({ hideFrogInPasswords() }, 700)
                    }
                    if (!request) {
                        helium314.keyboard.ai.HoldDictation.stop()
                        finish(helium314.keyboard.ai.HeldLook.HAPPY)
                    } else {
                        switcher.stopAiHeld()
                        val already = ended
                        if (already != null) finish(already)
                        else {
                            // the frog thinks: it breathes slowly until the answer is in the field
                            key?.setImageResource(skin.closed)
                            held.animate().alpha(0.45f).setDuration(600).withEndAction(object : Runnable {
                                override fun run() {
                                    if (ended != null) return
                                    held.animate().alpha(if (held.alpha < 0.7f) 1f else 0.45f).setDuration(600).withEndAction(this).start()
                                }
                            }).start()
                            onEnd = { look -> held.post { finish(look) } }
                        }
                    }
                    held.isActivated = false
                    held.setOnTouchListener(frogSwipes)
                }
                false
            }
            return
        }
        if (tag == ToolbarKey.WIDGETS) { // KvaKlava widgets: hold "+", slide to a widget, let go to open it
            AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
            val location = IntArray(2).also { view.getLocationOnScreen(it) }
            helium314.keyboard.widgets.WidgetHost.startHold(location[0] + view.width / 2f)
            view.setOnTouchListener { held, event ->
                when (event.action) {
                    MotionEvent.ACTION_MOVE -> helium314.keyboard.widgets.WidgetHost.holdMove(event.rawX)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        helium314.keyboard.widgets.WidgetHost.endHold()
                        // the frog key in its plus place keeps listening for the swipe that brings the frog back
                        held.setOnTouchListener(if (held.tag == ToolbarKey.AI) frogSwipes else null)
                    }
                }
                false
            }
            return
        }
        if (!Settings.getValues().mQuickPinToolbarKeys || view.parent === pinnedKeys) {
            onLongClickToolbarKey(view) { code, isRepeat -> listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, isRepeat) }
        } else if (view.parent === toolbar) {
            AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
            val pinnedKeyView = pinnedKeys.findViewWithTag<View>(tag)
            if (pinnedKeyView == null) {
                addKeyToPinnedKeys(tag)
                toolbar.findViewWithTag<View>(tag).background = enabledToolKeyBackground
                addPinnedKey(context.prefs(), tag)
            } else {
                removePinnedKey(context.prefs(), tag)
                toolbar.findViewWithTag<View>(tag).background = defaultToolbarBackground.constantState?.newDrawable(resources)
                pinnedKeys.removeView(pinnedKeyView)
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility") // no need for View#performClick, we only return false mostly anyway
    private fun onLongClickSuggestion(wordView: TextView): Boolean {
        var showIcon = true
        if (wordView.tag is Int) {
            val index = wordView.tag as Int
            val type = suggestedWords.getInfo(index).mSourceDict
            if (type == Dictionary.DICTIONARY_USER_TYPED || type == Dictionary.DICTIONARY_HARDCODED)
                showIcon = false
        }
        if (showIcon) {
            val icon = KeyboardIconsSet.instance.getNewDrawable(KeyboardIconsSet.NAME_BIN, context)!!
            Settings.getValues().mColors.setColor(icon, ColorType.REMOVE_SUGGESTION_ICON)
            val w = icon.intrinsicWidth
            val h = icon.intrinsicHeight
            wordView.setCompoundDrawablesWithIntrinsicBounds(icon, null, null, null)
            wordView.ellipsize = TextUtils.TruncateAt.END
            val downOk = AtomicBoolean(false)
            wordView.setOnTouchListener { _, motionEvent ->
                if (motionEvent.action == MotionEvent.ACTION_UP && downOk.get()) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        removeSuggestion(wordView)
                        wordView.cancelLongPress()
                        wordView.isPressed = false
                        return@setOnTouchListener true
                    }
                } else if (motionEvent.action == MotionEvent.ACTION_DOWN) {
                    val x = motionEvent.x
                    val y = motionEvent.y
                    if (0 < x && x < w && 0 < y && y < h) {
                        downOk.set(true)
                    }
                }
                false
            }
        }
        if (DebugFlags.DEBUG_ENABLED && (isShowingMoreSuggestionPanel || !showMoreSuggestions())) {
            showSourceDict(wordView)
            return true
        }
        return showMoreSuggestions()
    }

    private fun showMoreSuggestions(): Boolean {
        if (suggestedWords.size() <= startIndexOfMoreSuggestions) {
            return false
        }
        if (!moreSuggestionsView.show(
                suggestedWords, startIndexOfMoreSuggestions, moreSuggestionsContainer, layoutHelper, this
        ))
            return false
        for (i in 0..<startIndexOfMoreSuggestions) {
            wordViews[i].isPressed = false
        }
        return true
    }

    private fun showSourceDict(wordView: TextView) {
        val word = wordView.text.toString()
        val index = wordView.tag as? Int ?: return
        if (index >= suggestedWords.size()) return
        val info = suggestedWords.getInfo(index)
        if (info.word != word) return

        val text = info.mSourceDict.mDictType + ":" + info.mSourceDict.mLocale
        if (isShowingMoreSuggestionPanel) {
            moreSuggestionsView.dismissPopupKeysPanel()
        }
        KeyboardSwitcher.getInstance().showToast(text, true)
    }

    private fun removeSuggestion(wordView: TextView) {
        val word = wordView.text.toString()
        listener.removeSuggestion(word)
        moreSuggestionsView.dismissPopupKeysPanel()
        // show suggestions, but without the removed word
        val suggestedWordInfos = ArrayList<SuggestedWordInfo>()
        for (i in 0..<suggestedWords.size()) {
            val info = suggestedWords.getInfo(i)
            if (info.word != word) suggestedWordInfos.add(info)
        }
        suggestedWords.mRawSuggestions?.removeFirst { it.word == word }

        val newSuggestedWords = SuggestedWords(
            suggestedWordInfos, suggestedWords.mRawSuggestions, suggestedWords.typedWordInfo, suggestedWords.mTypedWordValid,
            suggestedWords.mWillAutoCorrect, suggestedWords.mIsObsoleteSuggestions, suggestedWords.mInputStyle, suggestedWords.mSequenceNumber
        )
        setSuggestions(newSuggestedWords, direction != 1)
        suggestionsStrip.isVisible = true

        // Show the toolbar if no suggestions are left and the "Auto show toolbar" setting is enabled
        if (this.suggestedWords.isEmpty && Settings.getValues().mAutoShowToolbar) {
            setToolbarVisibility(true)
        }
    }

    private fun clear() {
        suggestionsStrip.removeAllViews()
        if (DEBUG_SUGGESTIONS) removeAllDebugInfoViews()
        if (!toolbarContainer.isVisible)
            suggestionsStrip.isVisible = true
        dismissMoreSuggestionsPanel()
        for (word in wordViews) {
            word.setOnTouchListener(null)
        }
    }

    private fun removeAllDebugInfoViews() {
        for (debugInfoView in debugInfoViews) {
            val parent = debugInfoView.parent
            if (parent is ViewGroup) {
                parent.removeView(debugInfoView)
            }
        }
    }

    fun updateVoiceKey() {
        val show = Settings.getValues().mShowsVoiceInputKey
        toolbar.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        pinnedKeys.findViewWithTag<View>(ToolbarKey.VOICE)?.isVisible = show
        hideFrogInPasswords()
    }

    /** AI-Klava: the frog's face with the sign of the frog picked now in its corner. */
    private fun frogFace(): Drawable? {
        // sideways the key is the settings or the widgets' plus, drawn as those keys are
        val other = when (helium314.keyboard.ai.AiPrefs.frogSpot(context)) {
            helium314.keyboard.ai.FrogSpot.SETTINGS -> ToolbarKey.SETTINGS
            helium314.keyboard.ai.FrogSpot.WIDGETS -> ToolbarKey.WIDGETS
            helium314.keyboard.ai.FrogSpot.FROG -> null
        }
        if (other != null) return KeyboardIconsSet.instance.getNewDrawable(other.name, context)
            ?.also { Settings.getValues().mColors.setColor(it, ColorType.TOOL_BAR_KEY) }
        val face = androidx.core.content.ContextCompat.getDrawable(context, helium314.keyboard.ai.FrogSkin.of(context).closed) ?: return null
        return helium314.keyboard.ai.FrogBadge.wear(context, face, helium314.keyboard.ai.pickedFrog(context))
    }

    /**
     * AI-Klava: a swipe that starts on the frog belongs to it. Up and down pick the next or the previous frog;
     * sideways the key turns into the settings (left) or the widgets' plus (right) and back. The strip never sees such a swipe,
     * so a swipe down on the frog does not hide the keyboard; anywhere else on the strip it still does.
     * A finger that moves less than the slop taps or holds as before.
     */
    // made on first use: the keys are set up from init, before any property further down is filled in
    private var frogSwipesMade: View.OnTouchListener? = null
    private val frogSwipes: View.OnTouchListener get() = frogSwipesMade ?: makeFrogSwipes().also { frogSwipesMade = it }

    private fun makeFrogSwipes(): View.OnTouchListener = object : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var swipe: helium314.keyboard.ai.FrogSwipe? = null

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    swipe = null
                    view.parent?.requestDisallowInterceptTouchEvent(true)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (swipe == null) swipe = helium314.keyboard.ai.frogSwipe(event.rawX - downX, event.rawY - downY, 24.dpToPx(resources).toFloat())
                    if (swipe != null) {
                        view.cancelLongPress()
                        view.isPressed = false
                        return true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val done = swipe ?: return false
                    swipe = null
                    onFrogSwipe(view, done)
                    return true // no tap after a swipe
                }
                MotionEvent.ACTION_CANCEL -> swipe = null
            }
            return false
        }
    }

    /**
     * KvaKlava: with the dictation frog picked a tap needs no screen: the first tap starts writing down on the phone,
     * the next one stops. The frog breathes with an open mouth meanwhile. @return false when the tap is not for it
     */
    private fun dictationTap(view: View): Boolean {
        val ime = listener as? helium314.keyboard.latin.LatinIME ?: return false
        val switcher = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance()
        if (switcher.isShowingAiPanel) return false
        val dictation = helium314.keyboard.ai.HoldDictation
        if (dictation.isRunning) {
            dictation.stop()
            return true
        }
        if (helium314.keyboard.ai.pickedFrog(context) != helium314.keyboard.ai.Frog.DICTATION) return false
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, this, HapticEvent.KEY_PRESS)
        if (!dictation.start(ime)) return true
        val key = view as? ImageButton
        key?.setImageResource(helium314.keyboard.ai.FrogSkin.of(context).open)
        view.animate().alpha(0.5f).setDuration(600).withEndAction(object : Runnable {
            override fun run() {
                if (!dictation.isRunning) {
                    view.alpha = 1f
                    hideFrogInPasswords()
                    return
                }
                view.animate().alpha(if (view.alpha < 0.75f) 1f else 0.5f).setDuration(600).withEndAction(this).start()
            }
        }).start()
        return true
    }

    private fun onFrogSwipe(view: View, swipe: helium314.keyboard.ai.FrogSwipe) {
        val switcher = helium314.keyboard.keyboard.KeyboardSwitcher.getInstance()
        when (swipe) {
            helium314.keyboard.ai.FrogSwipe.UP, helium314.keyboard.ai.FrogSwipe.DOWN -> {
                hintLearned(helium314.keyboard.ai.KeyHint.FROGS)
                // the frogs are picked on the frog: from the settings or the plus a swipe sideways brings it back
                if (helium314.keyboard.ai.AiPrefs.frogSpot(context) != helium314.keyboard.ai.FrogSpot.FROG) {
                    switcher.showToast(context.getString(R.string.ai_spot_back_hint), true)
                    return
                }
                val step = if (swipe == helium314.keyboard.ai.FrogSwipe.UP) 1 else -1
                val available = helium314.keyboard.ai.frogsOn(context)
                if (available.size < 2) {
                    switcher.showToast(context.getString(R.string.ai_frog_only_one), true)
                    return
                }
                val next = helium314.keyboard.ai.nextFrog(helium314.keyboard.ai.pickedFrog(context), available, step)
                helium314.keyboard.ai.AiPrefs.saveFrog(context, next)
                AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
                hideFrogInPasswords() // puts the new sign on the face
                view.contentDescription = context.getString(helium314.keyboard.ai.FrogBadge.name(next))
                switcher.showToast(context.getString(helium314.keyboard.ai.FrogBadge.name(next)), true)
            }
            helium314.keyboard.ai.FrogSwipe.LEFT, helium314.keyboard.ai.FrogSwipe.RIGHT -> {
                hintLearned(helium314.keyboard.ai.KeyHint.SIDE)
                val next = helium314.keyboard.ai.nextSpot(helium314.keyboard.ai.AiPrefs.frogSpot(context), swipe) ?: return
                helium314.keyboard.ai.AiPrefs.saveFrogSpot(context, next)
                AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_LONG_PRESS)
                hideFrogInPasswords() // puts the new face on the key
                val name = spotName(next)
                view.contentDescription = name
                switcher.showToast(name, true)
            }
        }
    }

    /** What the frog key is called in its [spot]: the settings, the widgets, or the frog picked now. */
    private fun spotName(spot: helium314.keyboard.ai.FrogSpot): String = when (spot) {
        helium314.keyboard.ai.FrogSpot.SETTINGS -> context.getString(R.string.settings)
        helium314.keyboard.ai.FrogSpot.WIDGETS -> context.getString(R.string.widgets)
        helium314.keyboard.ai.FrogSpot.FROG -> context.getString(helium314.keyboard.ai.FrogBadge.name(helium314.keyboard.ai.pickedFrog(context)))
    }

    /** KvaKlava: a tap on the frog key in its settings or plus place does what that key does. @return false on the frog */
    private fun spotTap(view: View): Boolean {
        val other = when (helium314.keyboard.ai.AiPrefs.frogSpot(context)) {
            helium314.keyboard.ai.FrogSpot.SETTINGS -> ToolbarKey.SETTINGS
            helium314.keyboard.ai.FrogSpot.WIDGETS -> ToolbarKey.WIDGETS
            helium314.keyboard.ai.FrogSpot.FROG -> return false
        }
        AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, view, HapticEvent.KEY_PRESS)
        val code = getCodeForToolbarKey(other)
        if (code != KeyCode.UNSPECIFIED) listener.onCodeInput(code, Constants.SUGGESTION_STRIP_COORDINATE, Constants.SUGGESTION_STRIP_COORDINATE, false)
        return true
    }

    /**
     * AI-Klava: the frog blinks hello as the keyboard opens in a field (design of 2026-12-18, Ж8). It waits until the
     * keyboard has slid in; it stays still in password fields, while held, and more often than [FrogHello] allows.
     */
    fun frogHello() {
        postDelayed({ showFrogHint() }, HINT_DELAY_MS)
        postDelayed({
            if (helium314.keyboard.ai.AiPrefs.frogSpot(context) != helium314.keyboard.ai.FrogSpot.FROG) return@postDelayed
            val key = listOf(pinnedKeys, toolbar).mapNotNull { it.findViewWithTag<View>(ToolbarKey.AI) as? ImageButton }
                .firstOrNull { it.isShown } ?: return@postDelayed
            val now = android.os.SystemClock.elapsedRealtime()
            val password = Settings.getValues().mInputAttributes.mIsPasswordField
            val hello = helium314.keyboard.ai.FrogHello
            if (key.isActivated || !hello.isDue(now, hello.lastAt, password, helium314.keyboard.ai.animationsEnabled(context)))
                return@postDelayed
            hello.lastAt = now
            val skin = helium314.keyboard.ai.FrogSkin.of(context)
            val open = helium314.keyboard.ai.FrogBlink.start(key, skin)
            val blink = key.drawable
            // only if nothing else took the key meanwhile: a hold, or a password field that hides the frog
            key.postDelayed({ if (key.drawable === blink && !key.isActivated) key.setImageResource(skin.closed) }, open)
        }, HELLO_DELAY_MS)
    }

    /** KvaKlava 0.4: the hint in the empty strip now, if one is up. */
    private var hintView: View? = null

    /**
     * KvaKlava 0.4: a green note in the empty strip with an arrow to the frog, one at a time in the first days
     * ([helium314.keyboard.ai.KeyHints]). Words arriving in the strip clear it away like any other content.
     */
    private fun showFrogHint() {
        // an empty strip still holds blank word places: no words is what counts
        if (!isShown || toolbarContainer.isVisible || !suggestionsStrip.isShown || !suggestedWords.isEmpty || isExternalSuggestionVisible) return
        if (Settings.getValues().mInputAttributes.mIsPasswordField) return
        pinnedKeys.findViewWithTag<View>(ToolbarKey.AI)?.takeIf { it.isShown } ?: return
        val onFrog = helium314.keyboard.ai.AiPrefs.frogSpot(context) == helium314.keyboard.ai.FrogSpot.FROG
        val counterShown = pinnedKeys.findViewWithTag<View>(COUNTER_TAG)?.isShown == true
        val hint = helium314.keyboard.ai.nextHint(helium314.keyboard.ai.KeyHints.times(context)) {
            when (it) {
                helium314.keyboard.ai.KeyHint.TAP, helium314.keyboard.ai.KeyHint.SIDE -> onFrog
                helium314.keyboard.ai.KeyHint.FROGS -> onFrog && helium314.keyboard.ai.frogsOn(context).size > 1
                helium314.keyboard.ai.KeyHint.CROAKS -> counterShown
            }
        } ?: return
        helium314.keyboard.ai.KeyHints.shown(context, hint)
        val density = resources.displayMetrics.density
        val rtl = suggestionsStrip.layoutDirection == LAYOUT_DIRECTION_RTL
        val words = context.getString(when (hint) {
            helium314.keyboard.ai.KeyHint.TAP -> R.string.ai_hint_tap
            helium314.keyboard.ai.KeyHint.FROGS -> R.string.ai_hint_frogs
            helium314.keyboard.ai.KeyHint.SIDE -> R.string.ai_hint_side
            helium314.keyboard.ai.KeyHint.CROAKS -> R.string.ai_hint_croaks
        })
        val note = TextView(context).apply {
            text = words + if (rtl) "  ←" else "  →" // the frog is at the end of the strip
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 16f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(android.graphics.Color.WHITE)
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            // the dark frog green: white words on it read at 5.1:1
            background = GradientDrawable().apply { cornerRadius = 16 * density; setColor(0xFF2E7D32.toInt()) }
            setPadding((14 * density).toInt(), (6 * density).toInt(), (14 * density).toInt(), (6 * density).toInt())
        }
        val holder = android.widget.FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
            addView(note, android.widget.FrameLayout.LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT,
                android.view.Gravity.END or android.view.Gravity.CENTER_VERTICAL))
            setOnClickListener { hintLearned(hint) }
            contentDescription = words
        }
        putHint(holder)
        hintView = holder
        val toward = (if (rtl) -1 else 1) * 8 * density
        if (helium314.keyboard.ai.animationsEnabled(context)) {
            note.alpha = 0f
            note.translationX = -3 * toward
            note.animate().alpha(1f).translationX(0f).setDuration(320).withEndAction {
                // two small nudges toward the frog: "there"
                android.animation.ObjectAnimator.ofFloat(note, View.TRANSLATION_X, 0f, toward, 0f, toward, 0f)
                    .setDuration(900).start()
            }.start()
        }
        holder.postDelayed({ if (hintView === holder) dropHint() }, HINT_SHOWN_MS)
    }

    /** The hint takes the whole strip: the blank word places would share the room with it. */
    private fun putHint(holder: View) {
        (holder.parent as? ViewGroup)?.removeView(holder)
        suggestionsStrip.removeAllViews()
        suggestionsStrip.addView(holder)
    }

    /** The person did what [hint] is about, or tapped it: it goes away and is not shown again. */
    private fun hintLearned(hint: helium314.keyboard.ai.KeyHint) {
        helium314.keyboard.ai.KeyHints.learned(context, hint)
        dropHint()
    }

    private fun dropHint() {
        val holder = hintView ?: return
        hintView = null
        if (holder.parent == null) return // words came into the strip and cleared it already
        holder.animate().alpha(0f).setDuration(200).withEndAction { (holder.parent as? ViewGroup)?.removeView(holder) }.start()
    }

    /** AI-Klava: the frog does not work in password fields, and shows it: only its eyes stay above the water. */
    private fun hideFrogInPasswords() {
        val hidden = Settings.getValues().mInputAttributes.mIsPasswordField &&
            helium314.keyboard.ai.AiPrefs.frogSpot(context) == helium314.keyboard.ai.FrogSpot.FROG
        for (key in listOf(toolbar, pinnedKeys).mapNotNull { it.findViewWithTag<View>(ToolbarKey.AI) as? ImageButton }) {
            val face = frogFace() ?: continue
            if (hidden) {
                key.setImageDrawable(android.graphics.drawable.ClipDrawable(face, android.view.Gravity.TOP, android.graphics.drawable.ClipDrawable.VERTICAL).apply { level = 4600 })
                key.alpha = 0.6f
            } else {
                key.setImageDrawable(face)
                key.alpha = 1f
            }
        }
    }

    private fun updateKeys() {
        updateVoiceKey()
        val settingsValues = Settings.getValues()

        val toolbarIsExpandable = settingsValues.mToolbarMode == ToolbarMode.EXPANDABLE
        if (settingsValues.mIncognitoModeEnabled) {
            toolbarExpandKey.setImageDrawable(incognitoIcon)
            toolbarExpandKey.isVisible = true
        } else {
            toolbarExpandKey.setImageDrawable(toolbarArrowIcon)
            toolbarExpandKey.isVisible = toolbarIsExpandable
        }

        toolbarExpandKey.setOnClickListener(if (!toolbarIsExpandable) null else this)
        pinnedKeys.visibility = suggestionsStrip.visibility
        isExternalSuggestionVisible = false
    }

    private fun addKeyToPinnedKeys(pinnedKey: ToolbarKey) {
        val original = toolbar.findViewWithTag<ImageButton>(pinnedKey) ?: return
        // copy the original key to a new ImageButton
        val copy = ImageButton(context, null, R.attr.suggestionWordStyle)
        copy.tag = pinnedKey
        copy.scaleType = original.scaleType
        copy.scaleX = original.scaleX
        copy.scaleY = original.scaleY
        copy.contentDescription = original.contentDescription
        copy.setImageDrawable(original.drawable)
        copy.layoutParams = original.layoutParams
        copy.isActivated = original.isActivated
        setupKey(copy, Settings.getValues().mColors)
        pinnedKeys.addView(copy)
    }

    private fun setupKey(view: ImageButton, colors: Colors) {
        view.setOnClickListener(this)
        view.setOnLongClickListener(this)
        (view.layoutParams as LinearLayout.LayoutParams).weight = 1f
        colors.setColor(view, ColorType.TOOL_BAR_KEY)
        if (view.tag == ToolbarKey.AI) view.drawable?.setTintList(null) // AI-Klava: the frog keeps its green
        if (view.tag == ToolbarKey.AI) {
            // the same face as in the lessons, as large as the strip lets it be
            view.background = null
            view.setImageDrawable(frogFace())
            view.setOnTouchListener(frogSwipes)
            view.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            val pad = (3 * resources.displayMetrics.density).toInt()
            view.setPadding(0, pad, 0, pad)
            frogBackdrop(view, colors)
        } else {
            view.background = chip(colors, 3, 6)
        }
    }

    /**
     * AI-Klava: the strip looks like the one drawn in the lessons: a rounded plate, small rounded buttons
     * on it and the frog's face at the end.
     */
    private fun kvaLook(colors: Colors) {
        val density = resources.displayMetrics.density
        val plate = GradientDrawable().apply {
            cornerRadius = helium314.keyboard.ai.Motion.RADIUS_MEDIUM * density
            setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(colors.get(ColorType.KEY_BACKGROUND), 0xB0))
        }
        val under = android.graphics.drawable.ColorDrawable(colors.get(ColorType.STRIP_BACKGROUND))
        background = android.graphics.drawable.LayerDrawable(arrayOf(under, plate)).apply {
            setLayerInset(1, (5 * density).toInt(), (2 * density).toInt(), (5 * density).toInt(), (2 * density).toInt())
        }
        findViewById<View>(R.id.suggestions_strip_wrapper).setPadding((9 * density).toInt(), 0, (13 * density).toInt(), 0)
        // words lie straight on the plate and only light up under the finger
        wordViews.forEach { it.background = chip(colors, 2, 5, resting = 0) }
        toolbarExpandKey.background = chip(colors, 3, 4)
        colors.setColor(toolbarExpandKey, ColorType.TOOL_BAR_KEY)
    }

    /**
     * KvaKlava: how many presses of the frog the subscription has left today, right next to the frog.
     * A full day stays quiet: the number appears only when few are left.
     */
    private fun aiCounter(colors: Colors): TextView {
        val store = helium314.keyboard.ai.kvaStore(context)
        // a filled plate: dark on amber while few are left, white on red at zero
        val plate = android.graphics.drawable.GradientDrawable().apply { cornerRadius = 8 * resources.displayMetrics.density }
        val counter = TextView(context).apply {
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            gravity = android.view.Gravity.CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            // a small badge, like the rounded buttons beside it
            val density = resources.displayMetrics.density
            minWidth = (30 * density).toInt()
            setPadding((8 * density).toInt(), 0, (8 * density).toInt(), 0)
            background = android.graphics.drawable.InsetDrawable(plate, 0, (6 * density).toInt(), 0, (6 * density).toInt())
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT).apply {
                marginStart = (3 * density).toInt()
                marginEnd = (3 * density).toInt()
            }
        }
        fun show() {
            val left = store.countToShow(helium314.keyboard.ai.kvaNow())
            counter.visibility = if (left == null) GONE else VISIBLE
            if (left == null) return
            counter.text = left.toString()
            // shown at all means few are left, so the mark here is the count itself
            val warn = helium314.keyboard.ai.kvaWarn(left, left) ?: return
            plate.setColor(warn.fill)
            counter.setTextColor(warn.ink)
        }
        show()
        // the croaks left today used to be a swipe left on the frog; now that swipe goes to the settings
        counter.setOnClickListener {
            hintLearned(helium314.keyboard.ai.KeyHint.CROAKS)
            helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().showAiKvaSheet()
        }
        counter.tag = COUNTER_TAG // found by the hint that points at it
        // the newest strip wins: an old one is gone from the screen by the time a new one is built
        helium314.keyboard.ai.KvaStore.onChanged = { counter.post { show() } }
        return counter
    }

    /** A small rounded button: a hint of the text colour, stronger while pressed. Insets are in dp. */
    private fun chip(colors: Colors, insetX: Int, insetY: Int, resting: Int = 0x1F): Drawable {
        val density = resources.displayMetrics.density
        val ink = colors.get(ColorType.KEY_TEXT)
        fun plate(alpha: Int) = GradientDrawable().apply {
            cornerRadius = helium314.keyboard.ai.Motion.RADIUS_SMALL * density
            setColor(androidx.core.graphics.ColorUtils.setAlphaComponent(ink, alpha))
        }
        val states = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), plate(0x48))
            addState(intArrayOf(), plate(resting))
        }
        return InsetDrawable(states, (insetX * density).toInt(), (insetY * density).toInt(), (insetX * density).toInt(), (insetY * density).toInt())
    }

    /** AI-Klava: over a background picture the thin green frog gets lost, so it sits on a plain disc there. */
    private fun frogBackdrop(view: ImageButton, colors: Colors) {
        val night = ResourceUtils.isNight(resources) && context.prefs().getBoolean(Settings.PREF_THEME_DAY_NIGHT, Defaults.PREF_THEME_DAY_NIGHT)
        if (Settings.readUserBackgroundImage(context, night) == null) return
        val disc = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(colors.get(ColorType.MAIN_BACKGROUND) or 0xFF000000.toInt())
        }
        val inset = (3 * resources.displayMetrics.density).toInt()
        view.background = InsetDrawable(disc, inset)
    }

    companion object {
        private const val WIDGET_BUTTON_TAG = "kvaklava_widget_button" // KvaKlava widgets
        @JvmField
        var DEBUG_SUGGESTIONS = false
        private const val DEBUG_INFO_TEXT_SIZE_IN_DIP = 6.5f
        /** AI-Klava: how long the frog's hello waits for the keyboard to slide in */
        private const val HELLO_DELAY_MS = 400L
        // the hint comes after the frog's hello, when the keyboard has settled and the first words would be in
        private const val HINT_DELAY_MS = 900L
        private const val HINT_SHOWN_MS = 7000L
        private const val COUNTER_TAG = "kva_counter"
        private val TAG = SuggestionStripView::class.java.simpleName
    }
}
