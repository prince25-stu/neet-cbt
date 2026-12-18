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
        val INSTALLERS = setOf("com.google.android.packageinstaller", "com.android.packageinstaller", "com.samsung.android.packageinstaller")

        /** Settings and the phone maker's security / permission apps (where the protected pages live) */
        fun isSettingsPkg(p: String) = p in SETTINGS_PKGS || p.contains("settings") || p.contains("accessibility")
            || p.contains("securitycenter") || p.contains("safecenter") || p.contains("securitypermission")
            || p.contains("permissioncontroller") || p.contains("permissionmanager")

        fun isSecurityPkg(p: String) = p.contains("securitycenter") || p.contains("safecenter") || p.contains("securitypermission")
            || p.contains("permissioncontroller") || p.contains("permissionmanager") || p == "com.oneplus.security"
            || p == "com.huawei.systemmanager" || p == "com.iqoo.secure" || p == "com.samsung.android.lool"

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
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        hideOverlay()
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
        if (!cfg.enabled) { if (!debug.contains("OFF")) note("Focus mode OFF hai"); return }
        if (overlay != null) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            e.className?.toString()?.let { if (!it.startsWith("android.widget.") && !it.startsWith("android.view.")) stateClass[pkg] = it }
            if (pkg in cfg.apps && pkg !in never && !isSettingsPkg(pkg)) {
                note("$pkg → app BLOCK")
                block("${labelOf(pkg)} abhi band hai", Leave.HOME)
                return
            }
        }
        // read the screen a moment after it settles (screens send many events while they draw)
        // Settings and the permission screens are checked almost at once (a protected page or a "Remove access"
        // card must not stay long enough to be tapped); other apps once the screen settles
        if (isSettingsPkg(pkg) || pkg in INSTALLERS || pkg in never) {
            if (scanJob != null) return
            scanJob = Runnable { scan() }.also { h.postDelayed(it, 30) }
            return
        }
        scanJob?.let { h.removeCallbacks(it) }
        val delay = if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) 120L else 350L
        scanJob = Runnable { scan() }.also { h.postDelayed(it, delay) }
    }

    private class Seen(val texts: StringBuilder = StringBuilder(), val title: StringBuilder = StringBuilder(),
                       val ids: MutableList<String> = mutableListOf(), var url: String? = null, var count: Int = 0)

    private fun collect(n: AccessibilityNodeInfo?, s: Seen, inClickable: Boolean, topLimit: Int, urlId: String?, depth: Int) {
        if (n == null || s.count > 2500 || depth > 60) return
        s.count++
        val click = inClickable || n.isClickable
        val t = n.text?.toString()
        val d = n.contentDescription?.toString()
        val id = n.viewIdResourceName
        if (!t.isNullOrBlank()) s.texts.append(t).append('\n')
        if (!d.isNullOrBlank()) s.texts.append(d).append('\n')
        if (id != null) {
            s.ids += id
            if (urlId != null && s.url == null && id.endsWith(":id/$urlId") && !t.isNullOrBlank()) s.url = t
        }
        if (!click && !t.isNullOrBlank()) {
            val r = Rect(); n.getBoundsInScreen(r)
            if (r.top in 0 until topLimit) s.title.append(t).append('\n')
        }
        for (i in 0 until n.childCount) collect(n.getChild(i), s, click, topLimit, urlId, depth + 1)
    }

    private fun scan() {
        scanJob = null
        val cfg = FocusConfig.load(this)
        if (!cfg.enabled) { note("Focus mode OFF hai"); return }
        if (overlay != null) return
        if (guard(cfg)) return
        val root = pickRoot() ?: run { note("screen padh nahi paya (window nahi mili)"); return }
        val pkg = root.packageName?.toString() ?: return
        if (pkg == packageName) return
        val cls = stateClass[pkg].orEmpty().substringAfterLast('.')
        val sys = pkg in never
        if (sys && pkg != "android" && pkg != "com.android.systemui") return
        if (!sys && pkg in cfg.apps && !isSettingsPkg(pkg)) { note("$pkg → app BLOCK"); block("${labelOf(pkg)} abhi band hai", Leave.HOME); return }

        val s = Seen()
        val topLimit = (resources.displayMetrics.heightPixels * 0.30).toInt()
        val urlId = BROWSERS[pkg]
        collect(root, s, false, topLimit, urlId, 0)
        val all = s.texts.toString()
        val low = all.lowercase()
        val title = s.title.toString()

        // any screen offering to switch this blocker off ("Be Phaedra Focus … Remove access / Turn off"),
        // wherever it is: Settings, the system's safety screens, Google services, a system dialog
        val mentionsUs = low.contains(focusLabel)
        if (sys) {
            if (mentionsUs && "accessibility" in cfg.settingsBlocked() && graceOk("accessibility")) {
                note("$pkg (system) · Be Phaedra Focus dikha → BLOCK"); block("Ye setting Focus mode mein band hai", Leave.BACK)
            }
            return
        }

        // 4) settings pages
        if (isSettingsPkg(pkg) || pkg in INSTALLERS || mentionsUs) {
            val pages = settingsPages(pkg, low, title.lowercase())
            val graced = pages.any { !graceOk(it) }
            val on = cfg.settingsBlocked()
            val blocked = !graced && pages.any { it in on }
            note("$pkg · $cls · page: ${pages.joinToString(",").ifEmpty { "-" }}" +
                (if (graced) " (2 min chhoot)" else if (blocked) " → BLOCK" else if (pages.isNotEmpty()) " (tick nahi)" else "") +
                " · title: " + title.replace('\n', ' ').take(50))
            if (blocked) block("Ye settings page Focus mode mein band hai", Leave.BACK_HOME)
            if (isSettingsPkg(pkg) || pkg in INSTALLERS || blocked) return
        }

        // 3) websites
        if (urlId != null) {
            val host = s.url?.let { FocusConfig.normSite(it) }.orEmpty()
            if (host.isNotEmpty() && host.contains('.')) lastHost = host
            val bad = cfg.sites.firstOrNull { host == it || host.endsWith(".$it") }
            if (bad != null) { note("$pkg · $host → site BLOCK"); block("$bad Focus mode mein band hai", Leave.BACK_HOME); return }
        }

        // 5) YouTube Shorts
        if ((pkg == YT && cfg.ytShorts) && s.ids.any { it.contains(":id/reel_") }) {
            note("$pkg → Shorts BLOCK"); block("YouTube Shorts band hain", Leave.BACK); return
        }

        // 2) keywords
        if (pkg !in noKeywords) {
            val k = firstMatch(all, cfg.keywords)
            if (k != null) {
                note("$pkg → keyword “$k” BLOCK")
                block("“$k” wala content band hai", if (pkg == YT || urlId != null) Leave.BACK else Leave.BACK_HOME)
                return
            }
        }
        note("$pkg · $cls · theek")
    }

    private val UNINSTALL = listOf("uninstall", "अनइंस्टॉल", "un-install", "remove app", "delete app",
        "deactivate", "निष्क्रिय", "device admin", "device administrator")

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
        if (!acc && !uni) return false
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
                note("$p · \"Be Phaedra Focus\" dikha → BLOCK")
                block("Ye setting Focus mode mein band hai", Leave.BACK)
                return true
            }
            if (uni && low.contains(appLabel) && UNINSTALL.any { low.contains(it) }) {
                note("$p · Be Phaedra uninstall dikha → BLOCK")
                block("Be Phaedra uninstall nahi ho sakta (Focus mode)", Leave.BACK)
                return true
            }
        }
        return false
    }

    /** false while the user is switching on a permission they opened from Be Phaedra (see Bridge.focusOpen) */
    private fun graceOk(page: String): Boolean {
        val g = grace ?: return true
        return !(g.first == page && g.second > System.currentTimeMillis())
    }

    /** the active window, or the top app window when the active one is system UI, a keyboard or this app */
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

    /** a YouTube video that isn't study material (from MediaWatch) */
    fun blockVideo(title: String) = h.post { block("Ye video padhai ka nahi lag raha:\n“${title.take(90)}”", Leave.BACK) }

    private fun block(msg: String, leave: Leave) {
        val now = System.currentTimeMillis()
        if (overlay != null || now - lastBlockAt < 1500) return
        lastBlockAt = now
        when (leave) {
            Leave.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            Leave.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            Leave.BACK_HOME -> { performGlobalAction(GLOBAL_ACTION_BACK); h.postDelayed({ performGlobalAction(GLOBAL_ACTION_HOME) }, 250) }
            Leave.NONE -> {}
        }
        h.postDelayed({ showOverlay(msg) }, if (leave == Leave.NONE) 0L else 150L)
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun showOverlay(msg: String) {
        if (overlay != null) return
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            setBackgroundColor(Color.parseColor("#F20B1020"))
            isClickable = true
        }
        fun text(s: String, size: Float, color: String, bold: Boolean = false) = TextView(this).apply {
            text = s; textSize = size; setTextColor(Color.parseColor(color)); gravity = Gravity.CENTER
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(6), 0, dp(6))
        }
        box.addView(text("🛡️", 54f, "#FFFFFF"))
        box.addView(text("Focus mode", 24f, "#FFFFFF", true))
        box.addView(text(msg, 17f, "#D6DBF5"))
        val cfg = FocusConfig.load(this)
        if (cfg.locked()) box.addView(text("Lock: " + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            .format(java.util.Date(cfg.lockUntil)) + " tak", 13f, "#9AA3C7"))
        fun btn(label: String, fill: String, click: () -> Unit) = Button(this).apply {
            text = label; isAllCaps = false; textSize = 16f; setTextColor(Color.WHITE)
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.parseColor(fill)) }
            setPadding(dp(22), dp(12), dp(22), dp(12))
            setOnClickListener { click() }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(14) }
        }
        box.addView(btn("📘 Be Phaedra kholo", "#4F46E5") {
            hideOverlay()
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        })
        box.addView(btn("Theek hai", "#33384F") { hideOverlay() })
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        )
        if (Build.VERSION.SDK_INT >= 28) lp.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        runCatching { wm.addView(box, lp); overlay = box }
        h.postDelayed({ if (overlay === box) hideOverlay() }, 12000)
    }

    private fun hideOverlay() {
        val v = overlay ?: return
        overlay = null
        runCatching { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(v) }
        lastBlockAt = System.currentTimeMillis()
        // look again: if the blocked thing is still in front, it is blocked again
        h.postDelayed({ scan() }, 400)
    }
}
