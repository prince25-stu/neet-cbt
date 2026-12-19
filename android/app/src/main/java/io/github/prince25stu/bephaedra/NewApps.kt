package io.github.prince25stu.bephaedra

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo

/**
 * "Block newly installed apps": while Focus mode is on, an app installed after the option was turned on
 * joins the block list by itself. The apps on the phone at that moment are remembered
 * ([FocusConfig.knownApps]); anything launchable that is not among them counts as new. The blocker checks
 * when Android announces an install and when an unknown app comes to the front, so an install it missed
 * (blocker off at the time) is caught too.
 */
object NewApps {
    /** packages already looked at in this run that can't be blocked (no launcher icon, system, keyboard…) */
    private val ignored = HashSet<String>()
    @Volatile private var known: Set<String>? = null

    private fun launchable(c: Context): Set<String> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return c.packageManager.queryIntentActivities(i, 0).map { it.activityInfo.packageName }.toSet()
    }

    /** remembers the apps on the phone now: none of them counts as new */
    fun snapshot(c: Context) {
        val s = runCatching { launchable(c) }.getOrNull() ?: return
        known = s
        FocusConfig.setKnownApps(c, s)
    }

    /** an app the blocker hasn't seen before (cheap: called when an app comes to the front) */
    fun maybeNew(c: Context, pkg: String): Boolean {
        val k = known ?: FocusConfig.knownApps(c).also { known = it }
        return k.isNotEmpty() && pkg !in k && pkg !in ignored
    }

    /** puts apps installed since the last look into the block list; returns those added */
    fun check(c: Context): List<String> = synchronized(FocusConfig) {
        val cfg = FocusConfig.load(c)
        if (!cfg.enabled || !cfg.blockNew) return emptyList()
        val k = known ?: FocusConfig.knownApps(c).also { known = it }
        val now = runCatching { launchable(c) }.getOrNull() ?: return emptyList()
        if (k.isEmpty()) { snapshot(c); return emptyList() }
        val fresh = (now - k).filter { p -> blockable(c, p).also { if (!it) ignored += p } }
        if (fresh.isNotEmpty()) {
            FocusConfig.save(c, cfg.copy(apps = cfg.apps + fresh))
            for (p in fresh) FocusService.note("$p → newly installed → added to blocked apps")
        }
        known = now
        FocusConfig.setKnownApps(c, now)
        fresh
    }

    private fun blockable(c: Context, p: String): Boolean {
        if (p == c.packageName || FocusService.isSettingsPkg(p) || p in FocusService.INSTALLERS || p in FocusService.PHONE) return false
        val pm = c.packageManager
        val info = runCatching { pm.getApplicationInfo(p, 0) }.getOrNull() ?: return false
        if (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return false
        // home screens and keyboards are never blocked
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(p)
        if (pm.queryIntentActivities(home, 0).isNotEmpty()) return false
        val ime = c.getSystemService(Context.INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        if (ime?.inputMethodList?.any { it.packageName == p } == true) return false
        return true
    }
}
