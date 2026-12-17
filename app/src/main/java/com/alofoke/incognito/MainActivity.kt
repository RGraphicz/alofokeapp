package com.alofoke.incognito

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.TextView

class MainActivity : Activity() {

    companion object {
        private const val URL = "https://www.lacasadealofoke.com/"

        // Segundos entre el primer toque y el reinicio de la sesión
        private const val RESTART_SECONDS = 5

        // false: el conteo empieza con el primer toque y no se reinicia con toques nuevos
        // true: cada toque nuevo reinicia el conteo a 5 segundos
        private const val RESET_COUNT_ON_EVERY_TAP = false
    }

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var webView: WebView
    private lateinit var statusText: TextView

    private var counting = false
    private var secondsLeft = 0

    private val tick = object : Runnable {
        override fun run() {
            secondsLeft--
            if (secondsLeft <= 0) {
                resetNow()
            } else {
                statusText.text = "Reinicio en $secondsLeft s…"
                handler.postDelayed(this, 1000)
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        webView = findViewById(R.id.webView)
        statusText = findViewById(R.id.statusText)
        val btnReset: Button = findViewById(R.id.btnReset)
        val btnExit: Button = findViewById(R.id.btnExit)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            cacheMode = WebSettings.LOAD_NO_CACHE
            setSupportMultipleWindows(false)
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val scheme = request.url.scheme
                // Solo http/https dentro de la app; otros esquemas (intent:, tel:) se bloquean
                return scheme != "http" && scheme != "https"
            }
        }

        // Cualquier toque sobre la página inicia el conteo; la página recibe el toque igual
        webView.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_UP) onUserTap()
            false
        }

        btnReset.setOnClickListener { resetNow() }
        btnExit.setOnClickListener {
            handler.removeCallbacksAndMessages(null)
            wipe(null)
            finishAffinity()
        }

        // Arranque limpio: borra cualquier dato guardado y abre el sitio
        wipe { webView.loadUrl(URL) }
        statusText.text = "Toca la pantalla: la sesión se reinicia en $RESTART_SECONDS s"
    }

    override fun onResume() {
        super.onResume()
        webView.onResume()
    }

    override fun onPause() {
        // Si la app pasa a segundo plano, se cancela el conteo en curso
        handler.removeCallbacksAndMessages(null)
        counting = false
        webView.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        webView.destroy()
        super.onDestroy()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (webView.canGoBack()) webView.goBack() else super.onBackPressed()
    }

    // ---------- Conteo y reinicio ----------

    private fun onUserTap() {
        if (counting) {
            if (!RESET_COUNT_ON_EVERY_TAP) return
            handler.removeCallbacks(tick)
        }
        counting = true
        secondsLeft = RESTART_SECONDS
        statusText.text = "Reinicio en $secondsLeft s…"
        handler.postDelayed(tick, 1000)
    }

    private fun resetNow() {
        handler.removeCallbacks(tick)
        counting = false
        // Se recarga la misma página en la que estás, sin sacarte del sitio
        val target = webView.url?.takeIf { it.startsWith("http") } ?: URL
        statusText.text = "Reiniciando sesión…"
        wipe {
            webView.loadUrl(target)
            statusText.text = "Sesión reiniciada. Toca la pantalla para el próximo ciclo"
        }
    }

    // Borra caché, historial, formularios, almacenamiento web y cookies
    private fun wipe(afterWipe: (() -> Unit)?) {
        webView.clearCache(true)
        webView.clearHistory()
        webView.clearFormData()
        WebStorage.getInstance().deleteAllData()
        val cookies = CookieManager.getInstance()
        cookies.removeAllCookies {
            cookies.flush()
            afterWipe?.invoke()
        }
    }
}
