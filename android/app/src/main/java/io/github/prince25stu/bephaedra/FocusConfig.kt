package io.github.prince25stu.bephaedra

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Focus mode settings, saved in the app (not in the web page), so clearing site data or the
 * app's Reset does not turn the blocker off.
 *
 * While Focus mode is on, anything that makes the rules looser waits in [pending] before it happens:
 * every item, app or switch is removed or turned off after [DELAY] (24 h)
 * ([plan] decides, [applyDue] carries it out). Something turned on less than [UNDO_MS] ago can be
 * turned off at once, to undo a mis-tap.
 *
 * While [lockUntil] is in the future the rules can only get stricter: nothing can be removed or
 * switched off, and the lock can only be extended.
 */
data class FocusConfig(
    val enabled: Boolean = false,
    val apps: Set<String> = emptySet(),          // package names
    val keywords: Set<String> = emptySet(),      // lower case
    val sites: Set<String> = emptySet(),         // domains, lower case, no www.
    val settings: Set<String> = emptySet(),      // ids from SETTINGS_PAGES
    val ytStudy: Boolean = false,                // YouTube: only NEET/JEE study videos
    val ytShorts: Boolean = false,               // YouTube: block Shorts
    val ytAllow: Set<String> = emptySet(),       // extra words that count as study
    val tapBlock: Boolean = false,               // block a protected page already when its item in Settings is tapped
    val blockNew: Boolean = false,               // apps installed while Focus mode is on join [apps] by themselves
    val keepAcc: Set<String> = emptySet(),       // other apps' accessibility services kept on (flattened component names)
    val adbLock: Boolean = false,                // USB / wireless debugging is switched off at once (needs WRITE_SECURE_SETTINGS)
    val waUpdates: Boolean = false,              // WhatsApp: the Updates tab
    val waStatus: Boolean = false,               // WhatsApp: viewing a status
    val waChannels: Boolean = false,             // WhatsApp: opening a channel
    val lockUntil: Long = 0L,
    val pending: Map<String, Long> = emptyMap(), // looser change → when it happens (keys: see [plan])
    val added: Map<String, Long> = emptyMap(),   // things just turned on by the user → when (for the undo window)
) {
    fun locked(now: Long = System.currentTimeMillis()) = enabled && lockUntil > now

    /** settings pages that are blocked right now (a lock always protects the blocker itself) */
    fun settingsBlocked(now: Long = System.currentTimeMillis()): Set<String> =
        if (!enabled) emptySet() else if (locked(now)) settings + LOCK_PAGES else settings

    fun toJson(): JSONObject = JSONObject()
        .put("enabled", enabled)
        .put("apps", JSONArray(apps.sorted()))
        .put("keywords", JSONArray(keywords.sorted()))
        .put("sites", JSONArray(sites.sorted()))
        .put("settings", JSONArray(settings.sorted()))
        .put("ytStudy", ytStudy)
        .put("ytShorts", ytShorts)
        .put("ytAllow", JSONArray(ytAllow.sorted()))
        .put("tapBlock", tapBlock)
        .put("blockNew", blockNew)
        .put("keepAcc", JSONArray(keepAcc.sorted()))
        .put("adbLock", adbLock)
        .put("waUpdates", waUpdates)
        .put("waStatus", waStatus)
        .put("waChannels", waChannels)
        .put("lockUntil", lockUntil)
        .put("pending", JSONObject(pending as Map<*, *>))
        .put("added", JSONObject(added as Map<*, *>))

    /** "" if [next] may replace this config now, otherwise the reason (shown to the user) */
    fun whyNot(next: FocusConfig, now: Long = System.currentTimeMillis()): String {
        if (next.lockUntil > now + MAX_LOCK_MS) return "A lock can last 180 days at most"
        if (!locked(now)) return ""
        return when {
            !next.enabled -> "Locked: Focus mode cannot be turned off"
            next.lockUntil < lockUntil -> "Locked: the lock cannot be shortened"
            !next.apps.containsAll(apps) -> "Locked: blocked apps cannot be removed"
            !next.keywords.containsAll(keywords) -> "Locked: keywords cannot be removed"
            !next.sites.containsAll(sites) -> "Locked: websites cannot be removed"
            !next.settings.containsAll(settings) -> "Locked: settings pages cannot be removed"
            ytStudy && !next.ytStudy -> "Locked: the YouTube study filter cannot be turned off"
            ytShorts && !next.ytShorts -> "Locked: Shorts blocking cannot be turned off"
            tapBlock && !next.tapBlock -> "Locked: block on tap cannot be turned off"
            blockNew && !next.blockNew -> "Locked: blocking new apps cannot be turned off"
            !next.keepAcc.containsAll(keepAcc) -> "Locked: protected accessibility services cannot be removed"
            adbLock && !next.adbLock -> "Locked: the USB debugging lock cannot be turned off"
            waUpdates && !next.waUpdates -> "Locked: WhatsApp Updates blocking cannot be turned off"
            waStatus && !next.waStatus -> "Locked: WhatsApp Status blocking cannot be turned off"
            waChannels && !next.waChannels -> "Locked: WhatsApp channel blocking cannot be turned off"
            !ytAllow.containsAll(next.ytAllow) -> "Locked: study words cannot be added"
            else -> ""
        }
    }

    /** the rules with every pending change whose time has come carried out (all of them once Focus mode is off) */
    fun applyDue(now: Long = System.currentTimeMillis()): FocusConfig {
        if (pending.isEmpty()) return this
        if (locked(now)) return copy(pending = emptyMap())
        val due = if (enabled) pending.filterValues { it <= now }.keys else pending.keys
        if (due.isEmpty()) return this
        var f = copy(pending = pending - due)
        // Focus mode itself last: once it is off, everything else that is waiting happens too
        for (k in due.sortedBy { it == "flag:enabled" }) f = f.undo(k)
        if (!f.enabled && f.pending.isNotEmpty()) f = f.applyDue(now)
        return f
    }

    private fun undo(key: String): FocusConfig {
        val v = key.substringAfter(':')
        return when (key.substringBefore(':')) {
            "app" -> copy(apps = apps - v)
            "kw" -> copy(keywords = keywords - v)
            "site" -> copy(sites = sites - v)
            "page" -> copy(settings = settings - v)
            "keep" -> copy(keepAcc = keepAcc - v)
            "allow" -> copy(ytAllow = ytAllow + v)
            "flag" -> when (v) {
                "enabled" -> copy(enabled = false)
                "ytStudy" -> copy(ytStudy = false)
                "ytShorts" -> copy(ytShorts = false)
                "tapBlock" -> copy(tapBlock = false)
                "blockNew" -> copy(blockNew = false)
                "adbLock" -> copy(adbLock = false)
                "waUpdates" -> copy(waUpdates = false)
                "waStatus" -> copy(waStatus = false)
                "waChannels" -> copy(waChannels = false)
                else -> this
            }
            else -> this
        }
    }

    /**
     * The rules after the user asked for [want] (what the Focus screen shows: items waiting to be removed
     * already left out, study words waiting to be added already in). Stricter changes happen now; looser ones
     * go into [pending] (keys app:, kw:, site:, page:, keep:, allow:, flag:), unless turned on in the last
     * [UNDO_MS]. Asking for something again cancels its pending change. The caller checks the lock first.
     */
    fun plan(want: FocusConfig, now: Long = System.currentTimeMillis()): FocusConfig {
        val p = pending.toMutableMap()
        val add = added.filterValues { now - it < UNDO_MS }.toMutableMap()
        if (!enabled) {
            // Focus mode is off: nothing is blocked, so every change happens at once
            return want.copy(pending = emptyMap(), added = if (want.enabled) add + ("flag:enabled" to now) else emptyMap())
        }
        fun delay(key: String) = if (key.startsWith("app:")) APP_DELAY else DELAY
        /** a looser change: at once inside the undo window, otherwise later (an earlier request keeps its time) */
        fun loosen(key: String): Boolean {
            if (add.remove(key) != null) { p.remove(key); return true }
            if (key !in p) p[key] = now + delay(key)
            return false
        }
        fun list(prefix: String, cur: Set<String>, next: Set<String>): Set<String> {
            val out = cur.toMutableSet()
            for (x in next) { if (x !in cur) { out += x; add["$prefix:$x"] = now }; p.remove("$prefix:$x") }
            for (x in cur - next) if (loosen("$prefix:$x")) out -= x
            return out
        }
        fun flag(name: String, cur: Boolean, next: Boolean): Boolean = when {
            next -> { if (!cur) add["flag:$name"] = now; p.remove("flag:$name"); true }
            !cur -> false
            else -> !loosen("flag:$name")
        }
        // study words make YouTube looser: they are added later, and removed at once
        val allow = ytAllow.toMutableSet()
        for (x in want.ytAllow) if (x !in ytAllow && "allow:$x" !in p) p["allow:$x"] = now + DELAY
        for (k in p.keys.filter { it.startsWith("allow:") }) if (k.substringAfter(':') !in want.ytAllow) p.remove(k)
        allow.retainAll(want.ytAllow)
        val f = FocusConfig(
            enabled = flag("enabled", enabled, want.enabled),
            apps = list("app", apps, want.apps),
            keywords = list("kw", keywords, want.keywords),
            sites = list("site", sites, want.sites),
            settings = list("page", settings, want.settings),
            ytStudy = flag("ytStudy", ytStudy, want.ytStudy),
            ytShorts = flag("ytShorts", ytShorts, want.ytShorts),
            ytAllow = allow,
            tapBlock = flag("tapBlock", tapBlock, want.tapBlock),
            blockNew = flag("blockNew", blockNew, want.blockNew),
            keepAcc = list("keep", keepAcc, want.keepAcc),
            adbLock = flag("adbLock", adbLock, want.adbLock),
            waUpdates = flag("waUpdates", waUpdates, want.waUpdates),
            waStatus = flag("waStatus", waStatus, want.waStatus),
            waChannels = flag("waChannels", waChannels, want.waChannels),
            lockUntil = maxOf(lockUntil, want.lockUntil),
            pending = p,
            added = add,
        )
        // a new lock keeps everything as it is now: changes that were waiting are cancelled
        return if (f.locked(now)) f.copy(pending = emptyMap()) else f
    }

    companion object {
        const val MAX_LOCK_MS = 180L * 24 * 60 * 60 * 1000
        const val DELAY = 24L * 60 * 60 * 1000          // turning off a switch / removing an item
        const val APP_DELAY = DELAY                      // removing an app from the block list (same 24 h)
        const val UNDO_MS = 2L * 60 * 1000              // something just turned on can be turned off at once
        /** blocked whenever a lock is on, so the blocker can't be switched off or removed */
        val LOCK_PAGES = setOf("accessibility", "appinfo", "datetime", "notifaccess", "playprotect")
        val SETTINGS_PAGES = listOf("accessibility", "security", "appinfo", "notifaccess", "datetime", "developer", "reset", "playprotect")

        private const val PREFS = "focus"
        @Volatile private var cached: FocusConfig? = null

        /**
         * Settings live in device-protected storage, so the blocker can read them right after a restart,
         * before the phone is unlocked (direct boot). Older versions kept them in normal storage: moved once.
         */
        private fun prefs(c: Context): android.content.SharedPreferences {
            val dp = c.createDeviceProtectedStorageContext()
            val p = dp.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!p.contains("cfg") && androidx.core.os.UserManagerCompat.isUserUnlocked(c)) {
                runCatching { dp.moveSharedPreferencesFrom(c, PREFS) }
                return dp.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            }
            return p
        }

        fun load(c: Context): FocusConfig {
            val f = cached ?: run {
                val s = prefs(c).getString("cfg", null)
                val f = s?.let { runCatching { parse(JSONObject(it)) }.getOrNull() }
                // before the first unlock an old install's settings may not be moved yet: don't remember "nothing"
                if (f != null || androidx.core.os.UserManagerCompat.isUserUnlocked(c)) cached = f ?: FocusConfig()
                f ?: FocusConfig()
            }
            if (f.pending.isEmpty()) return f
            // a waiting change whose time has come
            val now = System.currentTimeMillis()
            if (f.enabled && !f.locked(now) && f.pending.values.none { it <= now }) return f
            val g = f.applyDue(now)
            if (g != f) synchronized(this) { save(c, g) }
            return g
        }

        /** the launchable apps known when "block new apps" last looked (so only later installs count as new) */
        fun knownApps(c: Context): Set<String> = prefs(c).getStringSet("known", null)?.toSet() ?: emptySet()
        fun setKnownApps(c: Context, s: Set<String>) { prefs(c).edit().putStringSet("known", HashSet(s)).apply() }

        fun save(c: Context, f: FocusConfig) {
            prefs(c).edit().putString("cfg", f.toJson().toString()).commit()
            cached = f
        }

        private fun set(o: JSONObject, k: String, norm: (String) -> String = { it.trim().lowercase() }): Set<String> {
            val a = o.optJSONArray(k) ?: return emptySet()
            return (0 until a.length()).map { norm(a.optString(it)) }.filter { it.isNotEmpty() }.toSet()
        }

        fun normSite(s: String): String = s.trim().lowercase()
            .removePrefix("https://").removePrefix("http://").removePrefix("www.")
            .substringBefore('/').substringBefore('?').substringBefore(':').trim('.')

        fun parse(o: JSONObject) = FocusConfig(
            enabled = o.optBoolean("enabled"),
            apps = set(o, "apps") { it.trim() },
            keywords = set(o, "keywords"),
            sites = set(o, "sites", ::normSite),
            settings = set(o, "settings").filter { it in SETTINGS_PAGES }.toSet(),
            ytStudy = o.optBoolean("ytStudy"),
            ytShorts = o.optBoolean("ytShorts"),
            ytAllow = set(o, "ytAllow"),
            tapBlock = o.optBoolean("tapBlock"),
            blockNew = o.optBoolean("blockNew"),
            keepAcc = set(o, "keepAcc") { it.trim() },
            adbLock = o.optBoolean("adbLock"),
            waUpdates = o.optBoolean("waUpdates"),
            waStatus = o.optBoolean("waStatus"),
            waChannels = o.optBoolean("waChannels"),
            lockUntil = o.optLong("lockUntil"),
            pending = times(o, "pending"),
            added = times(o, "added"),
        )

        private fun times(o: JSONObject, k: String): Map<String, Long> {
            val m = o.optJSONObject(k) ?: return emptyMap()
            return m.keys().asSequence().associateWith { m.optLong(it) }.filterValues { it > 0 }
        }
    }
}
