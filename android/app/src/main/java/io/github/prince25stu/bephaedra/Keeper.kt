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
 *
 * The same permission also keeps other apps' accessibility services on (the user ticks them, e.g. another
 * blocker), and with "USB debugging lock" switches USB / wireless debugging off as soon as they are switched
 * on, so the permission can't be taken back from a computer while Focus mode is on.
 */
object Keeper {
    fun canWrite(c: Context) = c.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private const val ADB_WIFI = "adb_wifi_enabled"   // Settings.Global.ADB_WIFI_ENABLED (Android 11+)

    /** accessibility services installed on the phone, other than ours: flattened component name → label */
    fun services(c: Context): List<Pair<String, String>> = runCatching {
        val am = c.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
        am.installedAccessibilityServiceList.mapNotNull { i ->
            val si = i.resolveInfo?.serviceInfo ?: return@mapNotNull null
            if (si.packageName == c.packageName) return@mapNotNull null
            val id = ComponentName(si.packageName, si.name).flattenToString()
            val svc = i.resolveInfo.loadLabel(c.packageManager)?.toString().orEmpty()
            val app = runCatching { c.packageManager.getApplicationLabel(c.packageManager.getApplicationInfo(si.packageName, 0)).toString() }.getOrDefault(si.packageName)
            id to (if (svc.isBlank() || svc == app) app else "$app · $svc")
        }.sortedBy { it.second.lowercase() }
    }.getOrDefault(emptyList())

    /** the accessibility services that are on right now (normalised flattened names) */
    fun enabledNow(c: Context): Set<String> =
        Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').mapNotNull { ComponentName.unflattenFromString(it.trim())?.flattenToString() }.toSet()

    /**
     * While Focus mode is on: switches the blocker and the kept services back on, and debugging off.
     * true if it changed anything.
     */
    fun ensure(c: Context): Boolean {
        val cfg = FocusConfig.load(c)
        if (!canWrite(c) || !cfg.enabled) return false
        return runCatching {
            val cr = c.contentResolver
            val cur = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            val on = cur.split(':').mapNotNull { ComponentName.unflattenFromString(it.trim())?.flattenToString() }.toSet()
            val me = ComponentName(c, FocusService::class.java).flattenToString()
            // services that should be on: ours, and the ticked ones that are still installed
            val installed = if (cfg.keepAcc.isEmpty()) emptyMap() else services(c).toMap()
            val want = listOf(me) + cfg.keepAcc.filter { it in installed }
            val missing = want.filter { it !in on }
            var changed = false
            if (missing.isNotEmpty()) {
                val parts = cur.split(':').filter { it.isNotBlank() } + missing
                Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, parts.joinToString(":"))
                for (m in missing) FocusService.note(if (m == me) "Blocker found off → turned back on" else "${installed[m] ?: m} accessibility found off → turned back on")
                changed = true
            }
            if (Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0) != 1) {
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                changed = true
            }
            if (cfg.adbLock) {
                if (Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) != 0) {
                    runCatching { Settings.Global.putInt(cr, Settings.Global.ADB_ENABLED, 0) }
                        .onSuccess { FocusService.note("USB debugging found on → turned off"); changed = true }
                }
                if (Settings.Global.getInt(cr, ADB_WIFI, 0) != 0) {
                    runCatching { Settings.Global.putInt(cr, ADB_WIFI, 0) }
                        .onSuccess { FocusService.note("Wireless debugging found on → turned off"); changed = true }
                }
            }
            changed
        }.getOrDefault(false)
    }

    /** the settings Keeper watches: any change runs [ensure] */
    fun watch(c: Context, o: android.database.ContentObserver) {
        val cr = c.contentResolver
        runCatching {
            cr.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES), false, o)
            cr.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_ENABLED), false, o)
            cr.registerContentObserver(Settings.Global.getUriFor(Settings.Global.ADB_ENABLED), false, o)
            cr.registerContentObserver(Settings.Global.getUriFor(ADB_WIFI), false, o)
        }
    }
}

/** after a restart (even before the phone is unlocked) and after an app update */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Keeper.ensure(c)
    }
}
