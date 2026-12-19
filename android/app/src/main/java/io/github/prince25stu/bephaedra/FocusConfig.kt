package io.github.prince25stu.bephaedra

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Focus mode settings, saved in the app (not in the web page), so clearing site data or the
 * app's Reset does not turn the blocker off.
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

    /** "" if [next] may replace this config now, otherwise the reason (shown to the user) */
    fun whyNot(next: FocusConfig, now: Long = System.currentTimeMillis()): String {
        if (next.lockUntil > now + MAX_LOCK_MS) return "A lock can last 30 days at most"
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

    companion object {
        const val MAX_LOCK_MS = 30L * 24 * 60 * 60 * 1000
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

        fun load(c: Context): FocusConfig = cached ?: run {
            val s = prefs(c).getString("cfg", null)
            val f = s?.let { runCatching { parse(JSONObject(it)) }.getOrNull() }
            // before the first unlock an old install's settings may not be moved yet: don't remember "nothing"
            if (f != null || androidx.core.os.UserManagerCompat.isUserUnlocked(c)) cached = f ?: FocusConfig()
            f ?: FocusConfig()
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
        )
    }
}
