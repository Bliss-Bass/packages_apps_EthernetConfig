package com.example.ethernetconfig.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.NetworkStatus
import java.net.Inet4Address

/**
 * Network status monitor, uses ConnectivityManager to monitor Ethernet connection status changes.
 *
 * Filters Ethernet events using NetworkCapabilities.TRANSPORT_ETHERNET,
 * handles onAvailable, onLost, onCapabilitiesChanged, and onLinkPropertiesChanged callbacks,
 * and provides reactive network status updates to the upper layer via LiveData.
 *
 * @param context Application context, used to obtain ConnectivityManager
 */
class NetworkMonitor(private val context: Context) {

    private val connectivityManager: ConnectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

    private val _networkStatus = MutableLiveData(
        NetworkStatus(
            isConnected = false,
            currentMode = null,
            currentIpAddress = null,
            currentSubnetMask = null,
            currentGateway = null,
            currentDns = null
        )
    )

    private var currentNetwork: Network? = null
    private var isMonitoring = false

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {

        override fun onAvailable(network: Network) {
            currentNetwork = network
            updateNetworkStatus(network)
        }

        override fun onLost(network: Network) {
            if (currentNetwork == network) {
                currentNetwork = null
                _networkStatus.postValue(
                    NetworkStatus(
                        isConnected = false,
                        currentMode = null,
                        currentIpAddress = null,
                        currentSubnetMask = null,
                        currentGateway = null,
                        currentDns = null
                    )
                )
            }
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            if (currentNetwork == network) {
                updateNetworkStatus(network)
            }
        }

        override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) {
            if (currentNetwork == network) {
                updateNetworkStatusFromLinkProperties(linkProperties)
            }
        }
    }

    /**
     * Start monitoring Ethernet network status changes.
     *
     * Registers a callback using ConnectivityManager.registerNetworkCallback,
     * filtering by TRANSPORT_ETHERNET to listen only for Ethernet events.
     *
     * @return LiveData<NetworkStatus> Observable network status
     */
    fun startMonitoring(): LiveData<NetworkStatus> {
        if (!isMonitoring) {
            val request = NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
                .build()
            connectivityManager.registerNetworkCallback(request, networkCallback)
            isMonitoring = true
        }
        return _networkStatus
    }

    /**
     * Stop monitoring Ethernet network status changes and unregister the callback.
     */
    fun stopMonitoring() {
        if (isMonitoring) {
            connectivityManager.unregisterNetworkCallback(networkCallback)
            isMonitoring = false
        }
    }

    /**
     * Get a snapshot of the current Ethernet network status.
     *
     * @return Current NetworkStatus
     */
    fun getCurrentStatus(): NetworkStatus {
        return _networkStatus.value ?: NetworkStatus(
            isConnected = false,
            currentMode = null,
            currentIpAddress = null,
            currentSubnetMask = null,
            currentGateway = null,
            currentDns = null
        )
    }

    /**
     * Update network status based on the current network. Obtains LinkProperties from ConnectivityManager
     * and parses IP address, subnet mask, gateway, and DNS information.
     */
    private fun updateNetworkStatus(network: Network) {
        val linkProperties = connectivityManager.getLinkProperties(network)
        if (linkProperties != null) {
            updateNetworkStatusFromLinkProperties(linkProperties)
        } else {
            _networkStatus.postValue(
                NetworkStatus(
                    isConnected = true,
                    currentMode = null,
                    currentIpAddress = null,
                    currentSubnetMask = null,
                    currentGateway = null,
                    currentDns = null
                )
            )
        }
    }

    /**
     * Parse network parameters from LinkProperties and update NetworkStatus.
     *
     * Parsing includes:
     * - IPv4 address and prefix length (converted to subnet mask)
     * - Gateway address (the first IPv4 gateway)
     * - DNS server list (IPv4 only)
     * - Configuration mode inference (LinkAddress present is considered configured, mode determined by DHCP server info)
     */
    private fun updateNetworkStatusFromLinkProperties(linkProperties: LinkProperties) {
        val ipv4Address = linkProperties.linkAddresses.firstOrNull { linkAddress ->
            linkAddress.address is Inet4Address
        }

        val ipAddress = ipv4Address?.address?.hostAddress
        val prefixLength = ipv4Address?.prefixLength ?: 0
        val subnetMask = prefixLengthToSubnetMask(prefixLength)

        val gateway = linkProperties.routes
            .filter { route -> route.gateway is Inet4Address }
            .firstOrNull { route -> route.isDefaultRoute }
            ?.gateway?.hostAddress

        val dnsServers = linkProperties.dnsServers
            .filterIsInstance<Inet4Address>()
            .mapNotNull { dns -> dns.hostAddress }

        val configMode = inferConfigMode(linkProperties)

        _networkStatus.postValue(
            NetworkStatus(
                isConnected = true,
                currentMode = configMode,
                currentIpAddress = ipAddress,
                currentSubnetMask = subnetMask,
                currentGateway = gateway,
                currentDns = dnsServers.ifEmpty { null },
                interfaceName = linkProperties.interfaceName
            )
        )
    }

    /**
     * Infer the current network configuration mode.
     *
     * On API 30+, it is determined by checking the DHCP server address in LinkProperties:
     * if a DHCP server address exists, it is in DHCP mode; otherwise, it is in STATIC mode.
     * Below API 30, the mode cannot be reliably distinguished, so null is returned.
     * If there is no IPv4 address information, null is returned.
     */
    private fun inferConfigMode(linkProperties: LinkProperties): ConfigMode? {
        val hasIpv4 = linkProperties.linkAddresses.any { it.address is Inet4Address }
        if (!hasIpv4) return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val dhcpServer = linkProperties.dhcpServerAddress
            return if (dhcpServer != null) ConfigMode.DHCP else ConfigMode.STATIC
        }

        // API < 30: dhcpServerAddress is unavailable, mode cannot be reliably inferred
        return null
    }

    /**
     * Convert prefix length to dotted decimal subnet mask.
     *
     * Example: 24 -> "255.255.255.0", 16 -> "255.255.0.0"
     *
     * @param prefixLength Prefix length (0-32)
     * @return Dotted decimal subnet mask string
     */
    private fun prefixLengthToSubnetMask(prefixLength: Int): String {
        val mask = if (prefixLength == 0) {
            0L
        } else {
            (0xFFFFFFFFL shl (32 - prefixLength)) and 0xFFFFFFFFL
        }
        return "${(mask shr 24) and 0xFF}.${(mask shr 16) and 0xFF}.${(mask shr 8) and 0xFF}.${mask and 0xFF}"
    }
}
