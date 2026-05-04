package com.example.ethernetconfig.model

/**
 * Network configuration mode enum.
 *
 * DHCP - Automatically obtain IP address and related network parameters.
 * STATIC - Manually specify IP address and related network parameters.
 */
enum class ConfigMode {
    DHCP,
    STATIC
}
