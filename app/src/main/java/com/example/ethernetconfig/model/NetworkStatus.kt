package com.example.ethernetconfig.model

/**
 * Network status data class, representing the connection status and network parameters of the current Ethernet interface.
 *
 * @param isConnected Whether the Ethernet interface is connected
 * @param currentMode Current network mode (DHCP or STATIC), null if not connected
 * @param currentIpAddress Current active IP address, null if not connected
 * @param currentSubnetMask Current active subnet mask, null if not connected
 * @param currentGateway Current active gateway address, null if not connected
 * @param currentDns Current active DNS server addresses, null if not connected
 */
data class NetworkStatus(
    val isConnected: Boolean,
    val currentMode: ConfigMode?,
    val currentIpAddress: String?,
    val currentSubnetMask: String?,
    val currentGateway: String?,
    val currentDns: List<String>?,
    val interfaceName: String? = null
)
