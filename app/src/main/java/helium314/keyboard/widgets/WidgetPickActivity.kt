// SPDX-License-Identifier: GPL-3.0-only
// KvaKlava widgets: the phone's photo picker, contact picker and calendar question, opened for a widget
package helium314.keyboard.widgets

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.MediaStore
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * An invisible screen: a keyboard cannot start a picker for a result or ask for a permission itself.
 * It opens one screen of the phone, hands what the person picked to [WidgetPick] and closes.
 */
class WidgetPickActivity : Activity() {
    private lateinit var kind: WidgetPick.Kind

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = runCatching { WidgetPick.Kind.valueOf(intent.getStringExtra(KIND) ?: "") }.getOrNull() ?: return finish()
        if (savedInstanceState != null) return // the picker is still open; its answer comes to onActivityResult
        val pick = when (kind) {
            WidgetPick.Kind.PHOTO, WidgetPick.Kind.PICTURE, WidgetPick.Kind.QR ->
                if (Build.VERSION.SDK_INT >= 33) Intent(MediaStore.ACTION_PICK_IMAGES)
                else Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE)
            WidgetPick.Kind.PHONE -> Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)
            WidgetPick.Kind.EMAIL -> Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Email.CONTENT_URI)
            WidgetPick.Kind.CALENDAR -> return requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 0)
            // the place is asked for while this screen is in front: a keyboard alone counts as in the background
            WidgetPick.Kind.PLACE -> return if (mayLocate()) findPlace()
                else requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION), 0)
            // another app's screen the person allowed; it gets nothing from the keyboard, only the action
            WidgetPick.Kind.APP -> Intent(AppOffers.ACTION).setClassName(intent.getStringExtra(APP) ?: return finish(),
                intent.getStringExtra(APP_SCREEN) ?: return finish())
        }
        try {
            startActivityForResult(pick, 1)
        } catch (e: Exception) {
            WidgetHost.say("На телефоне нет нужного приложения")
            finish()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (kind == WidgetPick.Kind.PLACE) {
            if (mayLocate()) return findPlace()
            WidgetHost.sayAfterOtherApp("Без разрешения на место «Я тут» не работает")
        }
        finish() // the widget hears the answer on the next tap
    }

    private fun mayLocate() = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private var placeDone = false
    private var stopOld: (() -> Unit)? = null

    /** A place the phone knows from the last two minutes, else a new one, waited for at most [WidgetPlace.WAIT_MS]. */
    @android.annotation.SuppressLint("MissingPermission") // mayLocate() was checked
    private fun findPlace() {
        val lm = getSystemService(LocationManager::class.java)
        val providers = try { lm.getProviders(true) } catch (e: Exception) { emptyList() }
            .filter { it != LocationManager.PASSIVE_PROVIDER }
        if (providers.isEmpty()) return placeFound(null, "Место на телефоне выключено")
        val known = providers.mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: SecurityException) { null } }
            .maxByOrNull { it.elapsedRealtimeNanos }
        if (known != null && WidgetPlace.usable((SystemClock.elapsedRealtimeNanos() - known.elapsedRealtimeNanos) / 1_000_000)) return placeFound(known, null)
        android.widget.Toast.makeText(this, "Ищу, где ты…", android.widget.Toast.LENGTH_SHORT).show()
        val provider = listOf("fused", LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).firstOrNull { it in providers } ?: providers.first()
        val stop = CancellationSignal()
        WidgetHost.main.postDelayed({ stop.cancel(); placeFound(null, "Не нашла, где ты. Попробуй на улице или у окна") }, WidgetPlace.WAIT_MS)
        try {
            if (Build.VERSION.SDK_INT >= 30) lm.getCurrentLocation(provider, stop, mainExecutor) { placeFound(it, "Не нашла, где ты") }
            else {
                val listener = android.location.LocationListener { placeFound(it, null) }
                stopOld = { lm.removeUpdates(listener) } // with no fix the old way would keep the GPS on
                @Suppress("DEPRECATION") lm.requestSingleUpdate(provider, listener, mainLooper)
            }
        } catch (e: Exception) {
            placeFound(null, "Не нашла, где ты")
        }
    }

    private fun placeFound(place: android.location.Location?, problem: String?) {
        if (placeDone) return
        placeDone = true
        stopOld?.invoke()
        val link = place?.let { WidgetPlace.link(it.latitude, it.longitude) }
        if (link != null) WidgetPick.found(WidgetPick.Found.Text(link)) else problem?.let { WidgetHost.sayAfterOtherApp(it) }
        finish()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (kind == WidgetPick.Kind.APP) {
            val text = if (resultCode == RESULT_OK) AppOffers.cleanText(data?.getStringExtra(Intent.EXTRA_TEXT)) else null
            text?.let { WidgetPick.found(WidgetPick.Found.Text(it)) }
            return finish()
        }
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return finish()
        Thread {
            val found = try { read(uri) } catch (e: Exception) { null }
            WidgetHost.main.post {
                when {
                    kind == WidgetPick.Kind.QR -> if (found is WidgetPick.Found.Text) WidgetPick.found(found)
                        else WidgetHost.sayAfterOtherApp("QR-код на картинке не найден")
                    kind == WidgetPick.Kind.PICTURE -> if (found is WidgetPick.Found.Image) {
                        WidgetFrogPicture.set(applicationContext, found.file)
                        WidgetHost.sayAfterOtherApp("🖼  Картинка у жабки. Скажи: «сделай виджет как на картинке»")
                    } else WidgetHost.say("Не получилось взять картинку")
                    found != null -> WidgetPick.found(found)
                    else -> WidgetHost.say(if (kind == WidgetPick.Kind.PHOTO) "Не получилось взять фото" else "У этого контакта нет такой строки")
                }
            }
        }.start()
        finish()
    }

    private fun read(uri: Uri): WidgetPick.Found? = when (kind) {
        WidgetPick.Kind.PHONE, WidgetPick.Kind.EMAIL -> {
            val column = if (kind == WidgetPick.Kind.PHONE) ContactsContract.CommonDataKinds.Phone.NUMBER
                else ContactsContract.CommonDataKinds.Email.ADDRESS
            contentResolver.query(uri, arrayOf(column), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
                ?.trim()?.takeIf { it.isNotEmpty() && it.length <= 100 }?.let { WidgetPick.Found.Text(it) }
        }
        WidgetPick.Kind.QR -> qr(uri)?.let { WidgetPick.Found.Text(it) }
        else -> photo(uri)
    }

    /** The text of the QR code in the picture, read from a copy halved while it stays at least [WidgetQr.MAX_SIDE] on a side. */
    private fun qr(uri: Uri): String? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= WidgetQr.MAX_SIDE) sample *= 2
        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return WidgetQr.decode(pixels, bitmap.width, bitmap.height)
    }

    /** The photo as a file the editor may be handed: as it is when it is small and of a common kind, else a JPEG. */
    private fun photo(uri: Uri): WidgetPick.Found.Image? {
        val type = contentResolver.getType(uri)?.lowercase()
        val ending = type?.let { WidgetRules.imageEnding(it) }
        val small = if (kind == WidgetPick.Kind.PHOTO && ending != null)
            contentResolver.openInputStream(uri)?.use { input ->
                val bytes = input.readNBytesCompat(MAX_PHOTO + 1)
                bytes.takeIf { it.size in 1..MAX_PHOTO }
            } else null
        val dir = File(filesDir, "clipboard").apply { mkdirs() }
        if (small != null && type != null) return WidgetPick.Found.Image(File(dir, "widget_${System.currentTimeMillis()}.$ending").apply { writeBytes(small) }, type)
        // large, or a kind like HEIC that apps may not take: made smaller as a JPEG
        val side = if (kind == WidgetPick.Kind.PICTURE) WidgetRules.PICTURE_SIDE else 2048
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= side) sample *= 2
        val bitmap = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: return null
        val scale = side.toFloat() / maxOf(bitmap.width, bitmap.height)
        val fitted = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(), (bitmap.height * scale).toInt(), true) else bitmap
        val out = ByteArrayOutputStream()
        fitted.compress(Bitmap.CompressFormat.JPEG, 88, out)
        return WidgetPick.Found.Image(File(dir, "widget_${System.currentTimeMillis()}.jpg").apply { writeBytes(out.toByteArray()) }, "image/jpeg")
    }

    private fun java.io.InputStream.readNBytesCompat(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(65536)
        while (out.size() < max) {
            val read = read(buffer, 0, minOf(buffer.size, max - out.size()))
            if (read < 0) break
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        const val KIND = "kind"
        const val APP = "app"
        const val APP_SCREEN = "app_screen"
        private const val MAX_PHOTO = 15_000_000
    }
}
