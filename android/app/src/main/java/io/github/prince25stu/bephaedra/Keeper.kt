package io.github.prince25stu.bephaedra

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Keeps the Focus blocker switched on while Focus mode is on. Android lets an app switch an accessibility
 * service on only with WRITE_SECURE_SETTINGS, which the user grants once from a computer:
 *   adb shell pm grant io.github.prince25stu.bephaedra android.permission.WRITE_SECURE_SETTINGS
 * With it, the blocker is switched back on at once if it is turned off in Settings, after a restart and
 * after an app update. Focus mode itself is switched off only inside the app (where the lock applies).
 */
object Keeper {
    fun canWrite(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    /** switches the blocker back on if Focus mode is on and it is off; true if it did */
    fun ensure(c: Context): Boolean {
        if (!canWrite(c) || !FocusConfig.load(c).enabled) return false
        return runCatching {
            val cr = c.contentResolver
            val cur = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val mine = cur.split(':').any { it.startsWith(c.packageName + "/") }
            var changed = false
            if (!mine) {
                val me = ComponentName(c, FocusService::class.java).flattenToString()
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, if (cur.isBlank()) me else "$cur:$me")
                changed = true
            }
            if (Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                changed = true
            }
            if (changed) FocusService.note("Blocker band mila → wapas ON kiya")
            changed
        }.getOrDefault(false)
    }
}

/** after a restart (even before the phone is unlocked) and after an app update */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Keeper.ensure(c)
    }
}
