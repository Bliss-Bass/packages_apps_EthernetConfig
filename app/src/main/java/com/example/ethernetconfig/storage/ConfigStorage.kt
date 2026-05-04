package com.example.ethernetconfig.storage

import android.content.Context
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.NetworkConfiguration

/**
 * Configuration persistence storage, uses SharedPreferences to save and load network configurations.
 *
 * @param context Android context, used to obtain SharedPreferences instance
 */
class ConfigStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Persists network configuration to SharedPreferences.
     *
     * @param config Network configuration to save
     */
    fun saveConfiguration(config: NetworkConfiguration) {
        prefs.edit()
            .putString(KEY_CONFIG_MODE, config.mode.name)
            .putString(KEY_IP_ADDRESS, config.ipAddress)
            .putString(KEY_SUBNET_MASK, config.subnetMask)
            .putString(KEY_GATEWAY, config.gateway)
            .putString(KEY_PRIMARY_DNS, config.primaryDns)
            .putString(KEY_SECONDARY_DNS, config.secondaryDns)
            .putString(KEY_INTERFACE_NAME, config.interfaceName)
            .apply()
    }

    /**
     * Loads saved network configuration from SharedPreferences.
     *
     * @return Saved network configuration, or null if no configuration has been saved
     */
    fun loadConfiguration(): NetworkConfiguration? {
        val modeName = prefs.getString(KEY_CONFIG_MODE, null) ?: return null
        val mode = try {
            ConfigMode.valueOf(modeName)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return NetworkConfiguration(
            mode = mode,
            ipAddress = prefs.getString(KEY_IP_ADDRESS, "") ?: "",
            subnetMask = prefs.getString(KEY_SUBNET_MASK, "") ?: "",
            gateway = prefs.getString(KEY_GATEWAY, "") ?: "",
            primaryDns = prefs.getString(KEY_PRIMARY_DNS, "") ?: "",
            secondaryDns = prefs.getString(KEY_SECONDARY_DNS, "") ?: "",
            interfaceName = prefs.getString(KEY_INTERFACE_NAME, "eth0") ?: "eth0"
        )
    }

    /**
     * Clears all saved network configurations.
     */
    fun clearConfiguration() {
        prefs.edit()
            .remove(KEY_CONFIG_MODE)
            .remove(KEY_IP_ADDRESS)
            .remove(KEY_SUBNET_MASK)
            .remove(KEY_GATEWAY)
            .remove(KEY_PRIMARY_DNS)
            .remove(KEY_SECONDARY_DNS)
            .remove(KEY_INTERFACE_NAME)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "ethernet_config"
        private const val KEY_CONFIG_MODE = "config_mode"
        private const val KEY_IP_ADDRESS = "ip_address"
        private const val KEY_SUBNET_MASK = "subnet_mask"
        private const val KEY_GATEWAY = "gateway"
        private const val KEY_PRIMARY_DNS = "primary_dns"
        private const val KEY_SECONDARY_DNS = "secondary_dns"
        private const val KEY_INTERFACE_NAME = "interface_name"
    }
}
