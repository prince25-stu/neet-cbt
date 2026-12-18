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
 * "Block (Private)": looks at what is on screen for a girl's / woman's face, nudity or revealing photos, on the
 * phone itself. Screenshots are only held in memory for the check and are never saved or sent.
 *
 * Two models, both run with ONNX Runtime:
 * 1. NudeNet 320n (YOLOv8n, 18 classes) finds faces and body parts. Its FACE_FEMALE / FACE_MALE labels can't
 *    tell men from women (on test photos it called 29 of 30 men "female"), so it is only used to find faces.
 *    Licence AGPL-3.0: downloaded from PyPI (the official wheel), SHA-256 checked, not in the APK or the repo.
 * 2. InsightFace "genderage" (1.3 MB) then looks at each face, cut out of the full-resolution screenshot, and
 *    says female or male. Same test photos: 31/31 women found, 0/30 men blocked. InsightFace's pretrained
 *    models are for non-commercial use; downloaded from the UniFace release, SHA-256 checked, not shipped.
 */
object ImageGuard {
    private class Model(val name: String, val url: String, val zipEntry: String?, val sha256: String, val size: Long)

    private val DETECTOR = Model("320n.onnx",
        "https://files.pythonhosted.org/packages/1c/ee/1aa02d44ba958cc77e16ff1e41a0aac5e721037db7bf62b9c9d124917f87/nudenet-3.4.2-py3-none-any.whl",
        "nudenet/320n.onnx", "c15d8273adad2d0a92f014cc69ab2d6c311a06777a55545f2c4eb46f51911f0f", 12150158L)
    private val GENDER = Model("genderage.onnx",
        "https://github.com/yakhyo/uniface/releases/download/weights/genderage.onnx",
        null, "4fde69b1c810857b88c64a335084f1c3fe8f01246c9a191b48c7bb756d6652fb", 1322532L)
    private val MODELS = listOf(DETECTOR, GENDER)

    private const val SIZE = 320          // detector input
    private const val G_SIZE = 96         // gender model input

    // NudeNet class ids
    private const val FACE_FEMALE = 1
    private const val FACE_MALE = 12
    private val EXPOSED = intArrayOf(2, 3, 4, 6, 14)     // buttocks, female breast, genitalia, anus, male genitalia
    private val COVERED = intArrayOf(0, 16, 17)          // covered female genitalia / breast, covered buttocks

    private const val FACE_MIN = 0.35f     // detector score for "this is a face"
    private const val FACE_PX = 40         // smaller faces (in screen pixels) are too small to judge
    private const val FEMALE_MIN = 0.90f   // gender model: women scored ≥ 0.95 on the tests, men ≤ 0.37 (one 0.82)

    enum class Kind { FEMALE, ADULT, PRIVATE }

    /** "" (not downloaded), "downloading:NN", "ready", or "error:…" (shown on the Focus screen) */
    @Volatile var state: String = ""
    /** what the last check saw, for the Jaanch log */
    @Volatile var lastInfo: String = ""
    @Volatile private var detector: OrtSession? = null
    @Volatile private var gender: OrtSession? = null
    private var lastTry = 0L

    private fun file(c: Context, m: Model) = File(c.filesDir, "focus/" + m.name)
    fun ready(c: Context): Boolean = MODELS.all { file(c, it).length() == it.size }
    fun status(c: Context): String = if (ready(c)) "ready" else state

    /** downloads the models in the background (at most once every 10 minutes after a failure) */
    @Synchronized fun download(c: Context) {
        if (ready(c) || state.startsWith("downloading")) return
        val now = System.currentTimeMillis()
        if (state.startsWith("error") && now - lastTry < 10 * 60_000) return
        lastTry = now
        state = "downloading:0"
        val app = c.applicationContext
        Thread {
            state = try {
                // the detector is ~92% of the bytes
                if (file(app, DETECTOR).length() != DETECTOR.size) fetch(app, DETECTOR, 0, 92)
                if (file(app, GENDER).length() != GENDER.size) fetch(app, GENDER, 92, 99)
                "ready"
            } catch (e: Exception) { "error:" + (e.message ?: e.javaClass.simpleName).take(80) }
        }.start()
    }

    private fun fetch(c: Context, m: Model, from: Int, to: Int) {
        val out = file(c, m)
        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, m.name + ".part")
        val con = (URL(m.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000; readTimeout = 30_000; instanceFollowRedirects = true
        }
        try {
            if (con.responseCode != 200) throw Exception("HTTP ${con.responseCode}")
            val total = con.contentLengthLong.takeIf { it > 0 } ?: m.size
            var read = 0L
            val counting = object : FilterInputStream(con.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also {
                    if (it > 0) { read += it; state = "downloading:" + (from + read * (to - from) / total).coerceIn(0, 99) }
                }
            }
            fun save(src: InputStream) {
                val md = MessageDigest.getInstance("SHA-256")
                tmp.outputStream().use { o ->
                    val buf = ByteArray(64 * 1024)
                    while (true) { val n = src.read(buf); if (n < 0) break; o.write(buf, 0, n); md.update(buf, 0, n) }
                }
                val hex = md.digest().joinToString("") { "%02x".format(it) }
                if (hex != m.sha256) { tmp.delete(); throw Exception("file kharab mili (SHA-256)") }
                if (!tmp.renameTo(out)) throw Exception("save nahi hua")
            }
            if (m.zipEntry == null) save(counting)
            else ZipInputStream(counting).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: throw Exception("model file nahi mili")
                    if (e.name == m.zipEntry) { save(zip); return }
                }
            }
        } finally { con.disconnect(); tmp.delete() }
    }

    private fun open(c: Context, m: Model): OrtSession? = runCatching {
        val opts = OrtSession.SessionOptions().apply { setIntraOpNumThreads(2) }
        OrtEnvironment.getEnvironment().createSession(file(c, m).path, opts)
    }.getOrNull()

    private fun sessions(c: Context): Pair<OrtSession, OrtSession>? = synchronized(this) {
        if (detector == null) detector = open(c, DETECTOR)
        if (gender == null) gender = open(c, GENDER)
        val d = detector; val g = gender
        if (d != null && g != null) d to g else null
    }

    private class Face(val cx: Float, val cy: Float, val side: Float, val score: Float)

    /**
     * Checks a screenshot. The screen is cut into square tiles (so faces stay large enough for the detector);
     * every face found is then judged by the gender model on the full-resolution screenshot.
     */
    fun analyze(c: Context, shot: Bitmap): Kind? {
        val (det, gen) = sessions(c) ?: return null
        val env = OrtEnvironment.getEnvironment()
        val w = shot.width; val h = shot.height
        val side = minOf(w, h)
        val n = if (h > w) ceil(h.toDouble() / w).toInt() else if (w > h) ceil(w.toDouble() / h).toInt() else 1
        val tile = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(tile)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val px = IntArray(SIZE * SIZE)
        val input = FloatArray(3 * SIZE * SIZE)
        val faces = ArrayList<Face>()
        var covered = false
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
                OnnxTensor.createTensor(env, FloatBuffer.wrap(input), longArrayOf(1, 3, SIZE.toLong(), SIZE.toLong())).use { t ->
                    det.run(mapOf(det.inputNames.first() to t)).use { r ->
                        @Suppress("UNCHECKED_CAST")
                        val out = (r[0].value as Array<Array<FloatArray>>)[0]   // [4 + 18][anchors]: cx, cy, w, h, scores
                        fun best(cls: Int): Float { var m = 0f; for (v in out[4 + cls]) if (v > m) m = v; return m }
                        if (EXPOSED.any { best(it) >= 0.5f }) { lastInfo = "nudity"; return Kind.ADULT }
                        if (COVERED.any { best(it) >= 0.6f }) covered = true
                        // faces, in screenshot pixels
                        val scale = side / SIZE.toFloat()
                        val fF = out[4 + FACE_FEMALE]; val fM = out[4 + FACE_MALE]
                        for (a in fF.indices) {
                            val sc = maxOf(fF[a], fM[a])
                            if (sc < FACE_MIN) continue
                            val fx = out[0][a] * scale + src.left; val fy = out[1][a] * scale + src.top
                            val fs = maxOf(out[2][a], out[3][a]) * scale
                            if (fs < FACE_PX) continue
                            // one entry per face: keep the best-scored box among overlapping ones
                            val same = faces.indexOfFirst { kotlin.math.abs(it.cx - fx) < maxOf(it.side, fs) / 2 && kotlin.math.abs(it.cy - fy) < maxOf(it.side, fs) / 2 }
                            if (same < 0) faces += Face(fx, fy, fs, sc) else if (faces[same].score < sc) faces[same] = Face(fx, fy, fs, sc)
                        }
                    }
                }
            }
        } finally { tile.recycle() }

        // judge the biggest faces (at most 4) with the gender model
        var bestFemale = 0f
        val g = Bitmap.createBitmap(G_SIZE, G_SIZE, Bitmap.Config.ARGB_8888)
        try {
            val gc = Canvas(g)
            val gpx = IntArray(G_SIZE * G_SIZE)
            val gin = FloatArray(3 * G_SIZE * G_SIZE)
            for (f in faces.sortedByDescending { it.side }.take(4)) {
                val half = f.side * 0.75f   // a square 1.5× the face, centred on it (as the model was trained)
                gc.drawColor(Color.BLACK)
                gc.drawBitmap(shot, Rect((f.cx - half).toInt(), (f.cy - half).toInt(), (f.cx + half).toInt(), (f.cy + half).toInt()),
                    android.graphics.RectF(0f, 0f, G_SIZE.toFloat(), G_SIZE.toFloat()), paint)
                g.getPixels(gpx, 0, G_SIZE, 0, 0, G_SIZE, G_SIZE)
                val plane = G_SIZE * G_SIZE
                for (i in 0 until plane) {   // RGB, 0..255
                    val p = gpx[i]
                    gin[i] = (p shr 16 and 0xFF).toFloat()
                    gin[plane + i] = (p shr 8 and 0xFF).toFloat()
                    gin[2 * plane + i] = (p and 0xFF).toFloat()
                }
                OnnxTensor.createTensor(env, FloatBuffer.wrap(gin), longArrayOf(1, 3, G_SIZE.toLong(), G_SIZE.toLong())).use { t ->
                    gen.run(mapOf(gen.inputNames.first() to t)).use { r ->
                        @Suppress("UNCHECKED_CAST")
                        val o = (r[0].value as Array<FloatArray>)[0]           // [female, male, age]
                        val m = maxOf(o[0], o[1])
                        val e0 = kotlin.math.exp((o[0] - m).toDouble()); val e1 = kotlin.math.exp((o[1] - m).toDouble())
                        val pf = (e0 / (e0 + e1)).toFloat()
                        if (pf > bestFemale) bestFemale = pf
                    }
                }
            }
        } finally { g.recycle() }

        lastInfo = "${faces.size} chehra · ladki ${"%.2f".format(bestFemale)}" + if (covered) " · covered" else ""
        return when {
            covered -> Kind.PRIVATE
            bestFemale >= FEMALE_MIN -> Kind.FEMALE
            else -> null
        }
    }
}
