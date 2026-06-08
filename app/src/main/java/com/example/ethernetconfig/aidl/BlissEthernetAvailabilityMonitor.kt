package com.example.ethernetconfig.aidl

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.RemoteException
import android.util.Log
import com.example.ethernetconfig.network.EthernetManagerWrapper
import org.blissos.ethernet.IBlissEthernetServiceListener

/**
 * Tracks per-interface Ethernet availability and dispatches
 * [IBlissEthernetServiceListener.onAvailabilityChanged] callbacks.
 *
 * Uses [ConnectivityManager] link events plus [EthernetManagerWrapper.isInterfaceAvailable]
 * so notifications align with [org.blissos.ethernet.IBlissEthernet.isAvailable].
 */
class BlissEthernetAvailabilityMonitor(
    context: Context,
    private val ethernetManager: EthernetManagerWrapper,
    private val listenerProvider: () -> IBlissEthernetServiceListener?
) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val networkToIface = mutableMapOf<Network, String>()
    private val lastReported = mutableMapOf<String, Boolean>()
    private var isMonitoring = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {

        override fun onAvailable(network: Network) {
            val iface = resolveInterfaceName(network) ?: return
            networkToIface[network] = iface
            reportAvailability(iface)
        }

        override fun onLost(network: Network) {
            val iface = networkToIface.remove(network) ?: return
            reportAvailability(iface, available = false)
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            val iface = linkProperties.interfaceName ?: return
            networkToIface[network] = iface
            reportAvailability(iface)
        }
    }

    fun start() {
        if (isMonitoring) return
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        connectivityManager.registerNetworkCallback(request, networkCallback)
        isMonitoring = true
        seedKnownInterfaces()
        Log.i(TAG, "Started Ethernet availability monitoring")
    }

    fun stop() {
        if (!isMonitoring) return
        connectivityManager.unregisterNetworkCallback(networkCallback)
        networkToIface.clear()
        isMonitoring = false
        Log.i(TAG, "Stopped Ethernet availability monitoring")
    }

    /** Push current availability for all known interfaces to a newly registered listener. */
    fun snapshotToListener(listener: IBlissEthernetServiceListener) {
        val interfaces = ethernetManager.getAvailableInterfaces().ifEmpty {
            lastReported.keys.toList()
        }
        for (iface in interfaces) {
            val available = ethernetManager.isInterfaceAvailable(iface)
            lastReported[iface] = available
            dispatch(listener, iface, available)
        }
    }

    private fun seedKnownInterfaces() {
        for (iface in ethernetManager.getAvailableInterfaces()) {
            reportAvailability(iface)
        }
    }

    private fun resolveInterfaceName(network: Network): String? {
        return connectivityManager.getLinkProperties(network)?.interfaceName
    }

    private fun reportAvailability(iface: String, available: Boolean? = null) {
        val isAvailable = available ?: ethernetManager.isInterfaceAvailable(iface)
        if (lastReported[iface] == isAvailable) {
            return
        }
        lastReported[iface] = isAvailable
        val listener = listenerProvider() ?: return
        dispatch(listener, iface, isAvailable)
    }

    private fun dispatch(listener: IBlissEthernetServiceListener, iface: String, available: Boolean) {
        try {
            listener.onAvailabilityChanged(iface, available)
        } catch (e: RemoteException) {
            Log.w(TAG, "Listener died while notifying $iface availability=$available", e)
        }
    }

    companion object {
        private const val TAG = "BlissEthernetAvailMon"
    }
}
