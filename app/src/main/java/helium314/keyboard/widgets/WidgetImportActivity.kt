// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: brings a widget file in from the file picker or from another app

package helium314.keyboard.widgets

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.Window
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import helium314.keyboard.latin.utils.locale

/**
 * Brings a widget file into the keyboard. Two ways in:
 *  - the "Add file" chip in the "+" menu: a keyboard cannot open a file picker itself, so this invisible screen does;
 *  - "Open with" / "Share" from another app, e.g. a file a friend sent in Telegram.
 * Either way the file is somebody's program, so nothing is kept until the person has seen a card about it
 * ([WidgetIncoming]) and said yes. Then the file is copied into the app's own storage, so it keeps working
 * after the original is gone.
 */
class WidgetImportActivity : Activity() {

    /** the file the card is about, until the person answers; kept when the screen is built again */
    private var pending: Uri? = null
    private var picking = false
    private var dialog: Dialog? = null
    /** the showcase is open here: 0 for its list, a widget's number for its card, -1 when it is not */
    private var showcase = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            @Suppress("DEPRECATION") val uri = savedInstanceState.getParcelable<Uri>(PENDING)
            picking = savedInstanceState.getBoolean(PICKING)
            showcase = savedInstanceState.getInt(SHOWCASE, -1)
            when {
                showcase == 0 -> openList()
                showcase > 0 -> openWidget(showcase)
                uri != null -> ask(uri)
                picking -> Unit // the picker is still open; its answer comes to onActivityResult
                else -> finish() // the card was answered before the screen was built again: nothing is left to show
            }
            return
        }
        if (intent?.action == ACTION_SHOWCASE) return openList()
        // a showcase link: from the site's button, or from a QR code through App Links
        val number = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data?.let { Showcase.idFromLink(it) }
        if (number != null) return openWidget(number)
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.scheme in setOf("https", "kvaklava")) return say("Этого виджета нет в витрине")
        val shared = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> @Suppress("DEPRECATION") (intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            else -> null
        }
        if (shared != null) {
            ask(shared)
            return
        }
        // html files often come without a proper type, so the picker shows everything and the content decides
        val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        picking = true
        startActivityForResult(pick, PICK)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putParcelable(PENDING, pending)
        outState.putBoolean(PICKING, picking)
        outState.putInt(SHOWCASE, showcase)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        picking = false
        val uri = data?.data
        if (requestCode == PICK && resultCode == RESULT_OK && uri != null) ask(uri) else finish()
    }

    override fun onDestroy() {
        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        super.onDestroy()
    }

    /** Reads the file and shows the card about it; the file is kept only on «Добавить». */
    private fun ask(uri: Uri) {
        // only through another app's own door: never a path the keyboard would open with its own rights
        val ownProvider = uri.authority?.let { packageManager.resolveContentProvider(it.substringAfter('@'), 0)?.packageName } == packageName
        if (!WidgetRules.mayImportFrom(uri.scheme, ownProvider)) return say("Не получилось открыть файл")
        pending = uri
        // the name the person sees, not the picker's inner id (which looks like "document:42")
        val name = runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
            ?: uri.lastPathSegment?.substringAfterLast('/') ?: "widget.html"
        val bytes = try {
            // one byte past the largest file taken: enough to know it is too large, and no more is ever held
            contentResolver.openInputStream(uri)?.use { with(WidgetNet) { it.readUpTo(WidgetRules.MAX_IMPORT_BYTES + 1) } } ?: error("no file")
        } catch (e: Exception) {
            return say("Не получилось открыть файл")
        }
        if (bytes.size > WidgetRules.MAX_IMPORT_BYTES) return say("Файл слишком большой: больше одного мегабайта")
        val text = bytes.toString(Charsets.UTF_8)
        when (ModuleFile.kindOf(name, text, bytes.size) { helium314.keyboard.latin.utils.LayoutUtilsCustom.checkLayout(it, this) }) {
            ModuleFile.Kind.SHORTCUTS -> return askSet("✂️  Сокращения", KvaShortcuts.parse(text),
                "Каждое сработает, когда напишешь двоеточие и слово, например «:адрес», и пробел.") { KvaShortcuts.add(this, it) }
            ModuleFile.Kind.COMMANDS -> return askSet("🐸  Команды жабки", FrogCommands.parse(text),
                "Скажи жабке название команды, например «сделай как пират».") { FrogCommands.add(this, it); it.size }
            ModuleFile.Kind.LAYOUT -> return askLayout(ModuleFile.layoutName(text, name), ModuleFile.layoutBody(text))
            ModuleFile.Kind.UNKNOWN -> return say("Это не похоже на виджет, сокращения, команды или раскладку")
            ModuleFile.Kind.WIDGET -> Unit
        }
        val widget = WidgetIncoming.read(this, name, bytes) ?: return say("Это не похоже на виджет: нужен файл .html")
        val problems = WidgetCheck.problems(bytes.toString(Charsets.UTF_8)).size
        val lines = WidgetIncoming.lines(widget, WidgetIncoming.replaces(this, name), problems, WidgetIncoming.sameTitle(this, widget.title))
        show("${widget.icon}  ${widget.title}", "Добавить этот виджет в клавиатуру?", lines, "Добавить", "Не добавлять") {
            pending = null
            val kept = KeyboardWidget.addUserWidget(this, name, bytes) ?: return@show say("Не получилось добавить виджет")
            WidgetOrigin.setOutside(this, kept, cameThrough())
            say(WidgetIncoming.done(kept))
        }
    }

    // ---- the showcase ----

    private fun client(): ShowcaseClient? = Showcase.base()?.let { ShowcaseClient(helium314.keyboard.ai.UrlConnectionTransport(readTimeoutMs = 30_000), it) }

    /** Runs [work] off the main thread and hands its answer to [then] here, unless this screen is gone by then. */
    private fun <T> later(work: () -> T, then: (T) -> Unit) {
        Thread {
            val answer = try { work() } catch (e: Exception) { null }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                @Suppress("UNCHECKED_CAST") then(answer as T)
            }
        }.start()
    }

    /** The showcase's list, one row per widget; any failure says the showcase is not available now. */
    private fun openList() {
        showcase = 0
        val client = client() ?: return say(UNAVAILABLE)
        show("🛍  Витрина", "Загружаю…", emptyList(), "Закрыть", null) { finish() }
        later({ client.index()?.let { Showcase.parseIndex(it) } }) { list: List<Showcase.Entry>? ->
            when {
                list == null -> say(UNAVAILABLE)
                list.isEmpty() -> say("В витрине пока пусто")
                else -> show("🛍  Витрина", "Нажми на виджет, чтобы посмотреть его.", emptyList(), "Закрыть", null,
                    choices = list.map { entry -> Showcase.rowText(entry) to { openWidget(entry.id) } }) { finish() }
            }
        }
    }

    /** Widget [id] of the showcase: its version from the list, its file, then the same card as for any file. */
    private fun openWidget(id: Int) {
        showcase = id
        val client = client() ?: return say(UNAVAILABLE)
        show("🛍  Витрина", "Загружаю виджет…", emptyList(), "Закрыть", null) { finish() }
        later({
            val entry = client.index()?.let { Showcase.parseIndex(it) }?.firstOrNull { it.id == id }
            entry?.let { it to client.file(id) }
        }) { found: Pair<Showcase.Entry, String?>? ->
            val text = found?.second
            if (found == null || text == null) say("Этого виджета нет в витрине. Его убрали или ещё не проверили.")
            else askShowcase(found.first, text)
        }
    }

    /**
     * The card for a showcase widget: a new one as any file, with «Пожаловаться» below; a new version of one the
     * person has says what changes, shows the whole card again when it asks for more, and warns about lost edits.
     */
    private fun askShowcase(entry: Showcase.Entry, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val name = Showcase.fileName(entry.id)
        val widget = WidgetIncoming.read(this, name, bytes) ?: return say("Это не похоже на виджет")
        val old = Showcase.widgetFor(this, KeyboardWidget.all(this), entry.id)
        val problems = WidgetCheck.problems(text).size
        val complain = "🚩  Пожаловаться" to { report(entry.id) }
        if (old != null) {
            val more = WidgetAccess.asked(widget) - WidgetAccess.asked(old).toSet()
            val lines = (if (more.isEmpty()) listOf(WidgetIncoming.Line("Просит то же, что и раньше."))
                else WidgetIncoming.lines(widget, null, problems)) +
                listOfNotNull(if (Showcase.changed(this, old)) WidgetIncoming.Line("Твои правки в этом виджете пропадут.", WidgetIncoming.Kind.WARN) else null)
            show("${widget.icon}  ${widget.title}", "Новая версия. Обновить?", lines, "Обновить", "Не сейчас", extra = complain) {
                keepShowcase(entry, name, bytes, update = true)
            }
            return
        }
        val lines = WidgetIncoming.lines(widget, WidgetIncoming.replaces(this, name), problems, WidgetIncoming.sameTitle(this, widget.title)) +
            WidgetIncoming.Line("Из витрины КваКлавы. Если с ним что-то не так, нажми «Пожаловаться».")
        show("${widget.icon}  ${widget.title}", "Добавить этот виджет в клавиатуру?", lines, "Добавить", "Не добавлять", extra = complain) {
            keepShowcase(entry, name, bytes, update = false)
        }
    }

    private fun keepShowcase(entry: Showcase.Entry, name: String, bytes: ByteArray, update: Boolean) {
        showcase = -1
        val kept = KeyboardWidget.addUserWidget(this, name, bytes, keepAccess = update) ?: return say("Не получилось добавить виджет")
        WidgetOrigin.setShowcase(this, kept)
        Showcase.remember(this, kept, entry)
        say(if (update) "Виджет «${kept.title}» обновлён" else WidgetIncoming.done(kept))
    }

    /** A complaint: counted once per phone; five phones hide the widget until the owner looks again. */
    private fun report(id: Int) {
        showcase = -1
        val client = client() ?: return say(UNAVAILABLE)
        val sender = Showcase.senderId(this)
        show("🚩  Жалоба", "Отправляю…", emptyList(), "Закрыть", null) { finish() }
        later({ client.report(id, sender) }) { sent: Boolean? ->
            say(if (sent == true) "Жалоба отправлена. Виджет проверят ещё раз." else "Не получилось отправить жалобу. Проверь интернет.")
        }
    }

    /** A set of shortcuts or of the frog's commands: how many, the first few, and what they do; kept on «Добавить». */
    private fun askSet(title: String, pairs: List<Pair<String, String>>, how: String, add: (List<Pair<String, String>>) -> Int) {
        if (pairs.isEmpty()) return say("В файле нет ни одной строки «название = текст»")
        val lines = pairs.take(5).map { (name, value) -> WidgetIncoming.Line("$name → ${value.take(60)}", WidgetIncoming.Kind.PLAIN) } +
            listOfNotNull(
                if (pairs.size > 5) WidgetIncoming.Line("и ещё ${pairs.size - 5}", WidgetIncoming.Kind.PLAIN) else null,
                WidgetIncoming.Line(how, WidgetIncoming.Kind.PLAIN),
            )
        show(title, "Добавить ${pairs.size}?", lines, "Добавить", "Не добавлять") {
            pending = null
            val added = add(pairs)
            say(if (added > 0) "Готово: добавлено $added" else "Всё это у тебя уже есть")
        }
    }

    /** A keyboard layout: it joins the layouts of the language now chosen, where the person can pick it. */
    private fun askLayout(name: String, body: String) {
        val locale = runCatching {
            helium314.keyboard.latin.utils.SubtypeSettings.getSelectedSubtype(
                helium314.keyboard.latin.utils.DeviceProtectedUtils.getSharedPreferences(this)).locale()
        }.getOrNull() ?: java.util.Locale.ENGLISH
        val type = helium314.keyboard.latin.utils.LayoutType.MAIN
        val layoutName = helium314.keyboard.latin.utils.LayoutUtilsCustom.getLayoutName(name, type, locale)
        val file = helium314.keyboard.latin.utils.LayoutUtilsCustom.getLayoutFile(layoutName, type, this)
        val lines = listOfNotNull(
            WidgetIncoming.Line("Встанет к раскладкам языка «${locale.getDisplayName(java.util.Locale.getDefault())}». Выбрать её: настройки → «Языки и раскладки».", WidgetIncoming.Kind.PLAIN),
            if (file.exists()) WidgetIncoming.Line("Заменит твою раскладку с таким же названием.", WidgetIncoming.Kind.WARN) else null,
        )
        show("⌨️  Раскладка «$name»", "Добавить эту раскладку?", lines, "Добавить", "Не добавлять") {
            pending = null
            file.writeText(body)
            helium314.keyboard.latin.utils.LayoutUtilsCustom.onLayoutFileChanged()
            helium314.keyboard.keyboard.KeyboardSwitcher.getInstance().setThemeNeedsReload()
            say("Готово: раскладка «$name» добавлена")
        }
    }

    /** One thing to tell, with one button that closes this screen. */
    private fun say(words: String) {
        pending = null
        show(words, null, emptyList(), "Готово", null) { finish() }
    }

    /** The name of the app the file was opened from, when the phone tells it and it is not this keyboard itself. */
    private fun cameThrough(): String? {
        val app = referrer?.takeIf { it.scheme == "android-app" }?.host?.takeIf { it != packageName } ?: return null
        return try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(app, 0)).toString()
        } catch (e: Exception) {
            null
        }
    }

    /**
     * A card in the middle of the screen with its own colours (dark at night), large text and two large buttons.
     * Closing it any other way than by [yes] closes this screen and keeps nothing.
     */
    private fun show(title: String, question: String?, lines: List<WidgetIncoming.Line>, yes: String, no: String?,
                     choices: List<Pair<String, () -> Unit>> = emptyList(), extra: Pair<String, () -> Unit>? = null, onYes: () -> Unit) {
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val paper = if (night) 0xFF202124.toInt() else Color.WHITE
        val ink = if (night) Color.WHITE else 0xFF111111.toInt()
        val quiet = if (night) 0xFF3C4043.toInt() else 0xFFE4E6E8.toInt()

        fun text(value: String, size: Float, bold: Boolean = false) = TextView(this).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(ink)
            setLineSpacing(0f, 1.15f)
            if (bold) setTypeface(typeface, Typeface.BOLD)
        }
        fun button(label: String, filled: Boolean, onClick: () -> Unit) = text(label, 19f, bold = true).apply {
            gravity = Gravity.CENTER
            setTextColor(if (filled) Color.WHITE else ink)
            background = GradientDrawable().apply { cornerRadius = dp(26).toFloat(); setColor(if (filled) GREEN else quiet) }
            // a tap that comes through another app's window drawn over this card is not the person's answer to it
            filterTouchesWhenObscured = true
            setOnClickListener { onClick() }
        }

        // the lines scroll when there are many; the buttons stay in sight below them
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(4))
            addView(text(title, 22f, bold = true), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            if (question != null) addView(text(question, 19f), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) })
            for (line in lines) {
                val warn = line.kind == WidgetIncoming.Kind.WARN
                addView(text((if (warn) "⚠  " else "") + line.text, 18f, bold = warn).apply {
                    if (warn) {
                        setTextColor(Color.WHITE)
                        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(RED) }
                        setPadding(dp(12), dp(8), dp(12), dp(8))
                    }
                }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) })
            }
            // rows to pick from, e.g. the showcase's widgets: each a large card of its own
            for ((label, onTap) in choices) addView(text(label, 18f).apply {
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(quiet) }
                setOnClickListener { onTap() }
            }, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) })
        }
        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(22), dp(14), dp(22), dp(18))
            addView(button(yes, filled = true) { onYes() }, LinearLayout.LayoutParams(0, dp(54), 1f))
            if (no != null) addView(button(no, filled = false) { finish() }, LinearLayout.LayoutParams(0, dp(54), 1f).apply { marginStart = dp(10) })
        }
        val tallest = (resources.displayMetrics.heightPixels * 0.62f).toInt()
        val scroller = object : ScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
                super.onMeasure(widthMeasureSpec, android.view.View.MeasureSpec.makeMeasureSpec(tallest, android.view.View.MeasureSpec.AT_MOST))
        }.apply { addView(column) }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroller, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(buttons, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            if (extra != null) addView(text(extra.first, 18f, bold = true).apply {
                gravity = Gravity.CENTER
                setTextColor(RED)
                setOnClickListener { extra.second() }
            }, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { bottomMargin = dp(12) })
        }

        dialog?.setOnDismissListener(null)
        dialog?.dismiss()
        dialog = Dialog(this).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setContentView(card)
            window?.setBackgroundDrawable(GradientDrawable().apply { cornerRadius = dp(24).toFloat(); setColor(paper) })
            window?.setLayout((resources.displayMetrics.widthPixels * 0.92f).toInt(), WRAP_CONTENT)
            setCanceledOnTouchOutside(false)
            setOnDismissListener { finish() } // the back key: nothing is kept
            show()
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        /** opens the showcase's list instead of a file */
        const val ACTION_SHOWCASE = "helium314.keyboard.widgets.SHOWCASE"
        private const val PICK = 1
        private const val PENDING = "pending"
        private const val PICKING = "picking"
        private const val SHOWCASE = "showcase"
        private const val UNAVAILABLE = "Витрина сейчас недоступна"
        private const val GREEN = 0xFF2E7D32.toInt()
        private const val RED = 0xFFC62828.toInt()
    }
}
