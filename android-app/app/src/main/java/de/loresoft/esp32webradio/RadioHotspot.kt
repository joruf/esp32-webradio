package de.loresoft.esp32webradio

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The setup hotspot a radio opens when it cannot join a Wi-Fi network.
 *
 * Connecting is app-only (WifiNetworkSpecifier): the process is bound to the hotspot so the
 * WebView reaches it, and the phone returns to its own Wi-Fi once [release] is called or the
 * app process ends.
 */
object RadioHotspot {
    const val BASE_URL = "http://192.168.4.1"
    const val PERMISSION = Manifest.permission.ACCESS_FINE_LOCATION

    private const val TAG = "RadioHotspot"
    private const val SSID_PREFIX = "Webradio-"

    /** Default name of firmware up to v2.95, which never applied its own hotspot name. */
    private const val LEGACY_SSID_PREFIX = "ESP_"
    private const val SCAN_WAIT_SEC = 6L
    private const val CONNECT_TIMEOUT_MS = 45_000

    private var callback: ConnectivityManager.NetworkCallback? = null

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION) == PackageManager.PERMISSION_GRANTED

    /** Android hides Wi-Fi scan results while the location switch is off. */
    fun isLocationOn(context: Context): Boolean {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    /**
     * Blocking Wi-Fi scan for radio hotspots; call from a worker thread.
     *
     * @return SSIDs, empty without location permission
     */
    fun scan(context: Context): List<String> {
        val app = context.applicationContext
        if (!hasPermission(app)) {
            return emptyList()
        }
        val wifi = app.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val done = CountDownLatch(1)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                done.countDown()
            }
        }
        ContextCompat.registerReceiver(
            app,
            receiver,
            IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        return try {
            // Android throttles scans; a refused one still leaves the last results usable.
            @Suppress("DEPRECATION")
            if (wifi.startScan()) {
                done.await(SCAN_WAIT_SEC, TimeUnit.SECONDS)
            }
            wifi.scanResults.filter(::isRadio).map(::ssidOf).distinct().sorted()
        } catch (e: SecurityException) {
            Log.w(TAG, "Wi-Fi scan not permitted", e)
            emptyList()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            emptyList()
        } finally {
            app.unregisterReceiver(receiver)
        }
    }

    @Suppress("DEPRECATION")
    private fun ssidOf(result: ScanResult): String = result.SSID.orEmpty()

    private fun isRadio(result: ScanResult): Boolean {
        val ssid = ssidOf(result)
        val secured = listOf("WPA", "WEP", "SAE").any { result.capabilities.contains(it) }
        return ssid.startsWith(SSID_PREFIX) || (ssid.startsWith(LEGACY_SSID_PREFIX) && !secured)
    }

    /**
     * Join the hotspot; Android shows its own confirmation dialog.
     *
     * @param onReady Main thread, once the app is bound to the hotspot
     * @param onFailed Main thread, when the user declines or the hotspot is out of reach
     * @param onLost Main thread, when an established connection drops
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun connect(
        context: Context,
        ssid: String,
        onReady: () -> Unit,
        onFailed: () -> Unit,
        onLost: () -> Unit
    ) {
        release(context)
        val cm = connectivity(context)
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(WifiNetworkSpecifier.Builder().setSsid(ssid).build())
            .build()
        val networkCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (callback !== this) {
                    return
                }
                cm.bindProcessToNetwork(network)
                onReady()
            }

            override fun onUnavailable() {
                if (callback !== this) {
                    return
                }
                callback = null
                onFailed()
            }

            override fun onLost(network: Network) {
                if (callback !== this) {
                    return
                }
                release(context)
                onLost()
            }
        }
        callback = networkCallback
        cm.requestNetwork(request, networkCallback, Handler(Looper.getMainLooper()), CONNECT_TIMEOUT_MS)
    }

    /** Drop the hotspot connection and give the app its normal network back. */
    fun release(context: Context) {
        val current = callback ?: return
        callback = null
        val cm = connectivity(context)
        cm.bindProcessToNetwork(null)
        try {
            cm.unregisterNetworkCallback(current)
        } catch (_: IllegalArgumentException) {
            // Already removed by the system after onUnavailable.
        }
    }

    private fun connectivity(context: Context): ConnectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
}
