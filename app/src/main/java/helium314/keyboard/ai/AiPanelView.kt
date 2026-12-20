// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import java.io.File
import android.graphics.Typeface
import android.graphics.Color
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlinx.coroutines.launch
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.latin.AudioAndHapticFeedbackManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.R
import helium314.keyboard.latin.RichInputMethodManager
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.ToolbarKey
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * The recording screen, laid over the keys while a voice mode runs. It only draws [AiUiState] and forwards taps;
 * what happens is decided by [AiController].
 */
class AiPanelView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    private val colors = Settings.getValues().mColors
    private val textColor = colors.get(ColorType.KEY_TEXT)
    private val hintColor = colors.get(ColorType.KEY_HINT_TEXT)
    private val keyColor = colors.get(ColorType.KEY_BACKGROUND)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + quietly)
    private var latinIme: LatinIME? = null
    private var controller: AiController? = null
    private var mode = VoiceMode.INPUT

    private val title = TextView(context)
    private val logo = FrameLayout(context)
    private val logoIcon = ImageView(context)
    private val status = TextView(context)
    private val hint = TextView(context)
    private val secondary: TextView

    private val pulse = ObjectAnimator.ofFloat(logo, View.SCALE_X, 1f, 1.08f).apply {
        duration = 1000
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { logo.scaleY = logo.scaleX }
    }
    /** While the model works the frog croaks: mouth open, mouth closed. */
    private var croakOpen = false
    private val croak = object : Runnable {
        override fun run() {
            croakOpen = !croakOpen
            logoIcon.setImageResource(if (croakOpen) skin.open else skin.closed)
            postDelayed(this, if (croakOpen) CROAK_OPEN_MS else CROAK_CLOSED_MS)
        }
    }
    private var frogMode = true
    private var skin = FrogSkin.DEFAULT
    private var verbs: FrogVoice.VerbCycler? = null
    private val nextVerb = object : Runnable {
        override fun run() {
            verbs?.let { fadeIn(status); status.text = it.next() }
            postDelayed(this, VERB_MS)
        }
    }
    private val jump = ObjectAnimator.ofFloat(logo, View.TRANSLATION_Y, 0f, -dp(40).toFloat()).apply {
        duration = 650
        addUpdateListener { logo.alpha = 1f - it.animatedFraction }
    }
    private val done = TextView(context)
    private val modelChip = LinearLayout(context)
    /** the large line of the chip; a new name rolls in from below, as in the lessons */
    private val modelName = android.widget.TextSwitcher(context)
    private val modelId = TextView(context)
    private var shownModel: String? = null
    private val usage = TextView(context)
    private val autoClose = Runnable { hide() }

    // AI-Klava: models and the allowance are changed right here, on a sheet that takes the place of the frog
    private enum class Sheet { MODELS, USAGE }
    private var sheetKind: Sheet? = null
    private val sheetColumn = LinearLayout(context).apply { orientation = VERTICAL }
    private val sheet = android.widget.ScrollView(context).apply {
        visibility = GONE
        isVerticalScrollBarEnabled = false
        addView(sheetColumn, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }
    private val hiddenBySheet = mutableListOf<Pair<View, Int>>()
    private var providerModels: List<String>? = null
    private var modelsNote: String? = null
    private var modelsJob: kotlinx.coroutines.Job? = null
    /** the faint green that spreads when the frog comes alive */
    private val wash = ColorDrawable(ContextCompat.getColor(context, R.color.ai_frog)).apply { alpha = 0 }
    private var washAnimator: ValueAnimator? = null
    /** rings that spread from the frog while it listens, so the recording is visible from the corner of the eye */
    private val ringPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeWidth = dp(2).toFloat()
        color = ContextCompat.getColor(context, R.color.ai_frog)
    }
    private val rings = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = RINGS_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener { invalidate() }
    }
    private var closing = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true // swallow touches so they do not reach the keys underneath
        visibility = GONE
        // a plain colour on purpose: Colors.setBackground scales a custom background image to the view's size,
        // which is still 0x0 here and crashed the whole keyboard for anyone with a background image set
        background = LayerDrawable(arrayOf(ColorDrawable(colors.get(ColorType.MAIN_BACKGROUND)), wash))
        setPadding(dp(8), dp(2), dp(8), dp(6))
        // the keyboard window reaches under the system navigation bar; keep the content above it
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            view.setPadding(dp(8), dp(2), dp(8), dp(6) + bottom)
            insets
        }

        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            title.setTextColor(hintColor)
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            addView(title, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(8) })
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_close)
                setColorFilter(textColor)
                contentDescription = context.getString(R.string.ai_cancel)
                background = ripple(GradientDrawable().apply { setColor(0); cornerRadius = dp(20).toFloat() })
                // from a sheet the cross leads back to the frog, from the frog it closes the screen
                setOnClickListener { if (sheetKind != null) closeSheet() else hide() }
            }, LayoutParams(dp(40), dp(40)))
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(40)))

        // Space, not View: a plain View asked to wrap its content takes all the height on offer
        addView(Space(context), LayoutParams(0, 0, 1f))

        logo.apply {
            background = ripple(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0) })
            contentDescription = context.getString(R.string.ai_finish)
            setOnClickListener { if (controller?.state is AiUiState.Listening) controller?.stopListening() else poke() }
            logoIcon.setImageResource(skin.closed)
            addView(logoIcon, FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER))
        }
        addView(logo, LayoutParams(dp(96), dp(96)))

        status.apply {
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            maxLines = 3
            setPadding(dp(12), dp(10), dp(12), 0)
        }
        addView(status, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        hint.apply {
            gravity = Gravity.CENTER
            setTextColor(hintColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setText(R.string.ai_listening_hint)
            setPadding(dp(12), dp(2), dp(12), 0)
        }
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        secondary = TextView(context).apply {
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            background = ripple(GradientDrawable().apply { setColor(keyColor); cornerRadius = dp(14).toFloat() })
            setOnClickListener { onSecondaryClick() }
        }
        addView(secondary, LayoutParams(LayoutParams.WRAP_CONTENT, dp(38)).apply { topMargin = dp(8) })

        // AI-Klava: tapping the frog also ends the recording, but a button that says so is what people look for
        done.apply {
            setText(R.string.ai_done_button)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(dp(28), 0, dp(28), 0)
            background = ripple(GradientDrawable().apply {
                setColor(ContextCompat.getColor(context, R.color.ai_frog)); cornerRadius = dp(22).toFloat()
            })
            visibility = GONE
            // while recording it ends the recording; on a result it starts the next one, about the text now in the field
            setOnClickListener { if (controller?.state is AiUiState.Listening) controller?.stopListening() else start() }
        }
        // takes exactly the place of the secondary button, so the screen keeps its height
        addView(done, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)).apply { topMargin = dp(6) })

        addView(Space(context), LayoutParams(0, 0, 1f))

        // AI-Klava: which model answers and what it has cost so far, without a trip to the settings
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            // the same pill as in the lessons: a coloured outline, the arrows, the name rolling in
            modelChip.apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, 0, 0)
                background = ripple(GradientDrawable().apply {
                    setColor(keyColor); cornerRadius = dp(21).toFloat(); setStroke(dp(2), MODEL_ACCENT)
                })
                setOnClickListener { switchModel() }
                addView(TextView(context).apply {
                    text = "\u21C4"
                    setTextColor(MODEL_ACCENT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                    typeface = Typeface.DEFAULT_BOLD
                    setPadding(0, 0, dp(8), 0)
                })
                addView(LinearLayout(context).apply {
                    orientation = VERTICAL
                    gravity = Gravity.CENTER_VERTICAL
                    modelName.setFactory {
                        TextView(context).apply {
                            setTextColor(textColor)
                            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                            maxWidth = dp(170)
                        }
                    }
                    addView(modelName, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                    modelId.apply {
                        setTextColor(hintColor)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                        maxWidth = dp(170)
                    }
                    addView(modelId, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
                // the arrow opens the whole list; the rest of the pill steps to the next model
                addView(TextView(context).apply {
                    text = "\u25BE"
                    gravity = Gravity.CENTER
                    setTextColor(MODEL_ACCENT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    contentDescription = context.getString(R.string.ai_sheet_models)
                    setOnClickListener { openSheet(Sheet.MODELS) }
                }, LayoutParams(dp(40), LayoutParams.MATCH_PARENT))
                setOnLongClickListener { openSheet(Sheet.MODELS); true }
            }
            addView(modelChip, LayoutParams(LayoutParams.WRAP_CONTENT, dp(42)))
            // what is left of the allowance, as a small pill beside it
            usage.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
                background = ripple(GradientDrawable().apply { setColor(keyColor); cornerRadius = dp(14).toFloat() })
                setOnClickListener { openSheet(Sheet.USAGE) }
            }
            addView(usage, LayoutParams(LayoutParams.WRAP_CONTENT, dp(28)).apply { marginStart = dp(10) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    /** The recording stops and the sheet takes the frog's place; nothing leaves the keyboard. */
    private fun openSheet(kind: Sheet) {
        controller?.cancel()
        removeCallbacks(autoClose) // a cancelled run asks the screen to close; the sheet keeps it open
        stopAnimations()
        if (sheetKind == null) for (i in 1 until childCount) {
            val child = getChildAt(i)
            if (child === sheet) continue
            hiddenBySheet += child to child.visibility
            child.visibility = GONE
        }
        sheetKind = kind
        sheet.visibility = VISIBLE
        sheet.scrollTo(0, 0)
        title.text = context.getString(if (kind == Sheet.MODELS) R.string.ai_sheet_models else R.string.ai_sheet_usage)
        fillSheet()
        if (kind == Sheet.MODELS && providerModels == null) loadModels()
    }

    /** Puts the frog back without starting anything. */
    private fun dropSheet() {
        if (sheetKind == null) return
        sheetKind = null
        modelsJob?.cancel()
        sheet.visibility = GONE
        hiddenBySheet.forEach { (view, was) -> view.visibility = was }
        hiddenBySheet.clear()
    }

    /** Back to the frog, which listens again: that is what the user came here for. */
    private fun closeSheet() {
        dropSheet()
        start()
    }

    private fun loadModels() {
        val config = AiPrefs.load(context)
        if (config.apiKey.isBlank() && !config.baseUrl.startsWith("http://")) {
            modelsNote = context.getString(R.string.ai_error_no_key)
            return fillSheet()
        }
        modelsNote = context.getString(R.string.ai_sheet_loading)
        fillSheet()
        modelsJob?.cancel()
        modelsJob = scope.launch(block = {
            try {
                providerModels = OpenAiCompatibleClient(config.baseUrl, config.apiKey, UrlConnectionTransport()).listModels()
                modelsNote = null
            } catch (e: Exception) {
                modelsNote = e.asAiException().userMessage(context)
            }
            if (sheetKind == Sheet.MODELS) fillSheet()
        })
    }

    private fun fillSheet() {
        sheetColumn.removeAllViews()
        if (sheetKind == Sheet.MODELS) fillModels() else fillUsage()
    }

    private fun fillModels() {
        val current = AiPrefs.load(context).model.trim()
        val roles = AiPrefs.roles(context)
        ModelRole.entries.forEach { role ->
            val model = roles[role]
            val card = sheetCard(selected = model == current) {
                if (model != null) { AiPrefs.setModel(context, model); closeSheet() }
            }
            card.addView(LinearLayout(context).apply {
                orientation = VERTICAL
                addView(sheetText(context.getString(role.title), 16f, textColor, bold = true))
                addView(sheetText(model?.substringAfterLast('/') ?: context.getString(R.string.ai_role_empty), 12f, hintColor))
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            // puts the model in use into this role, as "Here" does in the settings
            if (model != current && current.isNotEmpty()) card.addView(sheetButton(context.getString(R.string.ai_role_pin)) {
                AiPrefs.setRole(context, role, current)
                fillSheet()
            })
            sheetColumn.addView(card, sheetRowParams())
        }
        sheetColumn.addView(sheetText(context.getString(R.string.ai_sheet_all_models), 13f, hintColor).apply {
            setPadding(dp(6), dp(8), 0, dp(4))
        })
        modelsNote?.let { note ->
            sheetColumn.addView(sheetText(note, 13f, hintColor).apply { setPadding(dp(6), 0, 0, dp(6)) })
            if (providerModels == null && note == context.getString(R.string.ai_error_no_key))
                sheetColumn.addView(sheetButton(context.getString(R.string.ai_open_settings)) { hide(); latinIme?.launchAiSettings() },
                    LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply { bottomMargin = dp(6) })
        }
        (listOf(current) + AiPrefs.recentModels(context) + providerModels.orEmpty())
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { model ->
                val card = sheetCard(selected = model == current) {
                    // stays on the sheet: the next thing may be to pin it to a role
                    AiPrefs.setModel(context, model)
                    showModelAndUsage()
                    fillSheet()
                }
                card.addView(sheetText(model, 14f, textColor), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                sheetColumn.addView(card, sheetRowParams())
            }
    }

    private fun fillUsage() {
        if (!Quota.DEMO) {
            val spent = AiPrefs.usage(context)
            sheetColumn.addView(sheetText(context.getString(R.string.ai_usage_summary, spent.requests, spent.inputTokens + spent.outputTokens), 18f, textColor, bold = true).apply { setPadding(dp(6), dp(4), 0, dp(6)) })
            sheetColumn.addView(sheetText(context.getString(R.string.ai_usage_note), 13f, hintColor).apply { setPadding(dp(6), 0, dp(6), dp(10)) })
            sheetColumn.addView(sheetButton(context.getString(R.string.ai_usage_reset)) { AiPrefs.resetUsage(context); showModelAndUsage(); fillSheet() },
                LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)))
            return
        }
        val quota = AiPrefs.quota(context)
        sheetColumn.addView(sheetText(context.getString(R.string.ai_quota_left, quota.left), 20f, textColor, bold = true).apply { setPadding(dp(6), dp(4), 0, dp(8)) })
        // green: free today, amber: earned, grey: spent
        sheetColumn.addView(LinearLayout(context).apply {
            clipToOutline = true
            background = GradientDrawable().apply { setColor(ColorUtils.setAlphaComponent(textColor, 40)); cornerRadius = dp(6).toFloat() }
            fun part(weight: Int, color: Int) { if (weight > 0) addView(View(context).apply { setBackgroundColor(color) }, LayoutParams(0, LayoutParams.MATCH_PARENT, weight.toFloat())) }
            part(quota.freeLeft, ContextCompat.getColor(context, R.color.ai_frog))
            part(quota.bonus, 0xFFF5A524.toInt())
            part(Quota.DAILY - quota.freeLeft, 0)
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(12)).apply { marginStart = dp(6); marginEnd = dp(6) })
        sheetColumn.addView(sheetText(context.getString(R.string.ai_quota_parts, quota.freeLeft, Quota.DAILY, quota.bonus), 13f, hintColor).apply { setPadding(dp(6), dp(8), 0, dp(10)) })
        sheetColumn.addView(LinearLayout(context).apply {
            addView(sheetButton(context.getString(R.string.ai_quota_ad, Quota.PER_AD), filled = true) { AiPrefs.rewardQuota(context); showModelAndUsage(); fillSheet() })
            addView(sheetButton(context.getString(R.string.ai_quota_reset)) { AiPrefs.resetQuota(context); showModelAndUsage(); fillSheet() },
                LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply { marginStart = dp(8) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(36)))
        sheetColumn.addView(sheetText(context.getString(R.string.ai_quota_note), 12f, hintColor).apply { setPadding(dp(6), dp(10), dp(6), 0) })
    }

    private fun sheetRowParams() = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }

    private fun sheetText(text: CharSequence, sp: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        this.text = text
        setTextColor(color)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sp)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    /** The same card as a model row in the lessons: rounded, with the purple outline on the one in use. */
    private fun sheetCard(selected: Boolean, onClick: () -> Unit) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(48)
        setPadding(dp(14), dp(6), dp(8), dp(6))
        background = ripple(GradientDrawable().apply {
            setColor(keyColor); cornerRadius = dp(14).toFloat()
            if (selected) setStroke(dp(2), MODEL_ACCENT)
        })
        setOnClickListener { onClick() }
    }

    private fun sheetButton(text: CharSequence, filled: Boolean = false, onClick: () -> Unit) = TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(if (filled) Color.WHITE else MODEL_ACCENT)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = ripple(GradientDrawable().apply {
            cornerRadius = dp(18).toFloat()
            if (filled) setColor(0xFF2E7D32.toInt()) else { setColor(0); setStroke(dp(1), MODEL_ACCENT) }
        })
        setOnClickListener { onClick() }
    }

    private fun choices(current: String) = modelChoices(AiPrefs.roles(context), current, AiPrefs.recentModels(context))

    /** A tap moves to the next model of the round; with only one known, it opens the list to pick another. */
    private fun switchModel() {
        val current = AiPrefs.load(context).model
        val next = nextChoice(choices(current), current)
        if (next == null) return openSheet(Sheet.MODELS)
        AiPrefs.setModel(context, next.model)
        showModelAndUsage()
    }

    private fun showModelAndUsage() {
        val model = AiPrefs.load(context).model
        val choice = choiceOf(choices(model), model)
        val shortName = model.substringAfterLast('/')
        // a model with a role is called by the role, and its real name goes underneath
        val title = choice.role?.let { context.getString(it.title) } ?: shortName
        val moving = shownModel != null && shownModel != model && animationsEnabled(context)
        if (moving) {
            modelName.inAnimation = roll(fromBelow = true)
            modelName.outAnimation = roll(fromBelow = false)
            modelName.setText(title)
        } else {
            modelName.inAnimation = null
            modelName.outAnimation = null
            modelName.setCurrentText(title)
        }
        shownModel = model
        modelId.text = shortName
        modelId.visibility = if (choice.role == null) GONE else VISIBLE
        modelChip.contentDescription = context.getString(R.string.ai_model_switch, if (choice.role == null) model else "$title, $model")
        if (!Quota.DEMO) {
            val spent = AiPrefs.usage(context)
            usage.text = context.getString(R.string.ai_usage_short, spent.requests, spent.inputTokens + spent.outputTokens)
            usage.setTextColor(modelId.currentTextColor)
            return
        }
        val left = AiPrefs.quota(context).left
        usage.text = context.getString(R.string.ai_quota_left_short, left)
        usage.setTextColor(when {
            left == 0 -> 0xFFE5484D.toInt()
            left <= Quota.LOW -> 0xFFF5A524.toInt()
            else -> modelId.currentTextColor
        })
    }

    /** The new name comes up from below while the old one leaves upwards. */
    private fun roll(fromBelow: Boolean) = android.view.animation.AnimationSet(true).apply {
        val from = if (fromBelow) 1f else 0f
        val to = if (fromBelow) 0f else -1f
        addAnimation(android.view.animation.TranslateAnimation(
            android.view.animation.Animation.RELATIVE_TO_SELF, 0f, android.view.animation.Animation.RELATIVE_TO_SELF, 0f,
            android.view.animation.Animation.RELATIVE_TO_SELF, from, android.view.animation.Animation.RELATIVE_TO_SELF, to))
        addAnimation(android.view.animation.AlphaAnimation(if (fromBelow) 0f else 1f, if (fromBelow) 1f else 0f))
        duration = 220
    }

    fun attach(latinIme: LatinIME) {
        this.latinIme = latinIme
        controller = AiController(scope, Env(latinIme), ::render).also { it.onLevel = ::onLevel }
    }

    /** Opens the recording screen and starts listening; the controller picks the mode from the text field. */
    fun start() {
        val controller = controller ?: return
        if (controller.state is AiUiState.Listening || controller.state is AiUiState.Working) return
        dropSheet()
        title.text = "" // the mode is known once listening starts
        frogMode = AiPrefs.load(context).frogMode
        skin = FrogSkin.of(context)
        val pause = AiPrefs.load(context).autoFinishSeconds
        hint.text = if (pause > 0) context.getString(R.string.ai_listening_hint_auto, pause) else context.getString(R.string.ai_listening_hint)
        showModelAndUsage()
        val wasShown = visibility == VISIBLE && !closing
        cancelEntryExit()
        visibility = VISIBLE
        requestApplyInsets()
        if (!wasShown) animateIn()
        controller.start()
    }

    val isListening: Boolean get() = controller?.state is AiUiState.Listening

    /** The user is done talking: the held key was let go. */
    fun stopListening() {
        controller?.stopListening()
    }

    /** A tap on the AI key: ends the recording when one runs, closes a shown result, otherwise starts listening. */
    fun onKeyTapped() {
        when {
            visibility != VISIBLE || closing -> start()
            controller?.state is AiUiState.Listening -> controller?.stopListening()
            else -> hide()
        }
    }

    /** Also stops a running request or recording: nothing may continue once the screen is gone. */
    fun hide() {
        removeCallbacks(autoClose)
        controller?.cancel()
        stopAnimations()
        if (visibility != VISIBLE || closing) return
        val target = frogKeyOffset()
        if (target == null || !animationsEnabled(context)) return finishHide()
        // the frog shrinks back into its key, then the screen fades
        closing = true
        letFrogOut(true)
        logoIcon.animate().translationX(target[0]).translationY(target[1]).scaleX(target[2]).scaleY(target[2])
            .setDuration(EXIT_MS).setInterpolator(AccelerateInterpolator()).start()
        animateWash(0)
        animate().alpha(0f).setStartDelay(EXIT_MS / 2).setDuration(EXIT_MS / 2).withEndAction { finishHide() }.start()
    }

    private fun finishHide() {
        dropSheet()
        cancelEntryExit()
        washAnimator?.cancel()
        wash.alpha = 0
        visibility = GONE
        if (winkOnClose) {
            winkOnClose = false
            wink()
        }
    }

    /** The frog leaps from its key to the middle of the screen; the keys fade under the screen as it appears. */
    private fun animateIn() {
        if (!animationsEnabled(context)) return
        letFrogOut(true)
        alpha = 0f
        animate().alpha(1f).setDuration(ENTRY_FADE_MS).start()
        animateWash(WASH_ALPHA)
        post {
            val start = frogKeyOffset() ?: return@post
            logoIcon.translationX = start[0]
            logoIcon.translationY = start[1]
            logoIcon.scaleX = start[2]
            logoIcon.scaleY = start[2]
            logoIcon.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(ENTRY_MS).setInterpolator(OvershootInterpolator(1.3f)).withEndAction { letFrogOut(false) }.start()
        }
    }

    /**
     * The frog starts and ends its leap on the toolbar, outside this view: while it flies nothing between it
     * and the toolbar may clip it, and this screen is drawn above its siblings so the toolbar does not cover it.
     */
    private fun letFrogOut(out: Boolean) {
        if (out) {
            var view: View = logoIcon
            repeat(5) {
                val group = view.parent as? ViewGroup ?: return@repeat
                if (group.clipChildren) {
                    group.clipChildren = false
                    unclipped += group
                }
                view = group
            }
            translationZ = dp(16).toFloat()
        } else {
            unclipped.forEach { it.clipChildren = true }
            unclipped.clear()
            translationZ = 0f
        }
    }
    private val unclipped = mutableListOf<ViewGroup>()

    private fun cancelEntryExit() {
        letFrogOut(false)
        closing = false
        animate().cancel()
        logoIcon.animate().cancel()
        alpha = 1f
        logoIcon.translationX = 0f
        logoIcon.translationY = 0f
        logoIcon.scaleX = 1f
        logoIcon.scaleY = 1f
    }

    /** 0..1, eased: the rings reach further and get brighter with the voice */
    private var level = 0f
    private var winkOnClose = false

    private fun onLevel(heard: Float) {
        level += (heard - level) * 0.45f
    }

    /** After an answer the small frog on the toolbar hops once: "done, that was me". */
    private fun wink() {
        if (!animationsEnabled(context)) return
        val key = rootView.findViewWithTag<View>(ToolbarKey.AI)?.takeIf { it.isShown } ?: return
        key.animate().cancel()
        key.animate().scaleX(1.4f).scaleY(1.4f).rotation(-18f).setDuration(160).withEndAction {
            key.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(480).setInterpolator(OvershootInterpolator(3f)).start()
        }.start()
    }

    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        if (rings.isRunning && logo.width > 0) {
            val cx = logo.x + logo.width / 2f
            val cy = logo.y + logo.height / 2f
            val inner = logo.width * 0.46f
            for (i in 0 until RING_COUNT) {
                val phase = (rings.animatedFraction + i.toFloat() / RING_COUNT) % 1f
                ringPaint.alpha = ((70 + 150 * level) * (1f - phase)).toInt()
                ringPaint.strokeWidth = dp(2) * (1f + level)
                canvas.drawCircle(cx, cy, inner + logo.width * (0.45f + 0.75f * level) * phase, ringPaint)
            }
        }
        super.dispatchDraw(canvas)
    }

    private fun animateWash(to: Int) {
        washAnimator?.cancel()
        washAnimator = ValueAnimator.ofInt(wash.alpha, to).apply {
            duration = ENTRY_MS
            addUpdateListener { wash.alpha = it.animatedValue as Int; invalidate() }
            start()
        }
    }

    /** Offset and scale that put the big frog exactly over the small frog on the toolbar, or null if that key is not shown. */
    private fun frogKeyOffset(): FloatArray? {
        val key = rootView.findViewWithTag<View>(ToolbarKey.AI)?.takeIf { it.isShown && it.width > 0 } ?: return null
        if (logoIcon.width == 0) return null
        val k = IntArray(2).also { key.getLocationInWindow(it) }
        val l = IntArray(2).also { logoIcon.getLocationInWindow(it) }
        // the location already includes any running translation; measure from the resting place
        val restX = l[0] - logoIcon.translationX
        val restY = l[1] - logoIcon.translationY
        val iconSize = minOf(key.width, key.height) * 0.6f
        return floatArrayOf(
            k[0] + key.width / 2f - (restX + logoIcon.width / 2f),
            k[1] + key.height / 2f - (restY + logoIcon.height / 2f),
            iconSize / logoIcon.width,
        )
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(autoClose)
        controller?.cancel()
        stopAnimations()
        washAnimator?.cancel()
        finishHide()
    }

    private fun stopAnimations() {
        pulse.cancel()
        if (rings.isRunning) { rings.cancel(); invalidate() }
        level = 0f
        jump.cancel()
        removeCallbacks(croak)
        removeCallbacks(nextVerb)
        verbs = null
        croakOpen = false
        logoIcon.setImageResource(skin.closed)
        logo.scaleX = 1f
        logo.scaleY = 1f
        logo.translationY = 0f
        logo.alpha = 1f
    }

    private fun render(state: AiUiState) {
        removeCallbacks(autoClose)
        stopAnimations()
        if (sheetKind != null) return // a sheet is open: the frog is not on screen
        when (state) {
            is AiUiState.Listening -> {
                winkOnClose = false
                pulse.start()
                if (animationsEnabled(context)) rings.start()
            }
            is AiUiState.Working -> post(croak)
            is AiUiState.Done -> {
                winkOnClose = true
                logoIcon.setImageResource(skin.happy)
                if (state.sent) jump.start()
                if (isVisible) croakFeedback(if (state.sent) 3 else 2)
            }
            is AiUiState.Failed -> {
                // one tap for "no", two for "done", three for "sent": the result is felt without looking
                if (isVisible && state.error !is AiException.MicPermission) croakFeedback(1)
                logoIcon.setImageResource(when (state.error) {
                    is AiException.NoSpeech -> skin.asleep
                    is AiException.MicPermission -> skin.closed // a request, not a failure: the frog is calm
                    else -> skin.sad
                })
            }
            is AiUiState.Idle -> Unit
        }
        if (state is AiUiState.Done || state is AiUiState.Failed) showModelAndUsage()
        // while it listens a tap ends the recording; otherwise the frog just reacts to being touched
        logo.isClickable = state is AiUiState.Listening || (frogMode && state !is AiUiState.Idle)
        if (state is AiUiState.Listening) {
            mode = state.mode
            title.setText(if (state.mode == VoiceMode.EDIT) R.string.ai_mode_edit else R.string.ai_mode_input)
        }
        hint.visibility = if (state is AiUiState.Listening) VISIBLE else INVISIBLE
        // after a result the same green button offers the next step: speak again, now about what was just written
        val sayMore = state is AiUiState.Done && !state.sent
        done.visibility = if (state is AiUiState.Listening || sayMore) VISIBLE else GONE
        done.setText(if (sayMore) R.string.ai_say_more else R.string.ai_done_button)

        if (state !is AiUiState.Listening || state.partial.isEmpty()) fadeIn(status)
        status.text = when (state) {
            is AiUiState.Idle -> ""
            is AiUiState.Listening -> state.partial.ifEmpty {
                when (state.mode) {
                    VoiceMode.INPUT -> context.getString(R.string.ai_listening_input)
                    VoiceMode.EDIT -> context.getString(R.string.ai_listening_edit)
                }
            }
            is AiUiState.Working -> plainWorkingText(state.label)
            is AiUiState.Done -> when {
                state.sent -> context.getString(R.string.ai_done_sent)
                state.plain -> context.getString(R.string.ai_done_plain)
                !frogMode -> context.getString(R.string.ai_done)
                state.croak != null -> context.getString(R.string.ai_done_croak, state.croak)
                else -> FrogVoice.doneWord(resources.getStringArray(R.array.ai_frog_done).toList())
            }
            is AiUiState.Failed -> FrogVoice.errorLine(state.error)?.takeIf { frogMode }?.let { context.getString(it) }
                ?: state.error.userMessage(context)
        }

        // screen readers always get the plain words; the frog verbs are only for the eyes
        status.contentDescription = when (state) {
            is AiUiState.Working -> plainWorkingText(state.label)
            is AiUiState.Failed -> state.error.userMessage(context)
            is AiUiState.Done -> if (state.sent || state.plain) null else context.getString(R.string.ai_done)
            else -> null
        }
        if (frogMode && state is AiUiState.Working) {
            verbs = FrogVoice.VerbCycler(resources.getStringArray(verbsFor(state.label)).toList())
            nextVerb.run()
        }

        val secondaryLabel = when {
            state is AiUiState.Done && state.canUndo -> R.string.ai_undo
            state is AiUiState.Failed && (state.error is AiException.NoApiKey || state.error is AiException.NoTranscription ||
                state.error is AiException.NoSpeechModel) ->
                R.string.ai_open_settings
            state is AiUiState.Failed && state.error is AiException.MicPermission -> R.string.ai_allow_mic
            else -> null
        }
        if (secondaryLabel != null && secondary.visibility != VISIBLE) fadeIn(secondary)
        secondary.visibility = if (secondaryLabel != null) VISIBLE else if (state is AiUiState.Listening) GONE else INVISIBLE
        secondary.tag = secondaryLabel
        if (secondaryLabel != null) secondary.setText(secondaryLabel)

        // a result needs no tap to get back to typing; an error stays until it is read
        if (isVisible) when (state) {
            // the note about the key is longer than "Done" and needs time to be read
            is AiUiState.Done -> postDelayed(autoClose, if (state.sent) SENT_CLOSE_MS else if (state.plain) DONE_CLOSE_MS * 3 else DONE_CLOSE_MS)
            is AiUiState.Idle -> post(autoClose) // after undo, or a cancelled run
            else -> Unit
        }
    }

    /** New words and buttons drift in softly instead of popping up. */
    private fun fadeIn(view: View) {
        if (!animationsEnabled(context)) return
        view.animate().cancel()
        view.alpha = 0f
        view.translationY = dp(4).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(TEXT_FADE_MS).start()
    }

    private fun plainWorkingText(label: WorkLabel): String = context.getString(when (label) {
        WorkLabel.TRANSCRIBING -> R.string.ai_working_transcribing
        WorkLabel.THINKING -> R.string.ai_working_thinking
    })

    private fun verbsFor(label: WorkLabel): Int = when {
        label == WorkLabel.TRANSCRIBING -> R.array.ai_frog_verbs_listening
        mode == VoiceMode.EDIT -> R.array.ai_frog_verbs_edit
        else -> R.array.ai_frog_verbs_input
    }

    /** "Kva-kva" as two short taps, only if the keyboard vibrates on key presses */
    private fun croakFeedback(times: Int = 2) {
        if (!frogMode) return
        val haptics = AudioAndHapticFeedbackManager.getInstance()
        repeat(times) { i -> postDelayed({ haptics.performHapticFeedback(this, HapticEvent.KEY_PRESS) }, i * 140L) }
    }

    /** A touch that has nothing to do: the frog squishes, blinks and springs back. */
    private fun poke() {
        if (!animationsEnabled(context)) return
        AudioAndHapticFeedbackManager.getInstance().performHapticFeedback(this, HapticEvent.KEY_PRESS)
        logoIcon.animate().cancel()
        logoIcon.animate().scaleX(1.18f).scaleY(0.82f).setDuration(90).withEndAction {
            logoIcon.animate().scaleX(1f).scaleY(1f).setDuration(260)
                .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
        }.start()
    }

    private fun onSecondaryClick() {
        when (secondary.tag) {
            R.string.ai_undo -> controller?.undo()
            R.string.ai_open_settings -> latinIme?.launchAiSettings()
            R.string.ai_allow_mic -> {
                hide()
                // once allowed, the frog starts listening by itself: the user has already asked for it
                MicPermissionActivity.onGranted = { helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().startAiVoice() }
                context.startActivity(Intent(context, MicPermissionActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun ripple(shape: GradientDrawable) =
        RippleDrawable(ColorStateList.valueOf(ColorUtils.setAlphaComponent(textColor, 60)), shape, shape)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private class Env(private val latinIme: LatinIME) : AiController.Env {
        override fun config(): AiConfig = AiPrefs.load(latinIme)

        override fun bridge(): EditorTextBridge? {
            // the word being composed lives in the keyboard until committed; the field must hold all the text first
            latinIme.commitTypedForAi()
            return latinIme.currentInputConnection?.let { EditorTextBridge(InputConnectionEditorOps(it)) }
        }

        override fun backend(config: AiConfig): AiBackend =
            OpenAiCompatibleClient(config.baseUrl, config.apiKey, UrlConnectionTransport()) { input, output ->
                AiPrefs.addUsage(latinIme, input, output)
            }

        override fun speech(config: AiConfig, backend: AiBackend): SpeechToText = when {
            // debug builds only: an emulator cannot speak, so a test puts the "spoken" words into a file
            helium314.keyboard.latin.BuildConfig.DEBUG && File(latinIme.filesDir, ScriptedSpeechToText.FILE).exists() ->
                ScriptedSpeechToText(File(latinIme.filesDir, ScriptedSpeechToText.FILE).readText().trim())
            AiPrefs.voiceCannotWork(config) -> FailingSpeechToText(AiException.NoTranscription())
            config.sttMode == SttMode.DEVICE -> {
                val store = SpeechModelStore(File(latinIme.filesDir, SPEECH_MODELS_DIR))
                val language = RichInputMethodManager.getInstance().currentSubtypeLocale.language
                val model = SpeechModels.forLanguage(language, store::isInstalled)
                if (model != null) DeviceSpeechToText(store.dir(model), model, config.autoFinishSeconds)
                else FailingSpeechToText(AiException.NoSpeechModel())
            }
            config.sttMode == SttMode.SYSTEM -> SystemSpeechToText(latinIme, config.autoFinishSeconds, config.quietRestarts)
            // voice may have a provider of its own: the one for text may not transcribe at all
            else -> ApiSpeechToText(
                if (config.sttBaseUrl.isBlank()) backend
                else OpenAiCompatibleClient(config.sttBaseUrl, config.sttApiKey, UrlConnectionTransport()),
                AiPrefs.speechModel(config), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + quietly),
                config.autoFinishSeconds)
        }

        override fun canSend(): Boolean = latinIme.currentInputEditorInfo?.let { canAutoSend(it.imeOptions) } ?: false

        override fun hasMicPermission(): Boolean = MicPermissionActivity.hasMicPermission(latinIme)

        override fun speechLanguageTag(): String? = RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag()
    }

    private companion object {
        /**
         * The last net under everything started from this screen: what slips past the catches is written to the log
         * (its kind only, its text may quote the user) and the keyboard stays open.
         */
        val quietly = CoroutineExceptionHandler { _, e -> Log.e("AiPanelView", "unexpected ${e.javaClass.name}") }
        /** the colour the lessons give to the step about models */
        const val MODEL_ACCENT = 0xFFBA68C8.toInt() // a lighter shade of it: the screen is dark
        const val DONE_CLOSE_MS = 10_000L // long enough to read the result and decide to say more
        const val SENT_CLOSE_MS = 2000L
        const val CROAK_OPEN_MS = 420L
        const val CROAK_CLOSED_MS = 560L
        const val VERB_MS = 2800L
        const val TEXT_FADE_MS = 350L
        const val ENTRY_MS = 650L
        const val RINGS_MS = 2200L
        const val RING_COUNT = 3
        const val ENTRY_FADE_MS = 320L
        const val EXIT_MS = 420L
        const val WASH_ALPHA = 18 // of 255: a hint of green, not a green screen
    }
}
