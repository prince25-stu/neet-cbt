package io.github.prince25stu.bephaedra

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.FloatBuffer
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import kotlin.math.ceil

/**
 * "Block (Private)": looks at what is on screen for a woman's face, nudity or revealing photos, on the phone
 * itself. Screenshots are only held in memory for the check and are never saved or sent.
 *
 * The detector is NudeNet's 320n model (YOLOv8n, 18 classes incl. FACE_FEMALE). Its licence is AGPL-3.0, so it
 * is not shipped in the APK or the repository: the app downloads the official package from PyPI once (when
 * Block (Private) is switched on) and checks its SHA-256 before using it.
 */
object ImageGuard {
    private const val URL_WHL = "https://files.pythonhosted.org/packages/1c/ee/1aa02d44ba958cc77e16ff1e41a0aac5e721037db7bf62b9c9d124917f87/nudenet-3.4.2-py3-none-any.whl"
    private const val ENTRY = "nudenet/320n.onnx"
    private const val SHA256 = "c15d8273adad2d0a92f014cc69ab2d6c311a06777a55545f2c4eb46f51911f0f"
    private const val SIZE = 320

    // class ids (see NudeNet's labels)
    private const val FACE_FEMALE = 1
    private val EXPOSED = intArrayOf(2, 3, 4, 6, 14)     // buttocks, female breast, genitalia, anus, male genitalia
    private val COVERED = intArrayOf(0, 16, 17)          // covered female genitalia / breast, covered buttocks

    enum class Kind { FEMALE, ADULT, PRIVATE }

    /** "" (not downloaded), "downloading:NN", "ready", or "error:…" (shown on the Focus screen) */
    @Volatile var state: String = ""
    @Volatile private var session: OrtSession? = null
    private var lastTry = 0L

    private fun file(c: Context) = File(c.filesDir, "focus/320n.onnx")
    fun ready(c: Context): Boolean = file(c).length() == 12150158L
    fun status(c: Context): String = if (ready(c)) "ready" else state

    /** downloads the model in the background (at most once every 10 minutes after a failure) */
    @Synchronized fun download(c: Context) {
        if (ready(c) || state.startsWith("downloading")) return
        val now = System.currentTimeMillis()
        if (state.startsWith("error") && now - lastTry < 10 * 60_000) return
        lastTry = now
        state = "downloading:0"
        val app = c.applicationContext
        Thread {
            state = try { fetch(app); "ready" } catch (e: Exception) { "error:" + (e.message ?: e.javaClass.simpleName).take(80) }
        }.start()
    }

    private fun fetch(c: Context) {
        val out = file(c)
        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, "320n.part")
        val con = (URL(URL_WHL).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 30_000 }
        try {
            if (con.responseCode != 200) throw Exception("HTTP ${con.responseCode}")
            val total = con.contentLengthLong.takeIf { it > 0 } ?: 10_595_223L
            var read = 0L
            val counting = object : FilterInputStream(con.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
                    if (it > 0) { read += it; state = "downloading:" + (read * 100 / total).coerceIn(0, 99) }
                }
            }
            ZipInputStream(counting).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: throw Exception("model file nahi mili")
                    if (e.name != ENTRY) continue
                    val md = MessageDigest.getInstance("SHA-256")
                    tmp.outputStream().use { o ->
                        val buf = ByteArray(64 * 1024)
                        while (true) { val n = zip.read(buf); if (n < 0) break; o.write(buf, 0, n); md.update(buf, 0, n) }
                    }
                    val hex = md.digest().joinToString("") { "%02x".format(it) }
                    if (hex != SHA256) { tmp.delete(); throw Exception("file kharab mili (SHA-256)") }
                    if (!tmp.renameTo(out)) throw Exception("save nahi hua")
                    return
                }
            }
        } finally { con.disconnect(); tmp.delete() }
    }

    private fun session(c: Context): OrtSession? = session ?: synchronized(this) {
        session ?: runCatching {
            val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
            OrtEnvironment.getEnvironment().createSession(file(c).path, opts)
        }.getOrNull().also { session = it }
    }

    /** checks a screenshot; the screen is cut into square tiles so faces stay large enough for the model */
    fun analyze(c: Context, shot: Bitmap): Kind? {
        val s = session(c) ?: return null
        val w = shot.width; val h = shot.height
        val side = minOf(w, h)
        val n = if (h > w) ceil(h.toDouble() / w).toInt() else if (w > h) ceil(w.toDouble() / h).toInt() else 1
        val tile = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tile)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val px = IntArray(SIZE * SIZE)
        val input = FloatArray(3 * SIZE * SIZE)
        var verdict: Kind? = null
        try {
            for (k in 0 until n) {
                // evenly spaced square tiles along the long side (they overlap a little)
                val off = if (n == 1) 0 else ((maxOf(w, h) - side) * k / (n - 1))
                val src = if (h >= w) Rect(0, off, w, off + side) else Rect(off, 0, off + side, h)
                canvas.drawColor(Color.BLACK)
                canvas.drawBitmap(shot, src, Rect(0, 0, SIZE, SIZE), paint)
                tile.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
                val plane = SIZE * SIZE
                for (i in 0 until plane) {
                    val p = px[i]
                    input[i] = (p shr 16 and 0xFF) / 255f
                    input[plane + i] = (p shr 8 and 0xFF) / 255f
                    input[2 * plane + i] = (p and 0xFF) / 255f
                }
                val env = OrtEnvironment.getEnvironment()
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())).use { t ->
                    s.run(mapOf(s.inputNames.first() to t)).use { r ->
                        @Suppress("UNCHECKED_CAST")
                        val out = (r[0].value as Array<Array<FloatArray>>)[0]   // [4 + 18][anchors]
                        fun best(cls: Int): Float { var m = 0f; for (v in out[4 + cls]) if (v > m) m = v; return m }
                        when {
                            EXPOSED.any { best(it) >= 0.5f } -> return Kind.ADULT
                            COVERED.any { best(it) >= 0.6f } -> verdict = Kind.PRIVATE
                            verdict == null && best(FACE_FEMALE) >= 0.4f -> verdict = Kind.FEMALE
                        }
                    }
                }
            }
        } finally { tile.recycle() }
        return verdict
    }
}
