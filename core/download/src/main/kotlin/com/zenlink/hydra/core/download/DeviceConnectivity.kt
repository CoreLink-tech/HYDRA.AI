package com.zenlink.hydra.core.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Live connectivity read for the download layer. Wi-Fi and cellular are tracked separately because
 * a download mode can name either one; a plain "is online" check cannot tell them apart.
 */
class DeviceConnectivity(private val context: Context) {

    fun wifiAvailable(): Boolean = has { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }

    fun cellularAvailable(): Boolean = has { it.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) }

    private fun has(test: (NetworkCapabilities) -> Boolean): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        return cm.activeNetworks.any { network ->
            val caps = cm.getNetworkCapabilities(network) ?: return@any false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && test(caps)
        }
    }
}
