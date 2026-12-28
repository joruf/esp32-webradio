package de.loresoft.esp32webradio

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import de.loresoft.esp32webradio.databinding.ActivitySettingsBinding
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Configure the ESP32 host: discover radios on Wi-Fi or enter an address manually.
 *
 * Discovery is non-blocking: each radio appears in the list as soon as it is found.
 * Tapping an item applies the selection immediately and finishes Settings even while
 * the background scan continues (further UI updates are cancelled).
 */
class SettingsActivity : AppCompatActivity() {

    companion object {
        /** Result extra: the user picked a radio hotspot; MainActivity connects to it. */
        const val EXTRA_HOTSPOT_SSID = "hotspot_ssid"
    }

    private var hotspotCount = 0

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { startDiscovery() }

    private lateinit var binding: ActivitySettingsBinding
    private val discoverExecutor = Executors.newSingleThreadExecutor()
    private var discoverFuture: Future<*>? = null
    private val discoverCancelled = AtomicBoolean(false)
    /** When true, ignore further onFound UI updates (user already selected). */
    private val uiUpdatesCancelled = AtomicBoolean(false)
    private val discoveredByIp = linkedMapOf<String, DiscoveredRadio>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        title = getString(R.string.settings_title)

        binding.hostInput.setText(RadioPrefs.displayHost(RadioPrefs.getBaseUrl(this)))
        binding.saveButton.setOnClickListener {
            saveAndOpen(binding.hostInput.text?.toString().orEmpty())
        }
        binding.discoverButton.setOnClickListener {
            startDiscovery()
        }

        if (RadioHotspot.hasPermission(this)) {
            startDiscovery()
        } else {
            permissionLauncher.launch(RadioHotspot.PERMISSION)
        }
    }

    override fun onDestroy() {
        discoverCancelled.set(true)
        uiUpdatesCancelled.set(true)
        discoverFuture?.cancel(true)
        discoverExecutor.shutdownNow()
        super.onDestroy()
    }

    private fun startDiscovery() {
        if (discoverFuture?.isDone == false) {
            return
        }

        discoverCancelled.set(false)
        uiUpdatesCancelled.set(false)
        discoveredByIp.clear()
        hotspotCount = 0
        binding.discoverButton.isEnabled = false
        binding.discoverProgress.visibility = View.VISIBLE
        binding.discoverStatus.text = getString(R.string.settings_discover_scanning)
        binding.discoveredList.removeAllViews()

        val appContext = applicationContext
        discoverFuture = discoverExecutor.submit {
            try {
                RadioDiscovery.scan(appContext, discoverCancelled) { radio ->
                    onRadioFound(radio)
                }
            } catch (_: Exception) {
                // Scan failures are reflected as an empty/partial list below.
            }
            val hotspots = if (discoverCancelled.get()) emptyList() else RadioHotspot.scan(appContext)
            runOnUiThread {
                if (isFinishing || isDestroyed || uiUpdatesCancelled.get()) {
                    return@runOnUiThread
                }
                binding.discoverProgress.visibility = View.GONE
                binding.discoverButton.isEnabled = true
                hotspots.forEach { ssid ->
                    RadioCards.addHotspot(binding.discoveredList, ssid) { selectHotspot(ssid) }
                }
                hotspotCount = hotspots.size
                if (discoveredByIp.isEmpty() && hotspotCount == 0) {
                    binding.discoverStatus.text = getString(R.string.settings_discover_none)
                } else {
                    updateFoundStatus(discoveredByIp.size + hotspotCount)
                }
            }
        }
    }

    private fun onRadioFound(radio: DiscoveredRadio) {
        runOnUiThread {
            if (isFinishing || isDestroyed || uiUpdatesCancelled.get()) {
                return@runOnUiThread
            }
            if (discoveredByIp.containsKey(radio.ip)) {
                return@runOnUiThread
            }
            discoveredByIp[radio.ip] = radio
            appendRadioItem(radio)
            updateFoundStatus(discoveredByIp.size)
        }
    }

    private fun updateFoundStatus(count: Int) {
        binding.discoverStatus.text = resources.getQuantityString(
            R.plurals.settings_discover_found,
            count,
            count
        )
    }

    private fun appendRadioItem(radio: DiscoveredRadio) {
        RadioCards.addRadio(binding.discoveredList, radio) { selectRadio(radio) }
    }

    private fun selectHotspot(ssid: String) {
        uiUpdatesCancelled.set(true)
        discoverCancelled.set(true)
        setResult(RESULT_OK, Intent().putExtra(EXTRA_HOTSPOT_SSID, ssid))
        finish()
    }

    private fun selectRadio(radio: DiscoveredRadio) {
        // Stop further UI updates and cancel the background scan; apply selection now.
        uiUpdatesCancelled.set(true)
        discoverCancelled.set(true)
        discoverFuture?.cancel(true)

        binding.hostInput.setText(radio.ip)
        RadioPrefs.setBaseUrl(this, radio.baseUrl)
        Toast.makeText(
            this,
            getString(R.string.settings_discover_selected, radio.ip),
            Toast.LENGTH_SHORT
        ).show()
        setResult(RESULT_OK)
        finish()
    }

    private fun saveAndOpen(rawInput: String) {
        val raw = rawInput.trim()
        if (raw.isEmpty()) {
            Toast.makeText(this, R.string.error_no_host, Toast.LENGTH_SHORT).show()
            return
        }

        uiUpdatesCancelled.set(true)
        discoverCancelled.set(true)
        discoverFuture?.cancel(true)

        RadioPrefs.setBaseUrl(this, raw)
        setResult(RESULT_OK)
        finish()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}
