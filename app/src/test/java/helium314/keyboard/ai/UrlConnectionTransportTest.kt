// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class UrlConnectionTransportTest {
    // nothing is connected here: an address of another kind is refused before the network is touched
    @Test fun `an address that is not http is a network error`() {
        for (address in listOf("ftp://example.com/v1/models", "file:///etc/hosts")) {
            try {
                UrlConnectionTransport().get(address, emptyMap())
                fail("$address was accepted")
            } catch (e: IOException) {
                // the client turns it into "no connection", as for a mistyped address
            }
            try {
                UrlConnectionTransport().post(address, emptyMap(), "application/json", ByteArray(0))
                fail("$address was accepted")
            } catch (e: IOException) {
            }
        }
    }
}
