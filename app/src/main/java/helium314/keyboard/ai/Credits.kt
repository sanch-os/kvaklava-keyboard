// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import androidx.annotation.StringRes
import helium314.keyboard.latin.R

/** A licence, and where its full text lies among the app's files. Each licence asks for that text to travel with the code. */
enum class Licence(val title: String, val asset: String) {
    GPL_3("GPL-3.0", "licenses/gpl-3.0.txt"),
    APACHE_2("Apache-2.0", "licenses/apache-2.0.txt"),
    // these two name who holds the rights inside the text, so each is the text of one project and not of any other
    MIT_ONNX_RUNTIME("MIT", "licenses/mit-onnxruntime.txt"),
    BSD_PROTOBUF("BSD-3-Clause", "licenses/bsd-3-clause-protobuf.txt"),
}

/** What the Apache libraries ask to be shown along with them: their NOTICE files, word for word. */
const val NOTICES_ASSET = "licenses/notices.txt"

/**
 * Somebody else's work that the keyboard uses, and who it is [by].
 * No [licences] means it comes under its author's own terms and not under a licence with a name.
 */
class Credit(val name: String, val by: String, vararg val licences: Licence)

class CreditGroup(@StringRes val title: Int, val credits: List<Credit>)

/**
 * Everything on this list was checked: libraries against the licence each one publishes with its code,
 * models against the page they are downloaded from. Only what was checked belongs here.
 * The same list is in README.md.
 */
val CREDITS = listOf(
    CreditGroup(R.string.kva_licenses_group_speech, listOf(
        Credit("sherpa-onnx", "k2-fsa", Licence.APACHE_2),
        Credit("ONNX Runtime", "Microsoft", Licence.MIT_ONNX_RUNTIME),
    )),
    CreditGroup(R.string.kva_licenses_group_llm, listOf(
        Credit("MediaPipe LLM Inference", "Google", Licence.APACHE_2),
        Credit("Protocol Buffers", "Google", Licence.BSD_PROTOBUF),
        Credit("Guava", "Google", Licence.APACHE_2),
    )),
    CreditGroup(R.string.kva_licenses_group_unpack, listOf(
        Credit("Apache Commons Compress, IO, Codec, Lang", "The Apache Software Foundation", Licence.APACHE_2),
    )),
    CreditGroup(R.string.kva_licenses_group_keyboard, listOf(
        Credit("HeliBoard, OpenBoard", "Helium314, OpenBoard team", Licence.GPL_3),
        Credit("AOSP Keyboard", "The Android Open Source Project", Licence.APACHE_2),
        Credit("AndroidX, Jetpack Compose, Material 3", "The Android Open Source Project", Licence.APACHE_2),
        Credit("Kotlin, kotlinx.coroutines, kotlinx.serialization", "JetBrains", Licence.APACHE_2),
        Credit("ColorPicker Compose", "skydoves", Licence.APACHE_2),
        Credit("Reorderable", "Calvin Liang", Licence.APACHE_2),
        Credit("ZXing core", "ZXing authors", Licence.APACHE_2),
    )),
    CreditGroup(R.string.kva_licenses_group_models, listOf(
        Credit("Vosk small Russian", "Alpha Cephei", Licence.APACHE_2),
        Credit("Kroko English", "Banafo"),
        Credit("Qwen2.5-1.5B-Instruct", "Alibaba Cloud, LiteRT community", Licence.APACHE_2),
    )),
)

/**
 * A licence text cut into paragraphs for a narrow screen. The files break every line at about seventy letters,
 * and a phone would break each of those lines once more. So lines that were cut only for width are joined,
 * while headings and the points of a list keep lines of their own. Not a word is changed.
 */
fun licenceParagraphs(text: String): List<String> =
    text.replace("\r\n", "\n").split(BLANK_LINES).map(::unwrapped).filter { it.isNotEmpty() }

internal fun unwrapped(paragraph: String): String {
    val joined = StringBuilder()
    var previousWasCut = false
    for (raw in paragraph.lines()) {
        val line = raw.trim()
        if (line.isEmpty()) continue
        if (joined.isNotEmpty()) joined.append(if (previousWasCut && !LIST_POINT.containsMatchIn(line)) ' ' else '\n')
        joined.append(line)
        previousWasCut = line.length >= CUT_WIDTH
    }
    return joined.toString()
}

private val BLANK_LINES = Regex("\n([ \t]*\n)+")
private val LIST_POINT = Regex("""^(\* |\(?[a-z]\) |\d{1,2}\. )""")
/** a line shorter than this ended because its heading or sentence did, not because the page was full */
private const val CUT_WIDTH = 50
