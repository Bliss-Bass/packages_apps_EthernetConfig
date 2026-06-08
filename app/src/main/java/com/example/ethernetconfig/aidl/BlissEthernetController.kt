package com.example.ethernetconfig.aidl

import android.content.Context
import com.example.ethernetconfig.model.ConfigMode
import com.example.ethernetconfig.model.NetworkConfiguration
import com.example.ethernetconfig.network.EthernetManagerWrapper
import com.example.ethernetconfig.repository.EthernetConfigRepository
import com.example.ethernetconfig.storage.ConfigStorage
import com.example.ethernetconfig.util.OperationOutcome
import org.blissos.ethernet.BlissEthernetAssignment
import org.blissos.ethernet.IBlissEthernetServiceListener

/**
 * Maps Bliss AIDL calls to [EthernetManagerWrapper] / [EthernetConfigRepository].
 */
class BlissEthernetController(context: Context) {

    private val appContext = context.applicationContext
    private val ethernetManager = EthernetManagerWrapper(appContext)
    private val repository = EthernetConfigRepository(
        ethernetManager = ethernetManager,
        networkMonitor = com.example.ethernetconfig.network.NetworkMonitor(appContext),
        configStorage = ConfigStorage(appContext)
    )

    private val availabilityMonitor = BlissEthernetAvailabilityMonitor(
        context = appContext,
        ethernetManager = ethernetManager,
        listenerProvider = { listener }
    )

    @Volatile
    private var listener: IBlissEthernetServiceListener? = null

    fun startAvailabilityMonitoring() {
        availabilityMonitor.start()
    }

    fun stopAvailabilityMonitoring() {
        availabilityMonitor.stop()
    }

    fun setListener(listener: IBlissEthernetServiceListener?) {
        this.listener = listener
        if (listener != null) {
            availabilityMonitor.snapshotToListener(listener)
        }
    }

    fun getAvailableInterfaces(): Array<String> {
        return repository.getAvailableInterfaces().toTypedArray()
    }

    fun isAvailable(iface: String): Boolean {
        return ethernetManager.isInterfaceAvailable(iface)
    }

    fun setInterfaceUp(iface: String) {
        ethernetManager.setInterfaceUp(iface)
    }

    fun setInterfaceDown(iface: String) {
        ethernetManager.setInterfaceDown(iface)
    }

    fun getEthernetMacAddress(ifname: String): String {
        return ethernetManager.getEthernetMacAddress(ifname)
    }

    fun getIpAssignment(iface: String): Int {
        val config = ethernetManager.getConfiguration(iface) ?: return BlissEthernetAssignment.UNASSIGNED
        return when (config.mode) {
            ConfigMode.DHCP -> BlissEthernetAssignment.DHCP
            ConfigMode.STATIC -> BlissEthernetAssignment.STATIC
        }
    }

    fun setIpAssignment(iface: String, assignment: Int) {
        when (assignment) {
            BlissEthernetAssignment.DHCP -> apply(iface, NetworkConfiguration(mode = ConfigMode.DHCP, interfaceName = iface))
            BlissEthernetAssignment.STATIC -> {
                val current = ethernetManager.getConfiguration(iface)
                    ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
                apply(iface, current.copy(mode = ConfigMode.STATIC, interfaceName = iface))
            }
            BlissEthernetAssignment.UNASSIGNED -> ethernetManager.setInterfaceDown(iface)
            else -> throw IllegalArgumentException("Unknown IP assignment: $assignment")
        }
    }

    fun getIpAddress(iface: String): String {
        val config = ethernetManager.getConfiguration(iface) ?: return ""
        if (config.mode != ConfigMode.STATIC || config.ipAddress.isEmpty()) {
            return ""
        }
        val prefix = ethernetManager.subnetMaskToPrefixLength(config.subnetMask)
        return "${config.ipAddress}/$prefix"
    }

    fun setIpAddress(iface: String, ipAddress: String) {
        val (ip, prefix) = parseIpCidr(ipAddress)
        val mask = ethernetManager.prefixLengthToSubnetMask(prefix)
        val current = ethernetManager.getConfiguration(iface)
            ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
        apply(
            iface,
            current.copy(
                mode = ConfigMode.STATIC,
                ipAddress = ip,
                subnetMask = mask,
                interfaceName = iface
            )
        )
    }

    fun getGateway(iface: String): String {
        return ethernetManager.getConfiguration(iface)?.gateway ?: ""
    }

    fun setGateway(iface: String, gateway: String) {
        val current = ethernetManager.getConfiguration(iface)
            ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
        apply(
            iface,
            current.copy(
                mode = ConfigMode.STATIC,
                gateway = gateway,
                interfaceName = iface
            )
        )
    }

    fun getDnses(iface: String): Array<String> {
        val config = ethernetManager.getConfiguration(iface) ?: return emptyArray()
        return listOfNotNull(
            config.primaryDns.takeIf { it.isNotEmpty() },
            config.secondaryDns.takeIf { it.isNotEmpty() }
        ).toTypedArray()
    }

    fun setDnses(iface: String, dnses: Array<String>) {
        val current = ethernetManager.getConfiguration(iface)
            ?: NetworkConfiguration(mode = ConfigMode.STATIC, interfaceName = iface)
        apply(
            iface,
            current.copy(
                mode = ConfigMode.STATIC,
                primaryDns = dnses.getOrElse(0) { "" },
                secondaryDns = dnses.getOrElse(1) { "" },
                interfaceName = iface
            )
        )
    }

    private fun apply(iface: String, config: NetworkConfiguration) {
        val outcome = if (config.mode == ConfigMode.DHCP) {
            ethernetManager.setDhcpMode(iface)
        } else {
            ethernetManager.setConfiguration(config, iface)
        }
        if (outcome is OperationOutcome.Failure) {
            throw IllegalStateException(
                outcome.throwable.message ?: "Failed to apply ethernet configuration on $iface",
                outcome.throwable
            )
        }
    }

    private fun parseIpCidr(ipAddress: String): Pair<String, Int> {
        val trimmed = ipAddress.trim()
        if (trimmed.isEmpty()) {
            throw IllegalArgumentException("IP address is empty")
        }
        val slash = trimmed.indexOf('/')
        return if (slash >= 0) {
            val ip = trimmed.substring(0, slash)
            val prefix = trimmed.substring(slash + 1).toIntOrNull()
                ?: throw IllegalArgumentException("Invalid prefix length in $ipAddress")
            ip to prefix
        } else {
            trimmed to 24
        }
    }
}
