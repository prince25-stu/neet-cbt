package io.github.prince25stu.bephaedra

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.webkit.*
import android.widget.Toast
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.io.File

/**
 * Be Phaedra as an Android app: a WebView that opens the hosted app (so every change on the site reaches the
 * app by itself, and the site's service worker keeps it working offline), plus the few things a browser page
 * cannot do on its own here — saving and sharing files, picking files and photos, full screen, screen rotation.
 */
class MainActivity : Activity() {
    companion object {
        const val START_URL = "https://prince25-stu.github.io/neet-cbt/"
        const val HOST = "prince25-stu.github.io"
        const val PATH = "/neet-cbt/"
        private const val REQ_FILE = 41
    }

    lateinit var web: WebView
    private lateinit var root: FrameLayout
    private var barColor = Color.parseColor("#F3F5FB")
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var cameraUri: Uri? = null
    private val shim by lazy { assets.open("shim.js").bufferedReader().use { it.readText() } }

    /** tablets (shorter side at least 600 dp) run full screen; phones keep their status and navigation bars */
    val isTablet get() = resources.configuration.smallestScreenWidthDp >= 600

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        web = WebView(this)
        root = FrameLayout(this).apply { addView(web, FrameLayout.LayoutParams(-1, -1)) }
        setContentView(root)
        // Phones: the page sits between the status bar and the navigation bar (decor fits the system windows;
        // on Android 15 the theme opts out of edge-to-edge for this). Should the system still draw the page
        // under a bar, the padding below keeps it clear. Tablets: immersive, the page fills the screen.
        WindowCompat.setDecorFitsSystemWindows(window, !isTablet)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, ins ->
            val bars = if (isTablet) ins.getInsets(WindowInsetsCompat.Type.displayCutout())
                else ins.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = ins.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }
        setBarColor(barColor)
        applyFullScreen()

        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            textZoom = 100
            allowFileAccess = false
            allowContentAccess = true
            userAgentString = "$userAgentString BePhaedraApp/${BuildConfig.VERSION_NAME}"
        }
        web.addJavascriptInterface(Bridge(this), "BPApp")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(web, shim, setOf("https://$HOST"))
        }
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                if (u.scheme == "https" && u.host == HOST && (u.path ?: "").startsWith(PATH)) return false
                // anything else (GitHub, help links…) opens in the browser
                try { startActivity(Intent(Intent.ACTION_VIEW, u)) } catch (_: ActivityNotFoundException) {}
                return true
            }
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                if (!WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) view.evaluateJavascript(shim, null)
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, p: WebChromeClient.FileChooserParams): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = cb
                return openChooser(p)
            }
        }
        web.setDownloadListener { url, _, _, mime, _ ->
            // plain links to files on the site; blob: downloads go through the shim
            if (url.startsWith("http")) try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
            else Toast.makeText(this, "Download: $mime", Toast.LENGTH_SHORT).show()
        }

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(START_URL)
    }

    private fun openChooser(p: WebChromeClient.FileChooserParams): Boolean {
        val accept = p.acceptTypes.joinToString(",").lowercase()
        val wantsImage = accept.contains("image")
        val camera = if (wantsImage) cameraIntent() else null
        val intent = if (p.isCaptureEnabled && camera != null) camera else {
            val pick = Intent(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = when {
                    accept.contains("pdf") -> "application/pdf"
                    wantsImage -> "image/*"
                    else -> "*/*"
                }
                if (p.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            }
            Intent.createChooser(pick, null).apply { if (camera != null) putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(camera)) }
        }
        return try { startActivityForResult(intent, REQ_FILE); true } catch (_: ActivityNotFoundException) {
            fileCb?.onReceiveValue(null); fileCb = null; false
        }
    }

    private fun cameraIntent(): Intent? {
        val dir = File(cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "photo-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        cameraUri = uri
        return Intent(MediaStore.ACTION_IMAGE_CAPTURE).putExtra(MediaStore.EXTRA_OUTPUT, uri)
            .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode != REQ_FILE) return super.onActivityResult(requestCode, resultCode, data)
        val cb = fileCb ?: return
        fileCb = null
        if (resultCode != RESULT_OK) { cb.onReceiveValue(null); return }
        val clip = data?.clipData
        val uris = when {
            clip != null -> Array(clip.itemCount) { clip.getItemAt(it).uri }
            data?.data != null -> arrayOf(data.data!!)
            cameraUri != null -> arrayOf(cameraUri!!) // a photo just taken
            else -> null
        }
        cb.onReceiveValue(uris)
    }

    fun applyFullScreen() {
        val c = WindowInsetsControllerCompat(window, window.decorView)
        WindowCompat.setDecorFitsSystemWindows(window, !isTablet)
        if (isTablet) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
        ViewCompat.requestApplyInsets(root)
    }

    /** the page's theme colour (light / dark): fills the strips behind the bars, with icons that stay readable */
    fun setBarColor(color: Int) {
        barColor = color
        root.setBackgroundColor(color)
        window.decorView.setBackgroundColor(color)
        @Suppress("DEPRECATION")
        run { window.statusBarColor = color; window.navigationBarColor = color }
        val light = ColorUtils.calculateLuminance(color) > 0.5
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = light
            isAppearanceLightNavigationBars = light
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyFullScreen()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        applyFullScreen()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        // let the page close an open panel first (Escape); then go back in its history; else leave the app
        web.evaluateJavascript("(window.bpBack&&window.bpBack())?'1':'0'") { r ->
            if (r?.contains("1") == true) return@evaluateJavascript
            if (web.canGoBack()) web.goBack() else moveTaskToBack(true)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() { super.onResume(); web.onResume() }
    override fun onPause() { web.onPause(); super.onPause() }
}
