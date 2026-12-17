package com.alofoke.incognito

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.browser.customtabs.CustomTabsCallback
import androidx.browser.customtabs.CustomTabsClient
import androidx.browser.customtabs.CustomTabsIntent
import androidx.browser.customtabs.CustomTabsServiceConnection
import androidx.browser.customtabs.CustomTabsSession

class MainActivity : Activity() {

    companion object {
        private const val CHROME = "com.android.chrome"
        private const val URL = "https://www.lacasadealofoke.com/"
        private const val RELAUNCH_DELAY_MS = 1200L
        private const val SERVICE_TIMEOUT_MS = 1500L
    }

    private val handler = Handler(Looper.getMainLooper())

    private lateinit var statusText: TextView
    private lateinit var btnOpen: Button
    private lateinit var btnPlay: Button
    private lateinit var btnExit: Button

    private var connection: CustomTabsServiceConnection? = null
    private var client: CustomTabsClient? = null
    private var session: CustomTabsSession? = null

    private var waitingForService = false
    private var started = false        // ya se hizo el arranque inicial
    private var tabLaunched = false    // se lanzó Chrome y aún no hemos vuelto
    private var pendingReturn = false  // MainActivity se detuvo con Chrome encima

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusText = findViewById(R.id.statusText)
        btnOpen = findViewById(R.id.btnOpen)
        btnPlay = findViewById(R.id.btnPlay)
        btnExit = findViewById(R.id.btnExit)

        btnOpen.setOnClickListener {
            handler.removeCallbacksAndMessages(null)
            launchTab()
        }
        btnPlay.setOnClickListener { openPlayStore() }
        btnExit.setOnClickListener {
            handler.removeCallbacksAndMessages(null)
            finishAffinity()
        }

        if (isChromeInstalled()) {
            startInitialFlow()
        } else {
            showChromeMissing()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (isChromeInstalled() && !tabLaunched) {
            handler.removeCallbacksAndMessages(null)
            launchTab()
        }
    }

    override fun onResume() {
        super.onResume()

        if (!isChromeInstalled()) {
            showChromeMissing()
            return
        }

        // Volvió de Play Store con Chrome ya instalado
        if (!started) {
            startInitialFlow()
            return
        }

        // El usuario cerró la pestaña de Chrome y regresó aquí: nueva sesión limpia
        if (pendingReturn) {
            pendingReturn = false
            tabLaunched = false
            statusText.text = "Pestaña cerrada. Abriendo una sesión nueva…"
            btnPlay.visibility = View.GONE
            handler.removeCallbacksAndMessages(null)
            handler.postDelayed({ launchTab() }, RELAUNCH_DELAY_MS)
        }
    }

    override fun onPause() {
        super.onPause()
        // Si estábamos esperando para relanzar y el usuario se va, cancelamos
        if (!tabLaunched) handler.removeCallbacksAndMessages(null)
    }

    override fun onStop() {
        super.onStop()
        // Chrome quedó encima de nosotros
        if (tabLaunched) pendingReturn = true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        connection?.let {
            try {
                unbindService(it)
            } catch (_: IllegalArgumentException) {
            }
        }
        connection = null
        client = null
        session = null
        super.onDestroy()
    }

    // ---------- Flujo ----------

    private fun startInitialFlow() {
        started = true
        btnPlay.visibility = View.GONE
        statusText.text = "Abriendo sesión incógnito…"

        waitingForService = true
        val bound = bindChromeService()
        if (!bound) {
            waitingForService = false
            launchTab()
            return
        }
        // Si el servicio tarda, lanzamos igual sin sesión
        handler.postDelayed({
            if (waitingForService) {
                waitingForService = false
                launchTab()
            }
        }, SERVICE_TIMEOUT_MS)
    }

    private fun bindChromeService(): Boolean {
        if (connection != null) return true
        val conn = object : CustomTabsServiceConnection() {
            override fun onCustomTabsServiceConnected(name: ComponentName, c: CustomTabsClient) {
                client = c
                c.warmup(0L)
                session = c.newSession(object : CustomTabsCallback() {})
                if (waitingForService) {
                    waitingForService = false
                    handler.removeCallbacksAndMessages(null)
                    launchTab()
                }
            }

            override fun onServiceDisconnected(name: ComponentName) {
                client = null
                session = null
            }
        }
        val ok = CustomTabsClient.bindCustomTabsService(this, CHROME, conn)
        connection = if (ok) conn else null
        return ok
    }

    private fun launchTab() {
        if (!isChromeInstalled()) {
            showChromeMissing()
            return
        }
        try {
            val customTabsIntent = CustomTabsIntent.Builder(session)
                .setEphemeralBrowsingEnabled(true)
                .setShowTitle(true)
                .build()
            customTabsIntent.intent.setPackage(CHROME)
            tabLaunched = true
            pendingReturn = false
            statusText.text = "Sesión incógnito abierta"
            customTabsIntent.launchUrl(this, Uri.parse(URL))
        } catch (e: ActivityNotFoundException) {
            tabLaunched = false
            statusText.text = "No se pudo abrir Chrome. Toca \"Abrir ahora\"."
        }
    }

    // ---------- Chrome / Play Store ----------

    @Suppress("DEPRECATION")
    private fun isChromeInstalled(): Boolean = try {
        packageManager.getApplicationInfo(CHROME, 0).enabled
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun showChromeMissing() {
        statusText.text = "Se requiere Google Chrome para usar esta app.\nInstálalo desde Google Play Store."
        btnPlay.visibility = View.VISIBLE
    }

    private fun openPlayStore() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$CHROME")))
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("https://play.google.com/store/apps/details?id=$CHROME")
                    )
                )
            } catch (_: ActivityNotFoundException) {
                statusText.text = "No se encontró Google Play Store en este dispositivo."
            }
        }
    }
}
