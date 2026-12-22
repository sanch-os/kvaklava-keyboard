// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the text of a QR code in a picture the person picked
package helium314.keyboard.widgets

import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer

object WidgetQr {
    /** a picture is halved while its longer side stays at least this: a QR code needs far fewer dots, a phone photo has millions */
    const val MAX_SIDE = 1600

    private val hints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
        DecodeHintType.CHARACTER_SET to "UTF-8",
    )

    /** The QR code's text in [pixels] (ARGB, [width] × [height]), cleaned like any text from outside; null when there is none. */
    fun decode(pixels: IntArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || pixels.size < width * height) return null
        return try {
            val bitmap = BinaryBitmap(HybridBinarizer(RGBLuminanceSource(width, height, pixels)))
            AppOffers.cleanText(MultiFormatReader().decode(bitmap, hints).text)
        } catch (e: Exception) {
            null // NotFoundException, a damaged code, or a picture too odd to read
        }
    }
}
