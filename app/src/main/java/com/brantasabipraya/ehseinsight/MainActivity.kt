package com.brantasabipraya.ehseinsight

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.print.PrintAttributes
import android.print.PrintManager
import android.provider.MediaStore
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity() {

    companion object {
        // WAJIB DIGANTI dengan URL Web App /exec dari Google Apps Script e-HSE_Insight_V2 Anda
        private const val APP_URL = "https://script.google.com/macros/s/AKfycbwtlm5Axt5_5HuF11w2yA-n2NzP2hueNds-tgs-D8mKE6BZjiYWvNNbvPMhOlmQa1Flkg/exec"
    }

    private lateinit var webView: WebView
    private lateinit var progressBar: ProgressBar
    private lateinit var errorView: LinearLayout
    private lateinit var tvErrorDesc: TextView

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var cameraPhotoUri: Uri? = null
    private var lastBackPressMs: Long = 0L
    private var printWebView: WebView? = null

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback ?: return@registerForActivityResult
        var results: Array<Uri>? = null

        if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            when {
                data?.clipData != null -> {
                    val count = data.clipData!!.itemCount
                    results = Array(count) { i -> data.clipData!!.getItemAt(i).uri }
                }
                data?.data != null -> {
                    results = arrayOf(data.data!!)
                }
                cameraPhotoUri != null -> {
                    results = arrayOf(cameraPhotoUri!!)
                }
            }
        }

        callback.onReceiveValue(results)
        filePathCallback = null
        cameraPhotoUri = null
    }

    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        launchFileChooser(pendingAllowMultiple)
    }

    private var pendingAllowMultiple: Boolean = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        progressBar = findViewById(R.id.progressBar)
        errorView = findViewById(R.id.errorView)
        tvErrorDesc = findViewById(R.id.tvErrorDesc)

        findViewById<Button>(R.id.btnRetry).setOnClickListener {
            errorView.visibility = View.GONE
            webView.visibility = View.VISIBLE
            webView.reload()
        }

        setupWebView()
        setupBackNavigation()

        if (savedInstanceState == null) {
            if (APP_URL.contains("GANTI_DENGAN_ID_DEPLOYMENT_ANDA")) {
                showError("URL Web App belum diisi. Edit APP_URL di MainActivity.kt dengan URL /exec Google Apps Script Anda.")
            } else {
                webView.loadUrl(APP_URL)
            }
        } else {
            webView.restoreState(savedInstanceState)
        }
    }

    inner class PrintBridge {
        @JavascriptInterface
        fun printCurrentPage(jobName: String?) {
            runOnUiThread {
                val title = if (jobName.isNullOrBlank()) "e-HSE INSIGHT" else jobName.trim()
                createPrintJob(webView, title)
            }
        }

        @JavascriptInterface
        fun printHtml(html: String?, jobName: String?) {
            if (html.isNullOrBlank()) {
                runOnUiThread { createPrintJob(webView, "e-HSE INSIGHT") }
                return
            }
            runOnUiThread {
                val title = if (jobName.isNullOrBlank()) "e-HSE INSIGHT" else jobName.trim()
                printHtmlDocument(html, title)
            }
        }
    }

    private fun createPrintJob(targetWebView: WebView, jobName: String) {
        try {
            val printManager = getSystemService(Context.PRINT_SERVICE) as PrintManager
            val adapter = targetWebView.createPrintDocumentAdapter(jobName)
            val attrs = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build()
            printManager.print(jobName, adapter, attrs)
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membuka cetak PDF: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun printHtmlDocument(html: String, jobName: String) {
        val pv = WebView(this)
        pv.settings.javaScriptEnabled = true
        pv.settings.domStorageEnabled = true
        pv.settings.loadWithOverviewMode = true
        pv.settings.useWideViewPort = true
        pv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                // Beri jeda singkat agar CSS/gambar base64 selesai dirender sebelum dialog PDF terbuka
                Handler(Looper.getMainLooper()).postDelayed({
                    createPrintJob(pv, jobName)
                }, 450)
            }
        }
        printWebView = pv
        pv.loadDataWithBaseURL("https://script.google.com", html, "text/html", "UTF-8", null)
    }

    private fun injectPrintPolyfill(view: WebView?) {
        val js = """
            (function() {
              if (window.__EHSE_PRINT_PATCHED) return;
              window.__EHSE_PRINT_PATCHED = true;
              window.print = function() {
                if (window.AndroidPrint) {
                  window.AndroidPrint.printCurrentPage(document.title || 'e-HSE INSIGHT');
                }
              };
              var origOpen = window.open;
              window.open = function(url, target, features) {
                var u = String(url || '').trim();
                if (!u || u === 'about:blank') {
                  var buf = '';
                  var fakeWin = {
                    closed: false,
                    document: {
                      open: function() { buf = ''; },
                      write: function(str) { buf += String(str || ''); },
                      writeln: function(str) { buf += String(str || '') + '\n'; },
                      close: function() {}
                    },
                    focus: function() {},
                    close: function() { this.closed = true; },
                    print: function() {
                      if (window.AndroidPrint && buf.trim()) {
                        var m = buf.match(/<title[^>]*>([^<]*)<\/title>/i);
                        var title = (m && m[1]) ? m[1].trim() : (document.title || 'Dokumen e-HSE');
                        window.AndroidPrint.printHtml(buf, title);
                      } else if (window.AndroidPrint) {
                        window.AndroidPrint.printCurrentPage(document.title || 'e-HSE INSIGHT');
                      }
                    }
                  };
                  return fakeWin;
                }
                return origOpen ? origOpen.apply(window, arguments) : null;
              };
            })();
        """.trimIndent()
        view?.evaluateJavascript(js, null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = true
        settings.allowContentAccess = true
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(true)
        settings.mediaPlaybackRequiresUserGesture = false
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE

        settings.userAgentString = settings.userAgentString.replace("; wv", "")

        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        // Jembatan cetak PDF / PrintManager asli Android
        webView.addJavascriptInterface(PrintBridge(), "AndroidPrint")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val uri = request?.url ?: return false
                val host = uri.host?.lowercase(Locale.ROOT) ?: ""
                val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: ""

                val stayInApp = (scheme == "http" || scheme == "https") && (
                    host.endsWith("script.google.com") ||
                    host.endsWith("googleusercontent.com") ||
                    host.endsWith("accounts.google.com")
                )
                if (stayInApp) return false

                openExternal(uri)
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                progressBar.visibility = View.GONE
                injectPrintPolyfill(view)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    showError(getString(R.string.offline_desc))
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                this@MainActivity.filePathCallback?.onReceiveValue(null)
                this@MainActivity.filePathCallback = filePathCallback
                pendingAllowMultiple = fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE

                val hasCamPerm = ContextCompat.checkSelfPermission(
                    this@MainActivity,
                    Manifest.permission.CAMERA
                ) == PackageManager.PERMISSION_GRANTED

                if (hasCamPerm) {
                    launchFileChooser(pendingAllowMultiple)
                } else {
                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                }
                return true
            }

            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                val popup = WebView(this@MainActivity)
                popup.settings.javaScriptEnabled = true
                popup.settings.domStorageEnabled = true
                popup.addJavascriptInterface(PrintBridge(), "AndroidPrint")
                popup.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(
                        v: WebView?,
                        req: WebResourceRequest?
                    ): Boolean {
                        val u = req?.url ?: return false
                        val s = u.toString()
                        if (s == "about:blank") return false
                        openExternal(u)
                        return true
                    }

                    override fun onPageFinished(v: WebView?, url: String?) {
                        injectPrintPolyfill(v)
                    }
                }
                val transport = resultMsg?.obj as? WebView.WebViewTransport
                transport?.webView = popup
                resultMsg?.sendToTarget()
                return true
            }
        }

        webView.setDownloadListener { url, _, _, _, _ ->
            if (!url.isNullOrBlank()) {
                openExternal(Uri.parse(url))
            }
        }
    }

    private fun launchFileChooser(allowMultiple: Boolean) {
        val intentList = mutableListOf<Intent>()

        val hasCamPerm = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED

        if (hasCamPerm) {
            try {
                val photoFile = createTempPhotoFile()
                cameraPhotoUri = FileProvider.getUriForFile(
                    this,
                    "${packageName}.fileprovider",
                    photoFile
                )
                val camIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                    putExtra(MediaStore.EXTRA_OUTPUT, cameraPhotoUri)
                    addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                intentList.add(camIntent)
            } catch (_: Exception) {
                cameraPhotoUri = null
            }
        }

        val contentIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, allowMultiple)
            putExtra(
                Intent.EXTRA_MIME_TYPES,
                arrayOf("image/*", "application/pdf")
            )
        }

        val chooser = Intent(Intent.ACTION_CHOOSER).apply {
            putExtra(Intent.EXTRA_INTENT, contentIntent)
            putExtra(Intent.EXTRA_TITLE, "Pilih Foto / File")
            if (intentList.isNotEmpty()) {
                putExtra(Intent.EXTRA_INITIAL_INTENTS, intentList.toTypedArray())
            }
        }

        try {
            fileChooserLauncher.launch(chooser)
        } catch (_: ActivityNotFoundException) {
            filePathCallback?.onReceiveValue(null)
            filePathCallback = null
            Toast.makeText(this, "Tidak ada aplikasi kamera atau galeri yang tersedia.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun createTempPhotoFile(): File {
        val dir = File(cacheDir, "camera")
        if (!dir.exists()) dir.mkdirs()
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        return File.createTempFile("EHSE_${timeStamp}_", ".jpg", dir)
    }

    private fun openExternal(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "Tidak dapat membuka tautan ini.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showError(message: String) {
        progressBar.visibility = View.GONE
        webView.visibility = View.GONE
        tvErrorDesc.text = message
        errorView.visibility = View.VISIBLE
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastBackPressMs < 2000L) {
                        finish()
                    } else {
                        lastBackPressMs = now
                        Toast.makeText(this@MainActivity, "Tekan kembali sekali lagi untuk keluar", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        printWebView?.destroy()
        webView.destroy()
        super.onDestroy()
    }
}