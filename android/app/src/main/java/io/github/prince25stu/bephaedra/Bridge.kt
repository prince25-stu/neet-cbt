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
}
