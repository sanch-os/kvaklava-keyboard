// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/** A long dictation is sent piece by piece. After some failures the next piece can only fail the same way. */
class SpeechStopTest {
    @Test fun `a refusal that the next piece would meet too ends the recognition`() {
        assertTrue(endsRecognition(AiException.Unauthorized()))
        assertTrue(endsRecognition(AiException.NoApiKey()))
        assertTrue(endsRecognition(AiException.NoTranscription()))
        // every refusal of the subscription's server: sending more would spend the person's mobile data for nothing
        for (problem in KvaProblem.entries) assertTrue(problem.name, endsRecognition(AiException.Subscription(problem)))
    }

    @Test fun `a lost connection or a hiccup of the server does not, the next piece may get through`() {
        assertFalse(endsRecognition(AiException.Network(IOException("x"))))
        assertFalse(endsRecognition(AiException.Timeout()))
        assertFalse(endsRecognition(AiException.Server(500, "")))
        assertFalse(endsRecognition(AiException.RateLimited()))
    }
}
