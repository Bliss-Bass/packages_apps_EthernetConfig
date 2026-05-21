package com.example.ethernetconfig.repository

import androidx.lifecycle.LiveData
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.NetworkConfiguration
import com.example.ethernetconfig.model.NetworkStatus
import com.example.ethernetconfig.network.EthernetManagerWrapper
import com.example.ethernetconfig.network.NetworkMonitor
import com.example.ethernetconfig.storage.ConfigStorage
import com.example.ethernetconfig.util.OperationOutcome

/**
 * Data repository, coordinates three data sources: EthernetManagerWrapper, NetworkMonitor, and ConfigStorage.
 *
 * Responsible for obtaining the current network configuration, observing network status, reading persisted configuration,
 * and applying new configurations (including rollback and DHCP fallback logic).
 *
 * @param ethernetManager Ethernet manager wrapper, used to read and apply Ethernet configurations
 * @param networkMonitor Network status monitor, used to observe Ethernet connection status
 * @param configStorage Configuration persistence storage, used to save and load network configurations
 */
class EthernetConfigRepository(
    private val ethernetManager: EthernetManagerWrapper,
    private val networkMonitor: NetworkMonitor,
    private val configStorage: ConfigStorage
) {

    /**
     * Get the current Ethernet configuration.
     *
     * Reads the current active configuration from EthernetManagerWrapper.
     * If EthernetManager is unavailable or reading fails, returns the default DHCP configuration.
     *
     * @return Current network configuration
     */
    fun getCurrentConfiguration(): NetworkConfiguration {
        return ethernetManager.getConfiguration()
            ?: NetworkConfiguration(mode = ConfigMode.DHCP)
    }

    /**
     * Observe Ethernet network status changes.
     *
     * Proxies the status stream from NetworkMonitor and returns observable LiveData.
     *
     * @return LiveData<NetworkStatus> Observable network status
     */
    fun observeNetworkStatus(): LiveData<NetworkStatus> {
        return networkMonitor.startMonitoring()
    }

    /**
     * Get the network configuration saved in persistent storage.
     *
     * Reads the previously saved configuration from ConfigStorage.
     *
     * @return Saved network configuration, or null if no configuration has been saved
     */
    fun getStoredConfiguration(): NetworkConfiguration? {
        return configStorage.loadConfiguration()
    }

    /**
     * Read the network status of a specified interface via root (independent of DHCP).
     */
    fun getInterfaceStatusViaRoot(interfaceName: String): NetworkStatus? {
        return ethernetManager.getInterfaceStatusViaRoot(interfaceName)
    }

    /**
     * Get a list of all available Ethernet interface names.
     *
     * @return List of Ethernet interface names (e.g., ["eth0", "eth1"])
     */
    fun getAvailableInterfaces(): List<String> {
        return ethernetManager.getAvailableInterfaces()
    }

    /**
     * Apply network configuration to the Ethernet interface.
     *
     * Execution flow:
     * 1. Save a snapshot of the current valid configuration (for failure rollback)
     * 2. Call EthernetManagerWrapper to apply the new configuration
     * 3. On success, persist the new configuration via ConfigStorage
     * 4. On failure, use the snapshot to restore the previous configuration
     * 5. If restoration also fails, switch to DHCP mode as the final fallback scheme
     *
     * @param config Network configuration to apply
     * @return OperationOutcome.Success on success, OperationOutcome.Failure with exception on failure
     */
    fun applyConfiguration(config: NetworkConfiguration): OperationOutcome {
        // 1. Save snapshot of current valid configuration
        val snapshot = ethernetManager.getConfiguration()

        // 2. Apply new configuration
        val applyResult = if (config.mode == ConfigMode.DHCP) {
            ethernetManager.setDhcpMode()
        } else {
            ethernetManager.setConfiguration(config)
        }

        // 3. Persist new configuration on success
        if (applyResult is OperationOutcome.Success) {
            configStorage.saveConfiguration(config)
            return OperationOutcome.Success
        }

        // 4. Use snapshot to rollback on failure
        val applyError = (applyResult as? OperationOutcome.Failure)?.throwable
            ?: RuntimeException("Configuration apply failed")

        if (snapshot != null) {
            val rollbackResult = if (snapshot.mode == ConfigMode.DHCP) {
                ethernetManager.setDhcpMode()
            } else {
                ethernetManager.setConfiguration(snapshot)
            }

            if (rollbackResult is OperationOutcome.Success) {
                return OperationOutcome.Failure(applyError)
            }
        }

        // 5. Rollback also failed (or no snapshot), switch to DHCP mode as fallback
        ethernetManager.setDhcpMode()

        return OperationOutcome.Failure(applyError)
    }
}
