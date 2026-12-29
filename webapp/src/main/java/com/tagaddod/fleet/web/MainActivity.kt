package com.tagaddod.fleet.web

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.InputStream
import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.webkit.WebViewAssetLoader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * The published web app in a full-screen WebView: the same thirteen tabs, the same
 * markup and the same calculations, loaded from inside the APK.
 */
class MainActivity : ComponentActivity() {

    companion object {
        // The site's own origin. Keeping it is what keeps stored data (the session, the
        // drafts, the offline queue, the bascule ledger) from being orphaned.
        const val HOST = "fleet-tagaddod.ai.studio"
        const val START_URL = "https://$HOST/index.html"
    }

    private lateinit var web: WebView
    private lateinit var loader: WebViewAssetLoader

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var cameraTarget: File? = null
    private var geoCallback: GeolocationPermissions.Callback? = null
    private var geoOrigin: String? = null
    private var pendingMic: PermissionRequest? = null

    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val callback = fileCallback ?: return@registerForActivityResult
        fileCallback = null
        val data = result.data
        val picked: Uri? = when {
            result.resultCode != RESULT_OK -> null
            data?.data != null -> data.data
            (data?.clipData?.itemCount ?: 0) > 0 -> data?.clipData?.getItemAt(0)?.uri
            cameraTarget != null -> FileProvider.getUriForFile(this, "$packageName.fileprovider", cameraTarget!!)
            else -> null
        }
        callback.onReceiveValue(picked?.let { arrayOf(it) })
    }

    private val askPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val geo = geoCallback
        if (geo != null) {
            geo.invoke(geoOrigin, grants.values.any { it }, false)
            geoCallback = null
            geoOrigin = null
        }
        val mic = pendingMic
        if (mic != null) {
            pendingMic = null
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                mic.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
            } else {
                mic.deny()
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        loader = WebViewAssetLoader.Builder()
            .setDomain(HOST)
            .addPathHandler("/", ShellHandler(this))
            .build()

        web = WebView(this)
        web.setBackgroundColor(0xFFF7F3EE.toInt())
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        web.addJavascriptInterface(Bridge(), "TagaddodHost")

        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                loader.shouldInterceptRequest(request.url) ?: HostedAssets.open(this@MainActivity, request.url)

            override fun onPageFinished(view: WebView, url: String) {
                // The share fallback is an <a download>; remember the name it asked for so the
                // saved file keeps the app's own Arabic filename.
                view.evaluateJavascript(
                    "(function(){if(window.__tagaddodShim)return;window.__tagaddodShim=1;" +
                        "document.addEventListener('click',function(e){" +
                        "var a=e.target&&e.target.closest?e.target.closest('a[download]'):null;" +
                        "if(a)window.__tagaddodDownloadName=a.getAttribute('download')||'';},true);})();",
                    null
                )
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "https" && url.host == HOST) return false
                return openOutside(url)
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                val accept = params?.acceptTypes?.filter { it.contains('/') } ?: emptyList()
                val wantsImage = accept.isEmpty() || accept.any { it.startsWith("image/") }
                val gallery = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = if (wantsImage) "image/*" else "*/*"
                    if (accept.isNotEmpty()) putExtra(Intent.EXTRA_MIME_TYPES, accept.toTypedArray())
                }
                val chooser = Intent(Intent.ACTION_CHOOSER).apply {
                    putExtra(Intent.EXTRA_INTENT, gallery)
                    putExtra(Intent.EXTRA_TITLE, "اختار صورة")
                    if (wantsImage) {
                        val target = newCameraFile()
                        cameraTarget = target
                        val shot = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                            putExtra(
                                MediaStore.EXTRA_OUTPUT,
                                FileProvider.getUriForFile(this@MainActivity, "$packageName.fileprovider", target)
                            )
                            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(shot))
                    }
                }
                return try {
                    pickFile.launch(chooser)
                    true
                } catch (e: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }

            override fun onGeolocationPermissionsShowPrompt(origin: String, callback: GeolocationPermissions.Callback) {
                if (hasLocation()) {
                    callback.invoke(origin, true, false)
                } else {
                    geoOrigin = origin
                    geoCallback = callback
                    askPermissions.launch(
                        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
                    )
                }
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                // The dictation button records with getUserMedia, so the mic has to be allowed.
                if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)) {
                    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    } else {
                        pendingMic = request
                        askPermissions.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                    }
                } else {
                    request.deny()
                }
            }
        }

        web.setDownloadListener { url, _, _, mimeType, _ ->
            when {
                url.startsWith("blob:") -> saveBlob(url, mimeType)
                url.startsWith("data:") -> saveDataUrl(url)
                else -> openOutside(Uri.parse(url))
            }
        }

        setContentView(web)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })

        if (savedInstanceState == null) {
            web.loadUrl(START_URL)
        } else {
            web.restoreState(savedInstanceState)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onPause() {
        super.onPause()
        web.onPause()
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
    }

    private fun hasLocation(): Boolean =
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun newCameraFile(): File {
        val dir = File(cacheDir, "shots").apply { mkdirs() }
        return File(dir, "shot-${System.currentTimeMillis()}.jpg")
    }

    private fun openOutside(uri: Uri): Boolean {
        val intent = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            toast("مفيش تطبيق يفتح الرابط ده")
            true
        }
    }

    /**
     * The share buttons build the image in the page and fall back to an <a download> with
     * a blob: URL when navigator.share is missing, which is always the case in a WebView.
     * The bytes only exist inside the page, so they come out as a data URL and are saved
     * to Downloads here, then offered to the share sheet.
     */
    private fun saveBlob(url: String, mimeType: String?) {
        val quotedUrl = quote(url)
        val quotedMime = quote(mimeType ?: "")
        web.evaluateJavascript(
            """
            (function(){
              fetch($quotedUrl).then(function(r){ return r.blob(); }).then(function(b){
                var reader = new FileReader();
                reader.onload = function(){
                  TagaddodHost.save(reader.result, (window.__tagaddodDownloadName || ''), (b.type || $quotedMime));
                };
                reader.readAsDataURL(b);
              }).catch(function(){ TagaddodHost.failed(); });
            })();
            """.trimIndent(),
            null
        )
    }

    private fun saveDataUrl(url: String) {
        val comma = url.indexOf(',')
        if (comma < 0) return
        val head = url.substring(0, comma)
        val mime = head.substringAfter("data:").substringBefore(';').ifBlank { "application/octet-stream" }
        try {
            val bytes = Base64.decode(url.substring(comma + 1), Base64.DEFAULT)
            val name = "tagaddod-${System.currentTimeMillis()}.${extensionFor(mime)}"
            val uri = writeToDownloads(bytes, name, mime)
            toast("تم حفظ الملف: $name")
            share(uri, mime)
        } catch (e: Exception) {
            toast("تعذر حفظ الملف")
        }
    }

    private fun writeToDownloads(bytes: ByteArray, name: String, mime: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IOException("no downloads entry")
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("no stream")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            contentResolver.update(uri, done, null, null)
            return uri
        }
        val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: filesDir
        dir.mkdirs()
        val out = File(dir, name)
        FileOutputStream(out).use { it.write(bytes) }
        return FileProvider.getUriForFile(this, "$packageName.fileprovider", out)
    }

    private fun share(uri: Uri, mime: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(Intent.createChooser(send, "مشاركة"))
        } catch (e: ActivityNotFoundException) {
            // saved already; nothing else to do
        }
    }

    private fun quote(value: String): String {
        val out = StringBuilder("\"")
        for (c in value) {
            when (c) {
                '\\' -> out.append("\\\\")
                '"' -> out.append("\\\"")
                '\n' -> out.append("\\n")
                '\r' -> out.append("\\r")
                '\t' -> out.append("\\t")
                else -> if (c < ' ') out.append(String.format("\\u%04x", c.code)) else out.append(c)
            }
        }
        return out.append('"').toString()
    }

    private fun extensionFor(mime: String): String = when (mime.substringAfter('/').lowercase()) {
        "png" -> "png"
        "jpeg", "jpg" -> "jpg"
        "webp" -> "webp"
        "pdf" -> "pdf"
        "plain" -> "txt"
        else -> "bin"
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    inner class Bridge {
        @JavascriptInterface
        fun save(dataUrl: String, name: String, mime: String) {
            runOnUiThread {
                try {
                    val comma = dataUrl.indexOf(',')
                    if (comma < 0) return@runOnUiThread
                    val head = dataUrl.substring(0, comma)
                    val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
                    val type = mime.ifBlank {
                        head.substringAfter("data:").substringBefore(';').ifBlank { "application/octet-stream" }
                    }
                    val fileName = name.ifBlank { "tagaddod-${System.currentTimeMillis()}.${extensionFor(type)}" }
                    val uri = writeToDownloads(bytes, fileName, type)
                    toast("تم حفظ الملف: $fileName")
                    share(uri, type)
                } catch (e: Exception) {
                    toast("تعذر حفظ الملف")
                }
            }
        }

        @JavascriptInterface
        fun failed() {
            runOnUiThread { toast("تعذر تجهيز الملف للمشاركة") }
        }
    }
}



/**
 * Serves the published web build straight out of the APK's assets/web folder.
 *
 * The WebView sees https://fleet-tagaddod.ai.studio/... , the same origin the site has
 * on the web, so localStorage, IndexedDB and every stored key the app uses stay where
 * they are and are never orphaned by a future build.
 */
class ShellHandler(private val context: Context) : WebViewAssetLoader.PathHandler {

    override fun handle(path: String): WebResourceResponse? {
        val requested = path.trimStart('/')

        // The page tries to register /sw.js. A service worker inside the WebView would
        // own the network for the whole origin and its fetches never pass through the
        // asset loader, so the app would stop loading from the APK. Refusing it keeps
        // every request going to the bundled files; the page swallows the failure.
        if (requested == "sw.js" || requested == "service-worker.js") return notFound()

        val name = when {
            requested.isEmpty() -> "index.html"
            requested.endsWith("/") -> requested + "index.html"
            else -> requested
        }
        open(name)?.let { return response(name, it) }

        // Routes without a file extension fall back to the shell. A missing file that
        // has one (version.json, build-id.json) must 404, so the app's own update check
        // skips instead of trying to parse the HTML shell as JSON.
        if (!name.substringAfterLast('/').contains('.')) {
            open("index.html")?.let { return response("index.html", it) }
        }
        return notFound()
    }

    private fun open(name: String): InputStream? =
        try {
            context.assets.open("web/$name")
        } catch (e: IOException) {
            null
        }

    private fun response(name: String, stream: InputStream): WebResourceResponse {
        val (mime, charset) = mimeOf(name)
        val headers = HashMap<String, String>()
        headers["Cache-Control"] = "no-cache"
        return WebResourceResponse(mime, charset, 200, "OK", headers, stream)
    }

    private fun notFound(): WebResourceResponse {
        val headers = HashMap<String, String>()
        headers["Cache-Control"] = "no-cache"
        return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", headers, ByteArrayInputStream(ByteArray(0)))
    }
}

/**
 * Files the page loads from other servers that are shipped inside the APK instead, so
 * the design and the Excel export do not depend on a connection: the Google fonts the
 * stylesheet asks for and the xlsx library the export loads from jsdelivr.
 */
object HostedAssets {

    fun open(context: Context, url: Uri): WebResourceResponse? {
        val path = url.path ?: return null
        val asset = when (url.host) {
            "fonts.googleapis.com" -> if (path.startsWith("/css2")) "hosted/fonts.css" else return null
            "fonts.gstatic.com" -> "hosted/gstatic/" + path.substringAfterLast('/')
            "cdn.jsdelivr.net" -> if (path.endsWith("xlsx.bundle.js")) "hosted/xlsx.bundle.js" else return null
            else -> return null
        }
        val stream = try {
            context.assets.open("web/$asset")
        } catch (e: IOException) {
            return null
        }
        val (mime, charset) = mimeOf(asset)
        val headers = HashMap<String, String>()
        // Fonts and scripts come from another origin, so the browser wants CORS on them.
        headers["Access-Control-Allow-Origin"] = "*"
        headers["Cache-Control"] = "max-age=31536000"
        return WebResourceResponse(mime, charset, 200, "OK", headers, stream)
    }
}

fun mimeOf(name: String): Pair<String, String?> = when (name.substringAfterLast('.', "").lowercase()) {
    "html", "htm" -> "text/html" to "utf-8"
    "js", "mjs" -> "text/javascript" to "utf-8"
    "css" -> "text/css" to "utf-8"
    "json", "webmanifest" -> "application/json" to "utf-8"
    "txt" -> "text/plain" to "utf-8"
    "svg" -> "image/svg+xml" to "utf-8"
    "png" -> "image/png" to null
    "jpg", "jpeg" -> "image/jpeg" to null
    "webp" -> "image/webp" to null
    "gif" -> "image/gif" to null
    "ico" -> "image/x-icon" to null
    "woff2" -> "font/woff2" to null
    "woff" -> "font/woff" to null
    "ttf" -> "font/ttf" to null
    "map" -> "application/json" to "utf-8"
    else -> "application/octet-stream" to null
}
