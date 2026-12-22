// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.widgets

import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetQrTest {
    private fun drawn(text: String, side: Int = 400): IntArray {
        val matrix = // as phones make them: UTF-8, so Russian survives
        QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, side, side, mapOf(EncodeHintType.CHARACTER_SET to "UTF-8"))
        return IntArray(side * side) { i -> if (matrix[i % side, i / side]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    }

    @Test fun `a QR code in a picture is read back to its text`() {
        assertEquals("https://kva-klava.xyz/?a=1", WidgetQr.decode(drawn("https://kva-klava.xyz/?a=1"), 400, 400))
        assertEquals("Привет, жабка", WidgetQr.decode(drawn("Привет, жабка"), 400, 400))
    }

    @Test fun `a picture without a QR code gives nothing`() {
        assertNull(WidgetQr.decode(IntArray(300 * 300) { 0xFFFFFFFF.toInt() }, 300, 300))
        assertNull(WidgetQr.decode(IntArray(0), 0, 0))
    }
}
