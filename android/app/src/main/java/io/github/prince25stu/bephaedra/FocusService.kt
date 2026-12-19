package io.github.prince25stu.bephaedra

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The Focus mode blocker. It reads the screen of the app in front (the system lets an accessibility
 * service do this) and, when something on it is blocked, leaves it and shows a full-screen notice.
 * Nothing it reads is stored or sent anywhere; it is only compared with the rules in [FocusConfig].
 */
class FocusService : AccessibilityService() {

    companion object {
        @Volatile var instance: FocusService? = null
        /** host of the page the browser in front shows (MediaWatch uses it for youtube.com) */
        @Volatile var lastHost: String = ""
        /** a settings page the user opened from Be Phaedra to switch something on, allowed for a while */
        @Volatile var grace: Pair<String, Long>? = null

        const val YT = "com.google.android.youtube"
        const val YT_MUSIC = "com.google.android.apps.youtube.music"

        /** browser → id of its address bar */
        val BROWSERS = mapOf(
            "com.android.chrome" to "url_bar", "com.chrome.beta" to "url_bar", "com.chrome.dev" to "url_bar",
            "com.chrome.canary" to "url_bar", "com.kiwibrowser.browser" to "url_bar", "com.brave.browser" to "url_bar",
            "com.microsoft.emmx" to "url_bar", "com.vivaldi.browser" to "url_bar", "com.yandex.browser" to "bro_omnibar_address_title_text",
            "com.sec.android.app.sbrowser" to "location_bar_edit_text", "org.mozilla.firefox" to "mozac_browser_toolbar_url_view",
            "org.mozilla.firefox_beta" to "mozac_browser_toolbar_url_view", "org.mozilla.focus" to "display_url",
            "com.opera.browser" to "url_field", "com.opera.mini.native" to "url_field", "com.duckduckgo.mobile.android" to "omnibarTextInput",
            "com.heytap.browser" to "url_bar", "com.coloros.browser" to "url_bar", "com.oplus.browser" to "url_bar",
            "com.mi.globalbrowser" to "url", "com.android.browser" to "url", "com.UCMobile.intl" to "url", "com.uc.browser.en" to "url",
        )

        val SETTINGS_PKGS = setOf(
            "com.android.settings", "com.samsung.accessibility", "com.samsung.android.accessibility",
            "com.google.android.permissioncontroller", "com.android.permissioncontroller",
            "com.miui.securitycenter", "com.coloros.safecenter", "com.oplus.safecenter", "com.coloros.securitypermission",
            "com.oplus.securitypermission", "com.oneplus.security", "com.huawei.systemmanager", "com.vivo.permissionmanager",
            "com.iqoo.secure", "com.samsung.android.lool", "com.android.tv.settings",
        )
        val PHONE = setOf("com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer", "com.android.phone",
            "com.android.server.telecom", "com.android.emergency")
        val INSTALLERS = setOf("com.google.android.packageinstaller", "com.android.packageinstaller", "com.samsung.android.packageinstaller",
            // Realme / OPPO / OnePlus (ColorOS), Xiaomi, vivo
            "com.oplus.appdetail", "com.coloros.packageinstaller", "com.oplus.packageinstaller", "com.miui.packageinstaller", "com.vivo.packageinstaller")

        /** Settings and the phone maker's security / permission apps (where the protected pages live) */
        fun isSettingsPkg(p: String) = p in SETTINGS_PKGS || p.contains("settings") || p.contains("accessibility")
            || p.contains("securitycenter") || p.contains("safecenter") || p.contains("securitypermission")
            || p.contains("permissioncontroller") || p.contains("permissionmanager")

        fun isSecurityPkg(p: String) = p.contains("securitycenter") || p.contains("safecenter") || p.contains("securitypermission")
            || p.contains("permissioncontroller") || p.contains("permissionmanager") || p == "com.oneplus.security"
            || p == "com.huawei.systemmanager" || p == "com.iqoo.secure" || p == "com.samsung.android.lool"

        /** the last YouTube screen's layout (view ids, places, draw order; no texts), copied from Jaanch to report a problem */
        @Volatile var ytReport: String = ""

        /** the last screens the blocker checked and what it did (shown under Jaanch on the Focus screen) */
        private val log = ArrayDeque<String>()
        val debug: String get() = synchronized(log) { log.joinToString("\n") }
        fun note(line: String) = synchronized(log) {
            val t = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date())
            val last = log.firstOrNull()
            if (last != null && last.substring(9) == line) log.removeFirst()   // same screen again: just update the time
            log.addFirst("$t $line")
            while (log.size > 8) log.removeLast()
        }

        fun accessibilityOn(c: android.content.Context): Boolean {
            val s = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return s.split(':').any { it.startsWith(c.packageName + "/") }
        }
    }

    private val h = Handler(Looper.getMainLooper())
    private var scanJob: Runnable? = null
    private var scanDue = 0L   // when the scheduled scan runs
    private var overlay: View? = null
    private var lastBlockAt = 0L
    private val stateClass = HashMap<String, String>()   // package → its last screen (activity) class
    private val never = mutableSetOf<String>()      // never blocked: this app, system UI, phone, home screen
    private val noKeywords = mutableSetOf<String>() // keyboards and home screens: no keyword check (they show every app's name)
    private val focusLabel by lazy { getString(R.string.focus_label).lowercase() }
    private val appLabel by lazy { applicationInfo.loadLabel(packageManager).toString().lowercase() }

    override fun onServiceConnected() {
        instance = this
        refreshLists()
        // the photo check (removed in 1.47) downloaded models here: free the space
        runCatching { java.io.File(filesDir, "focus").deleteRecursively() }
        // "block newly installed apps"
        val f = android.content.IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(installs, f, RECEIVER_EXPORTED) else registerReceiver(installs, f)
        }
        h.postDelayed({ runCatching { NewApps.check(this) } }, 2000)
        // other apps' accessibility services and debugging are watched here too (in case Notification access is off)
        Keeper.watch(this, keepWatch)
        Keeper.ensure(this)
        note("Blocker started ${android.os.SystemClock.elapsedRealtime() / 1000} s after the phone started")
        // a screen that was already open (an installer, Settings) before the blocker started sends no new event
        // until it is tapped: look now, and during a lock keep looking for the first minute (right after a restart)
        h.post { if (overlay == null) scan() }
        startWatch = android.os.SystemClock.uptimeMillis()
        h.postDelayed(bootWatch, 250)
    }

    private var startWatch = 0L
    private val bootWatch: Runnable = object : Runnable {
        override fun run() {
            if (android.os.SystemClock.uptimeMillis() - startWatch > 60_000) return
            val cfg = FocusConfig.load(this@FocusService)
            if (!cfg.locked()) return
            if (overlay == null && scanJob == null) runCatching { guard(cfg) }
            h.postDelayed(this, 250)
        }
    }

    private val installs = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: Intent) {
            if (i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
            // the launcher entry may appear a moment after the install
            h.postDelayed({ runCatching { NewApps.check(this@FocusService) } }, 1500)
        }
    }

    private val keepWatch = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { Keeper.ensure(this@FocusService) }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        h.removeCallbacks(bootWatch)
        runCatching { unregisterReceiver(installs) }
        runCatching { contentResolver.unregisterContentObserver(keepWatch) }
        hideOverlay()
        // switched off in Settings: switch it back on (only with the one-time computer permission)
        val app = applicationContext
        Handler(Looper.getMainLooper()).postDelayed({ Keeper.ensure(app) }, 400)
        super.onDestroy()
    }

    override fun onInterrupt() {}

    private fun refreshLists() {
        never.clear(); noKeywords.clear()
        never += listOf(packageName, "com.android.systemui", "com.android.dialer", "com.google.android.dialer",
            "com.samsung.android.dialer", "com.android.phone", "com.android.server.telecom", "com.android.emergency",
            "com.google.android.apps.safetyhub", "android")
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            // only real home screens: the Settings app also answers this intent (its boot-time "FallbackHome")
            packageManager.queryIntentActivities(home, 0).map { it.activityInfo.packageName }
                .filter { !isSettingsPkg(it) && it !in INSTALLERS }.forEach { never += it }
        }
        runCatching {
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .enabledInputMethodList.forEach { noKeywords += it.packageName }
        }
        noKeywords += never
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        e ?: return
        val cfg = FocusConfig.load(this)
        if (!cfg.enabled) { if (!debug.contains("OFF")) note("Focus mode is off"); return }
        if (overlay != null) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            // during a lock a tap (e.g. "Install" on an installer screen read too late) is checked at once too
            if (cfg.locked() && guard(cfg)) return
            if (playProtectTap(e, pkg, cfg)) return
            if (cfg.tapBlock && isSettingsPkg(pkg)) tapCheck(e, pkg, cfg)
            return
        }
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            e.className?.toString()?.let { if (!it.startsWith("android.widget.") && !it.startsWith("android.view.")) stateClass[pkg] = it }
            // an app installed while the blocker wasn't listening
            if (cfg.blockNew && pkg !in cfg.apps && pkg !in never && !isSettingsPkg(pkg) && NewApps.maybeNew(this, pkg)) {
                if (pkg in NewApps.check(this)) {
                    block("${labelOf(pkg)} is blocked\nNewly installed apps are blocked in Focus mode", Leave.HOME, "app", labelOf(pkg))
                    return
                }
            }
            if (pkg in cfg.apps && pkg !in never && !isSettingsPkg(pkg)) {
                note("$pkg → app BLOCK")
                block("${labelOf(pkg)} is blocked\nThis app is not available during Focus mode", Leave.HOME, "app", labelOf(pkg))
                return
            }
        }
        // read the screen a few ms after it changes: Settings and the permission screens almost at once, a newly
        // opened screen after 40 ms, other changes after 100 ms. A later event never postpones a scan already
        // planned (screens that keep changing, like a playing video, would otherwise never be read).
        val delay = when {
            isSettingsPkg(pkg) || pkg in INSTALLERS || pkg in never -> 20L
            e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> 40L
            else -> 100L
        }
        val due = android.os.SystemClock.uptimeMillis() + delay
        if (scanJob != null && scanDue <= due) return
        scanJob?.let { h.removeCallbacks(it) }
        scanDue = due
        scanJob = Runnable { scan() }.also { h.postAtTime(it, due) }
    }

    private class Seen(val texts: StringBuilder = StringBuilder(), val title: StringBuilder = StringBuilder(),
                       val ids: MutableList<String> = mutableListOf(), var url: String? = null, var count: Int = 0,
                       val selected: MutableList<String> = mutableListOf(),   // texts of selected nodes (tabs)
                       val top: MutableList<String> = mutableListOf())        // texts near the top (app bar), clickable or not

    private fun collect(n: AccessibilityNodeInfo?, s: Seen, inClickable: Boolean, topLimit: Int, urlId: String?, depth: Int) {
        if (n == null || s.count > 2500 || depth > 60) return
        s.count++
        val click = inClickable || n.isClickable
        val t = n.text?.toString()
        val d = n.contentDescription?.toString()
        val id = n.viewIdResourceName
        if (!t.isNullOrBlank()) { s.texts.append(t).append('\n') }
        if (!d.isNullOrBlank()) s.texts.append(d).append('\n')
        if (id != null) {
            s.ids += id
            if (urlId != null && s.url == null && id.endsWith(":id/$urlId") && !t.isNullOrBlank()) s.url = t
        }
        if (n.isSelected) (t ?: d)?.let { if (it.isNotBlank()) s.selected += it.trim().lowercase() }
        if (!t.isNullOrBlank()) {
            val r = Rect(); n.getBoundsInScreen(r)
            if (!click && r.top in 0 until topLimit) s.title.append(t).append('\n')
            if (r.top in 0 until topLimit * 3 / 5) s.top += t.trim().lowercase()
        }
        for (i in 0 until n.childCount) collect(n.getChild(i), s, click, topLimit, urlId, depth + 1)
    }

    private fun scan() {
        scanJob = null
        val cfg = FocusConfig.load(this)
        if (!cfg.enabled) { note("Focus mode is off"); return }
        if (overlay != null) return
        if (guard(cfg)) return
        val root = pickRoot() ?: run { note("could not read the screen (no window)"); return }
        val pkg = root.packageName?.toString() ?: return
        if (pkg == packageName) return
        val cls = stateClass[pkg].orEmpty().substringAfterLast('.')
        val sys = pkg in never
        if (sys && pkg != "android" && pkg != "com.android.systemui") return
        if (!sys && pkg in cfg.apps && !isSettingsPkg(pkg)) { note("$pkg → app BLOCK"); block("${labelOf(pkg)} is blocked\nThis app is not available during Focus mode", Leave.HOME, "app", labelOf(pkg)); return }

        val s = Seen()
        val topLimit = (resources.displayMetrics.heightPixels * 0.30).toInt()
        val urlId = BROWSERS[pkg]
        collect(root, s, false, topLimit, urlId, 0)
        val all = if (pkg == YT) s.texts.lines().filterNot { it.trim().lowercase() in YT_LABELS }.joinToString("\n") else s.texts.toString()
        val low = all.lowercase()
        val title = s.title.toString()

        // any screen offering to switch this blocker off ("Be Phaedra Focus … Remove access / Turn off"),
        // wherever it is: Settings, the system's safety screens, Google services, a system dialog
        val mentionsUs = low.contains(focusLabel)
        if (sys) {
            if (mentionsUs && "accessibility" in cfg.settingsBlocked() && graceOk("accessibility")) {
                note("$pkg (system) · Be Phaedra Focus shown → BLOCK"); block("This setting is blocked\nSettings that turn off Focus mode are not available", Leave.BACK, "setting", "Settings")
            }
            return
        }

        // Google Play Protect (Play Store, Google services, Settings): it can turn off or remove Be Phaedra
        if ("playprotect" in cfg.settingsBlocked() && graceOk("playprotect") && (pkg in PLAY_PKGS || isSettingsPkg(pkg)) &&
            (title.lowercase().lines().any { it.trim().let { t -> t in PLAY_PROTECT || PLAY_PROTECT.any { p -> t.startsWith("$p ") } } } ||
                s.top.any { it in PLAY_PROTECT })) {
            note("$pkg · $cls → Play Protect page BLOCK")
            block("Play Protect is blocked\nPlay Protect is not available during Focus mode", Leave.BACK_HOME, "setting", "Play Protect")
            return
        }

        // 4) settings pages
        if (isSettingsPkg(pkg) || pkg in INSTALLERS || mentionsUs) {
            val pages = settingsPages(pkg, low, title.lowercase())
            val graced = pages.any { !graceOk(it) }
            val on = cfg.settingsBlocked()
            val blocked = !graced && pages.any { it in on }
            note("$pkg · $cls · page: ${pages.joinToString(",").ifEmpty { "-" }}" +
                (if (graced) " (2 min allowance)" else if (blocked) " → BLOCK" else if (pages.isNotEmpty()) " (not selected)" else "") +
                " · title: " + title.replace('\n', ' ').take(50))
            if (blocked) block("This settings page is blocked\nIt is not available during Focus mode", Leave.BACK_HOME, "setting", "Settings")
            if (isSettingsPkg(pkg) || pkg in INSTALLERS || blocked) return
        }

        // 3) websites
        if (urlId != null) {
            val host = s.url?.let { FocusConfig.normSite(it) }.orEmpty()
            if (host.isNotEmpty() && host.contains('.')) lastHost = host
            val bad = cfg.sites.firstOrNull { host == it || host.endsWith(".$it") }
            if (bad != null) { note("$pkg · $host → site BLOCK"); block("$bad is blocked\nThis website is not available during Focus mode", Leave.BACK_HOME, "page", bad); return }
        }

        // WhatsApp: Updates tab, Status, channels
        if (pkg in WHATSAPP && (cfg.waUpdates || cfg.waStatus || cfg.waChannels)) {
            val what = whatsApp(pkg, s, low, title.lowercase(), cfg)
            if (what != null) {
                note("$pkg · $cls → WhatsApp $what BLOCK")
                block(when (what) {
                    "status" -> "WhatsApp Status is blocked\nStatus is not available during Focus mode"
                    "channel" -> "WhatsApp channels are blocked\nChannels are not available during Focus mode"
                    else -> "WhatsApp Updates is blocked\nStatus and channels are not available during Focus mode"
                }, Leave.BACK, "page", "WhatsApp")
                return
            }
        }

        // 5) YouTube Shorts
        val shortsUrl = urlId != null && s.url?.let { u -> SHORTS_URL.containsMatchIn(u) } == true
        val shortsOnTop = pkg == YT && cfg.ytShorts && shortsConfirmed(root)
        if (cfg.ytShorts && (shortsOnTop || shortsUrl)) {
            note("$pkg → Shorts ${if (shortsUrl) "(url)" else "player in front"} BLOCK"); block("YouTube Shorts are blocked\nShorts are not available during Focus mode", Leave.BACK, "page", "YouTube Shorts"); return
        }

        // adult content: always blocked while Focus mode is on, in every app
        if (pkg !in noKeywords) {
            val a = ContentFilter.adult(all)
            if (a != null) {
                note("$pkg → adult “$a” BLOCK")
                block("This content is blocked\nAdult content is always blocked in Focus mode", if (urlId != null || pkg == YT) Leave.BACK else Leave.BACK_HOME, "content", if (urlId != null && lastHost.isNotEmpty()) lastHost else labelOf(pkg))
                return
            }
        }

        // 2) keywords
        if (pkg !in noKeywords) {
            val k = firstMatch(all, cfg.keywords)
            if (k != null) {
                note("$pkg → keyword “$k” BLOCK")
                block("This content is blocked\n“$k” is a blocked keyword", if (pkg == YT || urlId != null) Leave.BACK else Leave.BACK_HOME, "content", if (urlId != null && lastHost.isNotEmpty()) lastHost else labelOf(pkg))
                return
            }
        }
        note("$pkg · $cls · ok")
    }

    private val UNINSTALL = listOf("uninstall", "अनइंस्टॉल", "un-install", "remove app", "delete app",
        "deactivate", "निष्क्रिय", "device admin", "device administrator")
    /** an installer offering to install / update an app (Be Phaedra's name must be on the same screen) */
    private val INSTALL = listOf("install", "update", "इंस्टॉल", "अपडेट", "replace", "upgrade")

    /**
     * Looks at every window on screen (home screen, system popups and dialogs included, not only the app in
     * front) for the two ways to switch the blocker off: a screen naming "Be Phaedra Focus" (Android's
     * "Remove access" card, the accessibility pages) and an uninstall offer for Be Phaedra (the home screen's
     * long-press menu, the uninstall dialog). Returns true when it blocked.
     */
    private fun guard(cfg: FocusConfig): Boolean {
        val on = cfg.settingsBlocked()
        val acc = "accessibility" in on && graceOk("accessibility")
        val uni = "appinfo" in on && graceOk("appinfo")
        // Update lock: during a lock a new Be Phaedra APK can't be installed over this one (it could loosen the rules)
        val upd = cfg.locked()
        if (!acc && !uni && !upd) return false
        val ws = runCatching { windows }.getOrNull().orEmpty()
        for (w in ws) {
            if (w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY ||
                w.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD) continue
            val r = runCatching { w.root }.getOrNull() ?: continue
            val p = r.packageName?.toString() ?: continue
            if (p == packageName || p in PHONE) continue
            val s = Seen()
            collect(r, s, false, 0, null, 0)
            val low = s.texts.toString().lowercase()
            if (acc && low.contains(focusLabel)) {
                note("$p · \"Be Phaedra Focus\" shown → BLOCK")
                block("This setting is blocked\nSettings that turn off Focus mode are not available", Leave.BACK, "setting", "Settings")
                return true
            }
            if (uni && low.contains(appLabel) && UNINSTALL.any { low.contains(it) }) {
                note("$p · Be Phaedra uninstall shown → BLOCK")
                block("Be Phaedra cannot be uninstalled\nThe app cannot be removed during Focus mode", Leave.BACK, "setting", "Be Phaedra")
                return true
            }
            if (upd && low.contains(appLabel) && INSTALL.any { low.contains(it) }) {
                note("$p · Be Phaedra install / update shown during lock → BLOCK")
                block("Be Phaedra cannot be updated\nThe app cannot be updated or reinstalled until the lock ends", Leave.BACK, "setting", "Be Phaedra")
                return true
            }
        }
        return false
    }

    /** Settings list items that open each protected page (lower case; matched at the start of the item's text) */
    private val TAP_ITEMS = mapOf(
        "security" to listOf("security", "privacy", "password & security", "password and security", "biometrics", "device admin",
            "permission manager", "सुरक्षा", "निजता", "गोपनीयता"),
        "accessibility" to listOf("accessibility", "सुलभता", "पहुंच-योग्यता", "पहुँच-योग्यता"),
        "notifaccess" to listOf("notification access", "device & app notifications", "special app access"),
        "datetime" to listOf("date & time", "date and time", "तारीख और समय", "दिनांक और समय"),
        "developer" to listOf("developer options", "डेवलपर"),
        "reset" to listOf("reset", "back up and reset", "backup and reset", "factory", "रीसेट"),
    )

    /** a tap on a Settings item that would open a protected page: blocked before the page even opens */
    private fun tapCheck(e: AccessibilityEvent, pkg: String, cfg: FocusConfig) {
        val parts = ArrayList<String>()
        e.text?.forEach { it?.toString()?.let(parts::add) }
        e.contentDescription?.toString()?.let(parts::add)
        runCatching { e.source }.getOrNull()?.let { src -> val s = Seen(); collect(src, s, false, 0, null, 0); parts += s.texts.lines() }
        val items = parts.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        if (items.isEmpty()) return
        val on = cfg.settingsBlocked()
        // the item's own name (its first line) must start with one of the page names
        val first = items.first()
        val page = TAP_ITEMS.entries.firstOrNull { (k, names) -> k in on && graceOk(k) && names.any { first.startsWith(it) } }?.key
            ?: if ("appinfo" in on && graceOk("appinfo") && items.any { it == appLabel }) "appinfo" else null
        if (page == null) { note("$pkg · tap: ${first.take(40)} · ok"); return }
        note("$pkg · tap: ${first.take(40)} → $page BLOCK")
        scanJob?.let { h.removeCallbacks(it) }; scanJob = null
        block("This settings page is blocked\nIt is not available during Focus mode", Leave.HOME, "setting", "Settings")
    }

    /** false while the user is switching on a permission they opened from Be Phaedra (see Bridge.focusOpen) */
    private fun graceOk(page: String): Boolean {
        val g = grace ?: return true
        return !(g.first == page && g.second > System.currentTimeMillis())
    }

    /** the active window, or the top app window when the active one is system UI, a keyboard or this app */
    // Shorts must be seen in two checks ~1.2 s apart: a single look can fall in the middle of YouTube's
    // slide from Shorts to a video, when the old Shorts player is still there and the new page not yet
    private var shortsFirstAt = 0L
    private val shortsRecheck = Runnable { scan() }

    private fun shortsConfirmed(root: AccessibilityNodeInfo): Boolean {
        // what YouTube is playing (Notification access): a video longer than 3 min is never a Short
        val len = MediaWatch.ytPlayingMs
        if (len > 3 * 60_000L) {
            shortsFirstAt = 0L
            val log = "YouTube · ${len / 60_000} min video playing («${MediaWatch.ytTitle.take(24)}») → not Shorts"
            if (log != lastShortsLog) { lastShortsLog = log; note(log) }
            return false
        }
        if (!shortsShowing(root)) { shortsFirstAt = 0L; h.removeCallbacks(shortsRecheck); return false }
        val now = System.currentTimeMillis()
        if (shortsFirstAt != 0L && now - shortsFirstAt in 1000L..6000L) { shortsFirstAt = 0L; return true }
        if (shortsFirstAt == 0L || now - shortsFirstAt > 6000L) {
            shortsFirstAt = now
            h.removeCallbacks(shortsRecheck)
            h.postDelayed(shortsRecheck, 1200L)
            note("YouTube · looks like Shorts → checking again in 1.2 s")
        }
        return false
    }

    private var lastShortsLog = ""

    /**
     * Is the YouTube Shorts *player* in front?
     *
     * 1. Candidates: visible `reel_…` views of at least 60 % of the window height and 80 % of its width (the Shorts
     *    player; the Shorts shelf's cards in the feed are much smaller). The phone must be upright.
     * 2. YouTube keeps an opened Shorts player in the tree, hidden *under* normal pages, and Android still calls it
     *    visible. So a candidate counts only if nothing with real content is drawn over it: going up from the
     *    candidate, no sibling drawn after it (on top) has text in the band 25–45 % down the screen, where a normal
     *    video page has its title, channel and views, and the home feed its videos. Empty overlays don't count.
     */
    private fun shortsShowing(root: AccessibilityNodeInfo): Boolean {
        val win = Rect(); root.getBoundsInScreen(win)   // the app window right now (follows rotation)
        val dm = resources.displayMetrics
        val w = if (win.width() > 0) win.width() else dm.widthPixels
        val h = if (win.height() > 0) win.height() else dm.heightPixels
        if (w > h) return false
        val cands = ArrayList<Pair<AccessibilityNodeInfo, Rect>>()
        findReels(root, w, h, cands, IntArray(1), 0)
        val band = Rect(win.left + w / 10, win.top + h * 25 / 100, win.right - w / 10, win.top + h * 45 / 100)
        // a normal video page or the feed in front: its "1.2M views · 2 years ago" line (Shorts never shows one)
        // in the middle of the screen, outside any Shorts view. This also catches a Shorts player YouTube keeps
        // see-through on top after you leave Shorts.
        val mid = Rect(win.left, win.top + h * 18 / 100, win.right, win.top + h * 62 / 100)
        val views = if (cands.isEmpty()) null else viewsLine(root, mid, false, IntArray(1), 0)
        var yes = false
        val seen = ArrayList<String>()
        if (views == null) for ((n, r) in cands) {
            val id = n.viewIdResourceName?.substringAfter(":id/").orEmpty()
            val cover = coveredBy(n, band)
            seen += "$id ${r.height() * 100 / h}%" + if (cover == null) " in front" else " (covered by: $cover)"
            if (cover == null) { yes = true; break }
        }
        val log = "YouTube · " + when {
            cands.isEmpty() -> "no Shorts player → ok"
            views != null -> "normal video / feed in front («${views.take(24)}») → ok"
            yes -> "Shorts: ${seen.last()} → Shorts player"
            else -> "Shorts hidden behind: ${seen.take(2).joinToString("; ")} → ok"
        }
        if (log != lastShortsLog) { lastShortsLog = log; note(log) }
        val now = System.currentTimeMillis()
        if (now - lastReportAt > 1500) { lastReportAt = now; ytReport = report(root, w, h, log) }
        return yes
    }

    private var lastReportAt = 0L
    private val VIEWS = Regex("""(\d[\d.,]*\s*(k|m|b|lakh|cr|हज़ार|हजार|लाख|करोड़)?\s*(views?\b|watching\b|व्यू|बार देखा))|\bno views\b""", RegexOption.IGNORE_CASE)

    /** a visible "… views" text inside [band] that is not part of a Shorts view */
    private fun viewsLine(n: AccessibilityNodeInfo?, band: Rect, inReel: Boolean, count: IntArray, depth: Int): String? {
        if (n == null || depth > 60 || count[0]++ > 3000 || !n.isVisibleToUser) return null
        val reel = inReel || n.viewIdResourceName?.contains(":id/reel_") == true
        if (!reel) {
            val t = n.text?.toString() ?: n.contentDescription?.toString()
            if (t != null && VIEWS.containsMatchIn(t)) {
                val r = Rect(); n.getBoundsInScreen(r)
                if (Rect.intersects(r, band)) return t
            }
        }
        for (i in 0 until n.childCount) viewsLine(n.getChild(i), band, reel, count, depth + 1)?.let { return it }
        return null
    }

    /** the YouTube screen's layout for a problem report: ids, places, draw order, hidden / scroll flags; no texts */
    private fun report(root: AccessibilityNodeInfo, w: Int, h: Int, verdict: String): String {
        val sb = StringBuilder("Be Phaedra ${BuildConfig.VERSION_NAME} · YouTube ${w}x$h · $verdict\n")
        var lines = 0
        val r = Rect()
        fun walk(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || d > 45 || lines > 700) return
            n.getBoundsInScreen(r)
            val id = n.viewIdResourceName?.substringAfter(":id/")
            val t = n.text?.toString() ?: n.contentDescription?.toString()
            val tag = when { t.isNullOrBlank() -> ""; VIEWS.containsMatchIn(t) -> " «views»"; else -> " T" }
            if (id != null || n.childCount > 1 || tag.isNotEmpty() || d < 4) {
                sb.append("·".repeat(d)).append(id ?: n.className?.toString()?.substringAfterLast('.') ?: "?")
                    .append(' ').append(r.left).append(',').append(r.top).append(',').append(r.right).append(',').append(r.bottom)
                    .append(" o").append(n.drawingOrder)
                if (!n.isVisibleToUser) sb.append(" H")
                if (n.isScrollable) sb.append(" S")
                sb.append(tag).append('\n'); lines++
            }
            for (i in 0 until n.childCount) walk(n.getChild(i), d + 1)
        }
        walk(root, 0)
        return sb.toString()
    }

    /** big, visible `reel_…` views */
    private fun findReels(n: AccessibilityNodeInfo?, w: Int, h: Int, out: MutableList<Pair<AccessibilityNodeInfo, Rect>>, count: IntArray, depth: Int) {
        if (n == null || depth > 60 || count[0]++ > 3000 || out.size >= 6) return
        if (!n.isVisibleToUser) return
        if (n.viewIdResourceName?.contains(":id/reel_") == true) {
            val r = Rect(); n.getBoundsInScreen(r)
            if (r.height() >= h * 0.6 && r.width() >= w * 0.8) { out += n to r; return }
        }
        for (i in 0 until n.childCount) findReels(n.getChild(i), w, h, out, count, depth + 1)
    }

    /** the id (or class) of a view with content drawn over [n] in [band], or null if nothing covers it */
    private fun coveredBy(n: AccessibilityNodeInfo, band: Rect): String? {
        var c = n
        var p = n.parent
        var depth = 0
        val sr = Rect()
        while (p != null && depth++ < 60) {
            var idx = -1
            for (i in 0 until p.childCount) if (p.getChild(i) == c) { idx = i; break }
            for (i in 0 until p.childCount) {
                if (i == idx) continue
                val sib = p.getChild(i) ?: continue
                if (!sib.isVisibleToUser) continue
                val later = sib.drawingOrder > c.drawingOrder || (sib.drawingOrder == c.drawingOrder && i > idx)
                if (!later) continue
                sib.getBoundsInScreen(sr)
                if (!Rect.intersects(sr, band)) continue
                if (textsIn(sib, band, IntArray(1), 0) >= 2)
                    return sib.viewIdResourceName?.substringAfter(":id/") ?: sib.className?.toString()?.substringAfterLast('.') ?: "?"
            }
            c = p
            p = p.parent
        }
        return null
    }

    /** visible texts inside [band] under [n] (stops counting at 2) */
    private fun textsIn(n: AccessibilityNodeInfo?, band: Rect, count: IntArray, depth: Int): Int {
        if (n == null || depth > 40 || count[0]++ > 500 || !n.isVisibleToUser) return 0
        var k = 0
        if (!n.text.isNullOrBlank() || !n.contentDescription.isNullOrBlank()) {
            val r = Rect(); n.getBoundsInScreen(r)
            if (Rect.intersects(r, band)) k++
        }
        for (i in 0 until n.childCount) { if (k >= 2) break; k += textsIn(n.getChild(i), band, count, depth + 1) }
        return k
    }

    private fun pickRoot(): AccessibilityNodeInfo? {
        val a = runCatching { rootInActiveWindow }.getOrNull()
        val ap = a?.packageName?.toString()
        if (a != null && ap != packageName && ap !in noKeywords) return a
        val ws = runCatching { windows }.getOrNull().orEmpty()
            .filter { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { it.layer }
        for (w in ws) {
            val r = runCatching { w.root }.getOrNull() ?: continue
            val p = r.packageName?.toString() ?: continue
            if (p != packageName && p !in noKeywords) return r
        }
        return a
    }

    /**
     * which protected settings pages the screen is, by the screen's class name, its title and its text.
     * A screen can be more than one (e.g. the Security page's "Be Phaedra Focus — Remove access" card is
     * both Security and Accessibility): it is blocked if any of them is.
     */
    private fun settingsPages(pkg: String, all: String, title: String): Set<String> {
        val c = stateClass[pkg].orEmpty().lowercase()
        fun t(vararg w: String) = w.any { title.contains(it) }
        val out = LinkedHashSet<String>()
        if (pkg in INSTALLERS) { if (all.contains(appLabel)) out += "appinfo"; return out }
        if (all.contains(appLabel) && (all.contains("force stop") || all.contains("uninstall") || all.contains("जबरदस्ती बंद")
                    || all.contains("अनइंस्टॉल"))) out += "appinfo"
        if (pkg.contains("accessibility") || c.contains("accessibility") || all.contains(focusLabel)
            || (all.contains("full device access") || all.contains("full control"))
            || t("accessibility", "downloaded apps", "downloaded services", "installed apps", "installed services", "सुलभता", "पहुंच-योग्यता", "पहुँच")) out += "accessibility"
        if (c.contains("notificationaccess") || c.contains("notification_access") || c.contains("notificationlistener")
            || (all.contains(appLabel) && (all.contains("notification access") || all.contains("notification read")))
            || t("notification access", "device & app notifications", "device and app notifications", "नोटिफ़िकेशन का ऐक्सेस")) out += "notifaccess"
        if (c.contains("datetime") || c.contains("date_time") || t("date & time", "date and time", "तारीख और समय", "दिनांक और समय")) out += "datetime"
        if (c.contains("development") || c.contains("developer") || t("developer options", "डेवलपर")) out += "developer"
        if (c.contains("masterclear") || c.contains("factoryreset") || c.contains("resetdashboard")
            || t("reset options", "factory data reset", "erase all data", "back up and reset", "backup and reset", "reset phone", "रीसेट")) out += "reset"
        if (c.contains("security") || c.contains("privacy") || c.contains("safetycenter") || c.contains("deviceadmin") || c.contains("permission")
            || isSecurityPkg(pkg) || all.contains("privacy controls")
            || t("security", "privacy", "permission manager", "device admin", "सुरक्षा", "निजता", "गोपनीयता")) out += "security"
        return out
    }

    private fun labelOf(pkg: String): String =
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)

    enum class Leave { HOME, BACK, BACK_HOME, NONE }

    private val PLAY_PKGS = setOf("com.android.vending", "com.google.android.gms")
    private val PLAY_PROTECT = setOf("play protect", "google play protect", "प्ले प्रोटेक्ट", "google play प्रोटेक्ट")

    /** a tap on "Play Protect" (the Play Store's profile menu, Settings → Security): blocked before the page opens */
    private fun playProtectTap(e: AccessibilityEvent, pkg: String, cfg: FocusConfig): Boolean {
        if ("playprotect" !in cfg.settingsBlocked() || !graceOk("playprotect")) return false
        if (pkg !in PLAY_PKGS && !isSettingsPkg(pkg)) return false
        val parts = ArrayList<String>()
        e.text?.forEach { it?.toString()?.let(parts::add) }
        e.contentDescription?.toString()?.let(parts::add)
        runCatching { e.source }.getOrNull()?.let { src -> val s = Seen(); collect(src, s, false, 0, null, 0); parts += s.texts.lines() }
        val first = parts.map { it.trim().lowercase() }.firstOrNull { it.isNotEmpty() } ?: return false
        if (PLAY_PROTECT.none { first == it || first.startsWith("$it ") || first.startsWith("$it\n") }) return false
        note("$pkg · tap: ${first.take(40)} → Play Protect BLOCK")
        scanJob?.let { h.removeCallbacks(it) }; scanJob = null
        block("Play Protect is blocked\nPlay Protect is not available during Focus mode", Leave.BACK, "setting", "Play Protect")
        return true
    }

    private val WHATSAPP = setOf("com.whatsapp", "com.whatsapp.w4b")
    private val WA_UPDATES = setOf("updates", "अपडेट", "अपडेट्स")
    private val WA_FOLLOWERS = Regex("^[\\d.,]+\\s*[a-z]{0,2}\\s*(followers?|फ़ॉलोअर|फॉलोअर)")

    /**
     * What a WhatsApp screen is, of the three that can be blocked: "status" (the status viewer, StatusPlaybackActivity),
     * "channel" (a channel: its app bar shows "1.2K followers", or a newsletter screen) or "updates" (the Updates tab:
     * its tab is selected, or the app bar says "Updates" over Status / Channels). null for anything else.
     */
    private fun whatsApp(pkg: String, s: Seen, low: String, title: String, cfg: FocusConfig): String? {
        val cls = stateClass[pkg].orEmpty().lowercase()
        val ids = s.ids.joinToString(" ").lowercase()
        if (cfg.waStatus && (cls.contains("statusplayback") || ids.contains("status_playback") || ids.contains("statusplayback"))) return "status"
        val tab = s.selected.any { sel -> WA_UPDATES.any { sel == it || sel.startsWith("$it,") || sel.startsWith("$it ") } }
        val bar = title.lines().any { it.trim() in WA_UPDATES } &&
            low.lines().any { it.trim() in setOf("status", "channels", "add status", "स्टेटस", "चैनल") }
        // the Updates tab lists channels with their followers too: that list is not an open channel
        if (cfg.waChannels && (cls.contains("newsletter") || (!tab && !bar && s.top.any { WA_FOLLOWERS.containsMatchIn(it) }))) return "channel"
        if (cfg.waUpdates && (tab || bar)) return "updates"
        return null
    }

    private val YT_LABELS = setOf("shorts", "short", "#shorts", "shorts remix", "remix")

    private val SHORTS_URL = Regex("""(^|[/.])youtube\.com/shorts/""", RegexOption.IGNORE_CASE)

    /** a YouTube video that isn't study material (from MediaWatch) */
    fun blockVideo(title: String) = h.post { block("This video does not look like study material\n“${title.take(90)}”", Leave.BACK, "video", "YouTube") }

    private fun block(msg: String, leave: Leave, kind: String = "content", target: String = "") {
        val now = System.currentTimeMillis()
        if (overlay != null || now - lastBlockAt < 1500) return
        lastBlockAt = now
        when (leave) {
            Leave.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            Leave.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            Leave.BACK_HOME -> { performGlobalAction(GLOBAL_ACTION_BACK); h.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 250) }
            Leave.NONE -> {}
        }
        // the notice covers the screen at once; it never takes key focus, so the back / home above still reach the app
        showOverlay(msg, kind, target)
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun leftText(ms: Long): String {
        val s = ((ms - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        val d = s / 86400; val h = s % 86400 / 3600; val m = s % 3600 / 60
        return when { d >= 1 -> "${d}d ${h}h left"; h >= 1 -> "${h}h ${m}m left"; else -> "${m.coerceAtLeast(1)}m left" }
    }

    /** the full-screen "blocked" notice. [msg]: first line = heading, the rest = detail */
    private fun showOverlay(msg: String, kind: String = "content", target: String = "") {
        if (overlay != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val heading = msg.substringBefore('\n')
        val detail = msg.substringAfter('\n', "").trim()
        val cfg = FocusConfig.load(this)
        val showMs = 12000L

        fun round(color: Int, r: Int, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
            setColor(color); cornerRadius = dp(r).toFloat(); if (stroke > 0) setStroke(dp(stroke), strokeColor)
        }
        fun text(s: CharSequence, size: Float, color: Int, bold: Boolean = false, italic: Boolean = false) = TextView(this).apply {
            text = s; textSize = size; setTextColor(color); gravity = Gravity.CENTER
            setTypeface(android.graphics.Typeface.create("sans-serif" + if (bold) "-medium" else "", when {
                bold && italic -> android.graphics.Typeface.BOLD_ITALIC; bold -> android.graphics.Typeface.BOLD
                italic -> android.graphics.Typeface.ITALIC; else -> android.graphics.Typeface.NORMAL }))
            setLineSpacing(0f, 1.15f)
        }
        fun lp(w: Int = LinearLayout.LayoutParams.MATCH_PARENT, top: Int = 0) =
            LinearLayout.LayoutParams(w, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) }

        val root = android.widget.FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#0B1024"), Color.parseColor("#1B1846"), Color.parseColor("#0E2A2A")))
            isClickable = true
        }
        // soft glow behind the shield
        val glow = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = dp(170).toFloat()
                colors = intArrayOf(Color.parseColor("#5522C55E"), Color.TRANSPARENT)
            }
        }
        root.addView(glow, android.widget.FrameLayout.LayoutParams(dp(340), dp(340), Gravity.CENTER_HORIZONTAL or Gravity.TOP)
            .apply { topMargin = (resources.displayMetrics.heightPixels * 0.06).toInt() })

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(26), dp(24), dp(26), dp(24))
        }
        // shield badge
        val badge = android.widget.FrameLayout(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#34D399"), Color.parseColor("#059669")))
                .apply { shape = GradientDrawable.OVAL; setStroke(dp(4), Color.parseColor("#3334D399")) }
            elevation = dp(10).toFloat()
        }
        badge.addView(android.widget.ImageView(this).apply { setImageResource(R.drawable.ic_shield) },
            android.widget.FrameLayout.LayoutParams(dp(48), dp(48), Gravity.CENTER))
        col.addView(badge, LinearLayout.LayoutParams(dp(104), dp(104)))

        col.addView(text("FOCUS MODE", 12.5f, Color.parseColor("#86EFAC"), bold = true).apply { letterSpacing = 0.28f }, lp(top = 22))
        col.addView(text(heading, 25f, Color.WHITE, bold = true), lp(top = 8))
        if (detail.isNotEmpty()) col.addView(text(detail, 15f, Color.parseColor("#C7D2FE")).apply { maxLines = 3 }, lp(top = 8))

        // status chip
        val chip = if (cfg.locked()) "Locked until " + java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.getDefault())
            .format(java.util.Date(cfg.lockUntil)) + " · " + leftText(cfg.lockUntil) else "Focus mode is active"
        col.addView(text(chip, 13f, Color.parseColor("#E5E7EB"), bold = true).apply {
            background = round(Color.parseColor("#1F000000"), 99, 1, Color.parseColor("#22FFFFFF"))
            setPadding(dp(14), dp(8), dp(14), dp(8))
        }, lp(LinearLayout.LayoutParams.WRAP_CONTENT, 18))

        fun button(label: String, primary: Boolean, click: () -> Unit) = TextView(this).apply {
            text = label; textSize = 16.5f; gravity = Gravity.CENTER
            setTextColor(if (primary) Color.WHITE else Color.parseColor("#C7D2FE"))
            setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD))
            background = if (primary) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#6366F1"), Color.parseColor("#7C3AED"))).apply { cornerRadius = dp(18).toFloat() }
            else round(Color.TRANSPARENT, 18, 1, Color.parseColor("#4DA5B4FC"))
            if (primary) elevation = dp(6).toFloat()
            setPadding(dp(18), dp(15), dp(18), dp(15))
            isClickable = true
            setOnClickListener { click() }
        }
        col.addView(button("Back to study", true) {
            hideOverlay()
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }, lp(top = 26))
        col.addView(button("Dismiss", false) { hideOverlay() }, lp(top = 10))

        // closes by itself: a thin bar shows the time left
        val track = android.widget.FrameLayout(this).apply { background = round(Color.parseColor("#1AFFFFFF"), 99) }
        val bar = View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Color.parseColor("#34D399"), Color.parseColor("#818CF8")))
                .apply { cornerRadius = dp(99).toFloat() }
            pivotX = 0f
        }
        track.addView(bar, android.widget.FrameLayout.LayoutParams(-1, -1))
        col.addView(track, LinearLayout.LayoutParams(dp(120), dp(4)).apply { topMargin = dp(22) })

        val scroll = android.widget.ScrollView(this).apply { isFillViewport = true; addView(col, -1, -2) }
        (col.layoutParams as? android.widget.FrameLayout.LayoutParams)?.gravity = Gravity.CENTER
        col.minimumHeight = resources.displayMetrics.heightPixels
        col.gravity = Gravity.CENTER
        root.addView(scroll, android.widget.FrameLayout.LayoutParams(-1, -1))

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        )
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        runCatching { wm.addView(root, lp); overlay = root } .onFailure { return }

        // entrance: the background is there at once (nothing blocked shows through), then the badge pops and the content rises
        badge.scaleX = 0.6f; badge.scaleY = 0.6f
        badge.animate().scaleX(1f).scaleY(1f).setDuration(420).setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
        for (k in 1 until col.childCount) {
            val v = col.getChildAt(k)
            v.alpha = 0f; v.translationY = dp(14).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay(80L + k * 45L).setDuration(320)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        }
        bar.scaleX = 1f
        bar.animate().scaleX(0f).setDuration(showMs).setInterpolator(android.view.animation.LinearInterpolator()).start()
        h.postDelayed({ if (overlay === root) hideOverlay() }, showMs)
    }

    private fun hideOverlay() {
        val v = overlay ?: return
        overlay = null
        v.animate().cancel()
        runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) }
        lastBlockAt = System.currentTimeMillis()
        // look again: if the blocked thing is still in front, it is blocked again
        h.postDelayed({ scan() }, 400)
    }
}
