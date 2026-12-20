// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.ai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle

/** A keyboard service cannot show a permission dialog, so this invisible screen does it. */
class MicPermissionActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M || hasMicPermission(this)) {
            finish()
            return
        }
        requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 0)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        val then = onGranted
        onGranted = null
        finish()
        if (then != null && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
            // the keyboard needs a moment to come back once this window is gone
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(then, 450)
    }

    companion object {
        /** what to do once the user has allowed the microphone; forgotten after one answer */
        var onGranted: (() -> Unit)? = null

        fun hasMicPermission(context: Context): Boolean =
            context.checkPermission(Manifest.permission.RECORD_AUDIO, android.os.Process.myPid(), android.os.Process.myUid()) ==
                    PackageManager.PERMISSION_GRANTED
    }
}
