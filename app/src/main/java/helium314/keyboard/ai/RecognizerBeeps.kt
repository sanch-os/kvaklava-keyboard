// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * The phone's speech service beeps every time it starts and stops listening, and a long recording is many
 * starts and stops. The first beep is useful ("speak now"); the rest are noise. The beeps cannot be switched off,
 * so the stream they play on is muted after the first one and given back when the recording is over.
 *
 * A mute that outlives the keyboard would be worse than any beep, so it is remembered on disk and undone
 * the next time the app starts or a recording begins.
 */
object RecognizerBeeps {
    private const val AFTER_FIRST_BEEP_MS = 700L
    private const val AFTER_LAST_BEEP_MS = 800L
    private val handler = Handler(Looper.getMainLooper())

    /** Call when the service is ready for speech for the first time in a recording. */
    fun muteAfterFirstBeep(context: Context) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ mute(context.applicationContext) }, AFTER_FIRST_BEEP_MS)
    }

    /** Call when the recording is over, however it ended. */
    fun restoreAfterLastBeep(context: Context) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ restore(context.applicationContext) }, AFTER_LAST_BEEP_MS)
    }

    private fun mute(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        // sound the user muted themself is theirs: leave it alone, now and when restoring
        if (audio.isStreamMute(AudioManager.STREAM_MUSIC)) return
        try {
            AiPrefs.setBeepsMuted(context, true)
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
        } catch (e: SecurityException) { // do-not-disturb can forbid it
            AiPrefs.setBeepsMuted(context, false)
        }
    }

    /** Undoes a mute of ours, also one left behind by a keyboard that was killed mid-recording. */
    fun restore(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || !AiPrefs.beepsMuted(context)) return
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
        } catch (e: SecurityException) {
            // nothing more to try; the volume keys still unmute it
        }
        AiPrefs.setBeepsMuted(context, false)
    }
}
