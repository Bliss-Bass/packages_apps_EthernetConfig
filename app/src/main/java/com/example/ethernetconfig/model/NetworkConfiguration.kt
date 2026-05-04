package com.example.ethernetconfig.model

/**
 * Network configuration data class, containing complete network parameter configuration information.
 *
 * @param mode Configuration mode (DHCP or STATIC)
 * @param ipAddress IP address (IPv4 format, e.g., 192.168.1.100)
 * @param subnetMask Subnet mask (e.g., 255.255.255.0)
 * @param gateway Gateway address
 * @param primaryDns Primary DNS server address
 * @param secondaryDns Secondary DNS server address
 */
data class NetworkConfiguration(
    val mode: ConfigMode,
    val ipAddress: String = "",
    val subnetMask: String = "",
    val gateway: String = "",
    val primaryDns: String = "",
    val secondaryDns: String = "",
    val interfaceName: String = "eth0"
)
