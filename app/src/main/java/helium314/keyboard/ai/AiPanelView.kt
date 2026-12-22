// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import helium314.keyboard.widgets.KeyboardWidget
import helium314.keyboard.widgets.WidgetChecker
import helium314.keyboard.widgets.WidgetHistory
import helium314.keyboard.widgets.WidgetHost
import helium314.keyboard.widgets.WidgetMaker
import helium314.keyboard.widgets.WidgetPlan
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
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
 * What the screen sets in motion for a state. More words heard while listening are the same scene, and so is the
 * same kind of error; anything else is a new one.
 */
internal fun AiUiState.scene(): Any = when (this) {
    is AiUiState.Listening -> copy(partial = "")
    is AiUiState.Failed -> error::class
    else -> this
}

/**
 * The height the recording screen asks for: what its content [needed], or the most it has [held] since it opened,
 * whichever is more, but never past the room [offered]. A height given to it [exact]ly is taken as it is.
 */
internal fun heldHeight(needed: Int, held: Int, offered: Int, exact: Boolean): Int =
    if (exact) needed else maxOf(needed, minOf(held, offered))

/**
 * Remembers the most room the screen has taken, at one width, and asks for it again (see [heldHeight]). Forgotten
 * when the screen closes, when the phone turns, and when the model list comes or goes: the list can be far taller
 * than the frog, and the keyboard must not stay that tall once the frog is back.
 */
internal class HeightHold {
    private var tallest = 0
    private var atWidth = 0

    fun measure(width: Int, needed: Int, offered: Int, exact: Boolean): Int {
        if (width != atWidth) {
            atWidth = width
            tallest = 0
        }
        val height = heldHeight(needed, tallest, offered, exact)
        tallest = maxOf(tallest, height)
        return height
    }

    fun release() {
        tallest = 0
    }
}

/**
 * How many lines the big words under the frog may take. An error ends with what to do and a result is read once,
 * so they get room to be shown whole; the words being heard keep to three, the newest at the end ([heardTail]).
 */
internal fun statusLines(state: AiUiState): Int = if (state is AiUiState.Listening) 3 else 6

/** The end of what was [heard], at most [max] characters, starting at a whole word, with "…" where the rest was cut. */
internal fun heardTail(heard: String, max: Int): String {
    if (heard.length <= max) return heard
    val from = heard.length - (max - 1)
    val space = heard.indexOf(' ', from - 1)
    val start = if (space in from - 1 until heard.length - 1) space + 1 else from
    return "…" + heard.substring(start)
}

/** Whether the frog's mouth opens and shuts while the model works; with "Remove animations" it is a still frame. */
internal fun croaksWhileWorking(animations: Boolean): Boolean = animations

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
    private var env: Env? = null
    private var mode = VoiceMode.INPUT

    private val title = TextView(context)
    private val logo = FrameLayout(context)
    private val logoIcon = ImageView(context)
    private val status = TextView(context)
    private val hint = TextView(context)
    private val secondary: TextView

    /** the frog breathes, blinks and squats as its face changes */
    private val actor = FrogActor(logo, logoIcon)
    /** the request on its way, circling over the frog */
    private val fly = FrogFly(this)
    /** letters z over the frog that heard nothing and fell asleep */
    private val sleepy = SleepyZ(this, textColor)
    /** the last state's scene; the frog is set going again only when it changes */
    private var shownScene: Any? = null
    /** While the model works the frog croaks: mouth open, mouth closed. */
    private var croakOpen = false
    private val croak = object : Runnable {
        override fun run() {
            croakOpen = !croakOpen
            actor.setFace(if (croakOpen) skin.open else skin.closed, squash = false)
            if (small) mini.frog.setImageResource(if (croakOpen) skin.open else skin.closed)
            postDelayed(this, if (croakOpen) CROAK_OPEN_MS else CROAK_CLOSED_MS)
        }
    }
    private var frogMode = true
    private var skin = FrogSkin.DEFAULT
    private var verbs: FrogVoice.VerbCycler? = null
    private val nextVerb = object : Runnable {
        override fun run() {
            verbs?.let { fadeIn(status); status.text = it.next(); if (small) mini.text.text = status.text }
            postDelayed(this, VERB_MS)
        }
    }
    private val jump = ObjectAnimator.ofFloat(logo, View.TRANSLATION_Y, 0f, -dp(40).toFloat()).apply {
        duration = Motion.LONG
        addUpdateListener { logo.alpha = 1f - it.animatedFraction }
    }
    private val done = TextView(context)
    private val modelChip = LinearLayout(context)
    /** the large line of the chip; a new name rolls in from below, as in the lessons */
    private val modelName = android.widget.TextSwitcher(context)
    private val modelId = TextView(context)
    /** the arrows of the chip: there is nothing to switch or to pick while the subscription answers */
    private val chipSwitch = TextView(context)
    private val chipMore = TextView(context)
    private var shownModel: String? = null
    private val usage = TextView(context)
    private val usagePlate = GradientDrawable()
    private val chipPlate = GradientDrawable()
    private val autoClose = Runnable { hide() }

    // AI-Klava: models and the allowance are changed right here, on a sheet that takes the place of the frog
    private enum class Sheet { MODELS, USAGE, REPORT }
    /** what the complaint is about: taken before the sheet opens, because opening it ends the run and forgets the exchange */
    private var reportExchange: AiController.Exchange? = null
    private var reportAttach = false
    private var reportSent = false
    private var reportNote: String? = null
    private var reportSending = false
    private var listeningHint: CharSequence = ""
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
    /** lighter around the frog, darker at the edges, and a green glow behind it that grows with the voice */
    private val backdrop = PanelBackdrop(context, colors.get(ColorType.MAIN_BACKGROUND))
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
    /** the most room the screen has taken since it opened (see onMeasure) */
    private val heights = HeightHold()

    /**
     * The small frog: started by holding the key, the screen shows only a glowing pill under the toolbar and the
     * keys stay in sight. A tap on the pill, or anything that needs reading or a choice, opens the full screen.
     */
    private var small = false
    private val mini = MiniFrogCard(context).apply {
        visibility = GONE
        setOnClickListener { expand() }
    }
    /** the full screen's own children, and how they stood before the small frog hid them */
    private var fullViews: List<View> = emptyList()
    private val beforeSmall = mutableMapOf<View, Int>()
    private val fullBackground: android.graphics.drawable.Drawable
    private var listenedSince = 0L
    private val tick = object : Runnable {
        override fun run() {
            showMiniLine()
            postDelayed(this, 500)
        }
    }

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        isClickable = true // swallow touches so they do not reach the keys underneath
        visibility = GONE
        // a plain colour on purpose: Colors.setBackground scales a custom background image to the view's size,
        // which is still 0x0 here and crashed the whole keyboard for anyone with a background image set
        fullBackground = ColorDrawable(colors.get(ColorType.MAIN_BACKGROUND))
        background = fullBackground
        setPadding(dp(8), dp(2), dp(8), dp(6))
        // the keyboard window reaches under the system navigation bar; keep the content above it
        ViewCompat.setOnApplyWindowInsetsListener(this) { view, insets ->
            val bottom = insets.getInsets(WindowInsetsCompat.Type.systemBars()).bottom
            view.setPadding(dp(8), dp(2), dp(8), dp(6) + bottom)
            insets
        }

        // the mode as a pill in the middle, where the eye looks first; the cross at the edge
        addView(FrameLayout(context).apply {
            title.apply {
                setTextColor(textColor)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
                compoundDrawablePadding = dp(8)
                setPadding(dp(16), 0, dp(16), 0)
                background = GradientDrawable().apply { setColor(keyColor); cornerRadius = dp(Motion.RADIUS_PILL).toFloat() }
                visibility = INVISIBLE
            }
            // kept clear of the cross on both sides, so it stays in the middle and never runs under it
            addView(title, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, dp(36), Gravity.CENTER)
                .apply { marginStart = dp(48); marginEnd = dp(48) })
            addView(ImageButton(context).apply {
                setImageResource(R.drawable.ic_close)
                setColorFilter(textColor)
                contentDescription = context.getString(R.string.ai_cancel)
                background = ripple(GradientDrawable().apply { setColor(0); cornerRadius = dp(Motion.RADIUS_PILL).toFloat() })
                // from a sheet the cross leads back to the frog, from the frog it closes the screen
                setOnClickListener { if (sheetKind != null) closeSheet() else hide() }
            }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.END or Gravity.CENTER_VERTICAL))
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(48)))

        // Space, not View: a plain View asked to wrap its content takes all the height on offer
        addView(Space(context), LayoutParams(0, 0, 1f))

        logo.apply {
            background = ripple(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0) })
            contentDescription = context.getString(R.string.ai_finish)
            setOnClickListener { if (controller?.state is AiUiState.Listening) controller?.stopListening() else poke() }
            actor.setFace(skin.closed, squash = false)
            addView(logoIcon, FrameLayout.LayoutParams(dp(84), dp(84), Gravity.CENTER))
        }
        addView(logo, LayoutParams(dp(96), dp(96)))

        status.apply {
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            maxLines = SHORT_LINES // set for each state in render
            ellipsize = android.text.TextUtils.TruncateAt.END // if even that is not enough, the cut shows
            setPadding(dp(12), dp(8), dp(12), 0)
        }
        addView(status, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        hint.apply {
            gravity = Gravity.CENTER
            setTextColor(textColor) // the words that say what happens next are read, not glanced at
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setText(R.string.ai_listening_hint)
            setPadding(dp(12), dp(4), dp(12), 0)
            // under a model's answer this line becomes "report this answer"
            setOnClickListener { openReport() }
            isClickable = false
        }
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))

        secondary = TextView(context).apply {
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            background = ripple(GradientDrawable().apply { setColor(keyColor); cornerRadius = dp(Motion.RADIUS_PILL).toFloat() })
            setOnClickListener { onSecondaryClick() }
        }
        addView(secondary, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)).apply { topMargin = dp(8) })

        // AI-Klava: tapping the frog also ends the recording, but a button that says so is what people look for
        done.apply {
            setText(R.string.ai_done_button)
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            setPadding(dp(28), 0, dp(28), 0)
            // darker than the frog itself: white on it reads at 5:1, on the frog's own green only at 3:1
            background = ripple(GradientDrawable().apply {
                setColor(ContextCompat.getColor(context, R.color.ai_frog_dark)); cornerRadius = dp(Motion.RADIUS_PILL).toFloat()
            })
            visibility = GONE
            // while recording it ends the recording; after a slip it tries again; on a result it starts the next
            // one, about the text now in the field
            setOnClickListener {
                val state = controller?.state
                when {
                    state is AiUiState.Listening -> controller?.stopListening()
                    state is AiUiState.Failed && state.error.retryable -> controller?.retry()
                    else -> start()
                }
            }
        }
        // takes exactly the place of the secondary button, so the screen keeps its height
        addView(done, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)).apply { topMargin = dp(8) })

        addView(Space(context), LayoutParams(0, 0, 1f))

        // AI-Klava: which model answers, without a trip to the settings. What it costs is in the settings only
        addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER
            minimumHeight = dp(48)
            // the pill of the lessons, but quiet: the frog is what the eye should find, so only the arrows are purple
            modelChip.apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(40)
                setPadding(dp(14), 0, 0, 0)
                background = ripple(chipPlate.apply {
                    setColor(keyColor); cornerRadius = dp(Motion.RADIUS_PILL).toFloat(); setStroke(dp(2), MODEL_ACCENT)
                })
                setOnClickListener { switchModel() }
                addView(chipSwitch.apply {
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
                addView(chipMore.apply {
                    text = "\u25BE"
                    gravity = Gravity.CENTER
                    setTextColor(textColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                    contentDescription = context.getString(R.string.ai_sheet_models)
                    setOnClickListener { openSheet(Sheet.MODELS) }
                }, LayoutParams(dp(40), LayoutParams.MATCH_PARENT))
                setOnLongClickListener { openSheet(if (bySubscription()) Sheet.USAGE else Sheet.MODELS); true }
            }
            addView(modelChip, LayoutParams(LayoutParams.WRAP_CONTENT, dp(42)))
            // what is left of the allowance, as a small pill beside it
            usage.apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxLines = 1
                gravity = Gravity.CENTER
                setPadding(dp(12), 0, dp(12), 0)
                background = ripple(usagePlate.apply { setColor(keyColor); cornerRadius = dp(14).toFloat() })
                setOnClickListener { openSheet(Sheet.USAGE) }
            }
            addView(usage, LayoutParams(LayoutParams.WRAP_CONTENT, dp(28)).apply { marginStart = dp(10) })
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        addView(sheet, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        fullViews = (0 until childCount).map(::getChildAt)
        addView(mini, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(2) })
    }

    /** Hides the full screen behind the small frog, or brings it back. */
    private fun setSmall(on: Boolean) {
        if (on == small) return
        small = on
        if (on) {
            beforeSmall.clear()
            fullViews.forEach { beforeSmall[it] = it.visibility; it.visibility = GONE }
            background = null
            mini.visibility = VISIBLE
        } else {
            removeCallbacks(tick)
            mini.stopAnimations()
            mini.visibility = GONE
            fullViews.forEach { it.visibility = beforeSmall[it] ?: VISIBLE }
            background = fullBackground
            isClickable = true
        }
    }

    /** From the small frog to the full screen, with what it was showing: the answer, its undo, the error. */
    private fun expand() {
        if (!small || closing) return
        setSmall(false)
        controller?.state?.let(::render)
        // the glow behind the frog comes back as the full screen would show it for this state
        backdrop.fadeTo(if (controller?.state is AiUiState.Listening) 1f else GLOW_RESTING, this)
        if (animationsEnabled(context)) {
            alpha = 0f
            animate().alpha(1f).setDuration(Motion.MEDIUM).start()
        }
    }

    /** The small frog pops out under its key. */
    private fun animateMiniIn() {
        if (!animationsEnabled(context)) return
        mini.alpha = 0f
        mini.scaleX = 0.7f
        mini.scaleY = 0.7f
        mini.translationY = -dp(12).toFloat()
        mini.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0f)
            .setDuration(MINI_IN_MS).setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).start()
    }

    /** "0:04 · Edit": how long it has listened and what the words will do. */
    private fun showMiniLine() {
        val seconds = ((android.os.SystemClock.elapsedRealtime() - listenedSince) / 1000).toInt()
        val what = context.getString(if (mode == VoiceMode.EDIT) R.string.ai_mode_edit else R.string.ai_mode_input)
        mini.line.text = String.format(java.util.Locale.ROOT, "\u25CF %d:%02d  ·  %s", seconds / 60, seconds % 60, what)
    }

    /** What the small frog shows for [state]; false when the state needs the full screen. */
    private fun renderSmall(state: AiUiState): Boolean {
        removeCallbacks(tick)
        mini.setListening(state is AiUiState.Listening)
        // the keys under the pill are held off only while the words are taken and worked on; after that they type
        isClickable = state is AiUiState.Listening || state is AiUiState.Working
        when (state) {
            is AiUiState.Listening -> {
                if (listenedSince == 0L) listenedSince = android.os.SystemClock.elapsedRealtime()
                mini.frog.setImageResource(skin.open)
                tick.run()
            }
            is AiUiState.Working -> {
                listenedSince = 0L
                mini.line.text = title.text
            }
            is AiUiState.Done -> {
                // a note about the subscription, or words put in as heard, are longer than a pill holds
                if (state.plain || subscriptionLine(state) != null) return false
                mini.frog.setImageResource(skin.happy)
                mini.line.text = title.text
            }
            // nothing was heard: a sleepy frog says so and goes away by itself
            is AiUiState.Failed -> if (state.error is AiException.NoSpeech) {
                mini.frog.setImageResource(skin.asleep)
                mini.line.text = ""
            } else return false
            is AiUiState.Idle -> listenedSince = 0L
        }
        mini.text.text = status.text
        mini.text.contentDescription = status.contentDescription
        return true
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
        heights.release() // the list takes the room it needs, not what the frog had
        sheet.visibility = VISIBLE
        sheet.scrollTo(0, 0)
        showTitle(context.getString(when (kind) {
            Sheet.MODELS -> R.string.ai_sheet_models
            Sheet.USAGE -> R.string.ai_sheet_usage
            Sheet.REPORT -> R.string.kva_report_title
        }))
        fillSheet()
        if (providerModels == null) loadModels()
    }

    /** Puts the frog back without starting anything. */
    private fun dropSheet() {
        if (sheetKind == null) return
        sheetKind = null
        heights.release() // and the frog its own again, not the list's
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
        sheetColumn.alpha = 1f
        when (sheetKind) {
            Sheet.MODELS -> fillModels()
            Sheet.REPORT -> fillReport()
            else -> fillUsage()
        }
    }

    private fun openReport() {
        reportExchange = controller?.lastExchange ?: return
        reportAttach = false
        reportSent = false
        reportNote = null
        openSheet(Sheet.REPORT)
    }

    /** Two taps to complain: the line under the answer, then the kind. The texts go along only with the tick. */
    private fun fillReport() {
        if (reportSent) {
            sheetColumn.alpha = 1f
            sheetColumn.addView(sheetText(context.getString(R.string.kva_report_sent), 18f, textColor, bold = true).apply { setPadding(dp(6), dp(12), dp(6), dp(12)) })
            return
        }
        // while the complaint is on its way the cards fade: a second tap would only send it twice
        sheetColumn.alpha = if (reportSending) 0.5f else 1f
        reportNote?.let { sheetColumn.addView(sheetText(it, 15f, textColor).apply { setPadding(dp(6), dp(2), dp(6), dp(8)) }) }
        val tick = sheetCard(selected = reportAttach) { reportAttach = !reportAttach; fillSheet() }
        tick.addView(android.widget.CheckBox(context).apply {
            isChecked = reportAttach
            isClickable = false
            buttonTintList = ColorStateList.valueOf(if (reportAttach) MODEL_ACCENT else hintColor)
        })
        tick.addView(LinearLayout(context).apply {
            orientation = VERTICAL
            addView(sheetText(context.getString(R.string.kva_report_attach), 16f, textColor, bold = true))
            addView(sheetText(context.getString(R.string.kva_report_attach_note), 13f, hintColor))
        }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        sheetColumn.addView(tick, sheetRowParams())
        for ((kind, name) in REPORT_KINDS) {
            val card = sheetCard(selected = false) { sendReport(kind) }
            card.addView(sheetText(context.getString(name), 17f, textColor, bold = true))
            sheetColumn.addView(card, sheetRowParams())
        }
    }

    private fun sendReport(kind: String) {
        if (reportSending) return
        val (request, answer) = reportTexts(reportAttach, reportExchange)
        reportSending = true
        reportNote = null
        fillSheet()
        scope.launch {
            try {
                KvaGateway(KvaBuild.gateway, KvaBuild.appVersion, UrlConnectionTransport()).report(kind, request = request, answer = answer)
                reportSent = true
                reportExchange = null
            } catch (e: AiException) {
                reportNote = e.userMessage(context)
            }
            reportSending = false
            if (sheetKind != Sheet.REPORT) return@launch
            fillSheet()
            if (reportSent) postDelayed(autoClose, SENT_CLOSE_MS)
        }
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
                    showModel()
                    fillSheet()
                }
                card.addView(sheetText(model, 14f, textColor), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
                sheetColumn.addView(card, sheetRowParams())
            }
    }

    private fun fillUsage() {
        val kva = env?.subscription()
        if (kva != null) fillSubscription(kva)
        // the person's own counter, when they have a model of their own beside the subscription or instead of it
        if (kva != null && !AiPrefs.load(context).hasOwnModel) return
        val spent = AiPrefs.usage(context)
        sheetColumn.addView(sheetText(context.getString(R.string.ai_usage_summary, spent.requests, spent.inputTokens + spent.outputTokens), 18f, textColor, bold = true).apply { setPadding(dp(6), dp(if (kva != null) 16 else 4), 0, dp(6)) })
        sheetColumn.addView(sheetText(context.getString(R.string.ai_usage_note), 13f, hintColor).apply { setPadding(dp(6), 0, dp(6), dp(10)) })
        sheetColumn.addView(sheetButton(context.getString(R.string.ai_usage_reset)) { AiPrefs.resetUsage(context); showModelAndUsage(); fillSheet() },
            LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)))
    }

    /** How the subscription stands: the count of the day, when it starts again, and the way to its screen. */
    private fun fillSubscription(state: KvaState) {
        val now = kvaNow()
        val headline = if (state.works) R.string.kva_state_works else R.string.kva_error_ended
        sheetColumn.addView(sheetText(context.getString(headline), 18f, textColor, bold = true).apply { setPadding(dp(6), dp(4), 0, dp(6)) })
        val count = state.kva?.at(now)
        if (state.works && count != null) {
            sheetColumn.addView(sheetText(context.getString(R.string.kva_left, count.left, count.limit), 16f, textColor).apply { setPadding(dp(6), 0, 0, dp(8)) })
            // green: left today, grey: spent
            sheetColumn.addView(LinearLayout(context).apply {
                clipToOutline = true
                background = GradientDrawable().apply { setColor(ColorUtils.setAlphaComponent(textColor, 40)); cornerRadius = dp(6).toFloat() }
                fun part(weight: Int, color: Int) { if (weight > 0) addView(View(context).apply { setBackgroundColor(color) }, LayoutParams(0, LayoutParams.MATCH_PARENT, weight.toFloat())) }
                part(count.left, ContextCompat.getColor(context, R.color.ai_frog))
                part(count.limit - count.left, 0)
            }, LayoutParams(LayoutParams.MATCH_PARENT, dp(12)).apply { marginStart = dp(6); marginEnd = dp(6) })
            sheetColumn.addView(sheetText(context.getString(R.string.kva_resets_in, hoursUntil(count.reset, now)), 13f, hintColor).apply { setPadding(dp(6), dp(8), 0, dp(10)) })
        }
        sheetColumn.addView(sheetButton(context.getString(R.string.ai_llm_subscription)) { latinIme?.launchSubscription() },
            LayoutParams(LayoutParams.WRAP_CONTENT, dp(36)).apply { topMargin = dp(4) })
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
            setColor(keyColor); cornerRadius = dp(Motion.RADIUS_MEDIUM).toFloat()
            if (selected) setStroke(dp(2), MODEL_ACCENT)
        })
        setOnClickListener { onClick() }
    }

    private fun sheetButton(text: CharSequence, onClick: () -> Unit) = TextView(context).apply {
        this.text = text
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(MODEL_ACCENT)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = ripple(GradientDrawable().apply {
            cornerRadius = dp(Motion.RADIUS_PILL).toFloat()
            setColor(0)
            setStroke(dp(1), MODEL_ACCENT)
        })
        setOnClickListener { onClick() }
    }

    private fun choices(current: String) = modelChoices(AiPrefs.roles(context), current, AiPrefs.recentModels(context))

    /** A tap moves to the next model of the round; with only one known, it opens the list to pick another. */
    private fun switchModel() {
        if (bySubscription()) return openSheet(Sheet.USAGE)
        val current = AiPrefs.load(context).model
        val next = nextChoice(choices(current), current)
        if (next == null) return openSheet(Sheet.MODELS)
        AiPrefs.setModel(context, next.model)
        showModel()
    }

    /** The subscription answers the next press: its models are its own, there is nothing to choose. */
    /** The subscription frog is picked: its pill shows, even at zero croaks. */
    private fun bySubscription(): Boolean = env?.subscription() != null && pickedFrog(context) == Frog.KVA

    /** Both views of the rolling name: the hidden one comes back on the next roll with whatever colour it was left. */
    private fun inkModelName(color: Int) {
        for (i in 0 until modelName.childCount) (modelName.getChildAt(i) as? TextView)?.setTextColor(color)
    }

    private fun showModelAndUsage() {
        val kva = env?.subscription()
        val now = kvaNow()
        val subscription = bySubscription()
        chipSwitch.visibility = if (subscription) GONE else VISIBLE
        chipMore.visibility = if (subscription) GONE else VISIBLE
        modelChip.setPadding(dp(14), 0, if (subscription) dp(14) else 0, 0)
        // the count of the day while the subscription is paid for, even at zero; otherwise what the own key has spent
        val count = kva?.takeIf { it.works }?.kva?.at(now)
        chipPlate.setColor(keyColor)
        if (subscription) {
            // one pill, not a "Subscription" pill beside a count pill that both open the same sheet
            val pill = subscriptionPill(context.getString(R.string.ai_llm_subscription), count?.left)
            modelName.inAnimation = null
            modelName.outAnimation = null
            modelName.setCurrentText(pill)
            val warn = count?.let { kvaWarn(it.left, kva.low) }
            chipPlate.setColor(warn?.fill ?: keyColor)
            inkModelName(warn?.ink ?: textColor)
            shownModel = null
            modelId.visibility = GONE
            modelChip.contentDescription = pill
            usage.visibility = GONE
            return
        }
        showModel()
        inkModelName(textColor)
        usage.visibility = VISIBLE
        if (count != null) {
            usage.text = context.getString(R.string.kva_left_short, count.left)
            // few left, or none: a filled plate, so the warning is read at a glance
            val warn = kvaWarn(count.left, kva.low)
            usagePlate.setColor(warn?.fill ?: keyColor)
            usage.setTextColor(warn?.ink ?: modelId.currentTextColor)
            return
        }
        usagePlate.setColor(keyColor)
        val spent = AiPrefs.usage(context)
        usage.text = context.getString(R.string.ai_usage_short, spent.requests, spent.inputTokens + spent.outputTokens)
        usage.setTextColor(modelId.currentTextColor)
    }

    private fun showModel() {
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
    }

    /** The pill at the top: the mode with its sign, or the name of a sheet; hidden until there is something to say. */
    private fun showTitle(text: CharSequence, @androidx.annotation.DrawableRes sign: Int = 0) {
        title.text = text
        val icon = if (sign == 0) null else ContextCompat.getDrawable(context, sign)?.mutate()?.apply {
            setTint(textColor)
            setBounds(0, 0, dp(20), dp(20))
        }
        title.setCompoundDrawablesRelative(icon, null, null, null)
        title.visibility = if (text.isEmpty()) INVISIBLE else VISIBLE
    }

    /** The new name comes up from below while the old one leaves upwards. */
    private fun roll(fromBelow: Boolean) = android.view.animation.AnimationSet(true).apply {
        val from = if (fromBelow) 1f else 0f
        val to = if (fromBelow) 0f else -1f
        addAnimation(android.view.animation.TranslateAnimation(
            android.view.animation.Animation.RELATIVE_TO_SELF, 0f, android.view.animation.Animation.RELATIVE_TO_SELF, 0f,
            android.view.animation.Animation.RELATIVE_TO_SELF, from, android.view.animation.Animation.RELATIVE_TO_SELF, to))
        addAnimation(android.view.animation.AlphaAnimation(if (fromBelow) 0f else 1f, if (fromBelow) 1f else 0f))
        duration = Motion.MEDIUM
    }

    fun attach(latinIme: LatinIME) {
        this.latinIme = latinIme
        val env = Env(latinIme, scope).also { this.env = it }
        controller = AiController(scope, env, ::render).also { it.onLevel = ::onLevel }
    }

    /** Opens the recording screen and starts listening; the controller picks the mode from the text field. */
    fun start(small: Boolean = false) {
        val controller = controller ?: return
        if (controller.state is AiUiState.Listening || controller.state is AiUiState.Working) return
        dropSheet()
        showTitle("") // the mode is known once listening starts
        frogMode = AiPrefs.load(context).frogMode
        skin = FrogSkin.of(context)
        actor.skin = skin
        val pause = AiPrefs.load(context).autoFinishSeconds
        listeningHint = if (pause > 0) context.getString(R.string.ai_listening_hint_auto, pause) else context.getString(R.string.ai_listening_hint)
        showModelAndUsage()
        val wasShown = visibility == VISIBLE && !closing
        cancelEntryExit()
        // a screen already open keeps its size: the small frog never shrinks the full one
        if (!wasShown) setSmall(small)
        listenedSince = 0L
        visibility = VISIBLE
        requestApplyInsets()
        if (!wasShown) { if (this.small) animateMiniIn() else animateIn() }
        controller.start()
    }

    /**
     * KvaKlava widgets: "Переделать" above a widget the frog just made. The frog listens, and whatever is said
     * is a change to that widget: the person need not say "виджет" or its name again.
     */
    fun startWidgetRedo(file: String) {
        val controller = controller ?: return
        val page = KeyboardWidget.all(context).firstOrNull { it.isUser && it.file == file }?.userFile?.readText() ?: return
        start()
        controller.redoNext(AiController.WidgetTarget(file, page))
        if (controller.isRedo) status.setText(R.string.widgets_redo_listening)
    }

    val isListening: Boolean get() = controller?.state is AiUiState.Listening

    /** The run of a held frog key: the same work as the screen's, shown only on the key itself. */
    private var held: AiController? = null

    /**
     * The frog key is held with the subscription or the key frog picked: listens while it is held, then dictates,
     * does what was asked, or changes the text in the field, without opening the screen. [look] tells the key
     * what to show; a failure is also said in a short message.
     * @return false when nothing was started; the reason has been shown
     */
    fun startHeld(look: (HeldLook) -> Unit): Boolean {
        val env = env ?: return false
        val latinIme = latinIme ?: return false
        if (held != null || controller?.state is AiUiState.Listening || controller?.state is AiUiState.Working) return false
        if (!MicPermissionActivity.hasMicPermission(latinIme)) {
            latinIme.startActivity(android.content.Intent(latinIme, MicPermissionActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        hide()
        val run = AiController(scope, env) { state ->
            when (state) {
                is AiUiState.Listening -> look(HeldLook.SINGING)
                is AiUiState.Working -> look(HeldLook.THINKING)
                is AiUiState.Done -> {
                    held = null
                    val missed = state.missed
                    if (missed == null) look(HeldLook.HAPPY)
                    else {
                        // the words went in as heard: the key frowns and the reason is said
                        look(HeldLook.FAILED)
                        helium314.keyboard.keyboard.KeyboardSwitcher.getInstance()
                            .showToast(context.getString(R.string.ai_done_as_heard, missed.userMessage(context)), true)
                    }
                }
                is AiUiState.Failed -> {
                    held = null
                    look(HeldLook.FAILED)
                    helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().showToast(state.error.userMessage(context), true)
                }
                AiUiState.Idle -> Unit
            }
        }
        held = run
        run.start()
        return held === run && run.state is AiUiState.Listening
    }

    /** The held key was let go: what was heard is used. */
    fun stopHeld() {
        held?.stopListening()
    }

    /** The keyboard went away: the microphone and the request stop, nothing is written. */
    fun cancelHeld() {
        val run = held ?: return
        held = null
        run.cancel()
    }

    /** A swipe left on the frog: the screen opens straight on the count of croaks; nothing listens, nothing is sent. */
    fun showKvaSheet() {
        val controller = controller ?: return
        if (controller.state is AiUiState.Listening || controller.state is AiUiState.Working) return
        skin = FrogSkin.of(context)
        showModelAndUsage()
        val wasShown = visibility == VISIBLE && !closing
        cancelEntryExit()
        visibility = VISIBLE
        requestApplyInsets()
        if (!wasShown) animateIn()
        openSheet(Sheet.USAGE)
    }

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
        if (small) {
            removeCallbacks(tick)
            if (!animationsEnabled(context)) return finishHide()
            closing = true
            mini.animate().alpha(0f).scaleX(0.7f).scaleY(0.7f).translationY(-dp(12).toFloat())
                .setDuration(MINI_OUT_MS).setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction { finishHide() }.start()
            return
        }
        val target = frogKeyOffset()
        if (target == null || !animationsEnabled(context)) return finishHide()
        // the frog shrinks back into its key, then the screen fades
        closing = true
        letFrogOut(true)
        logoIcon.animate().translationX(target[0]).translationY(target[1]).scaleX(target[2]).scaleY(target[2])
            .setDuration(Motion.LONG).setInterpolator(Motion.exit()).start()
        backdrop.fadeTo(0f, this)
        animate().alpha(0f).setStartDelay(Motion.LONG / 2).setDuration(Motion.LONG / 2).withEndAction { finishHide() }.start()
    }

    private fun finishHide() {
        heights.release()
        dropSheet()
        cancelEntryExit()
        backdrop.cancel()
        backdrop.strength = 0f
        visibility = GONE
        setSmall(false)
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
        animate().alpha(1f).setDuration(Motion.MEDIUM).setInterpolator(Motion.enter()).start()
        post {
            val start = frogKeyOffset() ?: return@post
            logoIcon.translationX = start[0]
            logoIcon.translationY = start[1]
            logoIcon.scaleX = start[2]
            logoIcon.scaleY = start[2]
            logoIcon.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                .setDuration(Motion.LONG).setInterpolator(Motion.spring(1.3f)).withEndAction { letFrogOut(false) }.start()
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
        mini.animate().cancel()
        mini.alpha = 1f
        mini.scaleX = 1f
        mini.scaleY = 1f
        mini.translationY = 0f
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
        mini.level = level
    }

    /** After an answer the small frog on the toolbar hops once: "done, that was me". */
    private fun wink() {
        if (!animationsEnabled(context)) return
        val key = rootView.findViewWithTag<View>(ToolbarKey.AI)?.takeIf { it.isShown } ?: return
        key.animate().cancel()
        key.animate().scaleX(1.4f).scaleY(1.4f).rotation(-18f).setDuration(Motion.SHORT).withEndAction {
            key.animate().scaleX(1f).scaleY(1f).rotation(0f).setDuration(Motion.LONG).setInterpolator(Motion.spring(3f)).start()
        }.start()
    }

    override fun dispatchDraw(canvas: android.graphics.Canvas) {
        if (logo.isVisible && logo.width > 0) backdrop.draw(canvas, width, height,
            logo.left + logo.width / 2f, logo.top + logo.height / 2f, logo.width.toFloat(), level)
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
        // the fly's round: its far half under the label over the frog's head, its near half in front of the frog
        drawFly(canvas, behind = true)
        super.dispatchDraw(canvas)
        drawFly(canvas, behind = false)
        if (logo.isVisible && logo.width > 0) sleepy.draw(canvas, logo.left + logo.width / 2f, logo.top.toFloat(), logo.width.toFloat())
    }

    private fun drawFly(canvas: android.graphics.Canvas, behind: Boolean) {
        if (!logo.isVisible || logo.width == 0) return
        val top = logo.top.toFloat()
        fly.draw(canvas, logo.left + logo.width / 2f, top, logo.width.toFloat(), top + logoIcon.top + logoIcon.height * MOUTH, behind)
    }

    override fun verifyDrawable(who: android.graphics.drawable.Drawable): Boolean = fly.owns(who) || super.verifyDrawable(who)

    /**
     * The screen can need more room than the keys it lies over, and the keyboard then grows with it. While the frog
     * works a new line comes every second or two, one shorter, one longer; a screen that followed each of them would
     * make the whole keyboard bob. So it grows when it must and shrinks back only when it closes or turns.
     */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val mode = MeasureSpec.getMode(heightMeasureSpec)
        val offered = if (mode == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(heightMeasureSpec)
        val height = heights.measure(measuredWidth, measuredHeight, offered, mode == MeasureSpec.EXACTLY)
        if (height != measuredHeight) setMeasuredDimension(measuredWidth, height)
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
        backdrop.cancel()
        finishHide()
    }

    /** Everything stops and the frog sits still with its resting face. */
    private fun stopAnimations() {
        stopLoops()
        fly.stop()
        croakOpen = false
        actor.setFace(skin.closed, squash = false)
        shownScene = null
    }

    /** What one scene keeps going stops; the fly is left to finish its own story. */
    private fun stopLoops() {
        if (rings.isRunning) { rings.cancel(); invalidate() }
        level = 0f
        jump.cancel()
        removeCallbacks(croak)
        removeCallbacks(nextVerb)
        verbs = null
        sleepy.stop()
        actor.rest()
        logo.alpha = 1f
    }

    private fun render(state: AiUiState) {
        removeCallbacks(autoClose)
        val scene = state.scene()
        val newScene = scene != shownScene
        shownScene = scene
        if (sheetKind != null) return stopAnimations() // a sheet is open: the frog is not on screen
        if (newScene) act(state)
        if (state is AiUiState.Done || state is AiUiState.Failed) showModel()
        // while it listens a tap ends the recording; otherwise the frog just reacts to being touched
        logo.isClickable = state is AiUiState.Listening || (frogMode && state !is AiUiState.Idle)
        if (newScene && state is AiUiState.Listening) {
            mode = state.mode
            if (state.mode == VoiceMode.EDIT) showTitle(context.getString(R.string.ai_mode_edit), R.drawable.ic_edit)
            else showTitle(context.getString(R.string.ai_mode_input), R.drawable.ic_ai_mic)
        }
        // under an answer a model gave, the hint's line is the way to complain about that answer
        val canReport = state is AiUiState.Done && KvaBuild.available && controller?.lastExchange != null
        hint.visibility = if (state is AiUiState.Listening || canReport) VISIBLE else INVISIBLE
        hint.text = if (canReport) context.getString(R.string.kva_report) else listeningHint
        hint.paintFlags = if (canReport) hint.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            else hint.paintFlags and android.graphics.Paint.UNDERLINE_TEXT_FLAG.inv()
        hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (canReport) 14f else 12f)
        hint.setPadding(dp(12), dp(if (canReport) 8 else 2), dp(12), dp(if (canReport) 8 else 0))
        hint.isClickable = canReport
        // after a result the same green button offers the next step: speak again, now about what was just written
        val sayMore = state is AiUiState.Done && !state.sent
        // a slip of the voice or the network gets the green button too: one tap and the frog tries again
        val retry = state is AiUiState.Failed && state.error.retryable
        if (retry && done.visibility != VISIBLE) fadeIn(done)
        done.visibility = if (state is AiUiState.Listening || sayMore || retry) VISIBLE else GONE
        done.setText(when {
            retry -> R.string.ai_try_again
            state is AiUiState.Done && state.question != null -> R.string.widgets_answer // the frog asked: the next words are the answer
            sayMore -> R.string.ai_say_more
            else -> R.string.ai_done_button
        })

        if (state !is AiUiState.Listening || state.partial.isEmpty()) fadeIn(status)
        // the frog's own question and its "a widget cannot do that" are sentences from the model, not one short line
        status.maxLines = if ((state is AiUiState.Done && (state.question != null || state.widget != null)) ||
            (state is AiUiState.Failed && state.error is AiException.WidgetCannot)) LONG_LINES else SHORT_LINES
        val kvaLine = (state as? AiUiState.Done)?.let(::subscriptionLine)
        status.text = when (state) {
            is AiUiState.Idle -> ""
            is AiUiState.Listening -> heardTail(state.partial, heardRoom()).ifEmpty {
                if (controller?.isRedo == true) context.getString(R.string.widgets_redo_listening) else when (state.mode) {
                    VoiceMode.INPUT -> context.getString(R.string.ai_listening_input)
                    VoiceMode.EDIT -> context.getString(R.string.ai_listening_edit)
                }
            }
            is AiUiState.Working -> plainWorkingText(state.label)
            is AiUiState.Done -> kvaLine ?: when {
                // KvaKlava widgets: the frog's one question, or what happened to the widget, in plain words in every mode
                state.question != null -> state.question
                state.widget != null -> widgetLines(state)
                state.sent -> context.getString(R.string.ai_done_sent)
                state.missed != null -> context.getString(R.string.ai_done_as_heard, errorText(state.missed))
                state.plain -> context.getString(R.string.ai_done_plain)
                !frogMode -> context.getString(R.string.ai_done)
                state.croak != null -> context.getString(R.string.ai_done_croak, state.croak)
                else -> FrogVoice.doneWord(resources.getStringArray(R.array.ai_frog_done).toList())
            }
            is AiUiState.Failed -> errorText(state.error)
        }

        // screen readers always get the plain words; the frog verbs are only for the eyes
        status.contentDescription = when (state) {
            is AiUiState.Working -> plainWorkingText(state.label)
            is AiUiState.Failed -> state.error.userMessage(context)
            is AiUiState.Done -> state.question ?: if (state.widget != null) widgetLines(state)
                else if (state.missed != null) context.getString(R.string.ai_done_as_heard, state.missed.userMessage(context))
                else if (state.sent || state.plain || kvaLine != null) null else context.getString(R.string.ai_done)
            else -> null
        }
        if (newScene && frogMode && state is AiUiState.Working) {
            verbs = FrogVoice.VerbCycler(resources.getStringArray(verbsFor(state.label)).toList())
            nextVerb.run()
        }

        val secondaryLabel = when {
            state is AiUiState.Done && state.canUndo -> R.string.ai_undo
            state is AiUiState.Failed && (state.error is AiException.NoApiKey || state.error is AiException.NoTranscription ||
                state.error is AiException.NoSpeechModel || state.error is AiException.NeedsPlan) ->
                R.string.ai_open_settings
            state is AiUiState.Failed && state.error is AiException.MicPermission -> R.string.ai_allow_mic
            // the two refusals that the subscription's screen can mend: enter the code again, or see how it stands
            state is AiUiState.Failed && state.error is AiException.Subscription &&
                (state.error.problem == KvaProblem.ENDED || state.error.problem == KvaProblem.DEVICE_OFF) -> R.string.ai_llm_subscription
            else -> null
        }
        if (secondaryLabel != null && secondary.visibility != VISIBLE) fadeIn(secondary)
        secondary.visibility = if (secondaryLabel != null) VISIBLE else if (state is AiUiState.Listening || retry) GONE else INVISIBLE
        secondary.tag = secondaryLabel
        if (secondaryLabel != null) secondary.setText(secondaryLabel)

        if (small) {
            if (renderSmall(state)) {
                fullViews.forEach { it.visibility = GONE } // what was set above belongs to the full screen
                // a short look is enough on the pill; a tap on it opens the full screen with undo and "say more"
                if (isVisible) when (state) {
                    is AiUiState.Done -> postDelayed(autoClose, if (state.sent) SENT_CLOSE_MS else MINI_DONE_MS)
                    is AiUiState.Failed -> postDelayed(autoClose, MINI_DONE_MS)
                    is AiUiState.Idle -> post(autoClose)
                    else -> Unit
                }
                return
            }
            return expand() // renders again, now in full
        }
        // a result needs no tap to get back to typing; an error stays until it is read
        if (isVisible) when (state) {
            // the note about the key is longer than "Done" and needs time to be read
            is AiUiState.Done -> postDelayed(autoClose, when {
                state.sent -> SENT_CLOSE_MS
                // a question waits for its answer; closing drops it, so it gets the long stay
                state.plain || kvaLine != null || state.question != null -> DONE_CLOSE_MS * 3
                // the new widget is open under this screen with its own bar: get out of its way
                state.widget != null && state.widgetNote != WidgetNote.REVERTED && !state.widgetDoubt -> WIDGET_CLOSE_MS
                else -> DONE_CLOSE_MS
            })
            is AiUiState.Idle -> post(autoClose) // after undo, or a cancelled run
            else -> Unit
        }
    }

    /** What happened to the widget: made, changed or a step back, then what is left and what the check found. */
    private fun widgetLines(state: AiUiState.Done): String = listOfNotNull(
        context.getString(when (state.widgetNote) {
            WidgetNote.MADE -> R.string.widgets_made
            WidgetNote.CHANGED -> R.string.widgets_changed
            WidgetNote.REVERTED -> R.string.widgets_reverted
        }, state.widget),
        context.getString(R.string.widgets_steps_left, state.stepsBack).takeIf { state.widgetNote == WidgetNote.REVERTED },
        // with a doubt the words about it matter more; what is left stays on the bar above the widget
        state.widgetLeft?.takeIf { !state.widgetDoubt }?.let { context.getString(R.string.widgets_left, it.first, it.second) },
        context.getString(R.string.widgets_doubt).takeIf { state.widgetDoubt },
    ).joinToString("\n")

    /**
     * The subscription is switched on, and this press was done without it: why, and who did it instead.
     * With the person's own key it is said once per occasion; with nobody to ask, every time, since the words went in raw.
     */
    private fun subscriptionLine(state: AiUiState.Done): String? {
        if (state.sent) return null
        val note = env?.noteToSay(state.plain) ?: return null
        val why = context.getString(if (note == KvaNote.ENDED) R.string.kva_error_ended else R.string.kva_out_today)
        return why + "\n" + context.getString(if (state.plain) R.string.kva_as_heard else R.string.kva_by_key)
    }

    /**
     * Sets the frog going for a new scene. Words heard while listening are not a new scene, so breathing, rings
     * and blinking run on undisturbed while the recognizer sends them.
     */
    private fun act(state: AiUiState) {
        stopLoops()
        val still = !animationsEnabled(context)
        when (state) {
            is AiUiState.Listening -> {
                winkOnClose = false
                fly.stop()
                actor.setFace(skin.closed, squash = true)
                actor.live(blinking = true)
                backdrop.fadeTo(1f, this)
                if (!still) rings.start()
            }
            is AiUiState.Working -> {
                actor.live(blinking = false)
                // the fly is the request on its way; it keeps circling when transcribing turns into thinking
                if (frogMode && !fly.isFlying) fly.circle(still)
                // without animations the frog waits with its mouth open: working, but not moving
                if (croaksWhileWorking(!still)) post(croak) else actor.setFace(skin.open, squash = false)
            }
            is AiUiState.Done -> if (state.missed != null) {
                // the words are in, but the model was not reached: the frog is not pleased with itself
                actor.live(blinking = false)
                fly.flyAway()
                actor.setFace(skin.sad, squash = true)
                if (isVisible) croakFeedback(1)
            } else {
                winkOnClose = true
                actor.live(blinking = false)
                fun cheer(caught: Boolean) {
                    actor.setFace(skin.happy, squash = true)
                    if (state.sent) jump.start() else if (caught) actor.hop()
                }
                if (fly.isFlying) {
                    actor.setFace(skin.open, squash = false) // the tongue comes out of an open mouth
                    fly.catchIt { cheer(caught = true) }
                } else cheer(caught = false)
                if (isVisible) croakFeedback(if (state.sent) 3 else 2)
            }
            is AiUiState.Failed -> {
                // one tap for "no", two for "done", three for "sent": the result is felt without looking
                if (isVisible && state.error !is AiException.MicPermission) croakFeedback(1)
                fly.flyAway()
                actor.setFace(when (state.error) {
                    is AiException.NoSpeech -> skin.asleep
                    is AiException.MicPermission -> skin.closed // a request, not a failure: the frog is calm
                    else -> skin.sad
                }, squash = true)
                actor.live(blinking = state.error is AiException.MicPermission)
                if (state.error is AiException.NoSpeech) sleepy.start(still)
            }
            is AiUiState.Idle -> fly.stop()
        }
        if (state !is AiUiState.Listening && state !is AiUiState.Idle) backdrop.fadeTo(GLOW_RESTING, this)
    }

    /**
     * About how many characters fit in the status's lines at its width and size; a little short rather than over,
     * so the newest words are never the ones cut. Before the first layout: everything.
     */
    private fun heardRoom(): Int {
        val width = status.width - status.paddingLeft - status.paddingRight
        if (width <= 0) return Int.MAX_VALUE
        return (width / (status.textSize * CHAR_WIDTH_EM)).toInt() * statusLines(AiUiState.Listening(mode, ""))
    }

    /** New words and buttons drift in softly instead of popping up. */
    private fun fadeIn(view: View) {
        if (!animationsEnabled(context)) return
        view.animate().cancel()
        view.alpha = 0f
        view.translationY = dp(4).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(Motion.MEDIUM).setInterpolator(Motion.enter()).start()
    }

    /** An error in the frog's own words while frog mode is on, otherwise in plain words. */
    private fun errorText(error: AiException): String =
        FrogVoice.errorLine(error)?.takeIf { frogMode }?.let { context.getString(it) } ?: error.userMessage(context)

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
        logoIcon.animate().scaleX(1.18f).scaleY(0.82f).setDuration(Motion.Frog.SQUISH).withEndAction {
            logoIcon.animate().scaleX(1f).scaleY(1f).setDuration(Motion.MEDIUM).setInterpolator(Motion.spring(3f)).start()
        }.start()
    }

    private fun onSecondaryClick() {
        when (secondary.tag) {
            R.string.ai_undo -> controller?.undo()
            R.string.ai_open_settings -> latinIme?.launchAiSettings()
            R.string.ai_llm_subscription -> latinIme?.launchSubscription()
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

    private class Env(private val latinIme: LatinIME, private val scope: CoroutineScope) : AiController.Env {
        private val store = kvaStore(latinIme)
        /** who answers the press under way */
        private var sources: FrogSources? = null
        /** the subscription is switched on, but the press under way is done without it: why */
        private var note: KvaNote? = null
        private var occasion = ""
        private var said: Boolean? = null

        /** What the phone knows of its subscription; null in a build without one, or while the device is not switched on. */
        fun subscription(): KvaState? = if (KvaBuild.available) store.state().takeIf { it.on } else null

        /** See [subscriptionLine]. Asked more than once for the same press, it answers the same. */
        fun noteToSay(plain: Boolean): KvaNote? {
            val note = note ?: return null
            if (plain) return note
            return note.takeIf { said ?: store.shouldSay(occasion).also { said = it } }
        }

        override fun config(): AiConfig = AiPrefs.load(latinIme)

        override fun bridge(): EditorTextBridge? {
            // the word being composed lives in the keyboard until committed; the field must hold all the text first
            latinIme.commitTypedForAi()
            return latinIme.currentInputConnection?.let { EditorTextBridge(InputConnectionEditorOps(it)) }
        }

        /** the picked frog decides; the subscription frog goes on even when it cannot answer, to say why */
        override fun canAskModel(config: AiConfig): Boolean = when (pickedFrog(latinIme)) {
            Frog.KVA -> KvaBuild.available && store.state().on
            Frog.OWN_KEY -> config.hasOwnModel
            Frog.DICTATION -> false
        }

        override fun backend(config: AiConfig): AiBackend {
            val now = kvaNow()
            val state = if (KvaBuild.available) store.state() else KvaState()
            val frog = pickedFrog(latinIme)
            note = if (frog == Frog.KVA) kvaNote(state, now) else null
            occasion = when (note) {
                KvaNote.ENDED -> "ended:${state.licence?.periodEnd}"
                KvaNote.OUT -> "out:${state.kva?.at(now)?.reset}"
                null -> ""
            }
            said = null
            if (needsCheck(state) && store.dueForCheck(now)) askHowItStands()
            val press = store.sources(config, now, UrlConnectionTransport(), frog) { input, output -> AiPrefs.addUsage(latinIme, input, output) }
            sources = press
            // the subscription frog cannot answer: it says why, and the person's key is not touched
            if (frog == Frog.KVA && press.source == TextSource.NONE)
                throw AiException.Subscription(if (note == KvaNote.OUT) KvaProblem.KVA_OUT else KvaProblem.ENDED, state.kva?.at(now)?.reset ?: 0)
            val real = press.text
            if (!helium314.keyboard.latin.BuildConfig.DEBUG) return real
            // debug builds only: a test puts the model's next answer into a file, as it does for speech,
            // so a broken widget can be handed to the check on purpose; the file is used once
            val script = java.io.File(latinIme.filesDir, "test_widget.html")
            return object : AiBackend by real {
                override suspend fun complete(model: String, system: String, user: String): String =
                    if (script.exists()) script.readText().also { script.delete() } else real.complete(model, system, user)
                override suspend fun completeWithImage(model: String, system: String, user: String, image: ByteArray, type: String): String =
                    if (script.exists()) script.readText().also { script.delete() } else real.completeWithImage(model, system, user, image, type)
            }
        }

        /** The subscription may have been paid for again; this press goes on without waiting for the answer. */
        private fun askHowItStands() {
            scope.launch {
                try {
                    KvaSession(KvaGateway(KvaBuild.gateway, KvaBuild.appVersion, UrlConnectionTransport()), store).refresh()
                } catch (e: AiException) {
                    // asked again in an hour
                }
            }
        }

        override fun speech(config: AiConfig, backend: AiBackend): SpeechToText {
            helium314.keyboard.widgets.WidgetHost.cancelListening() // one microphone: the frog takes it from a widget
            helium314.keyboard.widgets.WidgetHost.stopSpeaking() // and must not hear a widget reading aloud
            val bySubscription = sources?.source == TextSource.SUBSCRIPTION
            // the subscription frog hears by subscription too; the key frog never sends sound to the subscription
            val mode = if (bySubscription) SttMode.SUBSCRIPTION else voiceMode(config.sttMode, false, store.voiceBefore)
            return when {
                // debug builds only: an emulator cannot speak, so a test puts the "spoken" words into a file
                helium314.keyboard.latin.BuildConfig.DEBUG && File(latinIme.filesDir, ScriptedSpeechToText.FILE).exists() ->
                    ScriptedSpeechToText(File(latinIme.filesDir, ScriptedSpeechToText.FILE).readText().trim())
                mode == SttMode.SUBSCRIPTION -> ApiSpeechToText(
                    backend, KVA_VOICE_MODEL, CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + quietly), config.autoFinishSeconds)
                AiPrefs.voiceCannotWork(config.copy(sttMode = mode)) -> FailingSpeechToText(AiException.NoTranscription())
                mode == SttMode.DEVICE -> {
                    val store = SpeechModelStore(File(latinIme.filesDir, SPEECH_MODELS_DIR))
                    val language = RichInputMethodManager.getInstance().currentSubtypeLocale.language
                    val model = SpeechModels.forLanguage(language, store::isInstalled)
                    if (model != null) DeviceSpeechToText(store.dir(model), model, config.autoFinishSeconds)
                    else FailingSpeechToText(AiException.NoSpeechModel())
                }
                mode == SttMode.SYSTEM -> SystemSpeechToText(latinIme, config.autoFinishSeconds, config.quietRestarts)
                // the person's own provider, with their key: never the subscription's server
                else -> ApiSpeechToText(
                    sources?.providerVoice ?: backend,
                    AiPrefs.speechModel(config), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + quietly),
                    config.autoFinishSeconds)
            }
        }

        override fun canSend(): Boolean = latinIme.currentInputEditorInfo?.let { canAutoSend(it.imeOptions) } ?: false

        override fun hasMicPermission(): Boolean = MicPermissionActivity.hasMicPermission(latinIme)

        override fun speechLanguageTag(): String? = RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag()

        // widgets come with Ква+ or an own key; the old demo plans picked in the settings are not asked any more
        override fun widgetBlocked(): AiException? = frogsOn(latinIme).let { frogs ->
            if (helium314.keyboard.widgets.WidgetPlan.mayMake(Frog.KVA in frogs, Frog.OWN_KEY in frogs)) null
            else AiException.NeedsPlan(usedUp = false)
        }

        private fun userWidget(file: String) = KeyboardWidget.all(latinIme).firstOrNull { it.isUser && it.file == file }

        override fun saveWidget(html: String, changed: AiController.WidgetTarget?, doubt: Boolean): String? {
            val made = changed == null || changed.builtIn
            // one of the app's own: the app's file is not the person's to change, they get a copy under its own name
            val page = if (changed?.builtIn != true) html else {
                val builtIn = KeyboardWidget.all(latinIme).firstOrNull { !it.isUser && it.file == changed.file } ?: return null
                WidgetMaker.withTitle(html, latinIme.getString(R.string.widgets_own_copy, builtIn.title))
            }
            val replaced = !made || WidgetMaker.replaces(latinIme, page)
            val widget = (if (made) WidgetMaker.save(latinIme, page) else userWidget(changed!!.file)?.let { WidgetMaker.saveChange(latinIme, it, page) })
                ?: return null
            WidgetPlan.spend(latinIme)
            WidgetHost.preview(widget, made, widgetsLeft(), replaced, doubt)
            return widget.title
        }

        override fun widgetToChange(words: String): AiController.WidgetTarget? =
            WidgetMaker.target(latinIme, words)?.let { AiController.WidgetTarget(it.file, it.html(latinIme), builtIn = !it.isUser) }

        override fun revertWidget(words: String): Pair<String, Int>? {
            val back = WidgetMaker.target(latinIme, words)?.let { WidgetMaker.revert(latinIme, it) } ?: return null
            WidgetHost.reload(back)
            if (!WidgetHost.isOpen(back)) WidgetHost.showMenu()
            return back.title to (back.userFile?.let { WidgetHistory(it).steps() } ?: 0)
        }

        override fun namesWidget(words: String): Boolean = WidgetMaker.namesWidget(words, KeyboardWidget.all(latinIme).map { it.title })

        override suspend fun checkWidget(html: String): List<String> = WidgetChecker.problems(latinIme, html)

        override fun widgetModel(): String = WidgetMaker.modelFor(AiPrefs.roles(latinIme), config().model)

        override fun widgetsLeft(): Pair<Int, Int>? = null // no monthly count until the limits (М10.4) are decided

        override fun takeWidgetPicture(): Pair<ByteArray, String>? = helium314.keyboard.widgets.WidgetFrogPicture.take(latinIme)

        override fun frogCommands(): String = helium314.keyboard.widgets.FrogCommands.let { it.promptPart(it.all(latinIme)) }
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
        const val WIDGET_CLOSE_MS = 3500L
        const val SHORT_LINES = 3
        const val LONG_LINES = 6
        /** an average letter's width in the status, as a share of its size, rounded up for word wrap */
        const val CHAR_WIDTH_EM = 0.62f
        const val CROAK_OPEN_MS = 420L
        const val CROAK_CLOSED_MS = 560L
        const val VERB_MS = 2800L
        const val RINGS_MS = 2200L
        const val RING_COUNT = 3
        const val MINI_IN_MS = 380L
        const val MINI_OUT_MS = 220L
        const val MINI_DONE_MS = 2500L
        /** the glow once the frog has stopped listening: still there, but no longer saying "I hear you" */
        const val GLOW_RESTING = 0.35f
        /** how far down the frog's face its mouth is, for the tongue */
        const val MOUTH = 0.66f
    }
}
