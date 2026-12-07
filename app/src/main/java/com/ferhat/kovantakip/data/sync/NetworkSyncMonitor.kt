package com.ferhat.kovantakip.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Uygulama açıkken cihazın ağ durumunu canlı dinler.
 * Uçak modu kapatıldığında veya şebeke geri geldiği saniye onOnline callbacks'ini tetikler.
 */
class NetworkSyncMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val onInternetRestored: suspend () -> Unit
) {

    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    @Volatile
    private var wasOnline: Boolean = false

    @Volatile
    private var isRegistered: Boolean = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val onlineNow = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (onlineNow && !wasOnline) {
                wasOnline = true
                scope.launch { onInternetRestored() }
            } else if (!onlineNow) {
                wasOnline = false
            }
        }

        override fun onLost(network: Network) {
            wasOnline = false
        }
    }

    fun start() {
        if (isRegistered || connectivityManager == null) return
        try {
            val activeCaps = connectivityManager.getNetworkCapabilities(connectivityManager.activeNetwork)
            wasOnline = activeCaps != null &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                activeCaps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
            isRegistered = true
        } catch (_: Exception) {
            // Bazı cihazlarda kayıt izni/durumu hata verirse WorkManager yedek olarak devrededir
        }
    }
}
