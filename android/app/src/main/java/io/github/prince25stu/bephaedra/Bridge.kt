package io.github.prince25stu.bephaedra

import android.content.ContentValues
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * What the page can ask the app for (window.BPApp). Files come in as base64 chunks from shim.js,
 * are written to a temporary file, and are then saved to Downloads or handed to the share sheet.
 */
class Bridge(private val a: MainActivity) {
    private class Pending(val file: File, val out: OutputStream, val name: String, val mime: String)
    private val pending = ConcurrentHashMap<String, Pending>()

    @JavascriptInterface fun version(): String = BuildConfig.VERSION_NAME
    @JavascriptInterface fun isTablet(): Boolean = a.isTablet

    @JavascriptInterface
    fun fileBegin(name: String, mime: String): String {
        val id = System.nanoTime().toString()
        val dir = File(a.cacheDir, "shared").apply { mkdirs() }
        val safe = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "file" }
        val f = File(dir, "$id-$safe")
        pending[id] = Pending(f, FileOutputStream(f), safe, mime.ifBlank { "application/octet-stream" })
        return id
    }

    @JavascriptInterface
    fun fileChunk(id: String, b64: String) {
        pending[id]?.out?.write(Base64.decode(b64, Base64.DEFAULT))
    }

    /** how: "save" → Downloads, "share" → share sheet (Drive, WhatsApp…). Returns "" or an error. */
    @JavascriptInterface
    fun fileEnd(id: String, how: String): String {
        val p = pending.remove(id) ?: return "missing"
        p.out.close()
        return try {
            if (how == "share") share(p) else saveToDownloads(p)
            ""
        } catch (e: Exception) {
            e.message ?: "error"
        }
    }

    private fun saveToDownloads(p: Pending) {
        if (Build.VERSION.SDK_INT >= 29) {
            val r = a.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, p.name)
                put(MediaStore.Downloads.MIME_TYPE, p.mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = r.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw Exception("Downloads not available")
            r.openOutputStream(uri)!!.use { o -> p.file.inputStream().use { it.copyTo(o) } }
            v.clear(); v.put(MediaStore.Downloads.IS_PENDING, 0); r.update(uri, v, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            p.file.copyTo(File(dir, p.name), overwrite = true)
        }
        p.file.delete()
        a.runOnUiThread { Toast.makeText(a, "Downloads mein save hua: ${p.name}", Toast.LENGTH_LONG).show() }
    }

    private fun share(p: Pending) {
        // keep the real name for the receiving app (Drive shows it as the file name)
        val named = File(p.file.parentFile, p.name)
        if (named.exists()) named.delete()
        p.file.renameTo(named)
        val uri: Uri = FileProvider.getUriForFile(a, "${a.packageName}.files", named)
        val i = Intent(Intent.ACTION_SEND).setType(p.mime).putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TITLE, p.name).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        a.runOnUiThread { a.startActivity(Intent.createChooser(i, p.name)) }
    }

    /** the page's theme-color, e.g. "#090c15" */
    @JavascriptInterface
    fun setBarColor(c: String) {
        val color = try { android.graphics.Color.parseColor(c.trim()) } catch (_: Exception) { return }
        a.runOnUiThread { a.setBarColor(color) }
    }

    /** "portrait", "landscape" or "" to follow the sensor again */
    @JavascriptInterface
    fun lockOrientation(o: String) {
        a.runOnUiThread {
            a.requestedOrientation = when {
                o.startsWith("portrait") -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                o.startsWith("landscape") -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    // ---------- Focus mode ----------

    /** {cfg, acc: accessibility on, notif: notification access on, locked, now} */
    @JavascriptInterface
    fun focusGet(): String {
        val c = FocusConfig.load(a)
        return org.json.JSONObject()
            .put("cfg", c.toJson())
            .put("acc", FocusService.accessibilityOn(a))
            .put("notif", MediaWatch.on(a))
            .put("locked", c.locked())
            .put("svc", FocusService.instance != null)
            .put("admin", AdminReceiver.on(a))
            .put("secure", Keeper.canWrite(a))
            .put("accs", Keeper.enabledNow(a).let { on ->
                org.json.JSONArray(Keeper.services(a).map { (id, n) -> org.json.JSONObject().put("id", id).put("n", n).put("on", id in on) })
            })
            .put("delay", FocusConfig.DELAY)
            .put("appDelay", FocusConfig.APP_DELAY)
            .put("dbg", FocusService.debug)
            .put("now", System.currentTimeMillis())
            .put("pages", org.json.JSONArray(FocusConfig.SETTINGS_PAGES))
            .put("lockPages", org.json.JSONArray(FocusConfig.LOCK_PAGES.toList()))
            .toString()
    }

    /**
     * Saves the rules the Focus screen asks for; "" when saved, otherwise why not. While Focus mode is on,
     * looser changes wait (see [FocusConfig.plan]); a lock allows only stricter rules.
     */
    @JavascriptInterface
    fun focusSet(json: String): String = synchronized(FocusConfig) {
        val want = try { FocusConfig.parse(org.json.JSONObject(json)) } catch (e: Exception) { return "Invalid settings" }
        val cur = FocusConfig.load(a)
        val why = cur.whyNot(want)
        if (why.isNotEmpty()) return why
        val next = cur.plan(want)
        // "block new apps" starts from the apps on the phone now
        if (next.enabled && next.blockNew && !(cur.enabled && cur.blockNew)) NewApps.snapshot(a)
        FocusConfig.save(a, next)
        Keeper.ensure(a)   // a newly kept service / the debugging lock act at once
        return ""
    }

    /** copies the last YouTube screen's layout (no texts) for a problem report; false if there is none yet */
    @JavascriptInterface
    fun focusYtCopy(): Boolean {
        val rep = FocusService.ytReport
        if (rep.isBlank()) return false
        a.runOnUiThread {
            val cm = a.getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("YouTube report", rep))
        }
        return true
    }

    /** the apps on the phone that can be blocked: [{p: package, n: name}] */
    @JavascriptInterface
    fun focusApps(): String {
        val pm = a.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val skip = setOf(a.packageName)
        val seen = HashSet<String>()
        val out = org.json.JSONArray()
        pm.queryIntentActivities(i, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { (p, _) -> p !in skip && !FocusService.isSettingsPkg(p) && seen.add(p) }
            .sortedBy { it.second.lowercase() }
            .forEach { (p, n) -> out.put(org.json.JSONObject().put("p", p).put("n", n)) }
        return out.toString()
    }

    /**
     * Opens the system page where the user switches a Focus permission on: "acc" (Accessibility),
     * "notif" (Notification access) or "appinfo" (this app's info page, for "Allow restricted settings").
     * Focus mode would block these pages, so the one opened here is allowed for two minutes, but only
     * while the permission is still off.
     */
    @JavascriptInterface
    fun focusOpen(what: String) {
        val until = System.currentTimeMillis() + 120_000
        val i = when (what) {
            "notif" -> {
                if (!MediaWatch.on(a)) FocusService.grace = "notifaccess" to until
                Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            }
            "admin" -> {
                if (!AdminReceiver.on(a)) FocusService.grace = "appinfo" to until
                Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                    .putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, AdminReceiver.component(a))
                    .putExtra(android.app.admin.DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                        "Focus mode: while this is on, Be Phaedra cannot be uninstalled.")
            }
            "appinfo" -> {
                if (!FocusService.accessibilityOn(a)) FocusService.grace = "appinfo" to until
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName))
            }
            else -> {
                if (!FocusService.accessibilityOn(a)) FocusService.grace = "accessibility" to until
                Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
            }
        }
        a.runOnUiThread { runCatching { a.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
}
