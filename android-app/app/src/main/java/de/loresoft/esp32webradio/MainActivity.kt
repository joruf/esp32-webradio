package de.loresoft.esp32webradio

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.progressindicator.LinearProgressIndicator
import de.loresoft.esp32webradio.databinding.ActivityMainBinding

/**
 * Full-screen WebView for the ESP32 Webradio web interface.
 * Uses the same HTTP API and pages as the browser — no firmware changes required.
 */
class MainActivity : AppCompatActivity() {

    private companion object {
        const val PROBE_TIMEOUT_MS = 1500
        const val HOTSPOT_PROBES = 5
    }

    private lateinit var binding: ActivityMainBinding

    /** Address shown in the WebView; the hotspot address is never stored in the preferences. */
    private var activeBaseUrl: String? = null

    private val worker = Executors.newSingleThreadExecutor()
    private var searchCancelled = AtomicBoolean(false)
    private var searching = false
    private var connectingHotspot = false
    private var dialog: AlertDialog? = null
    private var wasStopped = false
    private var permissionAsked = false

    private val settingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val ssid = result.data?.getStringExtra(SettingsActivity.EXTRA_HOTSPOT_SSID)
        val stored = RadioPrefs.getBaseUrl(this)
        when {
            ssid != null -> connectHotspot(ssid)
            result.resultCode == RESULT_OK && stored != null -> open(stored)
            activeBaseUrl == null || activeBaseUrl == RadioHotspot.BASE_URL -> search()
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { search() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setupToolbar(binding.toolbar)
        setupWebView(binding.webView)
        setupSwipeRefresh(binding.swipeRefresh, binding.webView)
        binding.hotspotSearchButton.setOnClickListener { searchAgain() }
        binding.emptySearchButton.setOnClickListener { searchAgain() }
        binding.emptyManualButton.setOnClickListener { openSettings() }

        search()
    }

    /**
     * Connect on start: known addresses first, a network and hotspot scan only when none answers.
     */
    private fun search() {
        searchCancelled.set(true)
        val cancelled = AtomicBoolean(false)
        searchCancelled = cancelled
        searching = true
        activeBaseUrl = null
        dialog?.dismiss()
        showSearching()

        val known = RadioPrefs.knownUrls(this)
        val appContext = applicationContext
        worker.execute {
            val reachable = firstReachable(known + RadioHotspot.BASE_URL)
            var radios = emptyList<DiscoveredRadio>()
            var hotspots = emptyList<String>()
            if (reachable == null && !cancelled.get()) {
                radios = RadioDiscovery.scan(appContext, cancelled)
                hotspots = RadioHotspot.scan(appContext)
            }
            runOnUiThread {
                if (cancelled.get() || isFinishing || isDestroyed) {
                    return@runOnUiThread
                }
                searching = false
                if (reachable != null) {
                    open(reachable)
                } else {
                    choose(radios, hotspots)
                }
            }
        }
    }

    /** Probe all addresses in parallel; the earliest in the list that answers wins. */
    private fun firstReachable(urls: List<String>): String? {
        val distinct = urls.distinct()
        val pool = Executors.newFixedThreadPool(distinct.size)
        return try {
            distinct
                .map { url -> url to pool.submit(Callable { isRadio(url) }) }
                .firstOrNull { (_, answer) -> answer.get() }
                ?.first
        } catch (_: Exception) {
            null
        } finally {
            pool.shutdownNow()
        }
    }

    private fun isRadio(url: String): Boolean =
        RadioDiscovery.probeHost(RadioPrefs.displayHost(url), PROBE_TIMEOUT_MS, PROBE_TIMEOUT_MS) != null

    private fun choose(radios: List<DiscoveredRadio>, hotspots: List<String>) {
        if (radios.isEmpty() && !RadioHotspot.hasPermission(this) && !permissionAsked) {
            permissionAsked = true
            permissionLauncher.launch(RadioHotspot.PERMISSION)
            return
        }
        when {
            radios.size == 1 && hotspots.isEmpty() -> select(radios.first())
            radios.isEmpty() && hotspots.isEmpty() -> showNotFound(R.string.empty_title)
            else -> showPicker(radios, hotspots)
        }
    }

    private fun showPicker(radios: List<DiscoveredRadio>, hotspots: List<String>) {
        showNotFound(R.string.empty_none_selected)
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val side = (24 * resources.displayMetrics.density).toInt()
            setPadding(side, side / 2, side, 0)
        }
        radios.forEach { radio ->
            RadioCards.addRadio(list, radio) {
                dialog?.dismiss()
                select(radio)
            }
        }
        hotspots.forEach { ssid ->
            RadioCards.addHotspot(list, ssid) {
                dialog?.dismiss()
                connectHotspot(ssid)
            }
        }
        dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (radios.isEmpty()) R.string.picker_title_hotspot else R.string.settings_title)
            .setView(ScrollView(this).apply { addView(list) })
            .setNegativeButton(R.string.action_enter_ip) { _, _ -> openSettings() }
            .setPositiveButton(R.string.action_scan_again) { _, _ -> search() }
            .show()
    }

    private fun select(radio: DiscoveredRadio) {
        RadioPrefs.setBaseUrl(this, radio.baseUrl)
        open(radio.baseUrl)
    }

    private fun connectHotspot(ssid: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Older Android cannot switch for one app; the next start of the search finds 192.168.4.1.
            Toast.makeText(this, getString(R.string.hotspot_manual, ssid), Toast.LENGTH_LONG).show()
            showNotFound(R.string.empty_none_selected)
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            return
        }
        searchCancelled.set(true)
        searching = false
        connectingHotspot = true
        showSearching()
        RadioHotspot.connect(
            this,
            ssid,
            onReady = { verifyHotspot() },
            onFailed = {
                connectingHotspot = false
                hotspotFailed()
            },
            onLost = { search() }
        )
    }

    /** Any open ESP device could match the name, so check that a radio answers. */
    private fun verifyHotspot() {
        worker.execute {
            val ok = (1..HOTSPOT_PROBES).any { isRadio(RadioHotspot.BASE_URL) }
            runOnUiThread {
                if (isFinishing || isDestroyed) {
                    return@runOnUiThread
                }
                connectingHotspot = false
                if (ok) {
                    open(RadioHotspot.BASE_URL)
                } else {
                    RadioHotspot.release(this)
                    hotspotFailed()
                }
            }
        }
    }

    private fun hotspotFailed() {
        Toast.makeText(this, R.string.hotspot_failed, Toast.LENGTH_LONG).show()
        showNotFound(R.string.empty_none_selected)
    }

    private fun open(baseUrl: String) {
        if (baseUrl != RadioHotspot.BASE_URL) {
            RadioHotspot.release(this)
            RadioPrefs.setBaseUrl(this, baseUrl)
        }
        activeBaseUrl = baseUrl
        binding.searchingView.visibility = View.GONE
        binding.emptyView.visibility = View.GONE
        binding.hotspotBar.visibility =
            if (baseUrl == RadioHotspot.BASE_URL) View.VISIBLE else View.GONE
        loadHomePage()
    }

    private fun searchAgain() {
        RadioHotspot.release(this)
        activeBaseUrl = null
        search()
    }

    private fun showSearching() {
        binding.hotspotBar.visibility = View.GONE
        binding.emptyView.visibility = View.GONE
        binding.searchingView.visibility = View.VISIBLE
    }

    private fun showNotFound(title: Int) {
        binding.hotspotBar.visibility = View.GONE
        binding.searchingView.visibility = View.GONE
        binding.emptyView.visibility = View.VISIBLE
        binding.emptyTitle.setText(title)
        val locationOff = RadioHotspot.hasPermission(this) && !RadioHotspot.isLocationOn(this)
        binding.emptyHint.setText(if (locationOff) R.string.empty_hint_location else R.string.empty_hint)
    }

    private fun setupToolbar(toolbar: MaterialToolbar) {
        setSupportActionBar(toolbar)
        supportActionBar?.title = getString(R.string.app_name)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView(webView: WebView) {
        WebView.setWebContentsDebuggingEnabled(true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            loadsImagesAutomatically = true
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val base = activeBaseUrl ?: return false
                val target = request.url
                if (target.host == Uri.parse(base).host) {
                    return false
                }
                // Links leaving the radio (YouTube search) belong in the browser or YouTube app.
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, target))
                } catch (_: ActivityNotFoundException) {
                    return false
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                binding.progressBar.visibility = View.VISIBLE
                binding.progressBar.setProgressCompat(0, false)
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                binding.progressBar.visibility = View.GONE
                binding.swipeRefresh.isRefreshing = false
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError
            ) {
                if (request.isForMainFrame) {
                    binding.swipeRefresh.isRefreshing = false
                    binding.progressBar.visibility = View.GONE
                    val url = request.url?.toString().orEmpty()
                    Toast.makeText(
                        this@MainActivity,
                        getString(R.string.error_load_failed_detail, url, error.errorCode),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                binding.progressBar.setProgressCompat(newProgress, true)
                if (newProgress >= 100) {
                    binding.progressBar.visibility = View.GONE
                }
            }
        }
    }

    private fun setupSwipeRefresh(swipeRefresh: SwipeRefreshLayout, webView: WebView) {
        swipeRefresh.setOnRefreshListener {
            webView.reload()
        }
    }

    private fun loadHomePage() {
        val base = activeBaseUrl ?: return
        binding.webView.loadUrl("$base/index.html")
    }

    private fun openSettings() {
        RadioHotspot.release(this)
        searchCancelled.set(true)
        searching = false
        settingsLauncher.launch(Intent(this, SettingsActivity::class.java))
    }

    override fun onStop() {
        wasStopped = true
        super.onStop()
    }

    /** The phone may have moved to the other home while the app was in the background. */
    private fun recheckConnection() {
        val current = activeBaseUrl
        if (current == null) {
            if (dialog?.isShowing != true) {
                search()
            }
            return
        }
        worker.execute {
            if (!isRadio(current) && !isRadio(current)) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed && activeBaseUrl == current) {
                        searchAgain()
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        searchCancelled.set(true)
        worker.shutdownNow()
        dialog?.dismiss()
        if (isFinishing) {
            RadioHotspot.release(this)
        }
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        binding.webView.onResume()
        if (wasStopped && !searching && !connectingHotspot) {
            recheckConnection()
        }
        wasStopped = false
    }

    override fun onPause() {
        binding.webView.onPause()
        super.onPause()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_main, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
            R.id.action_reload -> {
                loadHomePage()
                true
            }
            R.id.action_settings -> {
                openSettings()
                true
            }
            else -> super.onOptionsItemSelected(item)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (binding.webView.canGoBack()) {
            binding.webView.goBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }
}
