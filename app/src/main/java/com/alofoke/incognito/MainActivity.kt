package com.alofoke.incognito

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

class MainActivity : Activity() {

    companion object {
        private const val URL = "https://www.lacasadealofoke.com/"

        // Segundos entre el primer toque en un cuadro y el reinicio de ese cuadro
        private const val RESTART_SECONDS = 3

        // false: el conteo empieza con el primer toque y no se reinicia con toques nuevos
        // true: cada toque nuevo reinicia el conteo
        private const val RESET_COUNT_ON_EVERY_TAP = false

        // Cuadrícula: columnas x filas (2 x 3 = 6 cuadros). Para horizontal prueba 3 x 2.
        private const val COLUMNS = 2
        private const val ROWS = 3

        // Niveles de zoom disponibles (100 = normal; menos = se ve más contenido)
        private val ZOOM_LEVELS = intArrayOf(100, 90, 75, 60, 50, 40, 30, 25)
    }

    private val handler = Handler(Looper.getMainLooper())
    private val panes = mutableListOf<Pane>()
    private var lastTapped: Pane? = null
    private var zoomPercent = 100
    private lateinit var btnZoom: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val grid: LinearLayout = findViewById(R.id.grid)
        var number = 1
        repeat(ROWS) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
                )
            }
            repeat(COLUMNS) {
                val pane = Pane(number++)
                pane.root.layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.MATCH_PARENT, 1f
                ).apply { setMargins(dp(1), dp(1), dp(1), dp(1)) }
                row.addView(pane.root)
                panes.add(pane)
            }
            grid.addView(row)
        }

        btnZoom = findViewById(R.id.btnZoom)
        btnZoom.setOnClickListener { showZoomDialog() }

        findViewById<Button>(R.id.btnResetAll).setOnClickListener {
            panes.forEach { it.resetNow() }
        }
        findViewById<Button>(R.id.btnExit).setOnClickListener {
            panes.forEach {
                it.stop()
                it.wipe(null)
            }
            finishAffinity()
        }

        if (panes.any { !it.isolated }) {
            Toast.makeText(
                this,
                "Tu WebView no soporta perfiles: los cuadros comparten cookies",
                Toast.LENGTH_LONG
            ).show()
        }

        panes.forEach { it.start() }
    }

    override fun onResume() {
        super.onResume()
        panes.forEach { it.webView.onResume() }
    }

    override fun onPause() {
        // Si la app pasa a segundo plano se cancelan los conteos en curso
        panes.forEach {
            it.stop()
            it.webView.onPause()
        }
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        panes.forEach { it.destroy() }
        panes.clear()
        super.onDestroy()
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        val wv = lastTapped?.webView
        if (wv != null && wv.canGoBack()) wv.goBack() else super.onBackPressed()
    }

    // Selector de zoom: se aplica a los 6 cuadros al instante
    private fun showZoomDialog() {
        val labels = ZOOM_LEVELS.map { if (it == 100) "100% (normal)" else "$it%" }.toTypedArray()
        val checked = ZOOM_LEVELS.indexOf(zoomPercent).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle("Zoom de la página")
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                setZoom(ZOOM_LEVELS[which])
                dialog.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun setZoom(percent: Int) {
        zoomPercent = percent
        btnZoom.text = "Zoom $percent%"
        panes.forEach { it.applyZoom() }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    // Un cuadro: su propio WebView, su propio conteo y su propio botón de reinicio
    @SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
    private inner class Pane(val index: Int) {

        val webView = WebView(this@MainActivity)
        val root = LinearLayout(this@MainActivity)
        var isolated = false

        private val status = TextView(this@MainActivity)
        private val btn = Button(this@MainActivity)
        private var cookies: CookieManager = CookieManager.getInstance()
        private var storage: WebStorage = WebStorage.getInstance()
        private var counting = false
        private var secondsLeft = 0

        private val tick = object : Runnable {
            override fun run() {
                secondsLeft--
                if (secondsLeft <= 0) {
                    resetNow()
                } else {
                    status.text = "Reinicio en $secondsLeft s…"
                    handler.postDelayed(this, 1000)
                }
            }
        }

        init {
            // Cada cuadro usa su propio perfil: cookies y almacenamiento separados
            if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                val name = "pane$index"
                val profile = ProfileStore.getInstance().getOrCreateProfile(name)
                WebViewCompat.setProfile(webView, name)
                cookies = profile.cookieManager
                storage = profile.webStorage
                isolated = true
            }

            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                cacheMode = WebSettings.LOAD_NO_CACHE
                setSupportMultipleWindows(false)
            }
            cookies.setAcceptThirdPartyCookies(webView, true)

            webView.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    // Cada página nueva vuelve a recibir el zoom elegido
                    applyZoom()
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView,
                    request: WebResourceRequest
                ): Boolean {
                    val scheme = request.url.scheme
                    return scheme != "http" && scheme != "https"
                }
            }

            webView.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_UP) {
                    this@MainActivity.lastTapped = this@Pane
                    onTap()
                }
                false
            }

            status.apply {
                text = "Cargando…"
                textSize = 11f
                setTextColor(0xFFB0B0B0.toInt())
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(6), 0, dp(4), 0)
            }
            btn.apply {
                text = "Reiniciar"
                textSize = 11f
                minWidth = 0
                minHeight = 0
                setPadding(dp(8), 0, dp(8), 0)
                setOnClickListener { resetNow() }
            }

            val bar = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(
                    status,
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )
                addView(
                    btn,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(34))
                )
            }

            root.orientation = LinearLayout.VERTICAL
            root.setBackgroundColor(0xFF1E1E1E.toInt())
            root.addView(
                webView,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            )
            root.addView(
                bar,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }

        // Zoom con CSS: la página se reorganiza y muestra más contenido en el cuadro
        fun applyZoom() {
            val value = if (zoomPercent == 100) "" else "${zoomPercent / 100.0}"
            webView.evaluateJavascript(
                "(function(){document.documentElement.style.zoom='$value';})();",
                null
            )
        }

        fun start() {
            wipe { webView.loadUrl(URL) }
            status.text = "Toca: reinicia en $RESTART_SECONDS s"
        }

        fun stop() {
            handler.removeCallbacks(tick)
            counting = false
        }

        fun destroy() {
            stop()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }

        private fun onTap() {
            if (counting) {
                if (!RESET_COUNT_ON_EVERY_TAP) return
                handler.removeCallbacks(tick)
            }
            counting = true
            secondsLeft = RESTART_SECONDS
            status.text = "Reinicio en $secondsLeft s…"
            handler.postDelayed(tick, 1000)
        }

        fun resetNow() {
            stop()
            // Recarga la misma página en la que estaba este cuadro
            val target = webView.url?.takeIf { it.startsWith("http") } ?: URL
            status.text = "Reiniciando…"
            wipe {
                webView.loadUrl(target)
                status.text = "Listo. Toca para el próximo ciclo"
            }
        }

        // Borra caché, historial, formularios, almacenamiento web y cookies de este cuadro
        fun wipe(afterWipe: (() -> Unit)?) {
            webView.clearCache(true)
            webView.clearHistory()
            webView.clearFormData()
            storage.deleteAllData()
            cookies.removeAllCookies {
                cookies.flush()
                afterWipe?.invoke()
            }
        }
    }
}
