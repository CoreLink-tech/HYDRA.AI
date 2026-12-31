package com.zenlink.hydra.core.download

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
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
        // allNetworks, not activeNetworks: the latter is not resolvable against the API 35 stubs
        // and only reports the single default route, which is the wrong question here anyway -
        // a download mode can be satisfied by any attached network of the right transport.
        val networks: Array<Network> = cm.allNetworks
        return networks.any { network: Network ->
            val caps: NetworkCapabilities? = cm.getNetworkCapabilities(network)
            caps != null &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                test(caps)
        }
    }
}
